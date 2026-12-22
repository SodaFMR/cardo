import numpy as np
import pytest

from cardo_voice import mix as mixmod
from cardo_voice.mix import SR, active_power, mix, pink_noise, brown_noise, snr_of

RNG = np.random.default_rng(0)


def speechlike(seconds=3.0, seed=1):
    """Bursts of band-limited noise separated by silence, 16 kHz mono float32."""
    r = np.random.default_rng(seed)
    n = int(seconds * SR)
    x = np.zeros(n, dtype=np.float32)
    t = 0
    while t < n:
        burst = int(r.uniform(0.15, 0.4) * SR)
        x[t:t + burst] = r.normal(0, 0.1, min(burst, n - t)).astype(np.float32)
        t += burst + int(r.uniform(0.1, 0.3) * SR)
    return x


def fitted_snr(mixed, clean, noise):
    """Independent measurement: least-squares fit mixed ~ a*clean + b*noise, then SNR of the two parts."""
    coef, *_ = np.linalg.lstsq(np.stack([clean, noise], 1).astype(np.float64), mixed.astype(np.float64), rcond=None)
    return snr_of(coef[0] * clean, coef[1] * noise)


@pytest.mark.parametrize("snr", [20, 10, 5])
@pytest.mark.parametrize("noise_fn", [pink_noise, brown_noise])
def test_mix_hits_requested_snr(snr, noise_fn):
    clean = speechlike()
    noise = noise_fn(len(clean), np.random.default_rng(3))
    out = mix(clean, noise, snr)
    assert fitted_snr(out, clean, noise) == pytest.approx(snr, abs=0.5)


def test_mix_snr_via_scale_factors():
    clean = speechlike()
    noise = pink_noise(len(clean), np.random.default_rng(4))
    out = mix(clean, noise, 10.0, return_parts=True)
    assert snr_of(out.clean, out.noise) == pytest.approx(10.0, abs=0.5)
    np.testing.assert_allclose(out.mixed, out.clean + out.noise, atol=1e-6)


def test_output_format_and_range():
    clean = speechlike()
    noise = pink_noise(len(clean), np.random.default_rng(5))
    out = mix(clean, noise, 10)
    assert out.dtype == np.float32 and out.ndim == 1 and out.shape == clean.shape
    assert np.abs(out).max() <= 1.0


def test_clipping_scales_both_and_preserves_snr():
    clean = speechlike() * 9.0  # peaks well above 1 once noise is added
    clean = np.clip(clean, -0.99, 0.99).astype(np.float32)
    noise = pink_noise(len(clean), np.random.default_rng(6)) * 5
    out = mix(clean, noise, 5.0, return_parts=True)
    assert np.abs(out.mixed).max() <= 1.0
    assert snr_of(out.clean, out.noise) == pytest.approx(5.0, abs=0.5)


def test_short_noise_is_looped_and_long_noise_cropped():
    clean = speechlike(2.0)
    short = pink_noise(SR // 2, np.random.default_rng(7))
    assert mix(clean, short, 10).shape == clean.shape
    long = pink_noise(SR * 10, np.random.default_rng(8))
    assert mix(clean, long, 10, offset=SR).shape == clean.shape


def test_active_power_ignores_silence():
    x = np.zeros(SR * 2, dtype=np.float32)
    x[SR // 2:SR // 2 + SR // 2] = 0.1 * np.sin(np.arange(SR // 2) * 0.3)
    assert active_power(x) == pytest.approx(0.1 ** 2 / 2, rel=0.05)


def test_noise_generators_have_expected_spectral_tilt():
    n = 1 << 16
    for fn, slope in [(pink_noise, -10.0), (brown_noise, -20.0)]:  # dB per decade
        x = fn(n, np.random.default_rng(9))
        assert x.dtype == np.float32 and len(x) == n
        spec = np.abs(np.fft.rfft(x)) ** 2
        f = np.fft.rfftfreq(n, 1 / SR)
        lo = spec[(f > 100) & (f < 200)].mean()
        hi = spec[(f > 1000) & (f < 2000)].mean()
        assert 10 * np.log10(hi / lo) == pytest.approx(slope, abs=3.0)


def test_silent_inputs_are_rejected_or_safe():
    with pytest.raises(ValueError):
        mix(np.zeros(SR, dtype=np.float32), pink_noise(SR, RNG), 10)
