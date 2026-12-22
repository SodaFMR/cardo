from cardo_voice.asr_sets import hands_free
from cardo_voice.bench_asr import score, spell, words

import numpy as np


def test_numbers_and_accents_compare_equal():
    assert words("Set a timer for 25 minutes", "en") == words("set a timer for twenty five minutes", "en")
    assert words("Pon la alarma a las 16", "es") == words("pon la alarma a las dieciséis", "es")
    assert words("1.500 euros", "es") == words("mil quinientos euros", "es")
    assert spell(342, "es") == "trescientos cuarenta y dos"


def test_score_counts_word_errors_and_exact_matches():
    s = score(["call mom", "play music"], ["call mom", "play the music"], "en")
    assert s["wer"] == 25 and s["exact"] == 50


def test_hands_free_keeps_length_and_removes_high_band():
    t = np.arange(16000) / 16000
    high = 0.3 * np.sin(2 * np.pi * 6000 * t).astype(np.float32)
    out = hands_free(high)
    assert len(out) == len(high)
    assert np.sqrt((out[2000:-2000] ** 2).mean()) < 0.02
