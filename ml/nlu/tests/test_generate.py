import json
import random
from collections import Counter
from functools import cache
from pathlib import Path

import pytest

from cardo_nlu import noise, numwords
from cardo_nlu.catalog import find_repo_root, load_catalog
from cardo_nlu.example import Example
from cardo_nlu.generate import (
    OPEN_INTENTS,
    all_heldout_texts,
    generate,
    generate_detailed,
    main,
    split_train_dev,
    template_weights,
)
from cardo_nlu.heldout import HELDOUT_DIR, SECOND_DIR, load_heldout
from cardo_nlu.noise import NoiseRates, Tok
from cardo_nlu.normalize import normalize

CATALOG = load_catalog(find_repo_root())
N = 40
NO_NOISE = NoiseRates.none()


@cache
def sample(lang: str, n: int = N, seed: int = 11) -> tuple[Example, ...]:
    return tuple(generate(lang, n, seed))


def _write(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


def _mini_root(tmp_path: Path, templates: dict[str, list[str]], values: dict[str, list[str]], lang: str = "en") -> Path:
    (tmp_path / f"values/{lang}").mkdir(parents=True, exist_ok=True)
    for intent, lines in templates.items():
        _write(tmp_path / f"templates/{lang}/{intent}.txt", "\n".join(lines) + "\n")
    for key, lines in values.items():
        _write(tmp_path / f"values/{lang}/{key}.txt", "\n".join(lines) + "\n")
    return tmp_path


def _spans(example: Example) -> list[tuple[str, list[str]]]:
    """``[(slot_type, words)]`` read from the tags; fails on an invalid BIO sequence."""
    spans: list[tuple[str, list[str]]] = []
    for word, tag in zip(example.words, example.tags):
        if tag == "O":
            continue
        kind, slot = tag.split("-", 1)
        if kind == "B":
            spans.append((slot, [word]))
        else:
            assert kind == "I" and spans and spans[-1][0] == slot, f"orphan {tag} in {example}"
            spans[-1][1].append(word)
    return spans


# --------------------------------------------------------------------------- generator behaviour


@pytest.mark.parametrize("lang", ["en", "es"])
def test_same_seed_gives_identical_output(lang: str) -> None:
    assert generate(lang, 12, 5) == generate(lang, 12, 5)
    assert generate(lang, 12, 5) != generate(lang, 12, 6)


@pytest.mark.parametrize("lang", ["en", "es"])
def test_tags_align_with_normalized_text(lang: str) -> None:
    for ex in sample(lang):
        assert ex.words == normalize(ex.text).split(), ex
        assert len(ex.tags) == len(ex.words), ex
        assert ex.lang == lang.upper()
        _spans(ex)  # valid BIO: every I- continues a span of the same type


@pytest.mark.parametrize("lang", ["en", "es"])
def test_slot_types_are_allowed_for_the_intent(lang: str) -> None:
    from cardo_nlu.templates import slot_policy

    policy = slot_policy()
    for ex in sample(lang):
        for slot, _ in _spans(ex):
            assert slot in policy[ex.intent].allowed, (ex.intent, slot, ex.text)


@pytest.mark.parametrize("lang", ["en", "es"])
def test_intents_are_balanced(lang: str) -> None:
    counts = Counter(ex.intent for ex in sample(lang))
    assert set(counts) == set(CATALOG.intents)
    assert all(c == N * OPEN_INTENTS.get(i, 1) for i, c in counts.items()), counts


def test_heldout_set_used_by_default_covers_both_languages() -> None:
    files = [(lang, d / f"{lang}.jsonl") for lang in ("en", "es") for d in (HELDOUT_DIR, SECOND_DIR)]
    expected = {" ".join(e.words) for lang, file in files for e in load_heldout(lang, file)}
    assert all_heldout_texts() == expected


@pytest.mark.parametrize("lang", ["en", "es"])
def test_no_text_equals_a_heldout_text_of_either_language(lang: str) -> None:
    # 60 per intent covers the short slotless intents (cardo.yes/no/cancel/help, chitchat.*) where
    # noise (lowercase, politeness, ...) can recreate a held-out line from a template.
    heldout = all_heldout_texts()
    assert heldout
    texts = [normalize(ex.text) for ex in generate(lang, 60, 7)]
    assert len(texts) == 60 * sum(OPEN_INTENTS.get(i, 1) for i in CATALOG.intents)
    assert not [t for t in texts if t in heldout]


def test_heldout_is_checked_after_noise(tmp_path: Path) -> None:
    root = _mini_root(tmp_path, {"cardo.yes": ["yes", "sure"]}, {})
    polite = NoiseRates(0, 0, 0, 0, 0, 1, 0)  # "please yes" / "yes thanks" appear only through noise
    out = generate("en", 200, 1, data_root=root, rates=polite, heldout={"please yes"})
    assert len(out) == 200
    assert {normalize(ex.text) for ex in out} >= {"yes thanks", "please sure"}
    assert "please yes" not in {normalize(ex.text) for ex in out}


def test_heldout_texts_are_always_rejected(tmp_path: Path) -> None:
    root = _mini_root(tmp_path, {"cardo.yes": ["yes", "sure", "ok"]}, {})
    out = generate("en", 50, 1, data_root=root, rates=NO_NOISE, heldout={"yes"})
    assert len(out) == 50 and all(normalize(ex.text) != "yes" for ex in out)


def test_impossible_heldout_avoidance_raises(tmp_path: Path) -> None:
    root = _mini_root(tmp_path, {"cardo.yes": ["yes"]}, {})
    with pytest.raises(RuntimeError):
        generate("en", 1, 1, data_root=root, rates=NO_NOISE, heldout={"yes"})


def test_slot_value_gets_b_then_i_tags_and_variants_use_the_slot_type(tmp_path: Path) -> None:
    root = _mini_root(
        tmp_path,
        {"call.contact": ["Call {contact.relation} on {number_label} now!"]},
        {"contact.relation": ["my sister Lucía"], "number_label": ["cell"]},
    )
    (ex,) = generate("en", 1, 3, data_root=root, rates=NO_NOISE, heldout=set())
    assert ex.text == "Call my sister Lucía on cell now!"
    assert ex.words == ["call", "my", "sister", "lucía", "on", "cell", "now"]
    assert ex.tags == ["O", "B-contact", "I-contact", "I-contact", "O", "B-number_label", "O"]
    assert (ex.intent, ex.lang) == ("call.contact", "EN")


def test_punctuation_glued_to_a_slot_stays_in_the_span(tmp_path: Path) -> None:
    root = _mini_root(tmp_path, {"message.reply": ["tell {contact}'s mom {message_body}?"]}, {"contact": ["ana"], "message_body": ["I am late"]})
    (ex,) = generate("en", 1, 3, data_root=root, rates=NO_NOISE, heldout=set())
    assert ex.words == ["tell", "ana's", "mom", "i", "am", "late"]
    assert ex.tags == ["O", "B-contact", "O", "B-message_body", "I-message_body", "I-message_body"]


def test_values_are_sampled_with_their_repeats(tmp_path: Path) -> None:
    root = _mini_root(tmp_path, {"app.open": ["open {app_name}"]}, {"app_name": ["maps", "maps", "maps", "clock"]})
    counts = Counter(ex.words[-1] for ex in generate("en", 400, 2, data_root=root, rates=NO_NOISE, heldout=set()))
    assert 0.65 < counts["maps"] / 400 < 0.85


def test_templates_are_sampled_uniformly_within_an_intent(tmp_path: Path) -> None:
    root = _mini_root(tmp_path, {"cardo.yes": ["yes", "sure"], "out_of_scope": [f"unrelated thing {i}" for i in range(200)]}, {})
    out = generate("en", 100, 4, data_root=root, rates=NO_NOISE, heldout=set())
    assert Counter(ex.intent for ex in out) == {"cardo.yes": 100, "out_of_scope": 300}
    assert 25 < sum(ex.text == "yes" for ex in out if ex.intent == "cardo.yes") < 75


def test_a_line_that_is_only_a_placeholder_weighs_by_its_values(tmp_path: Path) -> None:
    values = {"search_query.how": [f"how to {i}" for i in range(40)], "search_query": ["cats"]}
    root = _mini_root(tmp_path, {"web.search": ["{search_query.how}", "google {search_query}"]}, values)
    assert template_weights(["{search_query.how}", "google {search_query}", "{search_query=x}"], values) == [10, 1, 1]
    out = generate("en", 200, 4, data_root=root, rates=NO_NOISE, heldout=set())
    assert sum(ex.text.startswith("how to") for ex in out) > 300


def test_a_fixed_span_is_labelled_like_a_value(tmp_path: Path) -> None:
    root = _mini_root(tmp_path, {"knowledge.query": ["who built the {search_query=great pyramids}?"]}, {})
    ex = generate("en", 1, 4, data_root=root, rates=NO_NOISE, heldout=set())[0]
    assert ex.text == "who built the great pyramids?"
    assert ex.tags == ["O", "O", "O", "B-search_query", "I-search_query"]


def test_an_unlabelled_draw_carries_no_slot(tmp_path: Path) -> None:
    values = {"contact": ["Ana", "Tom Hall"], "phone_number": ["112"]}
    root = _mini_root(tmp_path, {"call.number": ["call <contact> at {phone_number}"]}, values)
    out = generate("en", 20, 4, data_root=root, rates=NO_NOISE, heldout=set())
    assert {ex.text for ex in out} == {"call Ana at 112", "call Tom Hall at 112"}
    assert all([t for t in ex.tags if t != "O"] == ["B-phone_number"] for ex in out)


def test_repeats_within_an_intent_are_avoided_when_possible(tmp_path: Path) -> None:
    root = _mini_root(tmp_path, {"app.open": ["open {app_name}"]}, {"app_name": [f"app{i}" for i in range(60)]})
    out = generate("en", 50, 8, data_root=root, rates=NO_NOISE, heldout=set())
    assert len({ex.text for ex in out}) == 50


def test_deduplication_does_not_inflate_noise_in_low_variety_intents(tmp_path: Path) -> None:
    root = _mini_root(tmp_path, {"cardo.yes": ["yes", "sure", "go ahead", "do it"]}, {})
    out = generate_detailed("en", 1000, 3, data_root=root, heldout=set())
    assert len(out) == 1000  # far more examples than distinct fills: repeats are accepted
    assert 0.06 < sum("filler" in a for _, a in out) / 1000 < 0.14
    assert sum(not a for _, a in out) / 1000 > 0.1  # plain examples are not filtered out


def test_bad_language_is_rejected() -> None:
    with pytest.raises(ValueError):
        generate("fr", 1, 1)


def test_default_noise_rates() -> None:
    rates = NoiseRates()
    assert (rates.lower_strip, rates.number_form, rates.filler, rates.drop, rates.stutter, rates.polite) == (
        0.5, 0.5, 0.1, 0.1, 0.03, 0.1,
    )  # fmt: skip
    assert rates.long == noise.P_LONG_EXTENSION == 0.05
    assert rates.accents == noise.P_STRIP_ACCENTS == 0.05


def test_noise_shares_are_in_the_expected_range() -> None:
    rows = generate_detailed("en", 100, 21)
    fired = Counter(name for _, applied in rows for name in applied)
    assert 0.35 < fired["lower_strip"] / len(rows) < 0.6
    assert 0.07 < fired["filler"] / len(rows) < 0.13
    assert 0.07 < fired["polite"] / len(rows) < 0.13
    assert 0.01 < fired["stutter"] / len(rows) < 0.05
    assert fired["number_form"] > 0 and fired["drop"] > 0 and fired["long"] > 0


@pytest.mark.parametrize("lang", ["en", "es"])
def test_every_noise_at_full_rate_keeps_alignment_and_slots(lang: str) -> None:
    rates = NoiseRates(1, 1, 1, 1, 1, 1, 1)
    plain = generate_detailed(lang, 25, 9, rates=NO_NOISE)
    noisy = generate_detailed(lang, 25, 9, rates=rates)
    for ex, _ in noisy:
        assert ex.words == normalize(ex.text).split()
        _spans(ex)
    # a slot type that exists without noise still has a span after noise, as often as before
    assert sum(len(_spans(e)) > 0 for e, _ in noisy) >= 0.9 * sum(len(_spans(e)) > 0 for e, _ in plain)


def test_long_extension_reaches_thirty_words(tmp_path: Path) -> None:
    rows = generate("en", 150, 5, rates=NoiseRates(0, 0, 0, 0, 0, 0, 1))
    longest = max(len(e.words) for e in rows if e.intent in ("message.send", "note.create", "reminder.create"))
    assert longest >= 30
    for e in rows:
        _spans(e)


def test_long_extension_joins_a_second_value_inside_the_span(tmp_path: Path) -> None:
    root = _mini_root(tmp_path, {"note.create": ["note {note_text} ok"]}, {"note_text": ["buy milk.", "call dad"]})
    out = generate("en", 40, 6, data_root=root, rates=NoiseRates(0, 0, 0, 0, 0, 0, 1), heldout=set())
    for ex in out:
        body = [w for w, t in zip(ex.words, ex.tags) if t != "O"]
        assert "and" in body and ex.tags.count("B-note_text") == 1
        assert ex.words[-1] == "ok" and ex.tags[-1] == "O"


# --------------------------------------------------------------------------- split / CLI


def _group_counts(rows: list[Example]) -> Counter:
    return Counter((e.lang, e.intent) for e in rows)


def test_split_is_stratified_deterministic_and_leak_free() -> None:
    examples = list(sample("en", 60)) + list(sample("es", 60))
    train, dev = split_train_dev(examples, 1)
    assert (train, dev) == split_train_dev(examples, 1)
    assert len(train) + len(dev) == len(examples)
    key = lambda e: (e.lang, " ".join(e.words))  # noqa: E731
    assert not {key(e) for e in dev} & {key(e) for e in train}
    assert 0.03 < len(dev) / len(examples) < 0.07
    dev_counts = _group_counts(dev)
    assert set(dev_counts) == {(lang, i) for lang in ("EN", "ES") for i in CATALOG.intents}  # every group
    assert all(1 <= c <= 4 * OPEN_INTENTS.get(i, 1) for (_, i), c in dev_counts.items()), dev_counts  # 3 of 60


def test_split_moves_repeated_texts_together() -> None:
    same = [Example("Yes", ["yes"], ["O"], "cardo.yes", "EN")] * 10
    others = [Example(f"w{i}", [f"w{i}"], ["O"], "cardo.yes", "EN") for i in range(90)]
    train, dev = split_train_dev(same + others, 2)
    assert (sum(e.words == ["yes"] for e in train), sum(e.words == ["yes"] for e in dev)) in {(10, 0), (0, 10)}
    assert len(dev) <= 5


def test_cli_writes_train_and_dev(tmp_path: Path) -> None:
    out = tmp_path / "data"
    main(["--out", str(out), "--per-intent", "20", "--seed", "3"])
    train = [json.loads(line) for line in (out / "train.jsonl").read_text(encoding="utf-8").splitlines()]
    dev = [json.loads(line) for line in (out / "dev.jsonl").read_text(encoding="utf-8").splitlines()]
    assert len(train) + len(dev) == 2 * 20 * sum(OPEN_INTENTS.get(i, 1) for i in CATALOG.intents)
    assert 0.03 < len(dev) / (len(train) + len(dev)) < 0.07
    assert not {(r["lang"], " ".join(r["words"])) for r in dev} & {(r["lang"], " ".join(r["words"])) for r in train}
    assert {r["lang"] for r in train + dev} == {"EN", "ES"}
    assert set(train[0]) == {"text", "words", "tags", "intent", "lang"}
    again = tmp_path / "again"
    main(["--out", str(again), "--per-intent", "20", "--seed", "3"])
    assert (again / "train.jsonl").read_bytes() == (out / "train.jsonl").read_bytes()
    assert (again / "dev.jsonl").read_bytes() == (out / "dev.jsonl").read_bytes()


# --------------------------------------------------------------------------- noise units


def _tokens(text: str, spans: dict[str, int] | None = None) -> list[Tok]:
    """Whitespace tokens; a word listed in ``spans`` gets that span id."""
    return [Tok(w, (spans or {}).get(w)) for w in text.split()]


def _parts(tokens: list[Tok], types: dict[int, str]) -> tuple[list[str], list[str]]:
    _, words, tags = noise.tokens_to_example_parts(tokens, types)
    return words, tags


@pytest.mark.parametrize("lang", ["en", "es"])
def test_number_speller_and_parser_round_trip(lang: str) -> None:
    for n in range(10000):
        words = numwords.spell_number(n, lang)
        assert numwords.parse_number(words, 0, lang) == (n, len(words)), (n, words)


def test_number_speller_known_values() -> None:
    assert numwords.spell_number(2025, "en") == ["two", "thousand", "twenty", "five"]
    assert numwords.spell_number(115, "en") == ["one", "hundred", "fifteen"]
    assert numwords.spell_number(2025, "es") == ["dos", "mil", "veinticinco"]
    assert numwords.spell_number(35, "es") == ["treinta", "y", "cinco"]
    assert numwords.spell_number(100, "es") == ["cien"] and numwords.spell_number(101, "es") == ["ciento", "uno"]
    assert numwords.spell_number(1000, "es") == ["mil"]


def _flip(text: str, lang: str, types: dict[int, str] | None = None, spans: dict[str, int] | None = None, seed: int = 0) -> str:
    out = noise.flip_number_forms(_tokens(text, spans), types or {}, lang, random.Random(seed))
    return " ".join(t.surface for t in out)


def test_digits_to_words_en() -> None:
    assert _flip("set a timer for 10 minutes", "en") == "set a timer for ten minutes"
    assert _flip("wake me at 7 pm", "en") == "wake me at seven pm"
    assert _flip("wake me at 7:30pm", "en") == "wake me at seven thirty pm"
    assert _flip("meet at 7:05", "en") == "meet at seven oh five"
    assert _flip("it is 50%.", "en") == "it is fifty percent."
    assert _flip("add 1,250 and 3.5", "en") == "add one thousand two hundred fifty and three point five"


def test_words_to_digits_en() -> None:
    assert _flip("set a timer for twenty five minutes", "en") == "set a timer for 25 minutes"
    assert _flip("wake me at seven pm", "en") == "wake me at 7 pm"
    assert _flip("wake me at seven thirty", "en") == "wake me at 7:30"
    assert _flip("wake me at seven oh five", "en") == "wake me at 7:05"
    assert _flip("it is fifty percent", "en") == "it is 50%"
    assert _flip("three point five", "en") == "3.5"
    assert _flip("one more time", "en") == "one more time"  # a lone "one" is rarely a quantity


def test_es_digits_and_words() -> None:
    assert _flip("a las 7:30", "es") == "a las siete y media" or _flip("a las 7:30", "es") == "a las siete treinta"
    assert {_flip("a las 7:45", "es", seed=s) for s in range(30)} == {"a las ocho menos cuarto", "a las siete cuarenta y cinco"}
    assert _flip("a las 1:30", "es", seed=1).startswith("a las una ")
    assert _flip("dentro de 21 minutos", "es") == "dentro de veintiún minutos"
    assert _flip("dentro de 1 hora", "es") == "dentro de una hora"
    assert _flip("pon 35 minutos", "es") == "pon treinta y cinco minutos"
    assert _flip("a las siete y media", "es") == "a las 7:30"
    assert _flip("a las ocho menos cuarto", "es") == "a las 7:45"
    assert _flip("treinta y cinco por ciento", "es") == "35%"
    assert _flip("un minuto mil gracias", "es") == "un minuto mil gracias"


def test_phone_numbers_are_spoken_digit_by_digit_and_back() -> None:
    types = {0: "phone_number"}
    spoken = _flip("call +34 612 05", "en", types, {"+34": 0, "612": 0, "05": 0})
    assert spoken == "call plus three four six one two zero five"
    again = _flip(spoken, "en", types, {w: 0 for w in "plus three four six one two zero five".split()})
    assert again == "call +34612" + "05"


def test_flip_keeps_slot_membership() -> None:
    types = {0: "datetime"}
    toks = noise.flip_number_forms(_tokens("wake me at 7:30 tomorrow", {"at": 0, "7:30": 0, "tomorrow": 0}), types, "en", random.Random(1))
    words, tags = _parts(toks, types)
    assert words == ["wake", "me", "at", "seven", "thirty", "tomorrow"]
    assert tags == ["O", "O", "B-datetime", "I-datetime", "I-datetime", "I-datetime"]


def test_stutter_on_a_slot_word_is_retagged_inside_the_span() -> None:
    types = {0: "contact"}
    toks = [Tok("call"), Tok("Ana,", 0)]
    for seed in range(20):
        out, changed = noise.stutter(toks, random.Random(seed))
        assert changed
        words, tags = _parts(out, types)
        assert tags in (["O", "O", "B-contact"], ["O", "B-contact", "I-contact"])
        assert len(words) == 3


def test_drop_never_removes_a_slot_word() -> None:
    types = {0: "task"}
    toks = _tokens("remind me to call the dentist at noon", {"call": 0, "the": 0, "dentist": 0})
    dropped = set()
    for seed in range(200):
        out, changed = noise.drop_function_word(toks, "en", random.Random(seed))
        assert changed
        assert [t.surface for t in out if t.span == 0] == ["call", "the", "dentist"]
        dropped |= {t.surface for t in toks} - {t.surface for t in out}
    assert dropped == {"to", "at"}


def test_drop_ignores_slot_only_function_words() -> None:
    toks = [Tok("the", 0), Tok("end", 0)]
    assert noise.drop_function_word(toks, "en", random.Random(0)) == (toks, False)


def test_fillers_stay_out_of_name_slots_and_inside_dictated_ones_stay_labelled() -> None:
    types = {0: "contact", 1: "message_body"}
    toks = [Tok("tell"), Tok("Ana", 0), Tok("Maria", 0), Tok("that"), Tok("I", 1), Tok("am", 1), Tok("late", 1)]
    seen_inside = False
    for seed in range(300):
        out = noise.insert_fillers(toks, types, "en", random.Random(seed))
        words, tags = _parts(out, types)
        spans = {}
        for w, t in zip(words, tags):
            if t != "O":
                spans.setdefault(t[2:], []).append(w)
        assert spans["contact"] == ["ana", "maria"]  # never interrupted
        assert words[0] != "" and tags.count("B-contact") == 1 and tags.count("B-message_body") == 1
        if len(spans["message_body"]) > 3:
            seen_inside = True
            assert spans["message_body"][0] == "i" and spans["message_body"][-1] == "late"  # edges stay clean
    assert seen_inside


def test_filler_and_politeness_vocabularies() -> None:
    assert {" ".join(f) for f in noise.FILLERS["en"]} == {"um", "uh", "like", "so", "well", "hey", "you know"}
    assert {" ".join(f) for f in noise.FILLERS["es"]} == {"eh", "este", "pues", "o sea", "a ver", "bueno", "porfa", "mira"}
    rng = random.Random(0)
    seen = {" ".join(w.surface for w in noise.add_politeness(_tokens("call ana"), "es", rng)[0]) for _ in range(40)}
    assert seen == {"por favor call ana", "call ana gracias"}
    seen = {" ".join(w.surface for w in noise.add_politeness(_tokens("call ana"), "en", rng)[0]) for _ in range(40)}
    assert seen == {"please call ana", "call ana thanks"}
    assert noise.add_politeness(_tokens("please call ana"), "en", rng)[1] is False


def test_politeness_never_switches_language() -> None:
    rng = random.Random(1)
    seen = {" ".join(w.surface for w in noise.add_politeness(_tokens("cancela la alarma"), "es", rng)[0]) for _ in range(300)}
    assert seen == {"por favor cancela la alarma", "cancela la alarma gracias"}


def test_strip_accents_keeps_enye_and_slot_membership() -> None:
    toks = [Tok("Cállate"), Tok("mañana", 0), Tok("miércoles,", 0), Tok("pingüino")]
    out = noise.strip_accents(toks)
    assert [t.surface for t in out] == ["Callate", "mañana", "miercoles,", "pinguino"]
    assert [t.span for t in out] == [None, 0, 0, None]


def test_accent_noise_is_spanish_only() -> None:
    rates = NoiseRates(0, 0, 0, 0, 0, 0, 0, 1)
    en = generate_detailed("en", 5, 3, rates=rates)
    es = generate_detailed("es", 5, 3, rates=rates)
    assert not any("accents" in applied for _, applied in en)
    assert any("accents" in applied for _, applied in es)
    assert not any(c in ex.text for ex, _ in es for c in "áéíóúü")


def test_lower_and_strip_drops_punctuation_but_keeps_numbers() -> None:
    out = noise.lower_and_strip([Tok("Hello,"), Tok("Dr."), Tok("Pérez?"), Tok("7:30"), Tok("p.m."), Tok("¿"), Tok("wi-fi"), Tok("3,5.")])
    assert [t.surface for t in out] == ["hello", "dr", "pérez", "7:30", "pm", "wi-fi", "35"[0] + ",5"]


def test_join_values_uses_and_or_y() -> None:
    assert noise.join_values(["buy milk.", "call dad?", "pay rent"], "en") == "buy milk and call dad and pay rent"
    assert noise.join_values(["comprar pan", "llamar a mamá"], "es") == "comprar pan y llamar a mamá"


# --------------------------------------------------------------------------- ES clock and number agreement


def _clock_forms(h: int, m: int, lang: str) -> set[str]:
    return {" ".join(numwords.spell_clock(h, m, lang, random.Random(s), False)) for s in range(60)}


def test_es_clock_wraps_the_hour_correctly() -> None:
    assert _clock_forms(23, 45, "es") == {"doce menos cuarto", "veintitrés cuarenta y cinco"}
    assert _clock_forms(12, 45, "es") == {"una menos cuarto", "doce cuarenta y cinco"}
    assert _clock_forms(11, 45, "es") == {"doce menos cuarto", "once cuarenta y cinco"}
    assert _clock_forms(0, 45, "es") == {"una menos cuarto", "doce cuarenta y cinco"}
    assert _clock_forms(0, 15, "es") == {"doce y cuarto", "doce quince", "doce y quince"}
    assert _clock_forms(1, 30, "es") == {"una y media", "una treinta"}
    assert _clock_forms(7, 20, "es") == {"siete veinte", "siete y veinte"}
    assert _clock_forms(7, 5, "es") <= {"siete cero cinco", "siete y cinco"}


@pytest.mark.parametrize(
    ("spoken", "digits"),
    [
        ("a las ocho y veinte", "a las 8:20"),
        ("a las siete y cinco", "a las 7:05"),
        ("a las doce menos cuarto", "a las 11:45"),
        ("a las una menos cuarto", "a las 12:45"),
        ("a la una y media", "a la 1:30"),
        ("a las doce y cuarto", "a las 12:15"),
        ("dentro de veinte minutos", "dentro de 20 minutos"),
        ("a las ocho y veinte minutos", "a las 8 y 20 minutos"),  # a duration after the hour: not a clock
    ],
)
def test_es_words_to_clock_table(spoken: str, digits: str) -> None:
    assert _flip(spoken, "es") == digits


@pytest.mark.parametrize(
    ("digits", "spoken"),
    [
        ("31 de diciembre", "treinta y uno de diciembre"),
        ("21 de enero", "veintiuno de enero"),
        ("1 de mayo", "uno de mayo"),
        ("31 días", "treinta y un días"),
        ("21 días", "veintiún días"),
        ("21 horas", "veintiuna horas"),
        ("21 minutos", "veintiún minutos"),
        ("1 hora", "una hora"),
        ("1 mapa", "un mapa"),
    ],
)
def test_es_uno_agreement_table(digits: str, spoken: str) -> None:
    assert _flip(digits, "es") == spoken
