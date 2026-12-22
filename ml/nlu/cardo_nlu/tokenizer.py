"""Trimmed bilingual SentencePiece tokenizer and the golden parity file.

The base encoders (``intfloat/multilingual-e5-small``, MIT, and
``sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2``, Apache-2.0) ship the *same*
XLM-R ``sentencepiece.bpe.model`` (a unigram model, 250,000 pieces; sha256 pinned in
``BASE_SPM_SHA256``) and the same HF vocabulary, so one trimmed tokenizer serves both.

Build (from ``ml/nlu``)::

    uv run python -m cardo_nlu.tokenizer --data out/data --out out/tok [--golden PATH]

writes ``out/tok/{vocab.tsv,trimmed.model,id_map.json,stats.json}`` and the golden file
(default ``out/tok/tokenizer-golden.tsv``). Word lists are downloaded to ``out/wordlists/``.

Trimming: the corpus is the normalized ``train``/``dev`` texts plus ~50k common words per
language (``fetch_wordlists``). Kept: the 4 specials, every piece the base model uses when it
encodes the corpus with the runtime procedure below, every single character seen in the corpus
(if the base vocabulary has it as a piece) and ``▁``. Kept pieces keep their base score and
base order. The held-out set is never part of the corpus.

Runtime tokenization contract (Kotlin ``UnigramTokenizer`` mirrors this exactly)
------------------------------------------------------------------------------
``vocab.tsv``: one ``piece<TAB>score`` per line, line index = id. Ids 0-3 are ``<pad>``, ``<s>``,
``</s>``, ``<unk>`` (score 0.0); ids >= 4 are normal pieces. Scores are float32 values written
in decimal; parse them as float32.

``encode(normalized)`` (input is already ``cardo_nlu.normalize.normalize``-d, so it has single
spaces and no leading/trailing space; the trimmed model uses an *identity* normalizer):

1. Empty input -> no pieces. Otherwise ``s = "▁" + normalized.replace(" ", "▁")``.
2. Work on Unicode **code points** (Kotlin: iterate code points, not UTF-16 chars; a non-BMP
   letter is one position).
3. Only normal pieces (ids >= 4) are matched; specials never match text.
   ``minScore`` = min score over ids >= 4; ``unkScore = minScore - 10`` (float32).
4. Forward Viterbi in float32: ``best[0] = 0``; for each start ``b`` ascending, for each end ``e``
   ascending (``e - b`` up to the longest piece length), if ``s[b:e]`` is a piece then
   ``cand = best[b] + score`` (float32 add) and position ``e`` takes it iff it is unset or
   ``cand > best[e]`` (strictly greater: on exact ties the earlier-found candidate stays).
   After the pieces starting at ``b``: if no piece equals the single code point ``s[b]``, an
   ``<unk>`` candidate ``best[b] + unkScore`` for ``e = b + 1`` follows the same rule.
5. Backtrack from the end. Every unknown code point is its own ``<unk>`` (id 3) — sentencepiece
   merges a run of unknowns into one ``<unk>``; ``encode`` splits it back per code point.
6. Output ids: ``<s>`` (1) + the first 46 pieces + ``</s>`` (2), padded with ``<pad>`` (0) to 48;
   ``mask`` is 1 for ``<s>``, the pieces and ``</s>``, 0 for padding.
7. ``offsets`` (48 entries, aligned with ids): ``None`` for specials and padding; otherwise the
   half-open range ``(start, end)`` in ``normalized`` covered by the piece *without* its leading
   ``▁`` (so ``normalized[start:end] == piece.lstrip("▁")``; ``<unk>`` covers its one code point;
   a lone ``▁`` piece is the empty range at the following character). Python indices are code
   points; Kotlin uses its own ``String`` indices (``IntRange`` is inclusive: ``start..end-1``).

Embedding ids: ``id_map.json["new_to_old"][new_id]`` is the **HF model** id (fairseq offset:
``<s>``=0, ``<pad>``=1, ``</s>``=2, ``<unk>``=3, base spm piece ``i`` -> ``i + 1``), used to slice
the embedding matrix.
"""

import argparse
import hashlib
import json
import random
import urllib.request
from collections import Counter
from collections.abc import Iterable, Sequence
from dataclasses import dataclass
from pathlib import Path
from typing import NamedTuple

import sentencepiece as spm
from sentencepiece import sentencepiece_model_pb2 as spm_pb

from cardo_nlu.normalize import normalize

MAX_TOKENS = 48
MAX_PIECES = MAX_TOKENS - 2
PAD_ID, BOS_ID, EOS_ID, UNK_ID = 0, 1, 2, 3
SPECIALS = ("<pad>", "<s>", "</s>", "<unk>")
SPACE = "▁"
UNK_PENALTY = 10.0  # sentencepiece kUnkPenalty

VOCAB_FILE = "vocab.tsv"
MODEL_FILE = "trimmed.model"
ID_MAP_FILE = "id_map.json"
STATS_FILE = "stats.json"

BASE_SPM_FILE = "sentencepiece.bpe.model"
BASE_SPM_SHA256 = "cfc8146abe2a0488e9e2a0c56de7952f7c11ab059eca145a0a727afce0db2865"
# HF (fairseq) ids of the specials, and the offset of every other base spm piece.
HF_SPECIAL_IDS = {"<s>": 0, "<pad>": 1, "</s>": 2, "<unk>": 3}
HF_PIECE_OFFSET = 1


@dataclass(frozen=True)
class BaseModel:
    revision: str
    licence: str


BASE_MODELS = {
    "intfloat/multilingual-e5-small": BaseModel("614241f622f53c4eeff9890bdc4f31cfecc418b3", "MIT"),
    "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2": BaseModel(
        "e8f8c211226b894fcb81acc59f3b34ba3efd5f42", "Apache-2.0"
    ),
}
DEFAULT_BASE = "intfloat/multilingual-e5-small"

# hermitdave/FrequencyWords, OpenSubtitles 2018 lists; content CC-BY-SA-4.0 (code MIT). Pinned commit.
_FW_COMMIT = "525f9b560de45753a5ea01069454e72e9aa541c6"
WORDLIST_SOURCES = {
    "en": (
        f"https://raw.githubusercontent.com/hermitdave/FrequencyWords/{_FW_COMMIT}/content/2018/en/en_50k.txt",
        "5351ff405b1126ef555791dd4d9798a48e3e9a501a9fc481a9da957752cfb458",
    ),
    "es": (
        f"https://raw.githubusercontent.com/hermitdave/FrequencyWords/{_FW_COMMIT}/content/2018/es/es_50k.txt",
        "dcff3ad4316192f4dc4ff7d26e637c6ff314ef1ca0f3f720c5649018a71056c0",
    ),
}
WORDLIST_SIZE = 50_000

GOLDEN_LINES = 2000
GOLDEN_SEED = 5
HELDOUT_DIR = Path(__file__).resolve().parent.parent / "data" / "heldout"


def _sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


# ---------------------------------------------------------------- base model


def fetch_base_spm(base_model_id: str, local_files_only: bool = False) -> Path:
    """Path of the base model's SentencePiece file (pinned revision, sha256-checked)."""
    from huggingface_hub import hf_hub_download

    if base_model_id not in BASE_MODELS:
        raise ValueError(f"unknown base model {base_model_id!r}; known: {sorted(BASE_MODELS)}")
    path = Path(
        hf_hub_download(
            base_model_id,
            BASE_SPM_FILE,
            revision=BASE_MODELS[base_model_id].revision,
            local_files_only=local_files_only,
        )
    )
    if (digest := _sha256(path)) != BASE_SPM_SHA256:
        raise ValueError(f"{base_model_id}/{BASE_SPM_FILE}: sha256 {digest} != pinned {BASE_SPM_SHA256}")
    return path


def _set_runtime_normalizer(proto: spm_pb.ModelProto) -> None:
    """Identity normalizer (input is pre-normalized), dummy prefix on, whitespace kept as is."""
    n = proto.normalizer_spec
    n.name = "identity"
    n.precompiled_charsmap = b""
    n.normalization_rule_tsv = ""
    n.add_dummy_prefix = True
    n.remove_extra_whitespaces = False
    n.escape_whitespaces = True
    proto.ClearField("denormalizer_spec")


def load_runtime_proto(spm_path: Path) -> spm_pb.ModelProto:
    """The spm model at ``spm_path`` with the runtime normalizer (see module docstring)."""
    proto = spm_pb.ModelProto()
    proto.ParseFromString(spm_path.read_bytes())
    _set_runtime_normalizer(proto)
    return proto


def _processor(proto: spm_pb.ModelProto) -> spm.SentencePieceProcessor:
    return spm.SentencePieceProcessor(model_proto=proto.SerializeToString())


# ---------------------------------------------------------------- word lists


def derive_wordlist(raw_lines: Iterable[str], size: int = WORDLIST_SIZE) -> list[str]:
    """First ``size`` distinct normalized words of a ``word count`` frequency list, in order."""
    words: dict[str, None] = {}
    for line in raw_lines:
        parts = line.split()
        if not parts:
            continue
        for w in normalize(parts[0]).split():
            words.setdefault(w)
            if len(words) == size:
                return list(words)
    return list(words)


def fetch_wordlists(out_dir: Path, size: int = WORDLIST_SIZE) -> dict[str, list[str]]:
    """Download the pinned frequency lists to ``out_dir/raw`` and write ``out_dir/{lang}.txt``."""
    raw_dir = out_dir / "raw"
    raw_dir.mkdir(parents=True, exist_ok=True)
    result: dict[str, list[str]] = {}
    for lang, (url, sha) in WORDLIST_SOURCES.items():
        raw = raw_dir / url.rsplit("/", 1)[1]
        if not raw.exists() or _sha256(raw) != sha:
            with urllib.request.urlopen(url, timeout=60) as resp:
                raw.write_bytes(resp.read())
        if (digest := _sha256(raw)) != sha:
            raise ValueError(f"{url}: sha256 {digest} != pinned {sha}")
        words = derive_wordlist(raw.read_text(encoding="utf-8").splitlines(), size)
        (out_dir / f"{lang}.txt").write_text("\n".join(words) + "\n", encoding="utf-8")
        result[lang] = words
    return result


# ---------------------------------------------------------------- trimmed tokenizer


class Encoding(NamedTuple):
    ids: list[int]
    mask: list[int]
    offsets: list[tuple[int, int] | None]


class TrimmedTokenizer:
    """Encoder over a trimmed tokenizer directory (``vocab.tsv``, ``trimmed.model``, ``id_map.json``)."""

    def __init__(self, out_dir: Path):
        out_dir = Path(out_dir)
        self.out_dir = out_dir
        self.sp = spm.SentencePieceProcessor(model_file=str(out_dir / MODEL_FILE))
        rows = [line.split("\t") for line in (out_dir / VOCAB_FILE).read_text(encoding="utf-8").splitlines()]
        self.pieces = [p for p, _ in rows]
        self.scores = [float(s) for _, s in rows]
        id_map = json.loads((out_dir / ID_MAP_FILE).read_text(encoding="utf-8"))
        self.new_to_old: list[int] = id_map["new_to_old"]
        self.old_to_new = {old: new for new, old in enumerate(self.new_to_old)}
        if self.sp.get_piece_size() != len(self.pieces) or len(self.new_to_old) != len(self.pieces):
            raise ValueError(f"{out_dir}: vocab.tsv, trimmed.model and id_map.json disagree in size")
        if tuple(self.pieces[:4]) != SPECIALS:
            raise ValueError(f"{out_dir}: ids 0-3 must be {SPECIALS}, got {self.pieces[:4]}")

    def __len__(self) -> int:
        return len(self.pieces)

    def tokenize(self, normalized: str) -> list[tuple[int, int, int]]:
        """All pieces (no specials, no truncation) as ``(id, start, end)`` offsets into ``normalized``."""
        if not normalized:
            return []
        out: list[tuple[int, int, int]] = []
        pos = 0  # code-point position in the escaped string "▁" + normalized; normalized index = pos - 1
        for p in self.sp.encode(normalized, return_type="proto").pieces:
            if p.id == UNK_ID:
                for _ in p.surface:  # sentencepiece merges a run of unknowns; one <unk> per code point
                    out.append((UNK_ID, pos - 1, pos))
                    pos += 1
                continue
            piece = self.pieces[p.id]
            lead = len(piece) - len(piece.lstrip(SPACE))
            end = pos + len(piece)
            out.append((p.id, pos - 1 + lead, end - 1))
            pos = end
        if pos != len(normalized) + 1:
            raise AssertionError(f"pieces do not cover {normalized!r}")
        return out

    def encode(self, normalized: str) -> Encoding:
        pieces = self.tokenize(normalized)[:MAX_PIECES]
        ids = [BOS_ID] + [i for i, _, _ in pieces] + [EOS_ID]
        offsets: list[tuple[int, int] | None] = [None] + [(s, e) for _, s, e in pieces] + [None]
        pad = MAX_TOKENS - len(ids)
        return Encoding(ids + [PAD_ID] * pad, [1] * len(ids) + [0] * pad, offsets + [None] * pad)


def write_tokenizer(
    pieces: Sequence[tuple[str, float]], new_to_old: Sequence[int], out_dir: Path, extra: dict | None = None
) -> TrimmedTokenizer:
    """Write ``vocab.tsv``, ``trimmed.model`` and ``id_map.json`` for ``pieces`` (ids 0-3 = specials)."""
    if tuple(p for p, _ in pieces[:4]) != SPECIALS:
        raise ValueError(f"ids 0-3 must be {SPECIALS}")
    if len(new_to_old) != len(pieces):
        raise ValueError("new_to_old must have one entry per piece")
    bad = [p for p, _ in pieces if not p or any(c in p for c in "\t\n\r")]
    if bad:
        raise ValueError(f"pieces not representable in vocab.tsv: {bad[:5]}")
    proto = spm_pb.ModelProto()
    types = {
        "<pad>": spm_pb.ModelProto.SentencePiece.CONTROL,
        "<s>": spm_pb.ModelProto.SentencePiece.CONTROL,
        "</s>": spm_pb.ModelProto.SentencePiece.CONTROL,
        "<unk>": spm_pb.ModelProto.SentencePiece.UNKNOWN,
    }
    for i, (piece, score) in enumerate(pieces):
        p = proto.pieces.add()
        p.piece = piece
        p.score = 0.0 if i < 4 else score
        p.type = types[piece] if i < 4 else spm_pb.ModelProto.SentencePiece.NORMAL
    ts = proto.trainer_spec
    ts.model_type = spm_pb.TrainerSpec.UNIGRAM
    ts.vocab_size = len(pieces)
    ts.pad_id, ts.bos_id, ts.eos_id, ts.unk_id = PAD_ID, BOS_ID, EOS_ID, UNK_ID
    ts.pad_piece, ts.bos_piece, ts.eos_piece, ts.unk_piece = SPECIALS
    ts.byte_fallback = False
    _set_runtime_normalizer(proto)

    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / MODEL_FILE).write_bytes(proto.SerializeToString())
    # Scores as stored in the model (float32), written with a round-trippable repr.
    (out_dir / VOCAB_FILE).write_text("".join(f"{p.piece}\t{p.score!r}\n" for p in proto.pieces), encoding="utf-8")
    (out_dir / ID_MAP_FILE).write_text(
        json.dumps({**(extra or {}), "new_to_old": list(new_to_old)}, ensure_ascii=False) + "\n", encoding="utf-8"
    )
    return TrimmedTokenizer(out_dir)


def build_trimmed_tokenizer(
    base_model_id: str, corpus_texts: Iterable[str], out_dir: Path, spm_path: Path | None = None
) -> TrimmedTokenizer:
    """Trim the base spm vocabulary to what ``corpus_texts`` (normalized) needs; see module docstring.

    ``spm_path`` overrides the downloaded base spm file (it must still match ``BASE_SPM_SHA256``).
    """
    path = spm_path or fetch_base_spm(base_model_id)
    if (digest := _sha256(path)) != BASE_SPM_SHA256:
        raise ValueError(f"{path}: sha256 {digest} != pinned {BASE_SPM_SHA256}")
    base = load_runtime_proto(path)
    sp = _processor(base)
    normal = spm_pb.ModelProto.SentencePiece.NORMAL
    piece_id = {p.piece: i for i, p in enumerate(base.pieces) if p.type == normal}

    texts = [t for t in dict.fromkeys(corpus_texts) if t]
    keep: set[int] = {piece_id[SPACE]}
    for ids in sp.encode(texts, num_threads=0):
        keep.update(ids)
    chars = {c for t in texts for c in t if c != " "}
    keep.update(piece_id[c] for c in chars if c in piece_id)
    keep = {i for i in keep if base.pieces[i].type == normal}

    old_ids = sorted(keep)
    pieces = [(s, 0.0) for s in SPECIALS] + [(base.pieces[i].piece, base.pieces[i].score) for i in old_ids]
    new_to_old = [HF_SPECIAL_IDS[s] for s in SPECIALS] + [i + HF_PIECE_OFFSET for i in old_ids]
    extra = {
        "base_spm_sha256": BASE_SPM_SHA256,
        "id_space": "HF model ids (fairseq offset)",
        "compatible_bases": {k: {"revision": v.revision, "licence": v.licence} for k, v in BASE_MODELS.items()},
    }
    return write_tokenizer(pieces, new_to_old, out_dir, extra)


# ---------------------------------------------------------------- golden file


def write_golden(tok: TrimmedTokenizer, texts: Iterable[str], path: Path) -> int:
    """Write ``normalized_text<TAB>48 space-separated ids`` per text; returns the line count."""
    lines = []
    for t in texts:
        if not t or normalize(t) != t or "\t" in t:
            raise ValueError(f"golden text must be non-empty and normalized: {t!r}")
        lines.append(f"{t}\t{' '.join(map(str, tok.encode(t).ids))}\n")
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text("".join(lines), encoding="utf-8")
    return len(lines)


# fmt: off
_VARIETY_RAW = [
    # very short
    "a", "y", "o", "e", "5", "0", "%", "ok", "no", "sí", "si", "ya", "hi", "eh", "ñ", "é", "ü", "x", "q",
    "hola", "hey", "stop", "para", "otra", "más", "next", "yes", "vale", "cardo",
    # accents and diaeresis
    "canción", "pingüino", "ñandú", "camión", "acción", "árbol", "óleo", "útil", "íntimo", "él",
    "über alles", "crème brûlée", "naïve café", "façade", "jalapeño", "piñata en la cumpleañera",
    "pon la canción de beyoncé", "llama a josé maría", "envía un mensaje a núria", "qué tiempo hace en bogotá",
    "busca vergüenza ajena", "reproduce mötley crüe", "abre la cámara", "pon música de björk",
    # digits, ':' '.' ',' '%' and kept symbols
    "pon una alarma a las 7:30", "despiértame a las 06:45", "set an alarm for 10:15 pm", "3.5", "1,000",
    "2+2", "10*3", "5/2", "-3", "15%", "sube el volumen al 80%", "set volume to 100%", "12:00",
    "cuánto es 345*12", "what is 7.5% of 2,000", "convert 3.25 miles to km", "call 600 123 456",
    "llama al 912345678", "timer for 90 seconds", "1 2 3 4 5 6 7 8 9 10", "rock'n'roll", "o'clock",
    "it's 5 o'clock", "e-mail", "wi-fi", "covid-19", "3/4 de taza", "1+1=2", "50 % de descuento",
    # unknown characters (scripts not in the corpus; normalize keeps letters, strips emoji/symbols)
    "你好", "你你你", "東京に行く", "llama a 李明", "play 東京 music", "привет мир", "αβγ δέλτα",
    "مرحبا", "שלום", "สวัสดี", "안녕하세요", "ㄅㄆㄇ", "ꙮ", "𠀀", "𠀀𠀀 hola 𠀀", "ጤና ይስጥልኝ",
    "pon música de 周杰伦", "open 微信", "aaa你bbb", "z你z", "ฉัน love tacos",
    # emoji / symbols survive only as spaces after normalize
    "pon música 🎵 por favor", "hey 👋 cardo", "send ❤️ to mom",
]
# fmt: on


def variety_texts(dev_texts: Sequence[str], tok: TrimmedTokenizer, n_truncation: int = 40) -> list[str]:
    """Hand-made edge cases plus long (> 46 piece) texts glued from dev texts, all normalized."""
    out = [normalize(t) for t in _VARIETY_RAW]
    out += [normalize(" ".join(["1234567890"] * k)) for k in (5, 12)]
    out += ["ñ" * 60, "a " * 30 + "b", "supercalifragilisticexpialidocious " * 6]
    rng = random.Random(GOLDEN_SEED + 1)
    pool = list(dev_texts)
    for _ in range(n_truncation):
        parts: list[str] = []
        while len(tok.tokenize(" ".join(parts))) <= MAX_PIECES:
            parts.append(rng.choice(pool))
        out.append(" ".join(parts))
    return [t.strip() for t in out if t.strip()]


def golden_texts(
    dev_texts: Sequence[str], tok: TrimmedTokenizer, excluded: set[str], n: int = GOLDEN_LINES
) -> list[str]:
    """``n`` distinct normalized texts: the variety set, then a deterministic dev sample; none in ``excluded``."""
    dev = sorted({t for t in dev_texts if t} - excluded)
    chosen = dict.fromkeys(t for t in variety_texts(dev, tok) if t not in excluded)
    rest = [t for t in dev if t not in chosen]
    need = n - len(chosen)
    if need < 0 or need > len(rest):
        raise ValueError(f"cannot build {n} golden lines from {len(chosen)} variety + {len(rest)} dev texts")
    chosen.update(dict.fromkeys(random.Random(GOLDEN_SEED).sample(rest, need)))
    return list(chosen)


def heldout_texts(heldout_dir: Path = HELDOUT_DIR) -> set[str]:
    """Normalized texts of the held-out sets (only ever used to *exclude* them)."""
    out: set[str] = set()
    for f in sorted(heldout_dir.rglob("*.jsonl")):
        for line in f.read_text(encoding="utf-8").splitlines():
            if line.strip():
                out.add(normalize(json.loads(line)["text"]))
    return out


# ---------------------------------------------------------------- CLI


def read_texts(path: Path) -> list[str]:
    """Normalized ``text`` field of every line of a generated ``.jsonl`` file."""
    return [normalize(json.loads(line)["text"]) for line in path.read_text(encoding="utf-8").splitlines() if line]


def _stats(tok: TrimmedTokenizer, data_texts: list[str], word_texts: list[str], dev_texts: list[str]) -> dict:
    data_ids = {i for t in data_texts for i, _, _ in tok.tokenize(t)}
    word_ids = {i for t in word_texts for i, _, _ in tok.tokenize(t)}
    dev_pieces = Counter(i for t in dev_texts for i, _, _ in tok.tokenize(t))
    dev_total = sum(dev_pieces.values())
    lengths = sorted(len(tok.tokenize(t)) for t in dev_texts)
    return {
        "vocab_size": len(tok),
        "pieces_from_data": len(data_ids - {UNK_ID}),
        "pieces_from_wordlists_only": len(word_ids - data_ids - {UNK_ID}),
        "single_chars_or_space_only": len(tok) - 4 - len((data_ids | word_ids) - {UNK_ID}),
        "embedding_params_h384": len(tok) * 384,
        "dev_pieces": dev_total,
        "dev_unk_pieces": dev_pieces[UNK_ID],
        "dev_unk_rate": dev_pieces[UNK_ID] / max(dev_total, 1),
        "dev_texts_over_46_pieces": sum(n > MAX_PIECES for n in lengths),
        "dev_pieces_p50_p99_max": [lengths[len(lengths) // 2], lengths[int(len(lengths) * 0.99)], lengths[-1]],
    }


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description="Build the trimmed EN/ES tokenizer and its golden parity file.")
    ap.add_argument("--data", type=Path, required=True, help="dir with generated train.jsonl and dev.jsonl")
    ap.add_argument("--out", type=Path, required=True, help="output dir for vocab.tsv, trimmed.model, id_map.json")
    ap.add_argument("--golden", type=Path, help="golden file path (default: <out>/tokenizer-golden.tsv)")
    ap.add_argument("--base", default=DEFAULT_BASE, choices=sorted(BASE_MODELS))
    ap.add_argument("--wordlists", type=Path, default=Path("out/wordlists"))
    args = ap.parse_args(argv)

    train = read_texts(args.data / "train.jsonl")
    dev = read_texts(args.data / "dev.jsonl")
    words = [w for ws in fetch_wordlists(args.wordlists).values() for w in ws]
    tok = build_trimmed_tokenizer(args.base, train + dev + words, args.out)

    excluded = heldout_texts()
    texts = golden_texts(dev, tok, excluded)
    golden = args.golden or args.out / "tokenizer-golden.tsv"
    n = write_golden(tok, texts, golden)
    stats = _stats(tok, train + dev, words, dev) | {"golden_lines": n, "golden_path": str(golden)}
    (args.out / STATS_FILE).write_text(json.dumps(stats, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(stats, indent=2))


if __name__ == "__main__":
    main()
