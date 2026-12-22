from pathlib import Path

from cardo_voice.wake_text import closest

GOLDEN = Path(__file__).parents[3] / "voice/src/test/resources/wake_text.tsv"


def test_same_distances_as_the_app():
    rows = [line.split("\t") for line in GOLDEN.read_text().rstrip("\n").split("\n")]
    assert len(rows) > 300
    for lang, bare, text, distance, end in rows:
        assert closest(text, lang, bare == "1") == (float(distance), int(end)), text


def test_phrase_is_closer_than_other_words():
    assert closest("Oye Cardo, pon música", "es", False) == (0, 9)
    assert closest("hey car do play music", "en", False) == (0, 10)
    assert closest("Oye Carmen, ven", "es", False)[0] > 2
    assert closest("Hey, how are you", "en", False)[0] > 2


def test_the_phrase_must_be_at_the_start():
    for text, lang in (("Llama a Ricardo", "es"), ("I told him hey Cardo", "en"), ("", "en")):
        assert closest(text, lang, True)[0] > 2, text


def test_the_name_alone():
    assert closest("Cardo, pon música", "es", True) == (0, 5)
    assert closest("Cardo, pon música", "es", False)[0] == 1
