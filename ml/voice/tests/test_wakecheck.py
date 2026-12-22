"""Python mirror of the Kotlin `WakeWord` (`:brain`); cases ported from WakeWordTest.kt."""
import pytest

from cardo_voice.normalize import normalize
from cardo_voice.wakecheck import VARIANTS, leading, starts_with_wake, strip


def test_leading_reports_exclusive_end_of_matched_variant() -> None:
    m = leading("hey cardo set a timer")
    assert m is not None and m.variant == "hey cardo" and m.end_index == 9


def test_strip_removes_wake_word_and_one_space() -> None:
    assert strip("oye cardo pon una alarma") == "pon una alarma"
    assert strip("cardo, hola") == "hola"
    assert strip("cardo,hola") == "hola"


@pytest.mark.parametrize(
    "s",
    ["ricardo dice hola", "cardio", "cardio hola", "cardos", "cardos hola", "cardo's", "cardo-x", "cardo2",
     "ricardó hola", "cardó's", "cardós", "hey cardós", "cardó-x", "oye cardo-x"],
)
def test_lookalikes_never_match(s: str) -> None:
    assert leading(s) is None
    assert strip(s) == s


def test_wake_word_alone() -> None:
    m = leading("cardo")
    assert m is not None and m.end_index == 5
    assert strip("cardo") == "" and strip("hey cardo") == ""


def test_only_first_occurrence() -> None:
    m = leading("ok cardo ok cardo llama a ana")
    assert m is not None and m.variant == "ok cardo" and m.end_index == 8
    assert strip("ok cardo ok cardo llama a ana") == "ok cardo llama a ana"
    assert strip("cardo cardo") == "cardo"


def test_not_at_start() -> None:
    assert leading("llama a cardo") is None
    assert strip("llama a cardo") == "llama a cardo"
    assert leading("por favor hey cardo") is None


@pytest.mark.parametrize("v", VARIANTS)
def test_every_listed_variant_matches(v: str) -> None:
    for s in (v, f"{v} llama a ana"):
        m = leading(s)
        assert m is not None and m.variant == v and m.end_index == len(v)
    assert strip(f"{v} llama a ana") == "llama a ana"


def test_variant_list_is_p2s() -> None:
    assert VARIANTS == ("cardo", "hey cardo", "hei cardo", "oye cardo", "oie cardo", "ok cardo", "kardo", "cardó", "car do")


@pytest.mark.parametrize("s", ["hey cardos", "hey", "", "car dos", "okcardo", "oye", "oye hola cardo", "hey hey cardo"])
def test_whole_words_only(s: str) -> None:
    assert leading(s) is None


@pytest.mark.parametrize(
    "s, variant",
    [("oye cardó pon una alarma", "oye cardó"), ("hey cardó", "hey cardó"), ("cárdo hola", "cárdo"),
     ("hey cardò hola", "hey cardò"), ("ok cardó llama a ana", "ok cardó"), ("óye cardo hola", "óye cardo"),
     ("car dó hola", "car dó"), ("kárdo", "kárdo")],
)
def test_accents_ignored_on_every_token(s: str, variant: str) -> None:
    m = leading(s)
    assert m is not None and m.variant == variant and m.end_index == len(variant)


@pytest.mark.parametrize(
    "transcript, ok",
    [("Cardo. Read my messages.", True), ("Oye, cardo, pon la música.", True), ("Hey Cardo, call the dentist.", True),
     ("Cardó, ¿qué hora es?", True), ("Ricardo, turn the brightness up.", False), ("Carlos dile a Ana", False),
     ("¿Qué tiempo va a hacer?", False), ("", False), ("Cardos y flores", False)],
)
def test_starts_with_wake_normalizes_raw_transcripts(transcript: str, ok: bool) -> None:
    assert starts_with_wake(transcript) is ok


def test_accented_variant_survives_normalization() -> None:
    n = normalize("Cardó, ¿qué hora es?")
    m = leading(n)
    assert m is not None and m.variant == "cardó"
    assert strip(n) == "qué hora es"
