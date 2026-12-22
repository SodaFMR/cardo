"""Export a training run to the app's NLU artifacts (int8 ONNX + vocab + labels + golden file).

CLI (from ``ml/nlu``)::

    uv run python -m cardo_nlu.export --run out/run-<name> [--out ../../models/nlu] [--data out/data]
    uv run python -m cardo_nlu.export --untrained <base_id> --layers k --out out/probe-<name>   # latency probe

Steps: ``torch.onnx.export`` (TorchScript exporter, opset 17, static ``[1,48]`` inputs, contract names)
to ``<run>/model-float.onnx`` -> ``quantize_dynamic(weight_type=QInt8)`` (MatMul weights and the
embedding Gather tables) -> ``<out>/model.onnx``. Also writes ``<out>/vocab.tsv``, ``<out>/labels.json``,
``<out>/model-golden.jsonl`` (100 dev sentences, never held-out: ``{"normalized", "intent",
"confidence"}`` from the quantized model, decoded as in ``evaluate``) and ``<out>/model-info.json``
(base, licence, layers, data sizes, dev metrics, quantized-vs-float intent agreement on dev; read by
``evaluate``'s report). The float model stays in the run dir.
"""

import argparse
import json
import random
import shutil
import tempfile
import warnings
from collections.abc import Sequence
from pathlib import Path

import numpy as np
import torch

from cardo_nlu.catalog import find_repo_root, load_catalog
from cardo_nlu.evaluate import INFO_FILE, INPUT_NAMES, OUTPUT_NAMES, OnnxNlu, make_session, read_vocab_tokenizer
from cardo_nlu.model import Labels, NluModel, starts_word
from cardo_nlu.normalize import normalize
from cardo_nlu.tokenizer import BASE_MODELS, MAX_TOKENS, TrimmedTokenizer, heldout_texts
from cardo_nlu.train import MAX_THREADS

OPSET = 17
FLOAT_FILE = "model-float.onnx"
GOLDEN_FILE = "model-golden.jsonl"
GOLDEN_N = 100
GOLDEN_SEED = 11
QUANTIZATION = "dynamic int8 (QInt8 weights, 7 bits per channel: MatMul + embedding Gather), onnxruntime quantize_dynamic"


def export_float(model: NluModel, path: Path) -> None:
    """TorchScript ONNX export with the contract names and static ``[1,48]`` int64 inputs."""
    model.eval()
    ids = torch.zeros(1, MAX_TOKENS, dtype=torch.long)
    ids[0, :3] = torch.tensor([1, 4, 2])
    mask = (ids != 0).long()
    mask[0, 0] = 1
    path.parent.mkdir(parents=True, exist_ok=True)
    with warnings.catch_warnings(), torch.no_grad():
        warnings.simplefilter("ignore")  # TorchScript exporter deprecation / tracer notices
        torch.onnx.export(
            model,
            (ids, mask),
            str(path),
            input_names=list(INPUT_NAMES),
            output_names=list(OUTPUT_NAMES),
            opset_version=OPSET,
            do_constant_folding=True,
            dynamo=False,
        )


def quantize(float_path: Path, out_path: Path, embeddings: bool = True) -> None:
    """Dynamic int8 weight quantization; ``embeddings=False`` keeps the Gather tables in float.

    Weights use 7 bits, with a scale per channel. With 8 bits an x86 processor without VNNI overflows and
    saturates, which a phone does not, so the figures measured here would not be the phone's."""
    import onnx
    from onnxruntime.quantization import QuantType, quantize_dynamic

    out_path.parent.mkdir(parents=True, exist_ok=True)
    op_types = ["MatMul", "Attention"] + (["Gather"] if embeddings else [])
    quantize_dynamic(
        str(float_path),
        str(out_path),
        weight_type=QuantType.QInt8,
        per_channel=True,
        reduce_range=True,
        op_types_to_quantize=op_types,
        extra_options={"DefaultTensorType": onnx.TensorProto.FLOAT},
    )


def _intent_argmax(sess, tok: TrimmedTokenizer, texts: Sequence[str]) -> np.ndarray:
    out = np.empty(len(texts), np.int64)
    for i, t in enumerate(texts):
        enc = tok.encode(t)
        feed = {"input_ids": np.asarray([enc.ids], np.int64), "attention_mask": np.asarray([enc.mask], np.int64)}
        out[i] = int(sess.run(["intent_logits"], feed)[0][0].argmax())
    return out


def intent_agreement(float_path: Path, int8_path: Path, vocab_tsv: Path, texts: Sequence[str]) -> float:
    """Share of ``texts`` (normalized) on which the float and quantized models pick the same intent."""
    tok = read_vocab_tokenizer(vocab_tsv)
    a = _intent_argmax(make_session(float_path, 4), tok, texts)
    b = _intent_argmax(make_session(int8_path, 4), tok, texts)
    return float((a == b).mean())


def _dev_texts(data_dir: Path) -> list[tuple[str, str]]:
    """(normalized text, lang) of dev, held-out texts excluded (they never are; this is belt and braces)."""
    excluded = heldout_texts()
    rows = [json.loads(line) for line in (data_dir / "dev.jsonl").read_text(encoding="utf-8").splitlines() if line]
    seen: dict[str, str] = {}
    for r in rows:
        t = normalize(r["text"])
        if t and t not in excluded:
            seen.setdefault(t, r["lang"])
    return list(seen.items())


def write_golden(model_dir: Path, texts: Sequence[str], path: Path) -> None:
    nlu = OnnxNlu(model_dir)
    lines = []
    for t in texts:
        p = nlu.predict(t)
        lines.append(
            json.dumps(
                {"normalized": p.normalized, "intent": p.intent, "confidence": round(p.confidence, 6)},
                ensure_ascii=False,
            )
            + "\n"
        )
    path.write_text("".join(lines), encoding="utf-8")


def golden_sample(dev: Sequence[tuple[str, str]], n: int) -> list[str]:
    """``n`` dev texts, half EN half ES where possible, deterministic."""
    rng = random.Random(GOLDEN_SEED)
    by_lang = {lang: sorted(t for t, g in dev if g == lang) for lang in ("EN", "ES")}
    picked: list[str] = []
    for i, lang in enumerate(by_lang):
        want = n // 2 + (n % 2 if i == 0 else 0)
        pool = by_lang[lang]
        picked += rng.sample(pool, min(want, len(pool)))
    rest = sorted({t for t, _ in dev} - set(picked))
    picked += rng.sample(rest, min(n - len(picked), len(rest)))
    return picked


def load_run(run_dir: Path, checkpoint: str = "best.pt") -> tuple[NluModel, dict, Labels, TrimmedTokenizer]:
    run_dir = Path(run_dir)
    meta = json.loads((run_dir / "run.json").read_text(encoding="utf-8"))
    labels = Labels.from_json((run_dir / "labels.json").read_text(encoding="utf-8"))
    tok = TrimmedTokenizer(run_dir / "tok")
    model = NluModel(meta["encoder_config"], labels, starts_word(tok.pieces))
    state = torch.load(run_dir / checkpoint, map_location="cpu", weights_only=True)
    model.load_state_dict(state)
    return model.eval(), meta, labels, tok


def export_model(
    model: NluModel,
    labels: Labels,
    tok: TrimmedTokenizer,
    float_path: Path,
    out_dir: Path,
    embeddings: bool = True,
) -> None:
    """Float export to ``float_path``; ``model.onnx`` (int8), ``vocab.tsv``, ``labels.json`` to ``out_dir``."""
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    export_float(model, float_path)
    quantize(float_path, out_dir / "model.onnx", embeddings)
    shutil.copyfile(tok.out_dir / "vocab.tsv", out_dir / "vocab.tsv")
    (out_dir / "labels.json").write_text(labels.to_json(), encoding="utf-8")


def export_run(run_dir: Path, out_dir: Path, data_dir: Path, golden_n: int = GOLDEN_N) -> dict:
    run_dir, out_dir, data_dir = Path(run_dir), Path(out_dir), Path(data_dir)
    model, meta, labels, tok = load_run(run_dir)
    export_model(model, labels, tok, run_dir / FLOAT_FILE, out_dir)
    dev = _dev_texts(data_dir)
    texts = [t for t, _ in dev]
    write_golden(out_dir, golden_sample(dev, golden_n), out_dir / GOLDEN_FILE)
    agreement = intent_agreement(run_dir / FLOAT_FILE, out_dir / "model.onnx", out_dir / "vocab.tsv", texts)
    keys = (
        "base",
        "revision",
        "licence",
        "layers",
        "train_examples",
        "dev_examples",
        "best_epoch",
        "dev_intent_acc",
        "dev_slot_em",
    )
    info = {k: meta[k] for k in keys if k in meta} | {
        "run": run_dir.name,
        "quantization": QUANTIZATION,
        "opset": OPSET,
        "size_bytes": (out_dir / "model.onnx").stat().st_size,
        "dev_int8_float_intent_agreement": agreement,
    }  # fmt: skip
    (out_dir / INFO_FILE).write_text(json.dumps(info, indent=1) + "\n", encoding="utf-8")
    return info


def export_untrained(base_id: str, layers: int | None, tok_dir: Path, out_dir: Path, embeddings: bool = True) -> Path:
    """Pretrained base + fresh heads at ``layers`` depth, through the exact export path (latency probe)."""
    labels = Labels.from_catalog(load_catalog(find_repo_root()))
    tok = TrimmedTokenizer(tok_dir)
    model = NluModel.from_base(base_id, tok, labels, layers).eval()
    with tempfile.TemporaryDirectory() as tmp:
        export_model(model, labels, tok, Path(tmp) / FLOAT_FILE, out_dir, embeddings)
    return out_dir / "model.onnx"


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description="Export a run to int8 ONNX + vocab.tsv + labels.json + golden file.")
    ap.add_argument("--run", type=Path, help="run dir written by cardo_nlu.train")
    ap.add_argument("--out", type=Path, default=Path("../../models/nlu"), help="target dir (default ../../models/nlu)")
    ap.add_argument("--data", type=Path, default=Path("out/data"), help="dir with dev.jsonl (golden + agreement)")
    ap.add_argument("--untrained", choices=sorted(BASE_MODELS), help="latency probe: export an untrained base")
    ap.add_argument("--layers", type=int, help="with --untrained: keep the bottom k encoder layers")
    ap.add_argument("--tok", type=Path, default=Path("out/tok"), help="with --untrained: trimmed tokenizer dir")
    ap.add_argument("--float-embeddings", action="store_true", help="with --untrained: keep Gather tables float")
    args = ap.parse_args(argv)
    torch.set_num_threads(min(MAX_THREADS, torch.get_num_threads()))

    if args.untrained:
        path = export_untrained(args.untrained, args.layers, args.tok, args.out, not args.float_embeddings)
        print(f"wrote {path} ({path.stat().st_size / 1024 / 1024:.2f} MB)")
        return
    if args.run is None:
        ap.error("--run is required (or --untrained)")
    info = export_run(args.run, args.out, args.data)
    print(json.dumps(info, indent=1))


if __name__ == "__main__":
    main()
