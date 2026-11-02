"""Evaluate an exported model dir (``model.onnx``, ``vocab.tsv``, ``labels.json``) on the held-out set.

CLI (from ``ml/nlu``)::

    uv run python -m cardo_nlu.evaluate --model ../../models/nlu [--report ../../docs/benchmarks/nlu.md]
    uv run python -m cardo_nlu.evaluate --model out/export-e5 --latency-only

Decoding is exactly the Kotlin runtime's (P2 contract), so the numbers are what the app will see:
normalize -> encode (tokenizer rebuilt from ``vocab.tsv`` alone) -> run -> intent = softmax top-1
(+ top-3 alternatives); slots = per-token argmax, consecutive pieces of one type merge into a span,
``B-`` starts a new span, span text = the ``normalized`` substring covering the pieces' offsets, trimmed;
lang = argmax. Pieces past the 46-piece truncation carry no prediction. A slot exact-match means the
predicted multiset of ``(type, text)`` equals the gold multiset (texts normalized).

The report: per-language intent accuracy, slot exact-match and language accuracy on held-out; the ten
most-confused intent pairs; the 30 worst examples; up to 30 language errors (predicted lang ≠ gold);
host latency (p50/p95, 1 intra-op thread, 1 inter-op thread, sequential, 1,000 runs after warm-up, median
of 3 rounds); model size; base model, licence and training data size (from ``model-info.json`` written by ``export``).
"""

import argparse
import json
import tempfile
import time
from collections import Counter
from collections.abc import Sequence
from dataclasses import dataclass, field
from pathlib import Path

import numpy as np
import onnxruntime as ort

from cardo_nlu.example import Example
from cardo_nlu.heldout import LANGS, load_heldout
from cardo_nlu.model import Labels
from cardo_nlu.normalize import normalize
from cardo_nlu.tokenizer import MAX_TOKENS, TrimmedTokenizer, write_tokenizer

INFO_FILE = "model-info.json"
INPUT_NAMES = ("input_ids", "attention_mask")
OUTPUT_NAMES = ("intent_logits", "slot_logits", "lang_logits")
TARGETS = {"intent_acc": 0.95, "slot_em": 0.90, "lang_acc": 0.99, "size_mb": 40.0, "p95_ms": 8.0}
LATENCY_TEXT = "pon una alarma para mañana a las siete y media"

Slot = tuple[str, str]  # (type, normalized text)


def read_vocab_tokenizer(vocab_tsv: Path) -> TrimmedTokenizer:
    """The runtime tokenizer rebuilt from ``vocab.tsv`` alone (what the Kotlin app ships with)."""
    rows = [line.split("\t") for line in Path(vocab_tsv).read_text(encoding="utf-8").splitlines()]
    pieces = [(p, float(s)) for p, s in rows]
    with tempfile.TemporaryDirectory(prefix="cardo-vocab-") as tmp:
        return write_tokenizer(pieces, list(range(len(pieces))), Path(tmp))  # spm keeps the model in memory


def make_session(model_path: Path, threads: int = 1) -> ort.InferenceSession:
    so = ort.SessionOptions()
    so.intra_op_num_threads = threads
    so.inter_op_num_threads = 1
    so.execution_mode = ort.ExecutionMode.ORT_SEQUENTIAL
    so.graph_optimization_level = ort.GraphOptimizationLevel.ORT_ENABLE_ALL
    so.log_severity_level = 3
    return ort.InferenceSession(str(model_path), so, providers=["CPUExecutionProvider"])


def softmax(x: np.ndarray) -> np.ndarray:
    e = np.exp(x - x.max(-1, keepdims=True))
    return e / e.sum(-1, keepdims=True)


def decode_slots(
    tag_ids: Sequence[int], offsets: Sequence[tuple[int, int] | None], normalized: str, slot_labels: Sequence[str]
) -> list[Slot]:
    """Kotlin span decoding: per-token tags -> ``(type, text)`` spans; specials/pads (offset None) are skipped."""
    spans: list[tuple[str, int, int]] = []
    cur: list | None = None  # [type, start, end]
    for tag_id, off in zip(tag_ids, offsets, strict=True):
        if off is None:
            continue
        tag = slot_labels[tag_id]
        if tag == "O":
            cur = None
            continue
        prefix, stype = tag.split("-", 1)
        if prefix == "B" or cur is None or cur[0] != stype:
            cur = [stype, off[0], off[1]]
            spans.append(cur)  # type: ignore[arg-type]
        else:
            cur[2] = off[1]
    out = [(t, normalized[s:e].strip()) for t, s, e in spans]
    return [(t, x) for t, x in out if x]


def gold_slots(words: Sequence[str], tags: Sequence[str]) -> list[Slot]:
    spans: list[tuple[str, list[str]]] = []
    for w, tag in zip(words, tags, strict=True):
        if tag == "O":
            continue
        prefix, stype = tag.split("-", 1)
        if prefix == "B" or not spans or spans[-1][0] != stype:
            spans.append((stype, [w]))
        else:
            spans[-1][1].append(w)
    return [(t, normalize(" ".join(ws))) for t, ws in spans]


def same_slots(a: Sequence[Slot], b: Sequence[Slot]) -> bool:
    return Counter((t, normalize(x)) for t, x in a) == Counter((t, normalize(x)) for t, x in b)


@dataclass
class Prediction:
    normalized: str
    intent: str
    confidence: float
    alternatives: list[tuple[str, float]]  # top 3 (incl. top-1)
    slots: list[Slot]
    lang: str


class OnnxNlu:
    """Runtime-equivalent inference over an export dir."""

    def __init__(self, model_dir: Path, threads: int = 1, model_file: str = "model.onnx"):
        model_dir = Path(model_dir)
        self.labels = Labels.from_json((model_dir / "labels.json").read_text(encoding="utf-8"))
        self.tok = read_vocab_tokenizer(model_dir / "vocab.tsv")
        self.session = make_session(model_dir / model_file, threads)

    def predict(self, text: str) -> Prediction:
        normalized = normalize(text)
        enc = self.tok.encode(normalized)
        feed = {
            "input_ids": np.asarray([enc.ids], np.int64),
            "attention_mask": np.asarray([enc.mask], np.int64),
        }
        intent_logits, slot_logits, lang_logits = self.session.run(list(OUTPUT_NAMES), feed)
        probs = softmax(intent_logits[0])
        top = np.argsort(-probs, kind="stable")[:3]
        alternatives = [(self.labels.intents[i], float(probs[i])) for i in top]
        slots = decode_slots(slot_logits[0].argmax(-1).tolist(), enc.offsets, normalized, self.labels.slots)
        lang = self.labels.langs[int(lang_logits[0].argmax())]
        return Prediction(normalized, alternatives[0][0], alternatives[0][1], alternatives, slots, lang)


# ---------------------------------------------------------------- latency


def measure_latency(
    model_path: Path, tok: TrimmedTokenizer | None = None, runs: int = 1000, warmup: int = 100, rounds: int = 3
) -> tuple[float, float]:
    """(p50, p95) in ms, 1 intra-op + 1 inter-op thread, sequential; median over ``rounds`` rounds."""
    sess = make_session(model_path, 1)
    if tok is not None:
        enc = tok.encode(normalize(LATENCY_TEXT))
        ids, mask = enc.ids, enc.mask
    else:
        ids = [1] + list(range(4, 16)) + [2] + [0] * (MAX_TOKENS - 14)
        mask = [1] * 14 + [0] * (MAX_TOKENS - 14)
    feed = {"input_ids": np.asarray([ids], np.int64), "attention_mask": np.asarray([mask], np.int64)}
    for _ in range(warmup):
        sess.run(None, feed)
    p50s, p95s = [], []
    for _ in range(rounds):
        times = np.empty(runs)
        for i in range(runs):
            t0 = time.perf_counter()
            sess.run(None, feed)
            times[i] = time.perf_counter() - t0
        p50s.append(float(np.percentile(times, 50)) * 1e3)
        p95s.append(float(np.percentile(times, 95)) * 1e3)
    return float(np.median(p50s)), float(np.median(p95s))


# ---------------------------------------------------------------- held-out evaluation


@dataclass
class Result:
    example: Example
    pred: Prediction
    gold: list[Slot]

    @property
    def intent_ok(self) -> bool:
        return self.pred.intent == self.example.intent

    @property
    def slots_ok(self) -> bool:
        return same_slots(self.pred.slots, self.gold)

    @property
    def lang_ok(self) -> bool:
        return self.pred.lang == self.example.lang

    @property
    def badness(self) -> float:
        """Ranks errors: confidently wrong intents first, then slot errors, then language errors."""
        score = 0.0
        if not self.intent_ok:
            score += 2.0 + self.pred.confidence
        if not self.slots_ok:
            score += 1.0
        if not self.lang_ok:
            score += 0.5
        return score


@dataclass
class Report:
    model_dir: Path
    results: dict[str, list[Result]] = field(default_factory=dict)
    p50_ms: float = 0.0
    p95_ms: float = 0.0
    size_bytes: int = 0
    info: dict = field(default_factory=dict)

    def metrics(self, lang: str) -> dict[str, float]:
        rs = self.results[lang]
        n = len(rs)
        return {
            "n": n,
            "intent_acc": sum(r.intent_ok for r in rs) / n,
            "slot_em": sum(r.slots_ok for r in rs) / n,
            "lang_acc": sum(r.lang_ok for r in rs) / n,
        }

    def all_results(self) -> list[Result]:
        return [r for rs in self.results.values() for r in rs]

    def confused_pairs(self, k: int = 10) -> list[tuple[str, str, int]]:
        c = Counter((r.example.intent, r.pred.intent) for r in self.all_results() if not r.intent_ok)
        return [(g, p, n) for (g, p), n in sorted(c.items(), key=lambda kv: (-kv[1], kv[0]))[:k]]

    def worst(self, k: int = 30) -> list[Result]:
        bad = [r for r in self.all_results() if r.badness > 0]
        return sorted(bad, key=lambda r: (-r.badness, r.example.lang, r.pred.normalized))[:k]

    def lang_errors(self, k: int = 30) -> list[Result]:
        bad = [r for r in self.all_results() if not r.lang_ok]
        return sorted(bad, key=lambda r: (r.example.lang, r.pred.normalized))[:k]

    def passes(self) -> dict[str, bool]:
        out = {}
        for lang in self.results:
            m = self.metrics(lang)
            out[f"{lang} intent ≥ 95%"] = m["intent_acc"] >= TARGETS["intent_acc"]
            out[f"{lang} slot EM ≥ 90%"] = m["slot_em"] >= TARGETS["slot_em"]
            out[f"{lang} lang ≥ 99%"] = m["lang_acc"] >= TARGETS["lang_acc"]
        out["size ≤ 40 MB"] = self.size_bytes <= TARGETS["size_mb"] * 1024 * 1024
        if self.p95_ms:
            out["p95 ≤ 8 ms"] = self.p95_ms <= TARGETS["p95_ms"]
        return out

    def markdown(self) -> str:
        info = self.info
        lines = ["# NLU model benchmark", ""]
        lines += [
            f"Model dir: `{self.model_dir}`", "",
            "| | |", "|---|---|",
            f"| Base model | `{info.get('base', 'unknown')}` @ `{info.get('revision', '?')}` |",
            f"| Licence | {info.get('licence', 'unknown')} |",
            f"| Encoder layers kept | {info.get('layers', '?')} |",
            f"| Training data | {info.get('train_examples', '?')} train / {info.get('dev_examples', '?')} dev examples |",
            f"| Best dev epoch | {info.get('best_epoch', '?')} (dev intent acc {_pct(info.get('dev_intent_acc'))}) |",
            f"| Quantization | {info.get('quantization', '?')} |",
            f"| Model size | {self.size_bytes / 1024 / 1024:.2f} MB ({self.size_bytes:,} bytes) |",
            f"| Host latency (1 thread, 1,000 runs, median of 3 rounds) | p50 {self.p50_ms:.2f} ms / p95 {self.p95_ms:.2f} ms |",
            "",
        ]  # fmt: skip
        lines += [
            "## Held-out accuracy",
            "",
            "| Lang | n | Intent acc | Slot exact-match | Lang acc |",
            "|---|---|---|---|---|",
        ]
        for lang in self.results:
            m = self.metrics(lang)
            lines.append(
                f"| {lang} | {m['n']} | {_pct(m['intent_acc'])} | {_pct(m['slot_em'])} | {_pct(m['lang_acc'])} |"
            )
        lines += ["", "Targets: " + ", ".join(f"{k}: {'PASS' if v else 'FAIL'}" for k, v in self.passes().items()), ""]
        lines += ["## Ten most-confused intent pairs", "", "| Gold | Predicted | Count |", "|---|---|---|"]
        lines += [f"| {g} | {p} | {n} |" for g, p, n in self.confused_pairs()]
        lines += ["", "## 30 worst examples", ""]
        lines += [
            "| Lang | Text | Gold intent | Predicted (conf) | Gold slots | Predicted slots |",
            "|---|---|---|---|---|---|",
        ]
        for r in self.worst():
            mark = "" if r.intent_ok else " ✗"
            lines.append(
                f"| {r.example.lang}{'' if r.lang_ok else ' (→' + r.pred.lang + ')'} | {_md(r.pred.normalized)} "
                f"| {r.example.intent} | {r.pred.intent} ({r.pred.confidence:.2f}){mark} "
                f"| {_md(_fmt_slots(r.gold))} | {_md(_fmt_slots(r.pred.slots))}{'' if r.slots_ok else ' ✗'} |"
            )
        lang_errors = [r for r in self.all_results() if not r.lang_ok]
        lines += ["", f"## Language errors ({len(lang_errors)}, up to 30 shown)", ""]
        lines += ["| Gold lang | Predicted lang | Text | Gold intent | Predicted intent |", "|---|---|---|---|---|"]
        lines += [
            f"| {r.example.lang} | {r.pred.lang} | {_md(r.pred.normalized)} | {r.example.intent} | {r.pred.intent} |"
            for r in self.lang_errors()
        ]
        return "\n".join(lines) + "\n"


def _pct(x: float | None) -> str:
    return "?" if x is None else f"{100 * x:.2f}%"


def _md(s: str) -> str:
    return s.replace("|", "\\|")


def _fmt_slots(slots: Sequence[Slot]) -> str:
    return "; ".join(f"{t}={x!r}" for t, x in slots) or "—"


def evaluate(model_dir: Path, latency: bool = True, langs: Sequence[str] = LANGS) -> Report:
    model_dir = Path(model_dir)
    info_path = model_dir / INFO_FILE
    report = Report(model_dir, info=json.loads(info_path.read_text(encoding="utf-8")) if info_path.exists() else {})
    report.size_bytes = (model_dir / "model.onnx").stat().st_size
    nlu = OnnxNlu(model_dir)
    for lang in langs:
        exs = load_heldout(lang)
        report.results[lang.upper()] = [
            Result(e, nlu.predict(" ".join(e.words)), gold_slots(e.words, e.tags)) for e in exs
        ]
    if latency:
        report.p50_ms, report.p95_ms = measure_latency(model_dir / "model.onnx", nlu.tok)
    return report


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description="Held-out report for an exported NLU model dir.")
    ap.add_argument("--model", type=Path, default=Path("../../models/nlu"), help="export dir with model.onnx")
    ap.add_argument("--report", type=Path, help="write the markdown report here (e.g. ../../docs/benchmarks/nlu.md)")
    ap.add_argument("--no-latency", action="store_true", help="skip the latency measurement")
    ap.add_argument("--latency-only", action="store_true", help="only measure latency and size")
    args = ap.parse_args(argv)

    if args.latency_only:
        model = args.model / "model.onnx" if args.model.is_dir() else args.model
        p50, p95 = measure_latency(model)
        print(f"{model}: size {model.stat().st_size / 1024 / 1024:.2f} MB, p50 {p50:.2f} ms, p95 {p95:.2f} ms")
        return
    report = evaluate(args.model, latency=not args.no_latency)
    md = report.markdown()
    print(md)
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        args.report.write_text(md, encoding="utf-8")
        print(f"wrote {args.report}")


if __name__ == "__main__":
    main()
