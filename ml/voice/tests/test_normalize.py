"""Python mirror of the Kotlin `TextNormalizer` (`:brain`).

`data/normalize.tsv` is a verbatim copy of `brain/src/test/resources/text/normalize.tsv`,
so both implementations are held to the same golden rows.
"""
from pathlib import Path

import pytest

from cardo_voice.normalize import normalize

TSV = Path(__file__).parent / "data" / "normalize.tsv"


def _rows() -> list[tuple[str, str]]:
    rows = []
    for line in TSV.read_text(encoding="utf-8").splitlines():
        if line:
            raw, expected = line.split("\t", 1)
            rows.append((raw, expected))
    return rows


def test_golden_file_is_the_p2_one() -> None:
    assert len(_rows()) >= 150


@pytest.mark.parametrize("raw, expected", _rows())
def test_golden_rows(raw: str, expected: str) -> None:
    assert normalize(raw) == expected


@pytest.mark.parametrize("raw, expected", _rows())
def test_expected_values_are_fixed_points(raw: str, expected: str) -> None:
    assert normalize(expected) == expected


@pytest.mark.parametrize(
    "raw, expected",
    [
        ("¿Qué hora es?", "qué hora es"),
        ("Set an alarm for 7:30.", "set an alarm for 7:30"),
        ("1,5 kilos", "1,5 kilos"),
        ("“Hey Cardo”", "hey cardo"),
        ("Llama a Mamá!!", "llama a mamá"),
        ("Oye, Cardo, pon la música.", "oye cardo pon la música"),
        ("a\tb\n c", "a b c"),
        ("don’t", "don't"),
        ("d´accord", "d'accord"),  # rule 2 runs before NFKC, as in Kotlin
        ("İ", "i̇"),  # NFKC leaves the combining dot; kept after a letter
        ("❤️ hola", "hola"),  # variation selector after a dropped symbol becomes a space
        ("カード、ブザイアス", "カード ブザイアス"),
    ],
)
def test_rules(raw: str, expected: str) -> None:
    assert normalize(raw) == expected
