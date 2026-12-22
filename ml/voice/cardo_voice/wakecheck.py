"""Python mirror of Cardo's Kotlin `WakeWord` (`:brain`): is there a wake phrase at the start of a
normalized transcript?

Tokens are split on spaces and commas and folded (NFD, combining marks removed), so `cardó`/`cárdo` count as
`cardo`. The leading folded tokens must be `cardo`, `kardo` or `car do`, optionally after one prefix `hey`,
`hei`, `oye`, `oie`, `ok`, every token a whole word: `ricardo`, `cardio`, `cardos`, `cardo's` never match.
"""
from __future__ import annotations

import re
import unicodedata
from dataclasses import dataclass

from cardo_voice.normalize import normalize

VARIANTS = ("cardo", "hey cardo", "hei cardo", "oye cardo", "oie cardo", "ok cardo", "kardo", "cardó", "car do")
_PREFIXES = {"hey", "hei", "oye", "oie", "ok"}
_SINGLE = {"cardo", "kardo"}
_TOKEN = re.compile(r"[^ ,]+")


@dataclass(frozen=True)
class Match:
    variant: str
    end_index: int


@dataclass(frozen=True)
class _Tok:
    folded: str
    start: int
    end: int


def _fold(token: str) -> str:
    return "".join(c for c in unicodedata.normalize("NFD", token) if unicodedata.category(c) != "Mn")


def _gap_is_space(text: str, toks: list[_Tok], i: int) -> bool:
    if i + 1 >= len(toks):
        return False
    return toks[i + 1].start - toks[i].end == 1 and text[toks[i].end] == " "


def leading(normalized: str) -> Match | None:
    toks = [_Tok(_fold(m.group()), m.start(), m.end()) for _, m in zip(range(3), _TOKEN.finditer(normalized))]
    i = 1 if toks and toks[0].folded in _PREFIXES and _gap_is_space(normalized, toks, 0) else 0
    if i >= len(toks):
        return None
    first = toks[i]
    end = None
    if first.folded in _SINGLE:
        end = first.end
    elif first.folded == "car" and i + 1 < len(toks) and toks[i + 1].folded == "do" and _gap_is_space(normalized, toks, i):
        end = toks[i + 1].end
    return None if end is None else Match(normalized[:end], end)


def strip(normalized: str) -> str:
    m = leading(normalized)
    if m is None:
        return normalized
    i = m.end_index
    if i < len(normalized) and normalized[i] == ",":
        i += 1
    if i < len(normalized) and normalized[i] == " ":
        i += 1
    return normalized[i:]


def starts_with_wake(transcript: str) -> bool:
    """The second-stage check: the raw ASR transcript, normalized, starts with a wake variant."""
    return leading(normalize(transcript)) is not None
