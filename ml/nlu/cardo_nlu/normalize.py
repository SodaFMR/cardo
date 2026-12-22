"""Text normalization.

Must stay byte-for-byte equivalent to Kotlin ``TextNormalizer.normalize``
(brain module). Rules, in order:

1. NFKC, then lowercase (``str.lower()`` matches ``Locale.ROOT`` semantics).
2. ``’ ‘ ´`` become ``'``.
3. ``: . ,`` survive only when a digit is on both sides.
4. Letters (any script, accents kept), digits, spaces and ``% + * / ' -`` are kept.
5. Every other character becomes a space.
6. Whitespace runs collapse to one space; the result is trimmed.
"""

import unicodedata

_APOSTROPHES = str.maketrans({"’": "'", "‘": "'", "´": "'"})
_NUMERIC_SEPARATORS = ":.,"
_KEPT_SYMBOLS = "%+*/'-"


def _is_digit(ch: str) -> bool:
    # Unicode Nd, like Kotlin Char.isDigit (str.isdigit would also accept superscripts).
    return ch.isdecimal()


def normalize(text: str) -> str:
    s = unicodedata.normalize("NFKC", text).lower().translate(_APOSTROPHES)
    out: list[str] = []
    last = len(s) - 1
    for i, ch in enumerate(s):
        if ch in _NUMERIC_SEPARATORS:
            keep = 0 < i < last and _is_digit(s[i - 1]) and _is_digit(s[i + 1])
        else:
            keep = ch.isalpha() or _is_digit(ch) or ch == " " or ch in _KEPT_SYMBOLS
        out.append(ch if keep else " ")
    return " ".join("".join(out).split())
