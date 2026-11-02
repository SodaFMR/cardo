"""One labelled utterance, shared by the held-out loader and the training-data generator."""

from dataclasses import dataclass


@dataclass(frozen=True)
class Example:
    text: str  # raw utterance as written
    words: list[str]  # normalize(text).split()
    tags: list[str]  # word-level BIO ("O", "B-<slot_type>", "I-<slot_type>"), 1:1 with words
    intent: str  # catalog intent id
    lang: str  # "EN" or "ES"
