"""English and Spanish number words for the noise generator (no third-party dependency).

``spell_number`` / ``parse_number`` cover 0-9999 (the parser accepts more), ``spell_clock`` / ``parse_clock``
handle clock times (``7:30`` <-> seven thirty / siete y media / siete treinta, ``7 pm`` <-> seven pm), and
``spell_digit_string`` / ``decimal_digits`` / ``es_apocope`` are the helpers the token-level noise uses.
"""

import random
import re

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


def norm_es(word: str | None) -> str:
    if word is None:
        return ""
    return word.translate(str.maketrans("áéíóú", "aeiou"))


_EN_VALUES = {w: i for i, w in enumerate(_EN_UNITS)}


_EN_TENS_VALUES = {w: v for v, w in _EN_TENS.items()}


_ES_VALUES = {norm_es(w): i for i, w in enumerate(_ES_UNITS)}
_ES_VALUES.update({"un": 1, "una": 1, "veintiun": 21, "veintiuna": 21})


_ES_TENS_VALUES = {w: v for v, w in _ES_TENS.items()}


_ES_HUNDREDS_VALUES = {norm_es(w): k * 100 for k, w in _ES_HUNDREDS.items()}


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
    w = norm_es(a[i])
    if w in _ES_TENS_VALUES:
        v = _ES_TENS_VALUES[w]
        if i + 2 < len(a) and a[i + 1] == "y" and norm_es(a[i + 2]) in _ES_VALUES:
            u = _ES_VALUES[norm_es(a[i + 2])]
            if 1 <= u <= 9:
                return v + u, i + 3
        return v, i + 1
    if w in _ES_VALUES and _ES_VALUES[w] >= 1:
        return _ES_VALUES[w], i + 1
    return None


def _es_below_1000(a: list[str], i: int) -> tuple[int, int] | None:
    if i >= len(a):
        return None
    w = norm_es(a[i])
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
    if lang == "es" and i < len(atoms) and norm_es(atoms[i]) == "cero":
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


MERIDIEMS = frozenset({"am", "pm"})


TIME_PRECEDERS = {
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
    hour = _spell_hour(h or 12, "es")  # 00:15 is "las doce y cuarto", never "cero y cuarto"
    if m == 0:
        return hour if meridiem else hour + ["en", "punto"]
    if m == 30 and rng.random() < 0.6:
        return hour + ["y", "media"]
    if m == 15 and rng.random() < 0.6:
        return hour + ["y", "cuarto"]
    if m == 45 and rng.random() < 0.6:
        return _spell_hour((h + 1) % 12 or 12, "es") + ["menos", "cuarto"]  # 23:45 -> doce menos cuarto
    if 5 <= m <= 29 and rng.random() < 0.4:
        return hour + ["y"] + spell_number(m, "es")
    if m < 10:
        return hour + ["cero"] + spell_number(m, "es")
    return hour + spell_number(m, "es")


_MINUTE_UNITS = frozenset({"minute", "minutes", "minuto", "minutos", "min", "mins"})  # "twenty minutes" is a duration


def parse_clock(a: list[str], i: int, lang: str) -> tuple[str, int] | None:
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
        if norm_es(a[j]) == "cero" and j + 1 < len(a):
            u = parse_number(a, j + 1, "es")
            if u and 1 <= u[0] <= 9 and u[1] == 1:
                return f"{hour}:{u[0]:02d}", j + 2 - i
    elif a[j] == "oh" and j + 1 < len(a):
        u = parse_number(a, j + 1, "en")
        if u and 1 <= u[0] <= 9 and u[1] == 1:
            return f"{hour}:{u[0]:02d}", j + 2 - i
    if lang == "es" and a[j] == "y":
        j += 1  # "ocho y veinte"
        low = 5
    else:
        low = 10
    mm = parse_number(a, j, lang)
    if mm and low <= mm[0] <= 59 and not (j + mm[1] < len(a) and a[j + mm[1]] in _MINUTE_UNITS):
        return f"{hour}:{mm[0]:02d}", j + mm[1] - i
    return None


def spell_digit_string(num: str, lang: str, rng: random.Random, meridiem: bool, phone: bool) -> list[str] | None:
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


# After these words "uno" stays "uno" ("treinta y uno de diciembre", "veintiuno de enero").
_ES_KEEP_UNO = frozenset({"de", "del", "a", "al", "en", "y", "o", "por", "para", "con", "hasta", "desde", "que", "entre", "sobre", "am", "pm"})
# Masculine nouns that end in -a.
_ES_MASCULINE_A = frozenset({"día", "días", "mapa", "mapas", "tema", "temas", "programa", "programas", "idioma", "idiomas"})


def es_apocope(words: list[str], following: str) -> list[str]:
    """Last ``uno`` / ``veintiuno`` agrees with the noun that follows: ``un minuto``, ``una hora``."""
    if not following or following in _ES_KEEP_UNO or words[-1] not in ("uno", "veintiuno"):
        return words
    feminine = following.endswith(("a", "as")) and following not in _ES_MASCULINE_A
    if words[-1] == "veintiuno":
        return words[:-1] + ["veintiuna" if feminine else "veintiún"]
    return words[:-1] + ["una" if feminine else "un"]


def is_number_atom(atom: str | None, lang: str) -> bool:
    if atom is None:
        return False
    if lang == "en":
        return atom in _EN_VALUES or atom in _EN_TENS_VALUES
    return norm_es(atom) in _ES_VALUES or norm_es(atom) in _ES_TENS_VALUES or norm_es(atom) in _ES_HUNDREDS_VALUES or atom in ("cien", "mil")


def decimal_digits(atoms: list[str | None], i: int, lang: str) -> tuple[str, int] | None:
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
