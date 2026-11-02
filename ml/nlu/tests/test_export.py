"""Export contract on a tiny random-init run (fast), plus quality checks on a real export when present.

The real-export checks read ``CARDO_NLU_EXPORT`` (default: ``models/nlu`` at the repo root). They need
``model-info.json`` there to point at the run dir that holds ``model-float.onnx``; otherwise they skip.
"""

import json
import os
from pathlib import Path

import numpy as np
import onnxruntime as ort
import pytest
import torch

from cardo_nlu.catalog import find_repo_root, load_catalog
from cardo_nlu.evaluate import OnnxNlu, read_vocab_tokenizer
from cardo_nlu.export import INFO_FILE, export_run
from cardo_nlu.model import Labels, NluModel, tiny_encoder_config
from cardo_nlu.normalize import normalize
from cardo_nlu.tokenizer import MAX_TOKENS, SPECIALS, write_tokenizer
from cardo_nlu.train import save_run

torch.set_num_threads(2)

REPO = find_repo_root()
REAL_EXPORT = Path(os.environ.get("CARDO_NLU_EXPORT", REPO / "models" / "nlu"))


@pytest.fixture(scope="module")
def tiny_export(tmp_path_factory) -> tuple[Path, Path, NluModel]:
    root = tmp_path_factory.mktemp("tiny")
    labels = Labels.from_catalog(load_catalog(REPO))
    pieces = [(s, 0.0) for s in SPECIALS] + [(p, -1.0 - i / 10) for i, p in enumerate(["▁", *"abcdefg"])]
    pieces += [("▁hola", -2.0), ("▁pon", -2.0), ("▁alarma", -2.0)]
    tok = write_tokenizer(pieces, list(range(len(pieces))), root / "tok-src")
    torch.manual_seed(0)
    model = NluModel(tiny_encoder_config(vocab_size=len(tok)), labels).eval()
    run = root / "run-tiny"
    save_run(run, model, labels, tok, {"base": "tiny-random", "licence": "n/a", "layers": 2, "train_examples": 0})
    data = root / "data"
    data.mkdir()
    rows = [
        {"text": t, "words": normalize(t).split(), "tags": ["O"] * len(normalize(t).split()), "intent": i, "lang": g}
        for t, i, g in [
            ("Hola", "chitchat.greeting", "ES"),
            ("pon alarma", "alarm.set", "ES"),
            ("a b c", "out_of_scope", "EN"),
            ("d e f g", "out_of_scope", "EN"),
        ]
    ]
    (data / "dev.jsonl").write_text("".join(json.dumps(r) + "\n" for r in rows), encoding="utf-8")
    out = root / "export"
    export_run(run, out, data, golden_n=3)
    return run, out, model


def test_quantized_model_has_contract_names_and_shapes(tiny_export) -> None:
    _, out, _ = tiny_export
    sess = ort.InferenceSession(str(out / "model.onnx"), providers=["CPUExecutionProvider"])
    ins = {i.name: (i.type, i.shape) for i in sess.get_inputs()}
    outs = {o.name: o.shape for o in sess.get_outputs()}
    assert ins == {"input_ids": ("tensor(int64)", [1, 48]), "attention_mask": ("tensor(int64)", [1, 48])}
    assert outs == {"intent_logits": [1, 50], "slot_logits": [1, 48, 63], "lang_logits": [1, 2]}
    assert ort.__version__ == "1.31.1"
    ids = np.zeros((1, MAX_TOKENS), np.int64)
    ids[0, :3] = [1, 5, 2]
    mask = (ids != 0).astype(np.int64)
    mask[0, 0] = 1
    intent, slot, lang = sess.run(
        ["intent_logits", "slot_logits", "lang_logits"], {"input_ids": ids, "attention_mask": mask}
    )
    assert intent.dtype == np.float32 and intent.shape == (1, 50) and slot.shape == (1, 48, 63) and lang.shape == (1, 2)


def test_float_export_matches_torch(tiny_export) -> None:
    run, _, model = tiny_export
    sess = ort.InferenceSession(str(run / "model-float.onnx"), providers=["CPUExecutionProvider"])
    ids = torch.zeros(1, MAX_TOKENS, dtype=torch.long)
    ids[0, :5] = torch.tensor([1, 12, 13, 6, 2])
    mask = torch.zeros_like(ids)
    mask[0, :5] = 1
    with torch.no_grad():
        expected = [t.numpy() for t in model(ids, mask)]
    got = sess.run(None, {"input_ids": ids.numpy(), "attention_mask": mask.numpy()})
    for e, g in zip(expected, got, strict=True):
        np.testing.assert_allclose(g, e, atol=1e-4, rtol=1e-4)


def test_artifact_files(tiny_export) -> None:
    _, out, _ = tiny_export
    vocab = (out / "vocab.tsv").read_text(encoding="utf-8").splitlines()
    assert [line.split("\t")[0] for line in vocab[:4]] == list(SPECIALS)
    assert all(len(line.split("\t")) == 2 for line in vocab)
    labels = json.loads((out / "labels.json").read_text(encoding="utf-8"))
    assert list(labels) == ["intents", "slots", "langs"]
    assert len(labels["intents"]) == 50 and len(labels["slots"]) == 63 and labels["langs"] == ["EN", "ES"]
    golden = [json.loads(line) for line in (out / "model-golden.jsonl").read_text(encoding="utf-8").splitlines()]
    assert len(golden) == 3
    nlu = OnnxNlu(out)
    for g in golden:
        assert list(g) == ["normalized", "intent", "confidence"]
        assert normalize(g["normalized"]) == g["normalized"]
        p = nlu.predict(g["normalized"])
        assert p.intent == g["intent"] and p.confidence == pytest.approx(g["confidence"], abs=1e-6)
    assert json.loads((out / INFO_FILE).read_text(encoding="utf-8"))["base"] == "tiny-random"


def test_vocab_tsv_alone_reproduces_the_encoding(tiny_export) -> None:
    run, out, _ = tiny_export
    from cardo_nlu.tokenizer import TrimmedTokenizer

    a, b = TrimmedTokenizer(run / "tok"), read_vocab_tokenizer(out / "vocab.tsv")
    for text in ["hola", "pon alarma a las 7", "zzz hola", "", "a b c d e f g h"]:
        assert a.encode(text) == b.encode(text)


# ---------------------------------------------------------------- real export (skipped when absent)


def _real_run_dir() -> Path | None:
    info = REAL_EXPORT / INFO_FILE
    if not (REAL_EXPORT / "model.onnx").exists() or not info.exists():
        return None
    run = Path(json.loads(info.read_text(encoding="utf-8"))["run"])
    return run if (run / "model-float.onnx").exists() else None


@pytest.mark.skipif(not (REAL_EXPORT / "model.onnx").exists(), reason=f"no real export at {REAL_EXPORT}")
def test_real_export_size() -> None:
    assert (REAL_EXPORT / "model.onnx").stat().st_size <= 40 * 1024 * 1024


@pytest.mark.skipif(_real_run_dir() is None, reason=f"no real export + run dir (model-float.onnx) at {REAL_EXPORT}")
def test_real_quantized_agrees_with_float_on_dev() -> None:
    from cardo_nlu.export import intent_agreement

    run = _real_run_dir()
    info = json.loads((REAL_EXPORT / INFO_FILE).read_text(encoding="utf-8"))
    dev = Path(info["data"]) / "dev.jsonl"
    texts = [normalize(json.loads(line)["text"]) for line in dev.read_text(encoding="utf-8").splitlines() if line]
    agreement = intent_agreement(run / "model-float.onnx", REAL_EXPORT / "model.onnx", REAL_EXPORT / "vocab.tsv", texts)
    assert agreement >= 0.99


# ---------------------------------------------------------------- runtime decoding (Kotlin contract)


def test_decode_slots_merges_pieces_and_splits_on_b() -> None:
    from cardo_nlu.evaluate import decode_slots

    tags = ["O", "B-contact", "I-contact", "I-datetime", "B-datetime", "I-datetime", "O"]
    t = {s: i for i, s in enumerate(tags)}
    normalized = "llama a ana mañana a las 7"
    #             <s>   ana       (cont)    mañana     a          las 7       </s>
    offsets = [None, (8, 10), (10, 11), (12, 18), (19, 20), (21, 26), None]
    seq = ["O", "B-contact", "I-contact", "I-datetime", "B-datetime", "I-datetime", "B-contact"]
    got = decode_slots([t[s] if s in t else t["O"] for s in seq], offsets, normalized, tags)
    # I- after another type starts a span; B- splits; the trailing special (offset None) is ignored
    assert got == [("contact", "ana"), ("datetime", "mañana"), ("datetime", "a las 7")]


def test_gold_slots_and_multiset_match() -> None:
    from cardo_nlu.evaluate import gold_slots, same_slots

    words = ["pon", "alarma", "a", "las", "7", "y", "a", "las", "8"]
    tags = ["O", "O", "B-datetime", "I-datetime", "I-datetime", "O", "B-datetime", "I-datetime", "I-datetime"]
    gold = gold_slots(words, tags)
    assert gold == [("datetime", "a las 7"), ("datetime", "a las 8")]
    assert same_slots([("datetime", "a las 8"), ("datetime", "A las 7")], gold)
    assert not same_slots([("datetime", "a las 7")], gold)


def test_report_lists_language_errors() -> None:
    from cardo_nlu.evaluate import Prediction, Report, Result
    from cardo_nlu.example import Example

    def result(text: str, gold_lang: str, pred_lang: str) -> Result:
        words = normalize(text).split()
        ex = Example(text, words, ["O"] * len(words), "cardo.yes", gold_lang)
        pred = Prediction(normalize(text), "out_of_scope", 0.9, [("out_of_scope", 0.9)], [], pred_lang)
        return Result(ex, pred, [])

    report = Report(Path("x"), results={"ES": [result("vale", "ES", "ES"), result("okey dokey", "ES", "EN")]})
    assert [r.pred.normalized for r in report.lang_errors()] == ["okey dokey"]
    md = report.markdown()
    assert "## Language errors (1, up to 30 shown)" in md
    assert "| ES | EN | okey dokey | cardo.yes | out_of_scope |" in md
    assert "| ES | ES | vale |" not in md
