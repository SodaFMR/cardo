import random
import struct
from pathlib import Path

import pytest
from huggingface_hub.errors import LocalEntryNotFoundError

from cardo_nlu.normalize import normalize
from cardo_nlu.tokenizer import (
    BASE_MODELS,
    DEFAULT_BASE,
    MAX_PIECES,
    MAX_TOKENS,
    SPECIALS,
    UNK_ID,
    TrimmedTokenizer,
    build_trimmed_tokenizer,
    derive_wordlist,
    fetch_base_spm,
    golden_texts,
    load_runtime_proto,
    write_golden,
    write_tokenizer,
)

OUT_TOK = Path(__file__).resolve().parent.parent / "out" / "tok"


# ------------------------------------------------------------- reference Viterbi (the Kotlin algorithm)


def f32(x: float) -> float:
    return struct.unpack("f", struct.pack("f", x))[0]


class ReferenceViterbi:
    """Independent pure-Python unigram Viterbi over ``vocab.tsv`` — the algorithm Kotlin implements."""

    def __init__(self, vocab_tsv: Path):
        rows = [line.split("\t") for line in vocab_tsv.read_text(encoding="utf-8").splitlines()]
        assert [p for p, _ in rows[:4]] == ["<pad>", "<s>", "</s>", "<unk>"]
        self.table = {p: (i, f32(float(s))) for i, (p, s) in enumerate(rows) if i >= 4}
        self.unk_score = f32(min(s for _, s in self.table.values()) - 10.0)
        self.max_len = max(len(p) for p in self.table)

    def pieces(self, text: str) -> list[int]:
        if not text:
            return []
        s = "▁" + text.replace(" ", "▁")
        n = len(s)
        best: list[float | None] = [0.0] + [None] * n
        back: list[tuple[int, int]] = [(-1, -1)] * (n + 1)

        def offer(b: int, e: int, piece_id: int, score: float) -> None:
            cand = f32(best[b] + score)
            if best[e] is None or cand > best[e]:
                best[e] = cand
                back[e] = (b, piece_id)

        for b in range(n):
            for e in range(b + 1, min(n, b + self.max_len) + 1):
                if (hit := self.table.get(s[b:e])) is not None:
                    offer(b, e, *hit)
            if s[b] not in self.table:
                offer(b, b + 1, UNK_ID, self.unk_score)
        ids: list[int] = []
        e = n
        while e > 0:
            b, piece_id = back[e]
            ids.append(piece_id)
            e = b
        return ids[::-1]

    def encode(self, text: str) -> list[int]:
        ids = [1] + self.pieces(text)[:MAX_PIECES] + [2]
        return ids + [0] * (MAX_TOKENS - len(ids))


# ------------------------------------------------------------- tiny hand-made tokenizer (no downloads)

# fmt: off
TINY_PIECES = [
    ("▁", -2.0), ("▁hola", -5.0), ("▁ho", -3.0), ("la", -3.0), ("h", -6.0), ("o", -6.0), ("l", -6.0),
    ("a", -2.0), ("b", -2.0), ("ab", -4.0), ("▁de", -4.5), ("d", -7.0), ("e", -7.0), ("s", -7.5),
    ("1", -6.5), ("2", -6.5), (":", -8.0), ("%", -8.25), ("á", -9.0), ("ñ", -9.5), ("▁ña", -8.0),
    ("▁1", -7.0), ("12", -7.25), ("▁la", -5.5), ("▁a", -4.0), ("▁ab", -7.5), ("▁s", -6.0),
]
# fmt: on


@pytest.fixture(scope="module")
def tiny(tmp_path_factory) -> TrimmedTokenizer:
    pieces = [(s, 0.0) for s in SPECIALS] + TINY_PIECES
    new_to_old = [1, 0, 2, 3] + [100 + i for i in range(len(TINY_PIECES))]
    return write_tokenizer(pieces, new_to_old, tmp_path_factory.mktemp("tiny"))


def _pieces(tok: TrimmedTokenizer, text: str) -> list[str]:
    return [tok.pieces[i] for i, _, _ in tok.tokenize(text)]


def test_specials_are_ids_0_to_3(tiny):
    lines = (tiny.out_dir / "vocab.tsv").read_text(encoding="utf-8").splitlines()
    assert [line.split("\t")[0] for line in lines[:4]] == ["<pad>", "<s>", "</s>", "<unk>"]
    assert [tiny.sp.id_to_piece(i) for i in range(4)] == ["<pad>", "<s>", "</s>", "<unk>"]
    assert (tiny.sp.pad_id(), tiny.sp.bos_id(), tiny.sp.eos_id(), tiny.sp.unk_id()) == (0, 1, 2, 3)
    assert all(tiny.sp.id_to_piece(i) == p for i, p in enumerate(tiny.pieces))


def test_viterbi_prefers_the_best_scoring_path(tiny):
    assert _pieces(tiny, "hola") == ["▁hola"]  # -5 beats ▁ho + la = -6
    assert _pieces(tiny, "ña") == ["▁ña"]


def test_exact_ties_keep_the_earlier_found_candidate(tiny):
    # "▁ab": ▁ + ab = -6 and ▁a + b = -6 tie at the end; "ab" (start 1) is offered before "b" (start 2) and
    # the later equal candidate does not replace it. (▁ab alone is -7.5.)
    assert _pieces(tiny, "ab") == ["▁", "ab"]
    ref = ReferenceViterbi(tiny.out_dir / "vocab.tsv")
    assert [tiny.pieces[i] for i in ref.pieces("ab")] == ["▁", "ab"]


def test_encode_pads_to_48(tiny):
    enc = tiny.encode("hola de la")
    assert len(enc.ids) == len(enc.mask) == len(enc.offsets) == MAX_TOKENS
    n = 2 + len(tiny.tokenize("hola de la"))
    assert enc.ids[0] == 1 and enc.ids[n - 1] == 2 and enc.ids[n:] == [0] * (MAX_TOKENS - n)
    assert enc.mask == [1] * n + [0] * (MAX_TOKENS - n)
    assert enc.offsets[0] is None and enc.offsets[n - 1] is None and enc.offsets[n:] == [None] * (MAX_TOKENS - n)


def test_encode_truncates_to_bos_46_eos(tiny):
    text = " ".join(["hola"] * 60)
    enc = tiny.encode(text)
    assert len(tiny.tokenize(text)) == 60
    assert enc.ids == [1] + [tiny.pieces.index("▁hola")] * MAX_PIECES + [2]
    assert enc.mask == [1] * MAX_TOKENS
    assert enc.offsets[-2] == (45 * 5, 45 * 5 + 4)


def test_empty_input_has_no_pieces(tiny):
    assert tiny.encode("").ids == [1, 2] + [0] * 46


def test_each_unknown_code_point_is_its_own_unk(tiny):
    # sentencepiece merges the run "你你𠀀" into one <unk>; encode splits it per code point.
    assert tiny.sp.encode("你你𠀀").count(UNK_ID) == 1
    pieces = tiny.tokenize("你你𠀀 hola")
    assert [i for i, _, _ in pieces[:4]] == [tiny.pieces.index("▁"), UNK_ID, UNK_ID, UNK_ID]
    assert [(s, e) for _, s, e in pieces[1:4]] == [(0, 1), (1, 2), (2, 3)]


@pytest.mark.parametrize("text", ["hola de la", "ñaña 12:12 1%", "你 hola", "ab ab", "s", "hola你a", "𠀀 dé"])
def test_offsets_slice_back_to_the_piece_text(tiny, text):
    enc = tiny.encode(text)
    for i, off in zip(enc.ids, enc.offsets):
        if i < 4 and i != UNK_ID:
            assert off is None
        elif i == UNK_ID:
            assert off[1] - off[0] == 1 and text[off[0]] not in "".join(tiny.pieces[4:])
        else:
            assert text[off[0] : off[1]] == tiny.pieces[i].lstrip("▁")


def _random_texts(alphabet: str, n: int, seed: int) -> list[str]:
    rng = random.Random(seed)
    words = ["".join(rng.choice(alphabet) for _ in range(rng.randint(1, 9))) for _ in range(n * 3)]
    return [" ".join(rng.sample(words, rng.randint(1, 8))) for _ in range(n)]


def test_tiny_model_matches_reference_viterbi(tiny):
    ref = ReferenceViterbi(tiny.out_dir / "vocab.tsv")
    texts = _random_texts("holabdes12:%áñ你𠀀z", 1500, seed=3) + ["hola", "ab", "ñaña", "12:12", ""]
    for t in texts:
        assert tiny.encode(t).ids == ref.encode(t), t


# ------------------------------------------------------------- word lists, golden file


def test_derive_wordlist_normalizes_dedupes_and_caps():
    raw = ["The 10", "can't 5", "", "THE 4", "Über 3", "a.b 2", "x 1"]
    assert derive_wordlist(raw, size=4) == ["the", "can't", "über", "a"]
    assert derive_wordlist(raw) == ["the", "can't", "über", "a", "b", "x"]


def test_write_golden_format(tiny, tmp_path):
    path = tmp_path / "golden.tsv"
    assert write_golden(tiny, ["hola de la", "你 hola"], path) == 2
    lines = path.read_text(encoding="utf-8").splitlines()
    text, ids = lines[1].split("\t")
    assert text == "你 hola" and [int(i) for i in ids.split()] == tiny.encode(text).ids
    with pytest.raises(ValueError):
        write_golden(tiny, ["Hola!"], path)


def test_golden_texts_are_deterministic_normalized_and_exclude_heldout(tiny):
    dev = [f"hola {i} de la {i % 7}" for i in range(400)]
    excluded = {dev[0], dev[1], "你好"}
    a = golden_texts(dev, tiny, excluded, n=300)
    assert a == golden_texts(dev, tiny, excluded, n=300)
    assert len(a) == len(set(a)) == 300
    assert not excluded & set(a)
    assert all(normalize(t) == t and t for t in a)
    assert sum(len(tiny.tokenize(t)) > MAX_PIECES for t in a) >= 40  # truncation cases


# ------------------------------------------------------------- real base model (skipped when not cached)


@pytest.fixture(scope="module")
def base_spm() -> Path:
    try:
        return fetch_base_spm(DEFAULT_BASE, local_files_only=True)
    except LocalEntryNotFoundError as e:  # not downloaded: no network in the test suite
        pytest.skip(f"base spm not cached: {e}")


CORPUS = [
    "pon una alarma a las 7:30",
    "llama a mamá",
    "what's the weather like in london tomorrow",
    "sube el volumen al 80%",
    "set a timer for ten minutes",
    "reproduce música de shakira",
    "cuánto es 345*12",
    "pingüino",
]


@pytest.fixture(scope="module")
def small(base_spm, tmp_path_factory) -> TrimmedTokenizer:
    return build_trimmed_tokenizer(DEFAULT_BASE, CORPUS, tmp_path_factory.mktemp("small"), spm_path=base_spm)


def test_trimmed_keeps_corpus_pieces_chars_and_space(small, base_spm):
    import sentencepiece as spm

    base = spm.SentencePieceProcessor(model_proto=load_runtime_proto(base_spm).SerializeToString())
    kept = set(small.pieces)
    for t in CORPUS:
        assert set(base.encode(t, out_type=str)) <= kept
        assert small.tokenize(t) and [small.pieces[i] for i, _, _ in small.tokenize(t)] == base.encode(t, out_type=str)
    assert {c for t in CORPUS for c in t if c != " "} <= kept
    assert "▁" in kept
    assert small.pieces[:4] == list(SPECIALS)


def test_trimmed_matches_reference_viterbi(small):
    ref = ReferenceViterbi(small.out_dir / "vocab.tsv")
    texts = CORPUS + _random_texts("aeioulmnprstñáü:%1 你", 500, seed=4) + ["你好 mamá", "𠀀"]
    for t in texts:
        assert small.encode(t).ids == ref.encode(t), t


def test_new_to_old_is_in_hf_model_id_space(small):
    from huggingface_hub import hf_hub_download
    from tokenizers import Tokenizer

    for base_id, base in BASE_MODELS.items():
        try:
            path = hf_hub_download(base_id, "tokenizer.json", revision=base.revision, local_files_only=True)
        except LocalEntryNotFoundError as e:
            pytest.skip(f"HF tokenizer not cached: {e}")
        hf = Tokenizer.from_file(path)
        assert [small.new_to_old[i] for i in range(4)] == [hf.token_to_id(s) for s in SPECIALS] == [1, 0, 2, 3]
        for new_id, piece in enumerate(small.pieces[4:], start=4):
            assert hf.token_to_id(piece) == small.new_to_old[new_id]
        for t in CORPUS:
            ours = [small.new_to_old[i] for i, _, _ in small.tokenize(t)]
            assert hf.encode(t, add_special_tokens=False).ids == ours, t


# ------------------------------------------------------------- built artifacts (skipped when absent)


@pytest.mark.skipif(not (OUT_TOK / "tokenizer-golden.tsv").exists(), reason="run cardo_nlu.tokenizer first")
def test_built_golden_file_matches_reference_viterbi():
    tok = TrimmedTokenizer(OUT_TOK)
    ref = ReferenceViterbi(OUT_TOK / "vocab.tsv")
    lines = (OUT_TOK / "tokenizer-golden.tsv").read_text(encoding="utf-8").splitlines()
    assert len(lines) == 2000
    for line in lines:
        text, ids = line.split("\t")
        ids = [int(i) for i in ids.split()]
        assert normalize(text) == text
        assert ids == ref.encode(text) == tok.encode(text).ids, text
