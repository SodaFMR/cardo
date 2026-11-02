import pytest

from cardo_nlu.normalize import normalize


@pytest.mark.parametrize(
    "raw, expected",
    [
        # from the plan
        ("¿Qué hora es?", "qué hora es"),
        ("Set an alarm for 7:30.", "set an alarm for 7:30"),
        ("1,5 kilos", "1,5 kilos"),
        ("Hello, world", "hello world"),
        ("What's 15% of 80?", "what's 15% of 80"),
        ("“Hey Cardo”", "hey cardo"),
        # accents kept, punctuation dropped
        ("Llama a Mamá!!", "llama a mamá"),
        ("¡Hola!", "hola"),
        ("Pon una alarma a las 7:30pm", "pon una alarma a las 7:30pm"),
        ("7:30pm", "7:30pm"),
        ("Ñandú", "ñandú"),
        # separators need a digit on both sides
        ("a.m.", "a m"),
        ("at 5.", "at 5"),
        ("at 5. then", "at 5 then"),
        ("1.5", "1.5"),
        ("1..2", "1 2"),
        ("1 : 30", "1 30"),
        ("1: 30", "1 30"),
        (":30", "30"),
        ("12:", "12"),
        ("a:5", "a 5"),
        ("3,14,15", "3,14,15"),
        # curly quotes and apostrophes
        ("don’t", "don't"),
        ("‘hi’", "'hi'"),
        # U+00B4 is NFKC-decomposed to space + combining acute before rule 2 can see it,
        # so it ends up as a space (Kotlin's java.text.Normalizer does the same).
        ("d´accord", "d accord"),
        # kept symbols
        ("2+2*3/4-1", "2+2*3/4-1"),
        ("e-mail", "e-mail"),
        # other characters become spaces; whitespace collapses
        ("a\tb\nc", "a b c"),
        ("  \t Hola \n\n mundo  ", "hola mundo"),
        ("a_b@c#d", "a b c d"),
        ("(hi) [there]", "hi there"),
        ("", ""),
        ("?!", ""),
        # NFKC then lowercase
        ("ＡＢＣ １２", "abc 12"),
        ("½", "1 2"),  # NFKC gives 1<U+2044>2; the fraction slash is not kept
        ("ǅ", "dž"),
        ("TEL: 555-1234", "tel 555-1234"),
        # non-Latin scripts count as letters
        ("Привет, мир", "привет мир"),
    ],
)
def test_normalize(raw: str, expected: str) -> None:
    assert normalize(raw) == expected


def test_idempotent() -> None:
    for raw in ["¿Qué hora es?", "Set an alarm for 7:30.", "“Hey Cardo”", "1,5 kilos"]:
        once = normalize(raw)
        assert normalize(once) == once
