from pathlib import Path

from cardo_voice.wake_text import closest

GOLDEN = Path(__file__).parents[3] / "voice/src/test/resources/wake_text.tsv"


def test_same_distances_as_the_app():
    rows = [line.split("\t") for line in GOLDEN.read_text().rstrip("\n").split("\n")]
    assert len(rows) > 150
    for lang, text, distance, end in rows:
        assert closest(text, lang) == (float(distance), int(end)), text


def test_phrase_is_closer_than_other_words():
    assert closest("Oye Cardo, pon música", "es") == (0, 9)
    assert closest("hey car do play music", "en") == (0, 10)
    assert closest("Oye Carmen, ven", "es")[0] > 2
    assert closest("Hey, how are you", "en")[0] > 2


def test_the_phrase_must_be_at_the_start():
    for text, lang in (("Llama a Ricardo", "es"), ("I told him hey Cardo", "en"), ("", "en")):
        assert closest(text, lang)[0] > 2, text


def test_other_people_are_not_the_phrase():
    for text in ("Oye, Carlos, ven", "Oye Karla", "Carlos, la cena"):
        assert closest(text, "es")[0] > 2.5, text
    assert closest("Hey Carter, wait", "en")[0] == 2  # often what it writes for the phrase


def test_the_name_alone_is_one_step_away():
    assert closest("Cardo, pon música", "es") == (1, 5)
    assert closest("Cardo, play music", "en") == (1, 5)
