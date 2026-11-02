"""Noise mixing at a target SNR, plus the generated noises (pink, brown).

SNR definition (used everywhere in the bench): speech power / noise power, in dB, where

* speech power is the *active-speech* power of the clean clip: the mean power of the 25 ms frames whose
  power is within 35 dB of the loudest frame (so lead-in/tail silence and pauses do not lower it), and
* noise power is the plain mean power of the noise segment actually added (noise is roughly stationary).

All audio is 16 kHz mono float32 in [-1, 1].
"""
from __future__ import annotations

from typing import NamedTuple

import numpy as np

SR = 16000
FRAME = SR // 40  # 25 ms
ACTIVE_RANGE_DB = 35.0
PEAK_LIMIT = 0.99


class Mixed(NamedTuple):
    mixed: np.ndarray  # float32, in [-1, 1]
    clean: np.ndarray  # the speech component as it appears in `mixed`
    noise: np.ndarray  # the noise component as it appears in `mixed`


def active_power(x: np.ndarray) -> float:
    """Mean power of the active (non-silent) 25 ms frames of `x`."""
    x = np.asarray(x, dtype=np.float64)
    n = len(x) // FRAME
    if n == 0:
        return float(np.mean(x ** 2)) if len(x) else 0.0
    p = np.mean(x[: n * FRAME].reshape(n, FRAME) ** 2, axis=1)
    top = p.max()
    if top <= 0:
        return 0.0
    return float(p[p >= top * 10 ** (-ACTIVE_RANGE_DB / 10)].mean())


def snr_of(clean: np.ndarray, noise: np.ndarray) -> float:
    """SNR in dB: active-speech power of `clean` over full power of `noise`."""
    return float(10 * np.log10(active_power(clean) / np.mean(np.asarray(noise, dtype=np.float64) ** 2)))


def fit_noise(noise: np.ndarray, n: int, offset: int = 0) -> np.ndarray:
    """`n` samples of `noise` starting at `offset`, looping when the noise is too short."""
    if len(noise) == 0:
        raise ValueError("empty noise")
    idx = (np.arange(n) + offset) % len(noise)
    return np.asarray(noise, dtype=np.float32)[idx]


def mix(clean: np.ndarray, noise: np.ndarray, snr_db: float, *, offset: int = 0,
        return_parts: bool = False) -> np.ndarray | Mixed:
    """Add `noise` to `clean` at `snr_db` (see the module docstring for the definition).

    The noise is cropped (from `offset`) or looped to the clean length. The speech is left untouched
    unless the sum would clip, in which case both components are scaled together, so the SNR holds.
    """
    clean = np.asarray(clean, dtype=np.float32)
    ps = active_power(clean)
    if ps <= 0:
        raise ValueError("clean signal is silent: SNR is undefined")
    seg = fit_noise(noise, len(clean), offset).astype(np.float64)
    pn = float(np.mean(seg ** 2))
    if pn <= 0:
        raise ValueError("noise is silent: SNR is undefined")
    scaled = seg * np.sqrt(ps / (pn * 10 ** (snr_db / 10)))
    out = clean.astype(np.float64) + scaled
    peak = float(np.abs(out).max())
    if peak > PEAK_LIMIT:
        g = PEAK_LIMIT / peak
        out, clean_c, scaled = out * g, clean * g, scaled * g
    else:
        clean_c = clean
    mixed = out.astype(np.float32)
    if return_parts:
        return Mixed(mixed, np.asarray(clean_c, dtype=np.float32), scaled.astype(np.float32))
    return mixed


def _shaped_noise(n: int, rng: np.random.Generator, exponent: float) -> np.ndarray:
    """White noise filtered to a power spectrum ~ 1/f**exponent, normalised to unit peak-ish scale."""
    m = 1 << int(np.ceil(np.log2(max(n, 2))))
    spec = np.fft.rfft(rng.standard_normal(m))
    f = np.fft.rfftfreq(m, 1 / SR)
    f[0] = f[1]
    spec *= f ** (-exponent / 2)
    spec[0] = 0
    x = np.fft.irfft(spec, m)[:n]
    return (x / (np.abs(x).max() + 1e-12) * 0.5).astype(np.float32)


def pink_noise(n: int, rng: np.random.Generator) -> np.ndarray:
    """Pink noise (-10 dB/decade), float32, peak 0.5."""
    return _shaped_noise(n, rng, 1.0)


def brown_noise(n: int, rng: np.random.Generator) -> np.ndarray:
    """Brown(ian) noise (-20 dB/decade), float32, peak 0.5."""
    return _shaped_noise(n, rng, 2.0)
