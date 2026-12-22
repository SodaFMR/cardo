"""The second look at a wake hit: does the recogniser write the phrase? Same rules as `WakeText.kt` and `CardoVoicePipeline.kt`.

    uv run python -m cardo_voice.wake_confirm read --lang es    # transcribes every hit over LOWEST, resumable
    uv run python -m cardo_voice.wake_confirm clean --lang es   # which test phrases it understands without noise
    uv run python -m cardo_voice.wake_confirm table --lang es   # recall and false accepts of pairs of thresholds

A hit is read as the app does: 1.6 s before it, then again after every 0.3 s of new audio for at most two seconds, until the text
starts with something that sounds like the phrase (`wake_text.py`). A score over `certain` opens the panel at once and one between
`possible` and `certain` waits for the words, which must then be closer. In both cases a command is only accepted with the words.
"""
from __future__ import annotations

import argparse
import json
from functools import lru_cache

import numpy as np
import soundfile as sf

from .bench_asr import Recogniser
from .corpora import FIX
from .mix import SR
from .speech_embedding import SPAN, STEP
from .wake_audit import ASR
from .wake_data import PHRASE
from .wake_text import closest
from .wake_train import OUT, events, scores, test_items, when

LOWEST = 0.2
# How far the words may be from the phrase after a certain hit, after a possible one, and once a shorter text had the phrase.
SURE, UNSURE, CONFIRMED = 2.5, 2.0, 3.5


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
                if closest(texts[-1], lang)[0] <= 1:        # clear enough for any limit
                    break
            said[key] = texts
            new += 1
            if new % 200 == 0:
                dest.write_text(json.dumps(said, ensure_ascii=False))
                print(lang, output, new, flush=True)
    dest.write_text(json.dumps(said, ensure_ascii=False))
    print(lang, output, "done", len(said), flush=True)


def clean(lang: str) -> None:
    """Some synthetic voices say the phrase wrong. Finds the test phrases that are understood when there is no noise."""
    rec, good, quiet = Recogniser(ASR[lang], lang, 2), {}, np.zeros(SR // 4, np.float32)
    for name, r in test_items():
        if name == "pos" and r["lang"] == lang and r["snr"] is None:
            x = audio_of(r["path"])[SR:]
            phrase = np.concatenate([quiet, x[int(r["wake_start_s"] * SR):int(r["wake_end_s"] * SR)], quiet, quiet])
            texts = [rec.text(phrase)[0], rec.text(x)[0]]
            good[r["base_id"]] = min(closest(t, lang)[0] for t in texts) <= SURE
    (OUT / f"clean-{lang}.json").write_text(json.dumps(good))
    print(lang, sum(good.values()), "of", len(good), flush=True)


def table(lang: str, output: int, pairs: list[tuple[float, float]]) -> None:
    said = json.loads((OUT / f"confirm-{lang}-{output}.json").read_text())
    good = json.loads((OUT / f"clean-{lang}.json").read_text())
    print(f"{lang}: {sum(good.values())} of {len(good)} test phrases are understood without noise; the second value counts only those")
    text = PHRASE[lang] if output == 0 else "Cardo"

    def close(path: str, row: int, sure: bool) -> tuple[bool, bool]:
        """Whether the panel opens, and whether the command is accepted: the last text, with more words, may be less clear."""
        far = [closest(t, lang)[0] for t in said[f"{path}@{row}"]]
        return sure or min(far) <= UNSURE, min(far) <= (SURE if sure else UNSURE) and far[-1] <= CONFIRMED

    print(f"\n{lang} {text}\n| possible | certain | clean | 20 dB | 10 dB | 5 dB | one breath clean | 20 dB | 10 dB | 5 dB | near miss % | name alone % | "
          "panel /10 h | accepted /10 h | hours |\n|" + "---|" * 15)
    data = scores(lang)
    for low, high in pairs:
        hits: dict[tuple, list[bool]] = {}
        near, alone, panel, accepted, hours = [], [], 0, 0, 0.0
        for name, r, p in data:
            p = p[output]
            if name == "pos":
                a = max(0, int((r["wake_start_s"] + 1.0) * SR - SPAN) // STEP)
                b = int(np.ceil(((r["wake_end_s"] + 2.0) * SR - SPAN) / STEP))
            elif name == "breath":
                if output == 1:
                    continue
                a, b = 0, 4 * SR // STEP
            rows = [n for n in events(p, LOWEST)]
            # The strongest score close to each hit decides, because the detector goes on listening.
            top = {n: float(p[n:n + 12].max()) for n in rows}
            heard = {n: close(r["path"], n, top[n] >= high) for n in rows if top[n] >= low}
            words = {n: ok for n, (_, ok) in heard.items()}
            if name in ("pos", "breath"):
                found = any(words[n] for n in words if a <= n <= b)
                if name == "pos" and r["wake_text"] != text:
                    alone.append(found)
                else:
                    hits.setdefault((name, r["snr"]), []).append(found)
                    if name == "pos" and good[r["base_id"]]:
                        hits.setdefault(("good", r["snr"]), []).append(found)
            elif name == "hard":
                if r["lang"] == lang and "cardo" not in r["text"].lower().split():
                    near.append(any(words.values()))
            elif r["lang"] == lang:
                hours += len(p) * STEP / SR / 3600
                panel += sum(opens for opens, _ in heard.values())
                accepted += sum(words.values())
        rate = lambda *k: f"{100 * np.mean(hits[k]):.1f}" if k in hits else "-"  # noqa: E731
        print(f"| {low} | {high} | " + " | ".join(f"{rate('pos', s)} / {rate('good', s)}" for s in (None, 20, 10, 5))
              + " | " + " | ".join(rate("breath", s) for s in (None, 20, 10, 5)) + f" | {100 * np.mean(near):.1f} | "
              f"{100 * np.mean(alone):.1f} | {10 * panel / hours:.2f} | "
              f"{10 * accepted / hours:.2f} | {hours:.1f} |")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["read", "clean", "table"])
    ap.add_argument("--lang", choices=["en", "es"], required=True)
    ap.add_argument("--output", type=int, default=0, help="0 for the phrase, 1 for the bare name")
    a = ap.parse_args()
    if a.cmd == "read":
        read(a.lang, a.output)
    elif a.cmd == "clean":
        clean(a.lang)
    else:
        table(a.lang, a.output, [(0.2, 0.9), (0.2, 0.99), (0.2, 0.995), (0.2, 0.998), (0.5, 0.99), (0.8, 0.998)])
