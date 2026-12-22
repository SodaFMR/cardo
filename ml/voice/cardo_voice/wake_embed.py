"""Augments the wake training speech and stores its speech embeddings.

    uv run python -m cardo_voice.wake_embed --part 0/8          # one of eight independent parts, resumable

Speech from `wake_data.py` that the recogniser understood (`wake_audit.py`) is placed after 1.2 to 2 s of context, reverberated
(OpenSLR 28 room responses), filtered, mixed with noise at 0 to 30 dB or with other people talking at 5 to 30 dB, and scaled; read
speech (LibriSpeech train-clean-100, MLS Spanish train) gets the same treatment in half of its copies. The DEMAND environments and the
speakers of the test fixtures are never used here.

Each output `out/wake/emb/<name>.npz` holds `emb` (float16, one row per 80 ms) and `rows`, one line per sequence:
(first row, last row, kind, language, first row of the phrase end, last row of the phrase end). Row `n` of a sequence has seen the
audio up to `n * 0.08 + 0.775` s.
"""
from __future__ import annotations

import argparse
import io
import json
import re
import zipfile
from functools import cache
from itertools import groupby
from pathlib import Path

import numpy as np
import soundfile as sf

from .corpora import DL
from .mix import SR, active_power, brown_noise, pink_noise
from .models import OUT_DIR
from .speech_embedding import SPAN, STEP, load
from .synth import seed_for
from .wake_audit import wrong
from .wake_data import SPEECH

EMB = OUT_DIR / "wake" / "emb"
NOISE_CACHE = OUT_DIR / "wake" / "noise.npy"
RIR_CACHE = OUT_DIR / "wake" / "rirs.npz"
TALK_CACHE = OUT_DIR / "wake" / "talkers.npy"
READ_SPEECH = {"en": "librispeech_train-*.parquet", "es": "mls_spanish_train-*.parquet"}
TRAIN_NOISE = ("PRESTO", "DWASHING", "OOFFICE", "OMEETING", "DKITCHEN", "TMETRO", "PSTATION", "OHALLWAY", "NRIVER", "NPARK",
               "NFIELD", "TBUS")
KINDS = ("phrase", "phrase_cmd", "bare", "bare_cmd", "near", "speech", "noise")
COPIES = {"phrase": 5, "phrase_cmd": 5, "bare": 4, "bare_cmd": 4, "near": 3}
LANGS = ("en", "es")


# ---------------------------------------------------------------- noise and rooms
def _wav(blob: bytes) -> np.ndarray:
    x, rate = sf.read(io.BytesIO(blob), dtype="float32", always_2d=True)
    assert rate == SR
    return x[:, 0]


def _pcm(x: np.ndarray) -> np.ndarray:
    """int16 at a common level."""
    return np.clip(x / (np.sqrt((x ** 2).mean()) + 1e-9) * 0.05 * 32767, -32768, 32767).astype(np.int16)


def build_caches() -> None:
    """One int16 array with all training noise, one with an hour of people reading in each language, and 3000 room responses cut to
    0.5 s and aligned to the direct sound."""
    if not TALK_CACHE.exists():
        parts = []
        for pattern in READ_SPEECH.values():
            files, size = sorted(DL.glob(pattern)), 0
            for f in files:
                heard = 0
                for x in speech_sequences(f, 0, 1):
                    parts.append(_pcm(x))
                    heard += len(x)
                    if heard > 3600 * SR // len(files):
                        break
        np.save(TALK_CACHE, np.concatenate(parts))
    rng = np.random.default_rng(3)
    with zipfile.ZipFile(DL / "rirs_noises.zip") as z:
        names = z.namelist()
        if not NOISE_CACHE.exists():
            parts = []
            for env in TRAIN_NOISE:
                with zipfile.ZipFile(DL / f"{env}_16k.zip") as d:
                    for ch in ("ch01", "ch11"):
                        x = _wav(d.read(next(n for n in d.namelist() if n.endswith(f"{ch}.wav"))))
                        parts.append(_pcm(x))
            for n in names:
                if "pointsource_noises/" in n and n.endswith(".wav"):
                    x = _wav(z.read(n))
                    if len(x) > SR // 2:
                        parts.append(_pcm(np.resize(x, max(len(x), 4 * SR))))
            np.save(NOISE_CACHE, np.concatenate(parts))
        if not RIR_CACHE.exists():
            pool = [n for n in names if re.search(r"simulated_rirs/(small|medium)room/.*\.wav$", n)]
            real = [n for n in names if "real_rirs_isotropic_noises/" in n and "_rir" in n.lower() and n.endswith(".wav")]
            chosen = [pool[i] for i in rng.choice(len(pool), 2700, replace=False)] + real[:300]
            out = np.zeros((len(chosen), SR // 2), np.float32)
            for i, n in enumerate(chosen):
                x = _wav(z.read(n))
                x = x[max(0, int(np.abs(x).argmax()) - 16):][: SR // 2]
                out[i, : len(x)] = x / (np.sqrt((x ** 2).sum()) + 1e-9)
            np.savez(RIR_CACHE, rirs=out)


@cache
def noise_bank() -> np.ndarray:
    return np.load(NOISE_CACHE, mmap_mode="r")


@cache
def talk_bank() -> np.ndarray:
    return np.load(TALK_CACHE, mmap_mode="r")


@cache
def rir_bank() -> np.ndarray:
    return np.load(RIR_CACHE)["rirs"]


def convolve(x: np.ndarray, h: np.ndarray) -> np.ndarray:
    n = 1 << int(np.ceil(np.log2(len(x) + len(h))))
    return np.fft.irfft(np.fft.rfft(x, n) * np.fft.rfft(h, n), n)[: len(x)].astype(np.float32)


def tilt(x: np.ndarray, rng: np.random.Generator) -> np.ndarray:
    """Random microphone colour: a smooth +-6 dB curve, sometimes a telephone-like or muffled upper limit."""
    spec = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / SR)
    gain = np.interp(f, [0, 150, 500, 1500, 4000, 8000], rng.uniform(-6, 6, 6))
    if rng.random() < 0.25:
        gain -= np.clip((f - rng.uniform(3000, 7000)) / 100, 0, 60)
    return np.fft.irfft(spec * 10 ** (gain / 20), len(x)).astype(np.float32)


def piece(bank: np.ndarray, n: int, rng: np.random.Generator) -> np.ndarray:
    at = int(rng.integers(0, len(bank) - n))
    return bank[at:at + n].astype(np.float32) / 32768


def talkers(n: int, rng: np.random.Generator) -> np.ndarray:
    """Other people: a television or a neighbour, or up to eight voices at once, over a softer noise."""
    x = piece(noise_bank(), n, rng) * rng.uniform(0, 0.5)
    for _ in range(rng.choice([1, 1, 2, 4, 8])):
        x += piece(talk_bank(), n, rng) * rng.uniform(0.5, 1)
    return convolve(x, rir_bank()[rng.integers(0, len(rir_bank()))])


def background(n: int, rng: np.random.Generator) -> np.ndarray:
    kind = rng.random()
    if kind < 0.1:
        return pink_noise(n, rng)
    if kind < 0.15:
        return brown_noise(n, rng)
    x = piece(noise_bank(), n, rng)
    if rng.random() < 0.25:
        x += piece(noise_bank(), n, rng)
    return x


def speed_change(x: np.ndarray, factor: float) -> np.ndarray:
    return np.interp(np.arange(0, len(x) - 1, factor), np.arange(len(x)), x).astype(np.float32)


def dress(x: np.ndarray, rng: np.random.Generator, always: bool = True) -> np.ndarray:
    """Room, colour, noise and level for a finished sequence."""
    p = active_power(x)
    if always or rng.random() < 0.5:
        if rng.random() < 0.6:
            x = convolve(x, rir_bank()[rng.integers(0, len(rir_bank()))])
        x = tilt(x, rng)
        if p > 0 and rng.random() < 0.9:
            voices = rng.random() < 0.3
            noise = (talkers if voices else background)(len(x), rng)
            snr = rng.uniform(5 if voices else 0, 30)
            x = x + noise * np.sqrt(max(active_power(x), 1e-12) / (float((noise ** 2).mean()) + 1e-12) / 10 ** (snr / 10))
    peak = np.abs(x).max() + 1e-9
    return x / peak * 10 ** (rng.uniform(-30, -0.5) / 20)


# ---------------------------------------------------------------- sequences
def row_at(sample: float) -> int:
    """First embedding row that has heard `sample`."""
    return max(0, int(np.ceil((sample - SPAN) / STEP)))


def voice_sequences(path: Path, rng: np.random.Generator):
    """(audio, kind, first and last row where the phrase may end) for each augmented copy of a voice file."""
    d = np.load(path)
    ends, meta = d["ends"], json.loads(str(d["meta"]))
    clips, bad = [d["audio"][a:b].astype(np.float32) / 32768 for a, b in zip([0, *ends[:-1]], ends)], wrong(path.stem)
    alone = {k: np.median([len(c) for c, m in zip(clips, meta) if m["kind"] == k] or [0]) for k in ("phrase", "bare")}
    for i, (clip, m) in enumerate(zip(clips, meta)):
        if i in bad:
            continue
        kind = m["kind"]
        for _ in range(COPIES[kind]):
            factor = rng.uniform(0.85, 1.18)
            x = speed_change(clip, factor)
            lead, tail = int(rng.uniform(1.2, 2.0) * SR), int(rng.uniform(0.45, 0.7) * SR)
            lo = hi = lead + len(x)
            if kind.endswith("_cmd"):
                d0 = alone[kind[:-4]] / factor or len(x) / 2
                lo, hi = lead + 0.7 * d0, min(lead + len(x), lead + 1.4 * d0)
            seq = np.concatenate([np.zeros(lead, np.float32), x, np.zeros(tail, np.float32)])
            yield seq, kind, row_at(lo), row_at(hi) + 3


def speech_sequences(path: Path, part: int, parts: int):
    """Read speech cut to at most 15 s; utterances with the wake word itself (a thistle in Spanish) are left out."""
    import pyarrow.parquet as pq

    pf = pq.ParquetFile(path)
    text = "transcript" if "transcript" in pf.schema_arrow.names else "text"
    for g in range(part, pf.num_row_groups, parts):
        t = pf.read_row_group(g, columns=[text, "audio"])
        for words, audio in zip(t[text].to_pylist(), t["audio"].to_pylist()):
            if re.search(r"\bcardos?\b", words.lower()):
                continue
            x, rate = sf.read(io.BytesIO(audio["bytes"]), dtype="float32")
            x = x if x.ndim == 1 else x.mean(axis=1)
            if rate != SR:
                from scipy.signal import resample_poly
                x = resample_poly(x, SR, rate).astype(np.float32)
            for i in range(0, max(1, len(x) - SR), 15 * SR):
                yield x[i:i + 15 * SR]


class Sink:
    """Collects sequences, embeds similar lengths together and writes one file."""

    def __init__(self, net) -> None:
        self.net, self.items, self.emb, self.rows, self.at = net, [], [], [], 0

    def add(self, audio: np.ndarray, kind: str, lang: str, lo: int = 0, hi: int = 0) -> None:
        n = (len(audio) - SPAN) // STEP
        if n >= 4:
            self.items.append((audio[: SPAN + n * STEP], KINDS.index(kind), LANGS.index(lang), lo, hi))
        if len(self.items) >= 256:
            self.flush()

    def flush(self) -> None:
        import torch

        self.items.sort(key=lambda r: len(r[0]))
        for i in range(0, len(self.items), 16):
            group = self.items[i:i + 16]
            batch = np.zeros((len(group), len(group[-1][0])), np.float32)
            for b, item in zip(batch, group):
                b[: len(item[0])] = item[0]
            with torch.inference_mode():
                emb = self.net(torch.from_numpy(batch)).numpy().astype(np.float16)
            for e, (audio, kind, lang, lo, hi) in zip(emb, group):
                n = (len(audio) - SPAN) // STEP + 1
                self.emb.append(e[:n])
                self.rows.append((self.at, self.at + n, kind, lang, lo, hi))
                self.at += n
        self.items = []

    def save(self, name: str) -> None:
        self.flush()
        if not self.emb:
            return
        EMB.mkdir(parents=True, exist_ok=True)
        tmp = EMB / f"{name}.tmp.npz"
        np.savez(tmp, emb=np.concatenate(self.emb), rows=np.asarray(self.rows, np.int64))
        tmp.rename(EMB / f"{name}.npz")
        self.emb, self.rows, self.at = [], [], 0


def run(part: int, parts: int, what: list[str], langs: list[str]) -> None:
    import torch

    torch.set_num_threads(4)
    net = load()
    sink = Sink(net)
    if "voices" in what:
        files = [f for lang in langs for f in sorted(SPEECH.glob(f"train-{lang}-*.npz"))]
        sources = [list(g) for _, g in groupby(files, lambda f: f.stem.split("_")[0])]
        groups = [g[i:i + 40] for g in sources for i in range(0, len(g), 40)]
        for g, group in enumerate(groups):
            name = f"voices-{group[0].stem}"
            if g % parts != part or (EMB / f"{name}.npz").exists():
                continue
            for f in group:
                rng = np.random.default_rng(seed_for("wake-embed", f.stem))
                for seq, kind, lo, hi in voice_sequences(f, rng):
                    sink.add(dress(seq, rng), kind, f.stem.split("-")[1], lo, hi)
            sink.save(name)
            print(name, flush=True)
    if "speech" in what:
        for lang, pattern in READ_SPEECH.items():
            if lang not in langs:
                continue
            for f in sorted(DL.glob(pattern)):
                name = f"speech-{lang}-{f.stem}-{part}of{parts}"
                if (EMB / f"{name}.npz").exists():
                    continue
                rng = np.random.default_rng(seed_for("wake-embed", name))
                for x in speech_sequences(f, part, parts):
                    sink.add(dress(x, rng, always=False), "speech", lang)
                sink.save(name)
                print(name, flush=True)
    if "noise" in what:
        name = f"noise-{part}of{parts}"
        if not (EMB / f"{name}.npz").exists():
            rng = np.random.default_rng(seed_for("wake-embed", name))
            for _ in range(2400 // parts):
                sink.add(dress((talkers if rng.random() < 0.3 else background)(10 * SR, rng), rng), "noise", "en")
            sink.save(name)


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--part", default="0/1")
    ap.add_argument("--what", nargs="+", default=["voices", "speech", "noise"])
    ap.add_argument("--lang", nargs="+", default=LANGS, choices=LANGS)
    ap.add_argument("--caches", action="store_true", help="only build the noise and room caches")
    a = ap.parse_args()
    if a.caches:
        build_caches()
    else:
        run(*map(int, a.part.split("/")), a.what, a.lang)
