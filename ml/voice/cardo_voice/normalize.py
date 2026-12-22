"""Python mirror of Cardo's Kotlin `TextNormalizer.normalize` (`:brain`); keep the two identical.

Rules, in order:
 1. `’ ‘ ´` become `'` (before NFKC, as in Kotlin: NFKC would turn `´` into space + U+0301).
 2. NFKC, then lowercase (`Locale.ROOT` == `str.lower()`).
 3. `: . ,` survive only when the code points on both sides are decimal digits (Nd).
 4. Kept: letters (L*), Nd digits, space and `% + * / ' -`; a combining mark (M*) is kept only right after
    a letter or a kept mark.
 5. Every other code point becomes a space.
 6. Whitespace runs collapse to one space; the result is trimmed.
`tests/data/normalize.tsv` is the shared golden file.
"""
from __future__ import annotations

import unicodedata

_APOSTROPHES = str.maketrans({"’": "'", "‘": "'", "´": "'"})
_SEPARATORS = ":.,"
_KEPT = "%+*/'-"


def _is_nd(ch: str) -> bool:
    return unicodedata.category(ch) == "Nd"


def normalize(text: str) -> str:
    s = unicodedata.normalize("NFKC", text.translate(_APOSTROPHES)).lower()
    out: list[str] = []
    after_letter_or_mark = False
    last = len(s) - 1
    for i, ch in enumerate(s):
        cat = unicodedata.category(ch)
        is_mark = cat[0] == "M"
        keep_mark = is_mark and after_letter_or_mark
        is_letter = cat[0] == "L"
        after_letter_or_mark = is_letter or keep_mark
        if is_mark:
            out.append(ch if keep_mark else " ")
        elif ch in _SEPARATORS:
            out.append(ch if 0 < i < last and _is_nd(s[i - 1]) and _is_nd(s[i + 1]) else " ")
        elif is_letter or cat == "Nd" or ch in _KEPT:
            out.append(ch)
        else:
            out.append(" ")  # every whitespace character included
    return " ".join(w for w in "".join(out).split(" ") if w)
