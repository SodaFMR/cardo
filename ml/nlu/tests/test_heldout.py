import json
import re
from collections import Counter

import pytest

from cardo_nlu.catalog import find_repo_root, load_catalog
from cardo_nlu.example import Example
from cardo_nlu.heldout import HELDOUT_DIR, SECOND_DIR, find_span, load_heldout
from cardo_nlu.normalize import normalize
from cardo_nlu.templates import slot_policy

LANGS = ("en", "es")
CATALOG = load_catalog(find_repo_root())

# Fillers and politeness words (LABELING.md G3). Single words only: matched on normalized words.
# Disfluencies and discourse fillers only. Politeness (please, thanks, por favor, gracias) is not a
# filler, and "este" is left out because it is also the demonstrative ("este número").
# Entries are word sequences, matched on whole words of the normalized text.
FILLERS = {
    "en": ["um", "umm", "uh", "uhh", "er", "erm", "hmm", "like", "so", "well"],
    "es": ["eh", "ehh", "mm", "mmm", "pues", "bueno", "o sea", "a ver"],
}


def rows(lang: str) -> list[dict]:
    path = HELDOUT_DIR / f"{lang}.jsonl"
    return [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]


def has_filler(lang: str, text: str) -> bool:
    padded = f" {normalize(text)} "
    return any(f" {f} " in padded for f in FILLERS[lang])


@pytest.mark.parametrize("lang", LANGS)
def test_at_least_60_lines_per_intent(lang: str) -> None:
    counts = Counter(r["intent"] for r in rows(lang))
    short = {i: counts[i] for i in CATALOG.intents if counts[i] < 60}
    assert not short, f"intents under 60 lines in {lang}: {short}"


@pytest.mark.parametrize("lang", LANGS)
def test_intents_and_slot_types_valid(lang: str) -> None:
    for r in rows(lang):
        assert r["intent"] in CATALOG.intents, r
        for s in r["slots"]:
            assert s["type"] in CATALOG.slot_types, r


@pytest.mark.parametrize("lang", LANGS)
def test_slot_text_is_whole_word_substring_of_normalized_text(lang: str) -> None:
    for r in rows(lang):
        words = normalize(r["text"]).split()
        assert words, r
        for s in r["slots"]:
            span = normalize(s["text"]).split()
            assert span and find_span(words, span) >= 0, r


@pytest.mark.parametrize("lang", LANGS)
def test_no_duplicate_normalized_texts(lang: str) -> None:
    texts = [normalize(r["text"]) for r in rows(lang)]
    assert len(texts) == len(set(texts))


@pytest.mark.parametrize("lang", LANGS)
def test_asr_style_share(lang: str) -> None:
    # ASR style = already lowercase with no punctuation, i.e. the text equals its own normalization
    # (normalize keeps only apostrophes and hyphens inside words).
    data = rows(lang)
    asr = sum(1 for r in data if r["text"] == normalize(r["text"]))
    assert asr / len(data) >= 0.15, asr / len(data)


@pytest.mark.parametrize("lang", LANGS)
def test_filler_share(lang: str) -> None:
    data = rows(lang)
    with_filler = sum(1 for r in data if has_filler(lang, r["text"]))
    assert with_filler / len(data) >= 0.05, with_filler / len(data)


@pytest.mark.parametrize("lang", LANGS)
def test_long_utterances(lang: str) -> None:
    lengths = [len(normalize(r["text"]).split()) for r in rows(lang)]
    assert sum(1 for n in lengths if n >= 30) >= 15, sorted(lengths)[-20:]
    assert sum(1 for n in lengths if n >= 20) >= 30


@pytest.mark.parametrize("lang", LANGS)
def test_load_heldout_tags_aligned_and_well_formed(lang: str) -> None:
    examples = load_heldout(lang)
    data = rows(lang)
    assert len(examples) == len(data)
    for ex, r in zip(examples, data, strict=True):
        assert isinstance(ex, Example)
        assert ex.lang == lang.upper()
        assert ex.intent == r["intent"] and ex.text == r["text"]
        assert ex.words == normalize(r["text"]).split()
        assert len(ex.tags) == len(ex.words)
        assert all(t in CATALOG.slot_tags for t in ex.tags), ex
        # every slot yields exactly one B- followed only by I- of the same type
        begins = [i for i, t in enumerate(ex.tags) if t.startswith("B-")]
        assert len(begins) == len(r["slots"]), ex
        for i in begins:
            typ = ex.tags[i][2:]
            j = i + 1
            while j < len(ex.tags) and ex.tags[j] == f"I-{typ}":
                j += 1
            assert not (j < len(ex.tags) and ex.tags[j].startswith("I-")), ex
        for i, t in enumerate(ex.tags):
            if t.startswith("I-"):
                assert i > 0 and ex.tags[i - 1][2:] == t[2:] and ex.tags[i - 1] != "O", ex


def test_load_heldout_accepts_both_lang_cases() -> None:
    assert load_heldout("EN") == load_heldout("en")
    assert load_heldout("ES")[0].lang == "ES"
    with pytest.raises(ValueError):
        load_heldout("fr")


def test_known_tagging() -> None:
    ex = next(e for e in load_heldout("es") if e.text == "Llama a mi madre al móvil")
    assert ex.words == ["llama", "a", "mi", "madre", "al", "móvil"]
    assert ex.tags == ["O", "O", "O", "B-contact", "O", "B-number_label"]


def test_bad_spans_raise_with_line(tmp_path) -> None:
    missing = tmp_path / "m.jsonl"
    missing.write_text('{"text": "call ana", "intent": "call.contact", "slots": [{"type": "contact", "text": "bob"}]}\n')
    with pytest.raises(ValueError, match=r"m\.jsonl:1"):
        load_heldout("en", path=missing)
    overlap = tmp_path / "o.jsonl"
    overlap.write_text(
        '{"text": "call ana", "intent": "call.contact", "slots": '
        '[{"type": "contact", "text": "ana"}, {"type": "label", "text": "ana"}]}\n'
    )
    with pytest.raises(ValueError, match=r"o\.jsonl:1.*overlaps"):
        load_heldout("en", path=overlap)


@pytest.mark.parametrize("lang", LANGS)
def test_second_set_follows_the_slot_policy_and_repeats_nothing(lang: str) -> None:
    second = load_heldout(lang, SECOND_DIR / f"{lang}.jsonl")
    texts = [" ".join(e.words) for e in second]
    assert len(set(texts)) == len(texts) > 200
    assert not set(texts) & {" ".join(e.words) for e in load_heldout(lang)}
    policy = slot_policy()
    for e in second:
        assert {t[2:] for t in e.tags if t != "O"} <= policy[e.intent].allowed, e
