"""Does a transcript start with something that sounds like the wake phrase? Twin of `WakeText.kt`.

The recogniser rarely knows the word "Cardo". It writes "hey Carter", "oyecardo" or "hoy ecardo", so the beginning of the text is compared
by sound: the edit distance between the letters, where similar sounds cost less. "Cardo" alone is 1 away from
the phrase, so it passes too, with less room for mistakes.
"""
from __future__ import annotations

import re
import unicodedata
from functools import lru_cache

TARGET = {"en": ("heikardo", "eikardo"), "es": ("oiekardo", "oikardo")}
VOWELS = "aeiou"
SIMILAR = ({"k", "g"}, {"t", "d"}, {"p", "b"}, {"r", "l"}, {"m", "n"}, {"s", "f"})
LONGEST = 4
OTHERS = {"karlos", "karla", "karmen", "karol", "karolina", "karen"}     # people the recogniser spells well, so it is not the phrase


def sounds(word: str) -> str:
    w = "".join(c for c in unicodedata.normalize("NFD", word.lower()) if not unicodedata.combining(c))
    for a, b in (("ch", "x"), ("ll", "i"), ("qu", "k"), ("ck", "k"), ("ph", "f"), ("ce", "se"), ("ci", "si")):
        w = w.replace(a, b)
    w = w.translate(str.maketrans({"c": "k", "q": "k", "y": "i", "j": "i", "v": "b", "z": "s", "w": "u"}))
    return re.sub(r"(.)\1+", r"\1", w)


def change(a: str, b: str) -> float:
    if a == b:
        return 0
    if (a in VOWELS and b in VOWELS) or any({a, b} <= s for s in SIMILAR):
        return 0.5
    return 1


def cost(c: str) -> float:
    return 0.5 if c in VOWELS + "h" else 1


@lru_cache(maxsize=100000)
def distance(heard: str, target: str) -> float:
    row = [0.0]
    for t in target:
        row.append(row[-1] + cost(t))
    for h in heard:
        new = [row[0] + cost(h)]
        for j, t in enumerate(target):
            new.append(min(row[j] + change(h, t), row[j + 1] + cost(h), new[j] + cost(t)))
        row = new
    return row[-1]


def closest(text: str, lang: str) -> tuple[float, int]:
    """(distance of the best beginning, where it ends in `text`). The beginning is one to LONGEST whole words."""
    best, heard = (99.0, 0), ""
    for m in list(re.finditer(r"\w+", text))[:LONGEST]:
        sound = sounds(m.group())
        if sound in OTHERS:
            break
        heard += sound
        for target in TARGET[lang]:
            best = min(best, (distance(heard, target), m.end()))
    return best
