"""ASR-style noise for generated utterances.

Utterances travel through this module as token sequences: ``Tok(surface, span)``, where ``span`` is the id of
the slot span the token belongs to (``None`` for ``O``) and ``span_types`` maps span id to slot type. Every
operation edits whole tokens, so word-level BIO alignment survives by construction. ``tokens_to_example_parts``
derives the words and tags at the very end: a token's words are ``normalize(surface).split()`` (normalizing
space-separated tokens one by one equals normalizing the joined text, because the ``: . ,`` rule only looks
at the neighbouring characters), and a word is ``B-`` when it is the first of its span.

Each noise has its own probability constant below and is applied independently per example.

Number words (EN/ES speller and parser, clock times) live in ``cardo_nlu.numwords``.
"""

import random
import re
from dataclasses import dataclass

from cardo_nlu.normalize import normalize
from cardo_nlu.numwords import (
    MERIDIEMS,
    TIME_PRECEDERS,
    decimal_digits,
    es_apocope,
    is_number_atom,
    norm_es,
    parse_clock,
    parse_number,
    spell_digit_string,
)

# --------------------------------------------------------------------------- probabilities

P_LOWER_STRIP = 0.5  # lowercase and strip punctuation (ASR-style text)
P_NUMBER_FORM = 0.5  # flip digits <-> words for numbers and times
P_FILLER = 0.1  # insert a filler (um, eh, ...)
P_DROP = 0.1  # drop one article or preposition outside any slot span
P_STUTTER = 0.03  # duplicate a word
P_POLITE = 0.1  # prepend please / por favor, or append thanks / gracias
P_LONG_EXTENSION = 0.05  # extend a free-text slot with further values joined by "and" / "y"
P_STRIP_ACCENTS = 0.05  # Spanish only: written accents dropped, as typed or by some ASR ("callate"); ñ stays

# Free-text slot types that may be extended with more dictated content (controller ruling R13).
EXTENDABLE_SLOTS = ("message_body", "note_text", "task")
# A long extension adds one more value, and a third one with this probability.
P_LONG_THIRD_VALUE = 0.5
# Probability that a filler goes inside a dictated span (LABELING.md G3: inside a span it stays labelled)
# instead of at a span edge.
P_FILLER_INSIDE_DICTATED = 0.15
P_SECOND_FILLER = 0.2
# Share of politeness noise that uses the other language's word ("cancela la alarma please"), only on
# utterances of at least this many words, so one code-switched politeness word never decides the majority
# language (LABELING.md §2) and stops being a language cue on its own.
P_POLITE_OTHER_LANG = 0.15
MIN_WORDS_FOR_OTHER_LANG_POLITE = 3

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

NOISE_NAMES = ("lower_strip", "number_form", "filler", "drop", "stutter", "polite", "long", "accents")


@dataclass(frozen=True)
class NoiseRates:
    lower_strip: float = P_LOWER_STRIP
    number_form: float = P_NUMBER_FORM
    filler: float = P_FILLER
    drop: float = P_DROP
    stutter: float = P_STUTTER
    polite: float = P_POLITE
    long: float = P_LONG_EXTENSION
    accents: float = P_STRIP_ACCENTS  # applied to Spanish only

    @classmethod
    def none(cls) -> "NoiseRates":
        return cls(0, 0, 0, 0, 0, 0, 0, 0)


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
        meridiem = _bare(unit) in MERIDIEMS
        words = spell_digit_string(num, lang, rng, meridiem, phone)
        if words is None:
            continue
        if plus:
            words = ["plus" if lang == "en" else "más"] + words
            pre = pre.replace("+", "")
        if lang == "es" and not phone and ":" not in num and "," not in num and "." not in num:
            words = es_apocope(words, _bare(unit) if unit and unit != "%" else _next_word(tokens, k))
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
                r = parse_number(atoms, q, lang) if is_number_atom(atoms[q], lang) else None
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
        if not is_number_atom(atom, lang):
            p += 1
            continue
        prev = atoms[p - 1] if p > 0 else None
        nxt_bare = lambda q: _bare(tokens[flat[q][0]].surface) if q < len(flat) else ""  # noqa: E731
        # clock time: "seven thirty", "siete y media"
        clock = parse_clock(atoms, p, lang)
        if clock is not None:
            hm, n = clock
            context = (
                in_type == "datetime"
                or (prev is not None and norm_es(prev) in TIME_PRECEDERS[lang])
                or nxt_bare(p + n) in MERIDIEMS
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
        dec = decimal_digits(atoms, q, lang)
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
    """Prepend please / por favor or append thanks / gracias, unless the utterance already has one.

    On longer utterances the word is sometimes the other language's (``P_POLITE_OTHER_LANG``)."""
    present = " ".join(w for t in tokens for w in _words(t.surface))
    if any(p in present for p in ("please", "por favor", "thanks", "gracias", "porfa")):
        return tokens, False
    if len(present.split()) >= MIN_WORDS_FOR_OTHER_LANG_POLITE and rng.random() < P_POLITE_OTHER_LANG:
        lang = "en" if lang == "es" else "es"
    if rng.random() < 0.5:
        words = rng.choice(POLITE_PREFIX[lang])
        if tokens and tokens[0].surface[:1].isupper():
            words = [words[0].capitalize()] + words[1:]
        return [Tok(w) for w in words] + tokens, True
    return tokens + [Tok(w) for w in rng.choice(POLITE_SUFFIX[lang])], True


_ACCENTS = str.maketrans("áéíóúüÁÉÍÓÚÜ", "aeiouuAEIOUU")


def strip_accents(tokens: Tokens) -> Tokens:
    """Drop Spanish written accents (á -> a, ü -> u); ñ is a letter of its own and stays."""
    return [Tok(t.surface.translate(_ACCENTS), t.span) for t in tokens]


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
    if lang == "es" and rng.random() < rates.accents:
        stripped = strip_accents(tokens)
        if stripped != tokens:
            tokens = stripped
            applied.add("accents")
    if rng.random() < rates.lower_strip:
        tokens = lower_and_strip(tokens)  # recorded even when the template was already plain lowercase
        applied.add("lower_strip")
    return tokens, applied
