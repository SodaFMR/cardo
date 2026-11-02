"""ASR-style noise for generated utterances.

Utterances travel through this module as token sequences: ``Tok(surface, span)``, where ``span`` is the id of
the slot span the token belongs to (``None`` for ``O``) and ``span_types`` maps span id to slot type. Every
operation edits whole tokens, so word-level BIO alignment survives by construction. ``tokens_to_example_parts``
derives the words and tags at the very end: a token's words are ``normalize(surface).split()`` (normalizing
space-separated tokens one by one equals normalizing the joined text, because the ``: . ,`` rule only looks
at the neighbouring characters), and a word is ``B-`` when it is the first of its span.

Each noise has its own probability constant below and is applied independently per example.

The number speller/parser covers 0-9999 in EN and ES (no third-party dependency), plus clock times
(``7:30`` <-> ``seven thirty`` / ``siete y media`` / ``siete treinta``, ``7 pm`` <-> ``seven pm``).
"""

import random
import re
from dataclasses import dataclass

from cardo_nlu.normalize import normalize

# --------------------------------------------------------------------------- probabilities

P_LOWER_STRIP = 0.5  # lowercase and strip punctuation (ASR-style text)
P_NUMBER_FORM = 0.5  # flip digits <-> words for numbers and times
P_FILLER = 0.1  # insert a filler (um, eh, ...)
P_DROP = 0.1  # drop one article or preposition outside any slot span
P_STUTTER = 0.03  # duplicate a word
P_POLITE = 0.1  # prepend please / por favor, or append thanks / gracias
P_LONG_EXTENSION = 0.05  # extend a free-text slot with further values joined by "and" / "y"

# Free-text slot types that may be extended with more dictated content (controller ruling R13).
EXTENDABLE_SLOTS = ("message_body", "note_text", "task")
# A long extension adds one more value, and a third one with this probability.
P_LONG_THIRD_VALUE = 0.5
# Probability that a filler goes inside a dictated span (LABELING.md G3: inside a span it stays labelled)
# instead of at a span edge.
P_FILLER_INSIDE_DICTATED = 0.15
P_SECOND_FILLER = 0.2

FILLERS = {
    "en": [["um"], ["uh"], ["like"], ["so"], ["well"], ["hey"], ["you", "know"]],
    "es": [["eh"], ["este"], ["pues"], ["o", "sea"], ["a", "ver"], ["bueno"], ["porfa"], ["mira"]],
}
POLITE_PREFIX = {"en": [["please"]], "es": [["por", "favor"]]}
POLITE_SUFFIX = {"en": [["thanks"]], "es": [["gracias"]]}
DROPPABLE = {
    "en": frozenset({"a", "an", "the", "to", "for", "of", "on", "at", "in", "with", "from", "about"}),
    "es": frozenset(
        {"el", "la", "los", "las", "un", "una", "de", "del", "a", "al", "en", "por", "para", "con", "sobre"}
    ),
}

NOISE_NAMES = ("lower_strip", "number_form", "filler", "drop", "stutter", "polite", "long")


@dataclass(frozen=True)
class NoiseRates:
    lower_strip: float = P_LOWER_STRIP
    number_form: float = P_NUMBER_FORM
    filler: float = P_FILLER
    drop: float = P_DROP
    stutter: float = P_STUTTER
    polite: float = P_POLITE
    long: float = P_LONG_EXTENSION

    @classmethod
    def none(cls) -> "NoiseRates":
        return cls(0, 0, 0, 0, 0, 0, 0)


@dataclass(frozen=True)
class Tok:
    surface: str
    span: int | None = None


Tokens = list[Tok]
SpanTypes = dict[int, str]

_LEAD = re.compile(r"^[^\w]*")
_TRAIL = re.compile(r"[^\w]*$")


def _words(surface: str) -> list[str]:
    return normalize(surface).split()


def _bare(surface: str) -> str:
    """Lowercase letters and digits only: ``P.M.,`` -> ``pm``."""
    return "".join(ch for ch in surface.lower() if ch.isalnum())


def tokens_to_example_parts(tokens: Tokens, span_types: SpanTypes) -> tuple[str, list[str], list[str]]:
    """``(text, words, tags)``; ``words == normalize(text).split()`` and tags are 1:1 with words."""
    words: list[str] = []
    tags: list[str] = []
    prev_span: int | None = None
    for tok in tokens:
        for w in _words(tok.surface):
            words.append(w)
            if tok.span is None:
                tags.append("O")
            else:
                tags.append(("I-" if tok.span == prev_span else "B-") + span_types[tok.span])
            prev_span = tok.span
    return " ".join(t.surface for t in tokens), words, tags


# --------------------------------------------------------------------------- number words

_EN_UNITS = (
    "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen "
    "sixteen seventeen eighteen nineteen"
).split()
_EN_TENS = {20: "twenty", 30: "thirty", 40: "forty", 50: "fifty", 60: "sixty", 70: "seventy", 80: "eighty", 90: "ninety"}

_ES_UNITS = (
    "cero uno dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciséis "
    "diecisiete dieciocho diecinueve veinte veintiuno veintidós veintitrés veinticuatro veinticinco "
    "veintiséis veintisiete veintiocho veintinueve"
).split()
_ES_TENS = {30: "treinta", 40: "cuarenta", 50: "cincuenta", 60: "sesenta", 70: "setenta", 80: "ochenta", 90: "noventa"}
_ES_HUNDREDS = {
    1: "ciento", 2: "doscientos", 3: "trescientos", 4: "cuatrocientos", 5: "quinientos",
    6: "seiscientos", 7: "setecientos", 8: "ochocientos", 9: "novecientos",
}  # fmt: skip


def _spell_en(n: int) -> list[str]:
    if n < 20:
        return [_EN_UNITS[n]]
    if n < 100:
        return [_EN_TENS[n // 10 * 10]] + ([_EN_UNITS[n % 10]] if n % 10 else [])
    if n < 1000:
        return [_EN_UNITS[n // 100], "hundred"] + (_spell_en(n % 100) if n % 100 else [])
    return _spell_en(n // 1000) + ["thousand"] + (_spell_en(n % 1000) if n % 1000 else [])


def _spell_es(n: int) -> list[str]:
    if n < 30:
        return [_ES_UNITS[n]]
    if n < 100:
        return [_ES_TENS[n // 10 * 10]] + (["y", _ES_UNITS[n % 10]] if n % 10 else [])
    if n == 100:
        return ["cien"]
    if n < 1000:
        return [_ES_HUNDREDS[n // 100]] + (_spell_es(n % 100) if n % 100 else [])
    head = ["mil"] if n // 1000 == 1 else _spell_es(n // 1000) + ["mil"]
    return head + (_spell_es(n % 1000) if n % 1000 else [])


def spell_number(n: int, lang: str) -> list[str]:
    """Words for ``0 <= n <= 9999`` (also works above); ES gives the masculine/stand-alone form (``uno``)."""
    if n < 0:
        raise ValueError(f"cannot spell {n}")
    return _spell_en(n) if lang == "en" else _spell_es(n)


def _norm_es(word: str | None) -> str:
    if word is None:
        return ""
    return word.translate(str.maketrans("áéíóú", "aeiou"))


_EN_VALUES = {w: i for i, w in enumerate(_EN_UNITS)}
_EN_TENS_VALUES = {w: v for v, w in _EN_TENS.items()}
_ES_VALUES = {_norm_es(w): i for i, w in enumerate(_ES_UNITS)}
_ES_VALUES.update({"un": 1, "una": 1, "veintiun": 21, "veintiuna": 21})
_ES_TENS_VALUES = {w: v for v, w in _ES_TENS.items()}
_ES_HUNDREDS_VALUES = {_norm_es(w): k * 100 for k, w in _ES_HUNDREDS.items()}


def _en_tens_unit(a: list[str], i: int) -> tuple[int, int] | None:
    if i >= len(a):
        return None
    w = a[i]
    if w in _EN_TENS_VALUES:
        v = _EN_TENS_VALUES[w]
        if i + 1 < len(a) and a[i + 1] in _EN_VALUES and 1 <= _EN_VALUES[a[i + 1]] <= 9:
            return v + _EN_VALUES[a[i + 1]], i + 2
        return v, i + 1
    if w in _EN_VALUES and _EN_VALUES[w] >= 1:
        return _EN_VALUES[w], i + 1
    return None


def _en_below_1000(a: list[str], i: int) -> tuple[int, int] | None:
    if i < len(a) and a[i] in _EN_VALUES and 1 <= _EN_VALUES[a[i]] <= 9 and i + 1 < len(a) and a[i + 1] == "hundred":
        v, j = _EN_VALUES[a[i]] * 100, i + 2
        rest = _en_tens_unit(a, j)
        return (v + rest[0], rest[1]) if rest else (v, j)
    return _en_tens_unit(a, i)


def _es_below_100(a: list[str], i: int) -> tuple[int, int] | None:
    if i >= len(a):
        return None
    w = _norm_es(a[i])
    if w in _ES_TENS_VALUES:
        v = _ES_TENS_VALUES[w]
        if i + 2 < len(a) and a[i + 1] == "y" and _norm_es(a[i + 2]) in _ES_VALUES:
            u = _ES_VALUES[_norm_es(a[i + 2])]
            if 1 <= u <= 9:
                return v + u, i + 3
        return v, i + 1
    if w in _ES_VALUES and _ES_VALUES[w] >= 1:
        return _ES_VALUES[w], i + 1
    return None


def _es_below_1000(a: list[str], i: int) -> tuple[int, int] | None:
    if i >= len(a):
        return None
    w = _norm_es(a[i])
    if w == "cien":
        return 100, i + 1
    if w in _ES_HUNDREDS_VALUES:
        v = _ES_HUNDREDS_VALUES[w]
        rest = _es_below_100(a, i + 1)
        return (v + rest[0], rest[1]) if rest else (v, i + 1)
    return _es_below_100(a, i)


def parse_number(atoms: list[str], i: int, lang: str) -> tuple[int, int] | None:
    """Longest spelled number starting at ``atoms[i]`` as ``(value, atoms consumed)``, or None."""
    thousand = "thousand" if lang == "en" else "mil"
    below = _en_below_1000 if lang == "en" else _es_below_1000
    if lang == "en" and i < len(atoms) and atoms[i] == "zero":
        return 0, 1
    if lang == "es" and i < len(atoms) and _norm_es(atoms[i]) == "cero":
        return 0, 1
    if lang == "es" and i < len(atoms) and atoms[i] == "mil":
        rest = _es_below_1000(atoms, i + 1)
        return (1000 + rest[0], rest[1] - i) if rest else (1000, 1)
    r = below(atoms, i)
    if r is None:
        return None
    v, j = r
    if j < len(atoms) and atoms[j] == thousand:
        v, j = v * 1000, j + 1
        rest = below(atoms, j)
        if rest:
            v, j = v + rest[0], rest[1]
    return v, j - i


# --------------------------------------------------------------------------- clock times

_MERIDIEMS = frozenset({"am", "pm"})
_TIME_PRECEDERS = {
    "en": frozenset({"at", "around", "about", "until", "till", "by", "from", "before", "after"}),
    "es": frozenset({"las", "la", "a", "hasta", "sobre", "hacia", "desde", "antes", "despues"}),
}


def _spell_hour(h: int, lang: str) -> list[str]:
    if lang == "es" and h == 1:
        return ["una"]
    return spell_number(h, lang)


def spell_clock(h: int, m: int, lang: str, rng: random.Random, meridiem: bool) -> list[str]:
    """Spoken form of ``h:mm``; ``meridiem`` says that am/pm follows, so ``:00`` is just the hour."""
    if lang == "en":
        hour = spell_number(h, "en")
        if m == 0:
            return hour if meridiem else hour + ["o'clock"]
        if m < 10:
            return hour + ["oh"] + spell_number(m, "en")
        return hour + spell_number(m, "en")
    hour = _spell_hour(h, "es")
    if m == 0:
        return hour if meridiem else hour + ["en", "punto"]
    if m == 30 and rng.random() < 0.6:
        return hour + ["y", "media"]
    if m == 15 and rng.random() < 0.6:
        return hour + ["y", "cuarto"]
    if m == 45 and rng.random() < 0.6:
        nxt = h % 12 + 1 if h <= 12 else (h + 1) % 24
        return _spell_hour(nxt, "es") + ["menos", "cuarto"]
    if m < 10:
        return hour + ["cero"] + spell_number(m, "es")
    return hour + spell_number(m, "es")


def _parse_clock(a: list[str], i: int, lang: str) -> tuple[str, int] | None:
    """Spoken ``hour minutes`` at ``a[i]`` as ``("H:MM", atoms consumed)``; hour is 1-12."""
    h = parse_number(a, i, lang)
    if h is None or not 1 <= h[0] <= 12:
        return None
    hour, j = h[0], i + h[1]
    if j >= len(a):
        return None
    if lang == "es":
        if a[j] == "y" and j + 1 < len(a) and a[j + 1] in ("media", "cuarto"):
            return f"{hour}:{30 if a[j + 1] == 'media' else 15:02d}", j + 2 - i
        if a[j] == "menos" and j + 1 < len(a) and a[j + 1] == "cuarto":
            return f"{(hour - 2) % 12 + 1}:45", j + 2 - i
        if _norm_es(a[j]) == "cero" and j + 1 < len(a):
            u = parse_number(a, j + 1, "es")
            if u and 1 <= u[0] <= 9 and u[1] == 1:
                return f"{hour}:{u[0]:02d}", j + 2 - i
    elif a[j] == "oh" and j + 1 < len(a):
        u = parse_number(a, j + 1, "en")
        if u and 1 <= u[0] <= 9 and u[1] == 1:
            return f"{hour}:{u[0]:02d}", j + 2 - i
    mm = parse_number(a, j, lang)
    if mm and 10 <= mm[0] <= 59:
        return f"{hour}:{mm[0]:02d}", j + mm[1] - i
    return None


# --------------------------------------------------------------------------- digits -> words

_NUM_TOKEN = re.compile(r"^(?P<pre>[^\w]*)(?P<num>\d+(?:[.,:]\d+)*)(?P<suf>[^\d]*)$")
_UNIT = re.compile(r"[^\W\d_][^\W\d_./-]*(?:[./-][^\W\d_]+)*\.?")
_ORDINAL_SUFFIXES = frozenset({"st", "nd", "rd", "th", "o", "a", "º", "ª"})


def _next_word(tokens: Tokens, k: int) -> str:
    for t in tokens[k + 1 :]:
        ws = _words(t.surface)
        if ws:
            return ws[0]
    return ""


def _spell_digit_string(num: str, lang: str, rng: random.Random, meridiem: bool, phone: bool) -> list[str] | None:
    """Words for one numeric core (``7``, ``7:30``, ``1,250``, ``3.5``) or None if out of scope."""
    if phone:
        if not num.isdigit():
            return None
        zero = "zero" if lang == "en" else "cero"
        return [zero if c == "0" else spell_number(int(c), lang)[0] for c in num]
    if re.fullmatch(r"\d{1,2}:\d{2}", num):
        h, m = int(num[: num.index(":")]), int(num[-2:])
        return spell_clock(h, m, lang, rng, meridiem) if h < 24 and m < 60 else None
    thousands_sep, decimal_sep = (",", ".") if lang == "en" else (".", ",")
    if re.fullmatch(rf"\d{{1,3}}(?:\{thousands_sep}\d{{3}})+", num):
        n = int(num.replace(thousands_sep, ""))
        return spell_number(n, lang) if n <= 9999 else None
    if re.fullmatch(rf"\d+\{decimal_sep}\d+", num):
        whole, frac = num.split(decimal_sep)
        if len(whole) > 1 and whole.startswith("0") or int(whole) > 9999:
            return None
        zero = "zero" if lang == "en" else "cero"
        digits = [zero if c == "0" else spell_number(int(c), lang)[0] for c in frac]
        return spell_number(int(whole), lang) + ["point" if lang == "en" else "coma"] + digits
    if num.isdigit():
        if len(num) > 1 and num.startswith("0") or int(num) > 9999:
            return None
        return spell_number(int(num), lang)
    return None


def _es_apocope(words: list[str], following: str) -> list[str]:
    """Last ``uno`` / ``veintiuno`` agrees with the noun that follows: ``un minuto``, ``una hora``."""
    if not following or words[-1] not in ("uno", "veintiuno"):
        return words
    feminine = following.endswith(("a", "as"))
    if words[-1] == "veintiuno":
        return words[:-1] + ["veintiuna" if feminine else "veintiún"]
    return words[:-1] + ["una" if feminine else "un"]


def _digits_to_words(tokens: Tokens, span_types: SpanTypes, lang: str, rng: random.Random) -> list[tuple[int, int, Tokens]]:
    """Replacements ``(first, last, new tokens)`` for every digit token that can be spelled."""
    out: list[tuple[int, int, Tokens]] = []
    for k, tok in enumerate(tokens):
        m = _NUM_TOKEN.fullmatch(tok.surface)
        if m is None:
            continue
        pre, num, suf = m.group("pre"), m.group("num"), m.group("suf")
        phone = tok.span is not None and span_types[tok.span] == "phone_number"
        plus = "+" in pre
        if plus and not phone:
            continue
        unit = ""
        punct = suf
        if suf.startswith("%"):
            unit, punct = "%", suf[1:]
        else:
            um = _UNIT.match(suf)
            if um:
                unit, punct = um.group(0), suf[um.end() :]
        if unit.lower() in _ORDINAL_SUFFIXES:
            continue
        meridiem = _bare(unit) in _MERIDIEMS
        words = _spell_digit_string(num, lang, rng, meridiem, phone)
        if words is None:
            continue
        if plus:
            words = ["plus" if lang == "en" else "más"] + words
            pre = pre.replace("+", "")
        if lang == "es" and not phone and ":" not in num and "," not in num and "." not in num:
            words = _es_apocope(words, _bare(unit) if unit and unit != "%" else _next_word(tokens, k))
        unit_words: list[str] = []
        if unit == "%":
            unit_words = ["percent"] if lang == "en" else ["por", "ciento"]
        elif unit:
            unit_words = [unit]
        seq = words + unit_words
        new = [Tok(w, tok.span) for w in seq]
        # a unit that was spelled out (% -> percent) takes the trailing punctuation; so does a kept unit
        new[0] = Tok(pre + new[0].surface, tok.span)
        new[-1] = Tok(new[-1].surface + punct, tok.span)
        out.append((k, k, new))
    return out


# --------------------------------------------------------------------------- words -> digits


def _atoms(tokens: Tokens) -> list[tuple[int, str | None]]:
    """Flat ``(token index, lowercase word part)``; tokens that are not one plain word give ``None``."""
    flat: list[tuple[int, str | None]] = []
    for k, tok in enumerate(tokens):
        ws = _words(tok.surface)
        if len(ws) == 1 and re.fullmatch(r"[^\W\d_]+(?:-[^\W\d_]+)*", ws[0]):
            flat.extend((k, part) for part in ws[0].split("-"))
        else:
            flat.append((k, None))
    return flat


def _is_number_atom(atom: str | None, lang: str) -> bool:
    if atom is None:
        return False
    if lang == "en":
        return atom in _EN_VALUES or atom in _EN_TENS_VALUES
    return _norm_es(atom) in _ES_VALUES or _norm_es(atom) in _ES_TENS_VALUES or _norm_es(atom) in _ES_HUNDREDS_VALUES or atom in ("cien", "mil")


def _decimal_digits(atoms: list[str | None], i: int, lang: str) -> tuple[str, int] | None:
    """``point five`` / ``coma cinco`` at ``atoms[i]`` -> ``(".5", consumed)``."""
    marker = "point" if lang == "en" else "coma"
    if i >= len(atoms) or atoms[i] != marker:
        return None
    digits = ""
    j = i + 1
    while j < len(atoms) and atoms[j] is not None:
        d = parse_number([atoms[j]], 0, lang)  # type: ignore[list-item]
        if d is None or d[0] > 9 or d[1] != 1:
            break
        digits += str(d[0])
        j += 1
    return (("." if lang == "en" else ",") + digits, j - i) if digits else None


def _words_to_digits(tokens: Tokens, span_types: SpanTypes, lang: str) -> list[tuple[int, int, Tokens]]:
    flat = _atoms(tokens)
    atoms = [a for _, a in flat]
    out: list[tuple[int, int, Tokens]] = []

    def whole_tokens(p: int, q: int) -> bool:
        """Atoms ``flat[p:q]`` cover whole tokens of a single span."""
        first, last = flat[p][0], flat[q - 1][0]
        if p > 0 and flat[p - 1][0] == first:
            return False
        if q < len(flat) and flat[q][0] == last:
            return False
        return len({tokens[k].span for k in range(first, last + 1)}) == 1

    def emit(p: int, q: int, surface: str) -> None:
        first, last = flat[p][0], flat[q - 1][0]
        lead = _LEAD.match(tokens[first].surface)
        trail = _TRAIL.search(tokens[last].surface)
        text = (lead.group(0) if lead else "") + surface + (trail.group(0) if trail else "")
        out.append((first, last, [Tok(text, tokens[first].span)]))

    p = 0
    while p < len(flat):
        k, atom = flat[p]
        span = tokens[k].span
        in_type = span_types[span] if span is not None else None
        if in_type == "phone_number":
            q, digits = p, ""
            plus = atom in ("plus", "más")
            if plus:
                q += 1
            while q < len(flat) and tokens[flat[q][0]].span == span:
                r = parse_number(atoms, q, lang) if _is_number_atom(atoms[q], lang) else None
                if r is None:
                    break
                digits += str(r[0])
                q += r[1]
            if digits and whole_tokens(p, q):
                emit(p, q, ("+" if plus else "") + digits)
                p = q
                continue
            p += 1
            continue
        if not _is_number_atom(atom, lang):
            p += 1
            continue
        prev = atoms[p - 1] if p > 0 else None
        nxt_bare = lambda q: _bare(tokens[flat[q][0]].surface) if q < len(flat) else ""  # noqa: E731
        # clock time: "seven thirty", "siete y media"
        clock = _parse_clock(atoms, p, lang)
        if clock is not None:
            hm, n = clock
            context = (
                in_type == "datetime"
                or (prev is not None and _norm_es(prev) in _TIME_PRECEDERS[lang])
                or nxt_bare(p + n) in _MERIDIEMS
            )
            if context and whole_tokens(p, p + n):
                emit(p, p + n, hm)
                p += n
                continue
        r = parse_number(atoms, p, lang)
        if r is None:
            p += 1
            continue
        value, n = r
        if n == 1 and (value == 1 or atom == "mil"):
            p += 1  # "one", "un", "mil gracias": too often not a quantity
            continue
        surface = str(value)
        q = p + n
        dec = _decimal_digits(atoms, q, lang)
        if dec is not None:
            surface += dec[0]
            q += dec[1]
        percent = ("percent",) if lang == "en" else ("por", "ciento")
        if tuple(atoms[q : q + len(percent)]) == percent and whole_tokens(p, q + len(percent)):
            surface += "%"
            q += len(percent)
        if whole_tokens(p, q):
            emit(p, q, surface)
            p = q
        else:
            p += 1
    return out


# --------------------------------------------------------------------------- token-level noise


def _apply_replacements(tokens: Tokens, repl: list[tuple[int, int, Tokens]]) -> Tokens:
    out: Tokens = []
    k = 0
    for first, last, new in sorted(repl, key=lambda r: r[0]):
        out.extend(tokens[k:first])
        out.extend(new)
        k = last + 1
    out.extend(tokens[k:])
    return out


def flip_number_forms(tokens: Tokens, span_types: SpanTypes, lang: str, rng: random.Random) -> Tokens:
    """Digits become words and spelled numbers become digits (times included)."""
    repl = _digits_to_words(tokens, span_types, lang, rng) + _words_to_digits(tokens, span_types, lang)
    return _apply_replacements(tokens, repl)


_PUNCT_KEPT = "%+*/'-"


def lower_and_strip(tokens: Tokens) -> Tokens:
    """Lowercase and drop punctuation like an ASR transcript; ``: . ,`` survive between digits."""
    out: Tokens = []
    for tok in tokens:
        s = tok.surface.lower()
        kept = [
            ch
            for i, ch in enumerate(s)
            if ch.isalnum()
            or ch in _PUNCT_KEPT
            or (ch in ":.," and 0 < i < len(s) - 1 and s[i - 1].isdecimal() and s[i + 1].isdecimal())
        ]
        if kept:
            out.append(Tok("".join(kept), tok.span))
    return out


def drop_function_word(tokens: Tokens, lang: str, rng: random.Random) -> tuple[Tokens, bool]:
    """Drop one article/preposition that is outside every slot span."""
    candidates = [
        k
        for k, t in enumerate(tokens)
        if t.span is None and _words(t.surface) and len(_words(t.surface)) == 1 and _words(t.surface)[0] in DROPPABLE[lang]
    ]
    if len(candidates) == 0 or len(tokens) < 3:
        return tokens, False
    k = rng.choice(candidates)
    return tokens[:k] + tokens[k + 1 :], True


def stutter(tokens: Tokens, rng: random.Random) -> tuple[Tokens, bool]:
    """Repeat one single-word token in place; a slot word repeats inside its span (so it re-tags as ``I-``)."""
    candidates = [
        k for k, t in enumerate(tokens) if len(_words(t.surface)) == 1 and any(c.isalnum() for c in t.surface)
    ]
    if not candidates:
        return tokens, False
    k = rng.choice(candidates)
    tok = tokens[k]
    first = Tok(_TRAIL.sub("", tok.surface), tok.span)
    return tokens[:k] + [first, tok] + tokens[k + 1 :], True


def insert_fillers(tokens: Tokens, span_types: SpanTypes, lang: str, rng: random.Random) -> Tokens:
    """Insert one or two fillers at span edges, or (rarely) inside a dictated span where they stay labelled."""
    for _ in range(2 if rng.random() < P_SECOND_FILLER else 1):
        edges = [
            j
            for j in range(len(tokens) + 1)
            if not (0 < j < len(tokens) and tokens[j - 1].span is not None and tokens[j - 1].span == tokens[j].span)
        ]
        inside = [
            j
            for j in range(1, len(tokens))
            if tokens[j - 1].span is not None
            and tokens[j - 1].span == tokens[j].span
            and span_types[tokens[j].span] in EXTENDABLE_SLOTS  # type: ignore[index]
        ]
        if inside and rng.random() < P_FILLER_INSIDE_DICTATED:
            j = rng.choice(inside)
            span = tokens[j].span
        else:
            j = rng.choice(edges)
            span = None
        filler = rng.choice(FILLERS[lang])
        tokens = tokens[:j] + [Tok(w, span) for w in filler] + tokens[j:]
    return tokens


def add_politeness(tokens: Tokens, lang: str, rng: random.Random) -> tuple[Tokens, bool]:
    """Prepend please / por favor or append thanks / gracias, unless the utterance already has one."""
    present = " ".join(w for t in tokens for w in _words(t.surface))
    if any(p in present for p in ("please", "por favor", "thanks", "gracias", "porfa")):
        return tokens, False
    if rng.random() < 0.5:
        words = rng.choice(POLITE_PREFIX[lang])
        if tokens and tokens[0].surface[:1].isupper():
            words = [words[0].capitalize()] + words[1:]
        return [Tok(w) for w in words] + tokens, True
    return tokens + [Tok(w) for w in rng.choice(POLITE_SUFFIX[lang])], True


def join_values(values: list[str], lang: str) -> str:
    """Join dictated values into one longer span: ``a and b`` / ``a y b``; inner sentence punctuation goes."""
    joiner = " and " if lang == "en" else " y "
    return joiner.join([v.rstrip(".!?") for v in values[:-1]] + [values[-1]])


def apply_noise(
    tokens: Tokens, span_types: SpanTypes, lang: str, rng: random.Random, rates: NoiseRates
) -> tuple[Tokens, set[str]]:
    """Apply each noise with its own probability. Returns the tokens and the names of the noises that fired."""
    applied: set[str] = set()
    if rng.random() < rates.number_form:
        flipped = flip_number_forms(tokens, span_types, lang, rng)
        if flipped != tokens:
            tokens = flipped
            applied.add("number_form")
    if rng.random() < rates.drop:
        tokens, changed = drop_function_word(tokens, lang, rng)
        if changed:
            applied.add("drop")
    if rng.random() < rates.stutter:
        tokens, changed = stutter(tokens, rng)
        if changed:
            applied.add("stutter")
    if rng.random() < rates.filler:
        tokens = insert_fillers(tokens, span_types, lang, rng)
        applied.add("filler")
    if rng.random() < rates.polite:
        tokens, changed = add_politeness(tokens, lang, rng)
        if changed:
            applied.add("polite")
    if rng.random() < rates.lower_strip:
        tokens = lower_and_strip(tokens)  # recorded even when the template was already plain lowercase
        applied.add("lower_strip")
    return tokens, applied
