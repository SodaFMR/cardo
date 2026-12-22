"""Evaluate an exported model dir (``model.onnx``, ``vocab.tsv``, ``labels.json``) on the held-out set.

CLI (from ``ml/nlu``)::

    uv run python -m cardo_nlu.evaluate --model ../../models/nlu [--report ../../docs/benchmarks/nlu.md]
    uv run python -m cardo_nlu.evaluate --model out/export-e5 --latency-only

Decoding is exactly the Kotlin runtime's, so the numbers are what the app will see:
normalize -> encode (tokenizer rebuilt from ``vocab.tsv`` alone) -> run -> intent = softmax top-1
(+ top-3 alternatives); slots = per-token argmax, consecutive pieces of one type merge into a span,
``B-`` starts a new span, span text = the ``normalized`` substring covering the pieces' offsets, trimmed.
Pieces past the 46-piece truncation carry no prediction. A slot exact-match means the
predicted multiset of ``(type, text)`` equals the gold multiset (texts normalized).

The report: per-language intent accuracy and slot exact-match on held-out, also for sentences the model is
sure about; the confusion between the three intents that answer questions; confident mistakes on commands
that call, write to someone or delete; the weakest intents; the ten most-confused intent pairs; the 30 worst
examples; host latency (p50/p95, 1 intra-op thread, 1 inter-op thread, sequential, 1,000 runs after warm-up, median
of 3 rounds); model size; base model, licence and training data size (from ``model-info.json`` written by ``export``).
"""

import argparse
import json
import re
import tempfile
import time
from collections import Counter
from collections.abc import Sequence
from dataclasses import dataclass, field
from pathlib import Path

import numpy as np
import onnxruntime as ort

from cardo_nlu.example import Example
from cardo_nlu.heldout import LANGS, SECOND_DIR, load_heldout
from cardo_nlu.model import Labels
from cardo_nlu.normalize import normalize
from cardo_nlu.tokenizer import MAX_TOKENS, TrimmedTokenizer, write_tokenizer

INFO_FILE = "model-info.json"
INPUT_NAMES = ("input_ids", "attention_mask")
OUTPUT_NAMES = ("intent_logits", "slot_logits")
TARGETS = {"intent_acc": 0.95, "slot_em": 0.90, "size_mb": 40.0, "p95_ms": 8.0}
CONFIDENT = 0.85  # the app acts without asking from here on
ASK = 0.50  # below this the app says it did not understand
QUESTION_INTENTS = ("knowledge.query", "web.search", "out_of_scope")
# Commands that reach another person or remove something.
CONTACT_INTENTS = (
    "call.contact", "call.number", "call.last", "call.control", "message.send", "message.reply", "email.compose",
)  # fmt: skip
DELETE_INTENTS = ("alarm.control", "timer.control", "calendar.control", "reminder.cancel")
# The app reads these back and waits for a yes, or only opens a draft; the other risky commands run at once.
CHECKED_INTENTS = ("call.number", "message.send", "message.reply", "email.compose", "calendar.control")
RECIPIENT_SLOTS = {"call.number": ("phone_number",)}  # who is contacted, when it is not the usual pair
RECIPIENT = ("contact", "phone_number")
# Without one of these words the command moves, pauses or adds time, and nothing is lost.
LOSS_WORDS = re.compile(
    r"\b(cancel|delete|remove|clear|erase|get rid of|wipe|scrap|drop|stop|end|kill|off|disable|deactivate|silence|"
    r"cancel\w*|borra\w*|bórra\w*|elimina\w*|elimína\w*|quita\w*|quíta\w*|anula\w*|anúla\w*|para|párala|páralo|parar|"
    r"detén\w*|detener|apag\w*|apágal\w*|desactiv\w*|termina|silencia)\b"
)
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
        intent_logits, slot_logits = self.session.run(list(OUTPUT_NAMES), feed)
        probs = softmax(intent_logits[0])
        top = np.argsort(-probs, kind="stable")[:3]
        alternatives = [(self.labels.intents[i], float(probs[i])) for i in top]
        slots = decode_slots(slot_logits[0].argmax(-1).tolist(), enc.offsets, normalized, self.labels.slots)
        return Prediction(normalized, alternatives[0][0], alternatives[0][1], alternatives, slots)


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
    def confident(self) -> bool:
        return self.pred.confidence >= CONFIDENT

    @property
    def risky_error(self) -> str | None:
        """Why acting on this prediction would do harm: a risky command nobody asked for, or the right one
        aimed at someone or something else. None when it would not, or when the model is not sure and asks."""
        intent = self.pred.intent
        if not self.confident or intent not in CONTACT_INTENTS + DELETE_INTENTS:
            return None
        deletes = intent in DELETE_INTENTS
        if deletes and intent != "reminder.cancel" and not LOSS_WORDS.search(self.pred.normalized):
            return None
        if not self.intent_ok:
            return "wrong command"

        def targets(slots: Sequence[Slot]) -> list[Slot]:
            """Who is contacted; for a deletion every slot helps to choose what goes."""
            return [s for s in slots if deletes or s[0] in RECIPIENT_SLOTS.get(intent, RECIPIENT)]

        return None if same_slots(targets(self.pred.slots), targets(self.gold)) else "wrong target"

    @property
    def runs_at_once(self) -> bool:
        """Whether the app carries the predicted command out without a second question."""
        return self.pred.intent not in CHECKED_INTENTS

    @property
    def badness(self) -> float:
        """Ranks errors: confidently wrong intents first, then slot errors."""
        score = 0.0
        if not self.intent_ok:
            score += 2.0 + self.pred.confidence
        if not self.slots_ok:
            score += 1.0
        return score


@dataclass
class Report:
    model_dir: Path
    results: dict[str, list[Result]] = field(default_factory=dict)
    second: dict[str, list[Result]] = field(default_factory=dict)  # the second held-out set
    p50_ms: float = 0.0
    p95_ms: float = 0.0
    size_bytes: int = 0
    info: dict = field(default_factory=dict)

    def metrics(self, lang: str) -> dict[str, float]:
        return self.metrics_of(self.results[lang])

    @staticmethod
    def metrics_of(rs: Sequence[Result]) -> dict[str, float]:
        n = len(rs)
        return {
            "n": n,
            "intent_acc": sum(r.intent_ok for r in rs) / n,
            "slot_em": sum(r.slots_ok for r in rs) / n,
            "acts": sum(r.confident for r in rs) / n,
            "acts_acc": sum(r.intent_ok for r in rs if r.confident) / max(1, sum(r.confident for r in rs)),
            "asks": sum(ASK <= r.pred.confidence < CONFIDENT for r in rs) / n,
        }

    def question_confusion(self, lang: str) -> dict[str, Counter]:
        """Gold question intent -> counts of what was predicted ("other" = any other intent)."""
        table = {g: Counter() for g in QUESTION_INTENTS}
        for r in self.results[lang]:
            if r.example.intent in table:
                table[r.example.intent][r.pred.intent if r.pred.intent in table else "other"] += 1
        return table

    def risky_errors(self) -> list[Result]:
        bad = [r for r in self.all_results() if r.risky_error]
        return sorted(bad, key=lambda r: (not r.runs_at_once, r.risky_error, r.example.lang, r.pred.normalized))

    def weakest_intents(self, k: int = 12) -> list[tuple[str, str, int, float, float]]:
        """(lang, intent, n, intent accuracy, slot exact-match), worst first."""
        rows = []
        for lang, rs in self.results.items():
            groups: dict[str, list[Result]] = {}
            for r in rs:
                groups.setdefault(r.example.intent, []).append(r)
            for intent, g in groups.items():
                acc, em = sum(r.intent_ok for r in g) / len(g), sum(r.slots_ok for r in g) / len(g)
                rows.append((lang, intent, len(g), acc, em))
        return sorted(rows, key=lambda x: (x[3] + x[4], x[0], x[1]))[:k]

    def all_results(self) -> list[Result]:
        return [r for rs in self.results.values() for r in rs]

    def confused_pairs(self, k: int = 10) -> list[tuple[str, str, int]]:
        c = Counter((r.example.intent, r.pred.intent) for r in self.all_results() if not r.intent_ok)
        return [(g, p, n) for (g, p), n in sorted(c.items(), key=lambda kv: (-kv[1], kv[0]))[:k]]

    def worst(self, k: int = 30) -> list[Result]:
        bad = [r for r in self.all_results() if r.badness > 0]
        return sorted(bad, key=lambda r: (-r.badness, r.example.lang, r.pred.normalized))[:k]

    def passes(self) -> dict[str, bool]:
        out = {}
        for lang in self.results:
            m = self.metrics(lang)
            out[f"{lang} intent ≥ 95%"] = m["intent_acc"] >= TARGETS["intent_acc"]
            out[f"{lang} slot EM ≥ 90%"] = m["slot_em"] >= TARGETS["slot_em"]
        out["no confident mistake on risky commands"] = not self.risky_errors()
        out["size ≤ 40 MB"] = self.size_bytes <= TARGETS["size_mb"] * 1024 * 1024
        if self.p95_ms:
            out["p95 ≤ 8 ms"] = self.p95_ms <= TARGETS["p95_ms"]
        return out

    def markdown(self) -> str:
        info = self.info
        lines = ["# NLU model benchmark", ""]
        lines += [
            "Written by `python -m cardo_nlu.evaluate --report` (see `ml/nlu/README.md`).", "",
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
            f"Acts = confidence ≥ {CONFIDENT}, the app does it without asking; asks = between {ASK} and {CONFIDENT}.",
            "",
            "| Lang | n | Intent acc | Slot exact-match | Acts | Intent acc when it acts | Asks |",
            "|---|---|---|---|---|---|---|",
        ]
        for lang in self.results:
            m = self.metrics(lang)
            lines.append(
                f"| {lang} | {m['n']} | {_pct(m['intent_acc'])} | {_pct(m['slot_em'])} "
                f"| {_pct(m['acts'])} | {_pct(m['acts_acc'])} | {_pct(m['asks'])} |"
            )
        for lang, rs in self.second.items():
            m = self.metrics_of(rs)
            lines.append(
                f"| {lang}, second set | {m['n']} | {_pct(m['intent_acc'])} | {_pct(m['slot_em'])} "
                f"| {_pct(m['acts'])} | {_pct(m['acts_acc'])} | {_pct(m['asks'])} |"
            )
        if self.second:
            lines += [
                "",
                "The errors of earlier models on the first set were read to find missing training sentences, so its figures "
                "are optimistic. Nobody has read which sentences of the second set fail. A third of that set is everyday "
                "talk that asks for nothing, chosen to be hard.",
            ]
        lines += ["", "Targets: " + ", ".join(f"{k}: {'PASS' if v else 'FAIL'}" for k, v in self.passes().items()), ""]
        lines += ["## Questions: knowledge, web search or out of scope", ""]
        lines += ["| Lang | Gold | " + " | ".join(QUESTION_INTENTS) + " | other |", "|---|---|---|---|---|---|"]
        for lang in self.results:
            for gold, row in self.question_confusion(lang).items():
                cells = " | ".join(str(row[p]) for p in (*QUESTION_INTENTS, "other"))
                lines.append(f"| {lang} | {gold} | {cells} |")
        risky = self.risky_errors()
        at_once = sum(r.runs_at_once for r in risky)
        lines += ["", f"## Confident mistakes on commands that call, write or delete ({len(risky)})", ""]
        lines += [
            f"The app runs {at_once} of them at once. For the other {len(risky) - at_once} it reads the command back "
            "and waits for a yes, or only opens a draft.",
            "",
            "| Lang | Text | Gold | Predicted (conf) | Problem | Runs at once |",
            "|---|---|---|---|---|---|",
        ]
        lines += [
            f"| {r.example.lang} | {_md(r.pred.normalized)} | {r.example.intent} {_md(_fmt_slots(r.gold))} "
            f"| {r.pred.intent} ({r.pred.confidence:.2f}) {_md(_fmt_slots(r.pred.slots))} | {r.risky_error} "
            f"| {'yes' if r.runs_at_once else 'no'} |"
            for r in risky
        ]
        if self.second:
            bad = [r for rs in self.second.values() for r in rs if r.risky_error]
            lines += ["", f"In the second set there are {len(bad)}, and the app runs {sum(r.runs_at_once for r in bad)} at once."]
        lines += ["", "## Weakest intents", "", "| Lang | Intent | n | Intent acc | Slot exact-match |"]
        lines += ["|---|---|---|---|---|"]
        lines += [f"| {g} | {i} | {n} | {_pct(a)} | {_pct(e)} |" for g, i, n, a, e in self.weakest_intents()]
        lines += ["", "## Ten most-confused intent pairs", "", "| Gold | Predicted | Count |", "|---|---|---|"]
        lines += [f"| {g} | {p} | {n} |" for g, p, n in self.confused_pairs()]
        lines += ["", "## 30 worst examples", ""]
        lines += [
            "| Lang | Text | Gold intent | Predicted (conf) | Gold slots | Predicted slots |",
            "|---|---|---|---|---|---|",
        ]
        for r in self.worst():
            mark = "" if r.intent_ok else " ✗"
            lines.append(
                f"| {r.example.lang} | {_md(r.pred.normalized)} "
                f"| {r.example.intent} | {r.pred.intent} ({r.pred.confidence:.2f}){mark} "
                f"| {_md(_fmt_slots(r.gold))} | {_md(_fmt_slots(r.pred.slots))}{'' if r.slots_ok else ' ✗'} |"
            )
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

    def run(exs: Sequence[Example]) -> list[Result]:
        return [Result(e, nlu.predict(" ".join(e.words)), gold_slots(e.words, e.tags)) for e in exs]

    for lang in langs:
        report.results[lang.upper()] = run(load_heldout(lang))
        report.second[lang.upper()] = run(load_heldout(lang, SECOND_DIR / f"{lang}.jsonl"))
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
