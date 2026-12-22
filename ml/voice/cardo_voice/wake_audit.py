"""Has the recogniser listen to the synthetic phrases, because some voices say them wrong.

    uv run python -m cardo_voice.wake_audit --lang es [--part 0/2]     # resumable
    uv run python -m cardo_voice.wake_audit --lang es --table

`out/wake/heard/<voice>.json` has one text per clip, with null for the clips without the phrase. `wrong` says which clips to leave out.
"""
from __future__ import annotations

import argparse
import json
from collections import defaultdict
from pathlib import Path

import numpy as np

from .bench_asr import Recogniser
from .mix import SR
from .models import OUT_DIR
from .wake_data import SPEECH
from .wake_text import closest

HEARD = OUT_DIR / "wake" / "heard"
LIMIT = {False: 2.0, True: 2.5}         # for the phrase and for the bare name, which is 1 away from it
ASR = {"en": "parakeet-110m-en", "es": "fastconformer-es"}


def spoken(kind: str) -> bool:
    return kind.startswith(("phrase", "bare"))


def wrong(name: str) -> set[int]:
    """The clips of a voice where the phrase was not understood."""
    path = HEARD / f"{name}.json"
    if not path.exists():
        return set()
    lang = name.split("-")[1]
    meta = json.loads(str(np.load(SPEECH / f"{name}.npz")["meta"]))
    return {i for i, (t, m) in enumerate(zip(json.loads(path.read_text()), meta))
            if t is not None and closest(t, lang)[0] > LIMIT[m["kind"].startswith("bare")]}


def listen(lang: str, part: int, parts: int) -> None:
    HEARD.mkdir(parents=True, exist_ok=True)
    rec = Recogniser(ASR[lang], lang, 3)
    before, after = np.zeros(SR // 4, np.float32), np.zeros(SR // 2, np.float32)
    for n, f in enumerate(sorted(SPEECH.glob(f"*-{lang}-*.npz"))[part::parts]):
        dest = HEARD / f"{f.stem}.json"
        if dest.exists():
            continue
        d = np.load(f)
        clips = np.split(d["audio"], d["ends"][:-1])
        texts = [rec.text(np.concatenate([before, c.astype(np.float32) / 32768, after]))[0] if spoken(m["kind"]) else None
                 for c, m in zip(clips, json.loads(str(d["meta"])))]
        dest.write_text(json.dumps(texts, ensure_ascii=False))
        if n % 100 == 0:
            print(n, flush=True)


def table(lang: str) -> None:
    count: dict[tuple[str, str], list[int]] = defaultdict(lambda: [0, 0])
    for f in sorted(HEARD.glob(f"*-{lang}-*.json")):
        bad = wrong(f.stem)
        source = f.stem.split("-", 2)[2]
        source = source[4:].split("@")[0] if f.stem.startswith("heldout") else source.rsplit("_", 1)[0]
        for i, m in enumerate(json.loads(str(np.load(SPEECH / f"{f.stem}.npz")["meta"]))):
            if spoken(m["kind"]):
                c = count[f"{f.stem.split('-')[0]} {source}", m["kind"].split("_")[0]]
                c[0] += i not in bad
                c[1] += 1
    for (source, kind), (ok, n) in sorted(count.items()):
        print(f"{source:48s} {kind:7s} {ok}/{n} {ok / n:.0%}")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--lang", choices=list(ASR), required=True)
    ap.add_argument("--part", default="0/1")
    ap.add_argument("--table", action="store_true")
    a = ap.parse_args()
    if a.table:
        table(a.lang)
    else:
        listen(a.lang, *map(int, a.part.split("/")))
