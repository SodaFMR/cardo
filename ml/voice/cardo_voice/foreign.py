"""Spanish read by voices of other languages. Each voice only gets sounds that it learned, chosen at random among the closest ones.

A voice that meets an unknown symbol says something else in its place, and "Oye" depends on two sounds that English lacks. The variety is
useful too: "Oye" is said with a "sh" in Argentina and with an "l" in some places.
"""
from __future__ import annotations

import unicodedata

import numpy as np

COMMON = {"β": "b", "ɣ": "ɡ", "ʝ": "j", "ʎ": "j", "ð": "d", "θ": "s", "x": "h", "ɾ": "r"}
NEAR = {  # language of the voice: sound -> choices; a repeated choice is more likely
    "es": {"ʝ": ["ʝ"] * 6 + ["j", "ʎ", "ʃ", "ʃ"]},
    "eu": {"ʝ": ["j", "j", "ʎ", "ʃ"], "ð": ["ð"], "β": ["β", "b"], "ɾ": ["ɾ"]},
    "it": {"ʝ": ["j", "j", "ʒ", "ʃ"], "ɾ": ["ɾ"], "e": ["e", "ɛ"], "o": ["o", "ɔ"]},
    "pt-br": {"ʝ": ["j", "j", "ʒ", "ʃ"], "ɾ": ["ɾ"], "e": ["e", "ɛ"], "o": ["o", "ɔ"]},
    "ro": {"ʝ": ["j", "j", "ʒ", "ʃ"], "ɾ": ["ɾ"]},
    "nl": {"a": ["aː", "aː", "ɑ"], "e": ["eː", "ɛ"], "o": ["oː", "oː", "ɔ"], "ɾ": ["r"], "i": ["i"], "u": ["u"], "ɡ": ["k"], "ɣ": ["ɣ"], "x": ["x"]},
    "de": {"a": ["a", "aː"], "e": ["eː", "ɛ"], "o": ["oː", "oː", "ɔ"], "ɾ": ["ɾ", "r"], "i": ["iː"], "u": ["uː"], "x": ["x"]},
    "en-us": {"a": ["ɑː", "ɑː", "a", "ʌ"], "e": ["eɪ", "eɪ", "ɛ"], "o": ["oʊ", "oʊ", "ɔː"], "i": ["iː"], "u": ["uː"], "ʝ": ["j", "j", "dʒ", "ʒ"],
              "ɾ": ["ɾ", "ɹ", "ɹ"], "r": ["ɹ"], "ð": ["ð", "d"], "ɲ": ["nj"], "θ": ["θ", "s"]},
}


def adapt(phonemes: str, language: str, rng: np.random.Generator) -> str:
    """Spanish phonemes for a voice of another language. One text keeps the same choices from start to end."""
    language = "es" if language == "es-419" else language
    near = NEAR[language]
    text = unicodedata.normalize("NFC", phonemes)
    chosen = {c: rng.choice(near[c]) if c in near else COMMON.get(c, c) if language != "es" else c for c in sorted(set(text))}
    return "".join(chosen[c] for c in text)
