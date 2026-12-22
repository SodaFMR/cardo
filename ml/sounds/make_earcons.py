#!/usr/bin/env python3
"""Synthesize Cardo's two earcons (soft, warm chimes) as Ogg Vorbis.

    python3 -m venv ~/.cache/cardo-earcons-venv && ~/.cache/cardo-earcons-venv/bin/pip install numpy soundfile
    ~/.cache/cardo-earcons-venv/bin/python ml/sounds/make_earcons.py [out_dir]

Default output: app/src/main/res/raw/cardo_wake.ogg and cardo_done.ogg.

Each note is a sine with a few quiet harmonics (warmth) and one short, faintly inharmonic partial (a hint of
bell), a 10 ms raised-cosine attack and an exponential decay. Peak is normalized to -3 dBFS.
"""
import sys
from pathlib import Path

import numpy as np
import soundfile as sf

SR = 44100
PEAK_DBFS = -3.0


def note(freq: float, dur: float, decay_tau: float, gain: float = 1.0) -> np.ndarray:
    t = np.arange(int(SR * dur)) / SR
    partials = [(1.0, 1.0, 1.0), (2.0, 0.22, 0.7), (3.0, 0.07, 0.5), (2.76, 0.05, 0.25)]  # (ratio, amp, decay scale)
    y = sum(a * np.sin(2 * np.pi * freq * r * t) * np.exp(-t / (decay_tau * d)) for r, a, d in partials)
    attack = int(SR * 0.010)
    env = np.ones_like(t)
    env[:attack] = 0.5 - 0.5 * np.cos(np.pi * np.arange(attack) / attack)
    release = int(SR * 0.030)  # guarantees a click-free end
    env[-release:] *= 0.5 + 0.5 * np.cos(np.pi * np.arange(release) / release)
    return gain * y * env


def mix(total: float, notes: list[tuple[float, np.ndarray]]) -> np.ndarray:
    out = np.zeros(int(SR * total))
    for start, y in notes:
        i = int(SR * start)
        out[i:i + len(y)] += y[: len(out) - i]
    return out


def normalize(y: np.ndarray) -> np.ndarray:
    return y * (10 ** (PEAK_DBFS / 20) / np.max(np.abs(y)))


def wake() -> np.ndarray:
    """~280 ms, rising major third: E5 then G#5, the second a touch softer."""
    e5, gs5 = 659.26, 830.61
    return normalize(mix(0.28, [(0.0, note(e5, 0.28, 0.07)), (0.085, note(gs5, 0.195, 0.065, 0.85))]))


def done() -> np.ndarray:
    """~200 ms, quick rising fifth: C6 then G6, bright but gentle."""
    c6, g6 = 1046.50, 1567.98
    return normalize(mix(0.20, [(0.0, note(c6, 0.20, 0.05, 0.9)), (0.055, note(g6, 0.145, 0.045, 0.7))]))


def main() -> None:
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parents[2] / "app/src/main/res/raw"
    out.mkdir(parents=True, exist_ok=True)
    for name, y in (("cardo_wake", wake()), ("cardo_done", done())):
        path = out / f"{name}.ogg"
        sf.write(path, y.astype(np.float32), SR, format="OGG", subtype="VORBIS")
        rms = 20 * np.log10(np.sqrt(np.mean(y**2)))
        print(f"{path}: {len(y) / SR * 1000:.0f} ms, peak {20 * np.log10(np.max(np.abs(y))):.1f} dBFS, rms {rms:.1f} dBFS")


if __name__ == "__main__":
    main()
