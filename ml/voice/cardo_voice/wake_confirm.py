"""The second look at a wake hit: does the recogniser write the phrase? Same rules as `WakeText.kt` and `CardoVoicePipeline.kt`.

    uv run python -m cardo_voice.wake_confirm read --lang es    # transcribes every hit over LOWEST, resumable
    uv run python -m cardo_voice.wake_confirm table --lang es   # recall and false accepts of pairs of thresholds

A hit is read as the app does: 1.6 s before it, then again after every 0.3 s of new audio for at most two seconds, until the text
starts with the phrase. A score over `certain` opens the panel at once and one between `possible` and `certain` waits for the words. In
both cases a command is only accepted when the words are there.
"""
from __future__ import annotations

import argparse
import json
import re
import unicodedata
from functools import lru_cache

import numpy as np
import soundfile as sf

from .bench_asr import Recogniser
from .corpora import FIX
from .mix import SR
from .speech_embedding import SPAN, STEP
from .wake_data import PHRASE
from .wake_train import OUT, events, scores, when

ASR = {"en": "parakeet-110m-en", "es": "fastconformer-es"}
OPENERS = {"en": {"hey", "hei", "hay", "hi", "a", "ay"}, "es": {"oye", "oie", "hoy", "oy", "oiga", "o"}}
NAMES = {"cardo", "kardo", "carto", "karto"}
LOWEST = 0.2


def command(text: str, lang: str, bare: bool) -> bool:
    """Whether the text starts with the phrase, or with the name when `bare`."""
    fold = lambda w: "".join(c for c in unicodedata.normalize("NFD", w.lower()) if not unicodedata.combining(c))  # noqa: E731
    w = [fold(x) for x in re.findall(r"\w+", text)[:3]]
    starts = ([0] if bare else []) + ([1] if w and w[0] in OPENERS[lang] else [])
    return any("".join(w[s:s + n]) in NAMES for s in starts for n in (1, 2) if len(w) >= s + n)


@lru_cache(maxsize=2)
def audio_of(path: str) -> np.ndarray:
    x = sf.read(FIX / path, dtype="float32")[0]
    return np.concatenate([np.zeros(SR, np.float32), x if x.ndim == 1 else x.mean(axis=1), np.zeros(5 * SR // 2, np.float32)])


def read(lang: str, output: int) -> None:
    dest = OUT / f"confirm-{lang}-{output}.json"
    said = json.loads(dest.read_text()) if dest.exists() else {}
    rec, new = Recogniser(ASR[lang], lang, 2), 0
    rec.lead = rec.lead[:0]
    for name, r, p in scores(lang):
        for row in events(p[output], LOWEST):
            key = f"{r['path']}@{row}"
            if key in said:
                continue
            x, at = audio_of(r["path"]), int((when(row) + 1) * SR)
            texts = []
            for k in range(8):
                texts.append(rec.text(x[max(0, at - 16 * SR // 10): at + 3 * k * SR // 10])[0])
                if command(texts[-1], lang, output == 1):
                    break
            said[key] = texts
            new += 1
            if new % 200 == 0:
                dest.write_text(json.dumps(said, ensure_ascii=False))
                print(lang, output, new, flush=True)
    dest.write_text(json.dumps(said, ensure_ascii=False))
    print(lang, output, "done", len(said), flush=True)


def table(lang: str, output: int, pairs: list[tuple[float, float]]) -> None:
    said = json.loads((OUT / f"confirm-{lang}-{output}.json").read_text())
    text = PHRASE[lang] if output == 0 else "Cardo"
    ok = lambda path, row: any(command(t, lang, output == 1) for t in said[f"{path}@{row}"])  # noqa: E731
    print(f"\n{lang} {text}\n| possible | certain | clean | 20 dB | 10 dB | 5 dB | one breath clean | 10 dB | near miss % | "
          "panel /10 h | accepted /10 h | hours |\n|" + "---|" * 12)
    data = scores(lang)
    for low, high in pairs:
        hits: dict[tuple, list[bool]] = {}
        near, panel, accepted, hours = [], 0, 0, 0.0
        for name, r, p in data:
            p = p[output]
            if name == "pos":
                if r["wake_text"] != text:
                    continue
                a = max(0, int((r["wake_start_s"] + 1.0) * SR - SPAN) // STEP)
                b = int(np.ceil(((r["wake_end_s"] + 2.0) * SR - SPAN) / STEP))
            elif name == "breath":
                if output == 1:
                    continue
                a, b = 0, 4 * SR // STEP
            rows = [n for n in events(p, LOWEST)]
            # The strongest score close to each hit decides, because the detector goes on listening.
            top = {n: float(p[n:n + 12].max()) for n in rows}
            words = {n: ok(r["path"], n) for n in rows if top[n] >= low}
            if name in ("pos", "breath"):
                hits.setdefault((name, r["snr"]), []).append(any(words[n] for n in words if a <= n <= b))
            elif name == "hard":
                if r["lang"] == lang and "cardo" not in r["text"].lower().split():
                    near.append(any(words.values()))
            elif r["lang"] == lang:
                hours += len(p) * STEP / SR / 3600
                panel += sum(top[n] >= high or words[n] for n in words)
                accepted += sum(words.values())
        rate = lambda *k: f"{100 * np.mean(hits[k]):.1f}" if k in hits else "-"  # noqa: E731
        print(f"| {low} | {high} | " + " | ".join(rate("pos", s) for s in (None, 20, 10, 5))
              + f" | {rate('breath', None)} | {rate('breath', 10)} | {100 * np.mean(near):.1f} | {10 * panel / hours:.2f} | "
              f"{10 * accepted / hours:.2f} | {hours:.1f} |")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["read", "table"])
    ap.add_argument("--lang", choices=["en", "es"], required=True)
    ap.add_argument("--output", type=int, default=0, help="0 for the phrase, 1 for the bare name")
    a = ap.parse_args()
    if a.cmd == "read":
        read(a.lang, a.output)
    else:
        table(a.lang, a.output, [(0.2, 0.9), (0.3, 0.9), (0.4, 0.95), (0.5, 0.95), (0.6, 0.98), (0.8, 0.98)])
