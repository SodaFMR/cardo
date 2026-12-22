"""Spanish text to the phonemes that the Piper voices learned (the ones espeak-ng writes for Spain), without espeak-ng, which is GPL.

    uv run python -m cardo_voice.spanish_phonemes           # compares with espeak-ng on the texts of the bench
    uv run python -m cardo_voice.spanish_phonemes golden    # writes the file that keeps SpanishPhonemes.kt in step with this one
"""
from __future__ import annotations

import re
import sys
import unicodedata
from pathlib import Path

GOLDEN = Path(__file__).parents[3] / "voice/src/test/resources/phonemes_es.tsv"

STRONG, WEAK = "aeo", "iuU"
ACCENTS = dict(zip("áéíóú", "aeiou"))
# Said without stress unless they end a phrase.
LIGHT = set("a al con de del e el en la las le les lo los me mi mis nos o os por que se si su sus te tu tus u y".split())
HALF = set("como cuando desde donde entre hacia hasta para pero porque sobre".split())
SPECIAL = {  # names with a pronunciation of their own
    "whatsapp": "wˈatsap", "youtube": "ʝutˈuβ", "google": "ɡˈuɣel", "bluetooth": "blutˈuθ", "spotify": "ˈespotˌifaɪ", "wifi": "wˈifi",
    "gmail": "ʝˈimeɪl", "email": "ˈimeɪl", "maps": "mˈaps", "méxico": "mˈexiko", "texas": "tˈexas", "ok": "okˈeɪ", "chrome": "kɾˈom",
    "telegram": "tˈeleɣɾam", "instagram": "ˈinstaɣɾam", "podcast": "pˈoðkast", "podcasts": "pˈoðkasts", "jazz": "ʝˈas",
    "usb": "ˌuˌeseβˈe", "dni": "dˌeˌeneˈi",
}
NAMES = {  # of the letters, for abbreviations without vowels
    "b": "be", "c": "ce", "d": "de", "f": "efe", "g": "ge", "h": "hache", "j": "jota", "k": "ka", "l": "ele", "m": "eme", "n": "ene",
    "p": "pe", "q": "cu", "r": "erre", "s": "ese", "t": "te", "v": "uve", "w": "uvedoble", "x": "equis", "z": "ceta",
}
SOUNDS = {"b": "b", "v": "b", "d": "d", "f": "f", "j": "x", "k": "k", "l": "l", "m": "m", "n": "n", "ñ": "ɲ", "p": "p", "s": "s",
          "t": "t", "w": "w", "z": "θ", "ç": "s"}


def letters(word: str) -> list[tuple[str, bool]]:
    """(sound, has an accent mark). Vowels are a e i o u, and ü that sounds is U."""
    out: list[tuple[str, bool]] = []
    i = 0
    while i < len(word):
        c, rest = word[i], word[i + 1:]
        n = rest[:1]
        front = n in tuple("eiéí")
        step = 1
        if c in ACCENTS:
            out.append((ACCENTS[c], True))
        elif c in "aeiou":
            out.append((c, False))
        elif c == "ü":
            out.append(("U", False))
        elif c == "y":
            vowel = n in tuple("aeiouáéíóú")
            out.append(("ʝ" if vowel else "i", False))
        elif c == "c":
            if n == "h":
                out.append(("tʃ", False))
                step = 2
            else:
                out.append(("θ" if front else "k", False))
        elif c == "q":
            out.append(("k", False))
            step = 2 if n == "u" else 1
        elif c == "g":
            if front:
                out.append(("x", False))
            else:
                out.append(("g", False))
                step = 2 if n == "u" and rest[1:2] in tuple("eiéí") else 1
        elif c == "l" and n == "l":
            out.append(("ʎ", False))
            step = 2
        elif c == "r":
            strong = n == "r" or i == 0 or word[i - 1] in "nls"
            out.append(("r" if strong else "ɾ", False))
            step = 2 if n == "r" else 1
        elif c == "x":
            out += [("s", False)] if i == 0 else [("k", False), ("s", False)]
        elif c == "z" and n == "z":
            out += [("t", False), ("s", False)]
            step = 2
        elif c == "s" and n == "h" and word[:3] != "des":
            out.append(("ʃ", False))
            step = 2
        elif c == "p" and n == "s" and i == 0:
            pass
        elif c != "h" and c in SOUNDS:
            out.append((SOUNDS[c], False))
        i += step
    return out


def nuclei(s: list[tuple[str, bool]]) -> list[int]:
    """The main vowel of each syllable. A weak vowel without an accent mark next to another vowel is not one."""
    out: list[int] = []
    for i, (c, mark) in enumerate(s):
        if c not in "aeiouU":
            continue
        before = s[i - 1] if i else ("", False)
        after = s[i + 1] if i + 1 < len(s) else ("", False)
        weak = c in WEAK and not mark
        if weak and before[0] in STRONG and before[0]:                       # aire
            continue
        if weak and after[0] and after[0] in "aeiou" and not (out and out[-1] == i - 1):  # tiene, ciudad, ruido
            continue
        if weak and before[0] and before[0] in WEAK and before[1]:
            continue
        out.append(i)
    return out


def stressed(word: str, s: list[tuple[str, bool]], n: list[int]) -> int:
    """Index in `n` of the stressed syllable."""
    marked = [k for k, i in enumerate(n) if s[i][1]]
    if marked:
        return marked[0]
    return len(n) - 2 if len(n) > 1 and word[-1] in "aeiouns" else len(n) - 1


def word_phonemes(word: str, stress: str, pause: bool, last: str, following: str) -> str:
    """`stress` is "ˈ", "ˌ" or "". `last` is the sound before the word, and `pause` whether there is silence before it."""
    s = letters(word)
    n = nuclei(s)
    main = stressed(word, s, n) if n else -1
    adverb = word.endswith("mente") and len(n) > 3
    marks: dict[int, str] = {}
    if n and stress:
        marks[n[main]] = stress
        if adverb:
            root = word[:-5]
            marks = {n[len(n) - 2]: "ˈ", nuclei(letters(root))[stressed(root, letters(root), nuclei(letters(root)))]: "ˈ"}
        else:
            for k in range(0, main - 1, 2):
                marks[n[k]] = "ˌ"
    out: list[str] = []
    for i, (c, mark) in enumerate(s):
        prev = s[i - 1][0] if i else last
        nxt = s[i + 1][0] if i + 1 < len(s) else following
        inner = i + 1 < len(s)
        silent = pause and i == 0
        if c == "b":
            p = "b" if silent or prev in ("n", "m") else "β"
        elif c == "d":
            p = "d" if silent or prev == "n" or (not inner and prev in "aeiou") else "ð"
        elif c == "g":
            p = "ɡ" if silent or prev == "n" or nxt == "n" else "ɣ"
        elif c == "n":
            p = "m" if nxt in ("b", "p") else "ŋ" if nxt in ("g", "x") else "n"
        elif c == "U" and i in n:
            p = "u"
        elif c in WEAK and i not in n:
            if prev and prev in "aeo" and i:
                p = ("ɪ" if c == "i" else "ʊ") if not s[i - 1][1] else c
            else:
                p = "j" if c == "i" else "w"
        elif c == "e" and marks.get(i) == "ˈ" and not mark and nxt == "n" and i + 2 < len(s) and s[i + 2][0] not in "aeiouU":
            p = "ɛ"
        else:
            p = c
        out.append(marks.get(i, "") + p)
    return "".join(out)


def phonemes(text: str) -> str:
    text = unicodedata.normalize("NFC", text.lower())
    pieces = re.findall(r"[a-zñçáéíóúü]+|[^a-zñçáéíóúü]+", text)
    out, last, pause = [], "", True
    for k, piece in enumerate(pieces):
        if not piece[0].isalpha() or piece[0] not in "abcdefghijklmnopqrstuvwxyzñçáéíóúü":
            marks = "".join(c for c in piece if c in ".,;:!?¿¡")
            out.append((marks.rstrip("¿¡") + " " + marks[len(marks.rstrip("¿¡")):]) if marks else " ")
            pause = pause or bool(marks.rstrip("¿¡"))
            continue
        ends = k + 1 >= len(pieces) or bool(re.search(r"[.,;:!?]", pieces[k + 1])) or k + 2 >= len(pieces)
        if piece in SPECIAL:
            p = SPECIAL[piece]
        elif len(piece) > 1 and not set(piece) & set("aeiouáéíóúüy"):
            p = "".join(word_phonemes(NAMES[c], "ˈ" if n + 1 == len(piece) else "ˌ", False, "e", "") for n, c in enumerate(piece) if c in NAMES)
        else:
            stress = "ˈ" if ends else "" if piece in LIGHT else "ˌ" if piece in HALF else "ˈ"
            after = letters(pieces[k + 2])[:1] if not ends else []
            p = word_phonemes(piece, stress, pause, last, after[0][0] if after else "")
        out.append(p)
        if p:
            tail = letters(piece)[-1:]
            last, pause = (tail[0][0] if tail else ""), False
    return "".join(out).strip()


def compare() -> None:
    from collections import Counter

    from . import synth

    espeak = synth.Phonemizer()
    lines = [x for f in ("tts_es.txt", "commands/es.txt") for x in synth.read_lines(synth.DATA / f)]
    lines = [x for x in lines if not re.search(r"\d", x)]
    same, total, wrong = 0, 0, Counter()
    for x in lines:
        a, b = phonemes(x).split(), espeak.ipa("es", x).split()
        for p, q, w in zip(a, b, x.split()) if len(a) == len(b) else []:
            total += 1
            same += p == q
            if p != q:
                wrong[f"{w}: {p} / {q}"] += 1
        if len(a) != len(b):
            print("other length:", " ".join(a), "|", " ".join(b))
    print(f"{same} of {total} words are the same")
    for w, k in wrong.most_common(70):
        print(k, w)


def golden() -> None:
    from . import synth

    lines = [x for f in ("tts_es.txt", "commands/es.txt") for x in synth.read_lines(synth.DATA / f)]
    lines += ["El pingüino Wenceslao pidió kiwis, whisky y yogur en Alcázar.", "¡Ay, qué lío! Desháganlo rápidamente, por favor.",
              "NFC, USB y DNI: tres siglas.", "Raúl oyó un guiño; Israel y Enrique huyen hacia Sevilla.", "", "¿?"]
    GOLDEN.write_text("".join(f"{x}\t{phonemes(x)}\n" for x in lines))


if __name__ == "__main__":
    golden() if sys.argv[1:] == ["golden"] else compare()
