"""Loader for the independent held-out evaluation set (``data/heldout/{en,es}.jsonl``).

Line format::

    {"text": "...", "intent": "<id>", "slots": [{"type": "<slot_type>", "text": "<substring of text>"}]}

Slot text is matched against the *normalized* utterance, on whole words, and the first occurrence wins.
A slot that is not found, or that overlaps a word already tagged by an earlier slot, raises ValueError
naming the file line.

Language convention: ``load_heldout`` takes ``"en"`` / ``"es"`` (case-insensitive, so ``"EN"`` works
too). The ``lang`` field of the returned ``Example`` objects is always upper case (``"EN"`` / ``"ES"``).
"""

import json
from pathlib import Path

from cardo_nlu.example import Example
from cardo_nlu.normalize import normalize

HELDOUT_DIR = Path(__file__).resolve().parent.parent / "data" / "heldout"
SECOND_DIR = HELDOUT_DIR / "second"  # smaller, written after the first evaluation (see its README)
LANGS = ("en", "es")


def find_span(words: list[str], span: list[str]) -> int:
    for i in range(len(words) - len(span) + 1):
        if words[i : i + len(span)] == span:
            return i
    return -1


def tag_words(words: list[str], slots: list[dict]) -> list[str]:
    """Word-level BIO tags for ``slots``; raises ValueError (without line info) on a bad span."""
    tags = ["O"] * len(words)
    for slot in slots:
        span = normalize(slot["text"]).split()
        if not span:
            raise ValueError(f"empty slot text for type {slot['type']!r}")
        start = find_span(words, span)
        if start < 0:
            raise ValueError(f"slot {slot['text']!r} ({slot['type']}) not found in {' '.join(words)!r}")
        if any(t != "O" for t in tags[start : start + len(span)]):
            raise ValueError(f"slot {slot['text']!r} ({slot['type']}) overlaps an already tagged span")
        tags[start] = f"B-{slot['type']}"
        for j in range(start + 1, start + len(span)):
            tags[j] = f"I-{slot['type']}"
    return tags


def load_heldout(lang: str, path: Path | None = None) -> list[Example]:
    """Read the held-out set for ``lang`` ("en"/"es", any case); ``path`` overrides the file (tests)."""
    key = lang.lower()
    if key not in LANGS:
        raise ValueError(f"lang must be 'en' or 'es', got {lang!r}")
    file = path or HELDOUT_DIR / f"{key}.jsonl"
    examples: list[Example] = []
    for lineno, line in enumerate(file.read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        try:
            row = json.loads(line)
            words = normalize(row["text"]).split()
            tags = tag_words(words, row["slots"])
            examples.append(Example(row["text"], words, tags, row["intent"], key.upper()))
        except (ValueError, KeyError) as e:
            raise ValueError(f"{file}:{lineno}: {e}: {line}") from e
    return examples
