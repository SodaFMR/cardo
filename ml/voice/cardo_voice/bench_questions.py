"""Do the Spanish Piper voices raise their tone at the end of a question?

    uv run python -m cardo_voice.bench_questions [voice...]

Each phrase is spoken TAKES times as a question and as a statement, because the voices never say it twice the same way. The number is
the tone of the last voiced part against the median of the phrase, in semitones. A voice trained without questions says both alike.
"""
from __future__ import annotations

import sys

import numpy as np

from .bench_tts import M, SYSTEMS
from .piper import Piper
from .spanish_phonemes import phonemes

PHRASES = ("Lo envío", "Quieres que llame a Marta", "Lo borro", "Te lo leo", "Pongo la alarma a las siete", "Es correcto")
TAKES = 6


def tone(x: np.ndarray, rate: int, low: int, high: int) -> np.ndarray:
    """Fundamental frequency every 10 ms, only where there is one."""
    n, out = int(0.04 * rate), []
    lags = range(rate // high, rate // low)
    for i in range(0, len(x) - 2 * n, rate // 100):
        a = x[i:i + n] - x[i:i + n].mean()
        if np.sqrt((a ** 2).mean()) < 0.01:
            continue
        b = np.stack([x[i + k:i + k + n] for k in lags])
        b = b - b.mean(axis=1, keepdims=True)
        c = b @ a / np.sqrt((a @ a) * (b ** 2).sum(axis=1) + 1e-9)
        if c.max() > 0.6:
            out.append(rate / lags[int(c.argmax())])
    return np.array(out)


def main() -> None:
    for name, (kind, arg) in SYSTEMS["es"].items():
        if kind != "piper" or (sys.argv[1:] and name not in sys.argv[1:]):
            continue
        voice = Piper(M / arg[0], arg[1], threads=2)
        low, high = (120, 400) if name.endswith("-f") else (60, 260)

        def end(text: str) -> float:
            f = tone(np.concatenate(list(voice.pieces(voice.plan(phonemes(text))))), voice.rate, low, high)
            return 12 * np.log2(np.median(f[-8:]) / np.median(f))

        rise = np.array([[end(f"¿{p}?") - end(f"{p}.") for _ in range(TAKES)] for p in PHRASES])
        error = rise.std() / np.sqrt(rise.size)
        print(f"{name}: a question ends {rise.mean():+.1f} ± {error:.1f} semitones higher; by phrase {rise.mean(axis=1).round(1)}", flush=True)


if __name__ == "__main__":
    main()
