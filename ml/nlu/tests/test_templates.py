"""Template/value loader tests (tmp fixtures) and bank-level checks on ml/nlu/data.

The bank-level tests (``test_bank_*``) check the real template and value files.
"""

import re
from functools import cache
from pathlib import Path

import pytest

from cardo_nlu.catalog import CATALOG_KOTLIN, find_repo_root, load_catalog
from cardo_nlu.normalize import normalize
from cardo_nlu.templates import (
    UNLABELLED,
    DATA_ROOT,
    LANGS,
    literal_value,
    load_templates,
    load_values,
    placeholders,
    read_lines,
    slot_policy,
    slot_type,
    split_template,
    template_key,
)

REPO = find_repo_root()
CATALOG = load_catalog(REPO)


def _write(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


# --------------------------------------------------------------------------- loader unit tests


def test_read_lines_strips_and_skips_comments_and_blanks(tmp_path: Path) -> None:
    f = tmp_path / "x.txt"
    _write(f, "# header\n\n  call {contact}  \n   # indented comment\n\t\nring #2 now\n")
    assert read_lines(f) == ["call {contact}", "ring #2 now"]


def test_load_templates_keys_by_intent(tmp_path: Path) -> None:
    _write(tmp_path / "templates/en/call.contact.txt", "call {contact}\n# c\nring {contact}\n")
    _write(tmp_path / "templates/en/timer.set.txt", "timer {duration}\n")
    _write(tmp_path / "templates/en/notes.md", "not a template file\n")
    _write(tmp_path / "templates/es/call.contact.txt", "llama a {contact}\n")
    assert load_templates("en", tmp_path) == {
        "call.contact": ["call {contact}", "ring {contact}"],
        "timer.set": ["timer {duration}"],
    }
    assert load_templates("es", tmp_path) == {"call.contact": ["llama a {contact}"]}


def test_load_values_keys_include_variants(tmp_path: Path) -> None:
    _write(tmp_path / "values/es/contact.txt", "Ana\nJosé Pérez\n")
    _write(tmp_path / "values/es/contact.relation.txt", "# relation words\nmadre\njefe\n")
    assert load_values("es", tmp_path) == {
        "contact": ["Ana", "José Pérez"],
        "contact.relation": ["madre", "jefe"],
    }


def test_unknown_language_rejected(tmp_path: Path) -> None:
    with pytest.raises(ValueError):
        load_templates("fr", tmp_path)
    with pytest.raises(ValueError):
        load_values("EN", tmp_path)


def test_missing_directory_raises(tmp_path: Path) -> None:
    with pytest.raises(FileNotFoundError):
        load_templates("en", tmp_path)
    with pytest.raises(FileNotFoundError):
        load_values("es", tmp_path)


def test_default_data_root() -> None:
    assert DATA_ROOT == REPO / "ml/nlu/data"
    assert LANGS == ("en", "es")


@pytest.mark.parametrize(
    "template, expected",
    [
        ("can you remind me {datetime} to {task}", ["datetime", "task"]),
        ("llama a mi {contact.relation} al {number_label}", ["contact.relation", "number_label"]),
        ("{duration} timer", ["duration"]),
        ("lights off", []),
        ("call {contact} or {contact}", ["contact", "contact"]),
    ],
)
def test_placeholders(template: str, expected: list[str]) -> None:
    assert placeholders(template) == expected


def test_slot_type_drops_variant() -> None:
    assert slot_type("contact") == "contact"
    assert slot_type("contact.relation") == "contact"
    assert slot_type("task.subj") == "task"
    assert slot_type("search_query=J. K. Rowling") == "search_query"


def test_literal_value_reads_a_fixed_span() -> None:
    assert literal_value("search_query=the moon") == "the moon"
    assert literal_value("search_query=J. K. Rowling") == "J. K. Rowling"
    assert literal_value("contact.relation") is None


def test_split_template_alternates_literals_and_keys() -> None:
    assert split_template("Remind me {datetime} to {task}.") == [
        "Remind me ",
        "datetime",
        " to ",
        "task",
        ".",
    ]
    assert split_template("{duration}") == ["", "duration", ""]
    assert split_template("hello") == ["hello"]


@pytest.mark.parametrize(
    "template, expected",
    [
        ("Can you call {contact}, please?", "can you call {contact} please"),
        ("¿{datetime}?", "{datetime}"),
        ("Llama a mi {contact.relation}!", "llama a mi {contact}"),
        ("Set an alarm for 7:30.", "set an alarm for 7:30"),
        ("Who built the {search_query=Pyramids}?", "who built the pyramids"),
        ("  Hey   there  ", "hey there"),
    ],
)
def test_template_key(template: str, expected: str) -> None:
    assert template_key(template) == expected


def test_slot_policy_parses_table(tmp_path: Path) -> None:
    _write(
        tmp_path / "LABELING.md",
        "# guide\n\n| Intent | Required | Optional | Meaning |\n|---|---|---|---|\n"
        "| `call.contact` | `contact` | `number_label` | Call someone |\n"
        "| `message.send` | `contact`, `message_body` | `phone_number`, `messaging_app` | Text |\n"
        "| `cardo.yes` | — | — | Yes |\n\nSome prose with | pipes | here.\n",
    )
    policy = slot_policy(tmp_path)
    assert set(policy) == {"call.contact", "message.send", "cardo.yes"}
    assert policy["call.contact"].required == {"contact"}
    assert policy["call.contact"].optional == {"number_label"}
    assert policy["message.send"].allowed == {"contact", "message_body", "phone_number", "messaging_app"}
    assert policy["cardo.yes"].allowed == frozenset()


# --------------------------------------------------------------------------- the real labeling guide


def _kotlin_required() -> dict[str, set[str]]:
    source = (REPO / CATALOG_KOTLIN).read_text(encoding="utf-8")
    block = re.search(r"val required[^=]*=\s*mapOf\((.*?)\n\s*\)\n", source, re.DOTALL)
    assert block, "required map not found in IntentCatalog.kt"
    pairs = re.findall(r'"([a-z_.]+)"\s+to\s+setOf\(([^)]*)\)', block.group(1))
    return {intent: set(re.findall(r'"([a-z_]+)"', slots)) for intent, slots in pairs}


def test_guide_covers_catalog() -> None:
    policy = slot_policy()
    assert sorted(policy) == sorted(CATALOG.intents)
    for intent, p in policy.items():
        assert p.allowed <= set(CATALOG.slot_types), intent
        assert not (p.required & p.optional), intent
    used = set().union(*(p.allowed for p in policy.values()))
    assert used == set(CATALOG.slot_types)


def test_guide_required_slots_match_kotlin() -> None:
    policy = slot_policy()
    kotlin = _kotlin_required()
    assert kotlin
    for intent in CATALOG.intents:
        assert policy[intent].required == kotlin.get(intent, set()), intent


def test_guide_slotless_intents() -> None:
    policy = slot_policy()
    for intent in CATALOG.intents:
        if intent.startswith(("cardo.", "chitchat.")) or intent == "out_of_scope":
            assert policy[intent].allowed == frozenset(), intent


# --------------------------------------------------------------------------- bank-level tests

MIN_TEMPLATES = 40
MIN_OUT_OF_SCOPE = 300
MIN_VALUES = 30
MIN_VALUES_BY_TYPE = {"contact": 400, "message_body": 300, "task": 300, "note_text": 300, "search_query": 300}
SENTINELS = ("zqx", "9")


@cache
def _bank(lang: str) -> tuple[dict[str, list[str]], dict[str, list[str]]]:
    for kind in ("templates", "values"):
        d = DATA_ROOT / kind / lang
        assert d.is_dir(), f"{d} does not exist"
    return load_templates(lang), load_values(lang)


@pytest.mark.parametrize("lang", LANGS)
def test_bank_every_intent_has_templates(lang: str) -> None:
    templates, _ = _bank(lang)
    assert sorted(templates) == sorted(CATALOG.intents)
    short = {i: len(t) for i, t in templates.items() if len(t) < MIN_TEMPLATES}
    assert not short, f"intents with < {MIN_TEMPLATES} templates: {short}"


@pytest.mark.parametrize("lang", LANGS)
def test_bank_out_of_scope(lang: str) -> None:
    templates, _ = _bank(lang)
    oos = templates.get("out_of_scope", [])
    assert len(oos) >= MIN_OUT_OF_SCOPE
    assert not [t for t in oos if placeholders(t)], "out_of_scope templates carry no slots"


@pytest.mark.parametrize("lang", LANGS)
def test_bank_placeholders_are_catalog_slot_types(lang: str) -> None:
    templates, _ = _bank(lang)
    bad = []
    for intent, lines in templates.items():
        for t in lines:
            if re.sub(r"\{[^{}]*\}", "", t).count("{") or re.sub(r"\{[^{}]*\}", "", t).count("}"):
                bad.append((intent, t, "stray brace"))
            for key in placeholders(t):
                if literal_value(key):
                    key = slot_type(key)
                if not re.fullmatch(r"[a-z_]+(\.[a-z_0-9]+)?", key) or slot_type(key) not in CATALOG.slot_types:
                    bad.append((intent, t, key))
    assert not bad


@pytest.mark.parametrize("lang", LANGS)
def test_bank_placeholders_allowed_for_intent(lang: str) -> None:
    templates, _ = _bank(lang)
    policy = slot_policy()
    bad = [
        (intent, t)
        for intent, lines in templates.items()
        for t in lines
        if intent in policy and not {slot_type(k) for k in placeholders(t)} <= policy[intent].allowed
    ]
    assert not bad, f"slots not allowed by LABELING.md §3: {bad[:20]}"


@pytest.mark.parametrize("lang", LANGS)
def test_bank_value_files(lang: str) -> None:
    templates, values = _bank(lang)
    used = {k for lines in templates.values() for t in lines for k in placeholders(t) if literal_value(k) is None}
    used |= {k for lines in templates.values() for t in lines for k in UNLABELLED.findall(t)}
    missing = sorted(used - set(values))
    assert not missing, f"placeholders without a value file: {missing}"
    unknown = sorted(k for k in values if slot_type(k) not in CATALOG.slot_types)
    assert not unknown, f"value files for unknown slot types: {unknown}"
    empty = sorted(k for k, v in values.items() if not v)
    assert not empty, f"empty value files: {empty}"
    totals: dict[str, int] = {}
    for key, vals in values.items():
        totals[slot_type(key)] = totals.get(slot_type(key), 0) + len(vals)
    short = {
        t: totals.get(t, 0)
        for t in sorted({slot_type(k) for k in used})
        if totals.get(t, 0) < MIN_VALUES_BY_TYPE.get(t, MIN_VALUES)
    }
    assert not short, f"slot types below their value minimum: {short}"
    blank = [(k, v) for k, vals in values.items() for v in vals if not normalize(v)]
    assert not blank, f"values that normalize to nothing: {blank}"


def test_bank_no_template_shared_by_two_intents() -> None:
    """Two intents may share a frame ("I need a {search_query…}") only when no value fits both."""
    clashes = []
    for lang in LANGS:
        templates, values = _bank(lang)
        owners: dict[str, list[tuple[str, str]]] = {}
        for intent, lines in templates.items():
            for t in lines:
                owners.setdefault(template_key(t), []).append((intent, t))
        for uses in owners.values():
            for i, (intent, t) in enumerate(uses):
                for other, u in uses[i + 1 :]:
                    if intent != other and _may_match(t, u, values):
                        clashes.append((lang, intent, t, other, u))
    assert not clashes, f"template lines under more than one intent: {clashes[:20]}"


def _may_match(a: str, b: str, values: dict[str, list[str]]) -> bool:
    """Whether two templates with the same frame can produce the same sentence."""

    def texts(key: str) -> set[str]:
        fixed = literal_value(key)
        return {normalize(v) for v in ([fixed] if fixed is not None else values[key])}

    return all(texts(x) & texts(y) for x, y in zip(placeholders(a), placeholders(b), strict=True))


def _fill(parts: list[str], value: str) -> str:
    return "".join(value if i % 2 else p for i, p in enumerate(parts))


@pytest.mark.parametrize("lang", LANGS)
def test_bank_templates_keep_slot_words_whole(lang: str) -> None:
    """normalize(filled template) == normalized literals and values joined by spaces.

    So slot words stay whole words, and the literal words around them don't shift.
    """
    templates, _ = _bank(lang)
    bad = []
    for intent, lines in templates.items():
        for t in lines:
            parts = split_template(t)
            if len(parts) == 1:
                continue
            for value in SENTINELS:
                pieces = [value if i % 2 else normalize(p) for i, p in enumerate(parts)]
                expected = " ".join(p for p in pieces if p)
                if normalize(_fill(parts, value)) != expected:
                    bad.append((intent, t))
                    break
    assert not bad, f"placeholders glued to neighbouring characters: {bad[:20]}"


def _line_key(template: str) -> str:
    """Normalized template with the full placeholder keys (variants kept)."""
    parts = split_template(template)
    pieces = ["{" + p + "}" if i % 2 else normalize(p) for i, p in enumerate(parts)]
    return " ".join(" ".join(p for p in pieces if p).split())


@pytest.mark.parametrize("lang", LANGS)
def test_bank_no_duplicate_lines_within_an_intent(lang: str) -> None:
    """Lines that differ only in case or punctuation add weight, not variety."""
    templates, _ = _bank(lang)
    dups = []
    for intent, lines in templates.items():
        seen: dict[str, str] = {}
        for t in lines:
            key = _line_key(t)
            if key in seen:
                dups.append((intent, seen[key], t))
            seen.setdefault(key, t)
    assert not dups, f"duplicate lines after normalization: {dups[:20]}"


MIN_LONG_VALUES = 40
LONG_WORDS = 25


@pytest.mark.parametrize("lang", LANGS)
def test_bank_free_text_slots_have_long_dictation(lang: str) -> None:
    """Span models fail on long bodies, so each dictated slot type needs at least 40 values of 25+ words."""
    _, values = _bank(lang)
    for stype in ("message_body", "note_text", "task"):
        long_values = {
            v
            for key, vals in values.items()
            if slot_type(key) == stype
            for v in vals
            if len(normalize(v).split()) >= LONG_WORDS
        }
        assert len(long_values) >= MIN_LONG_VALUES, f"{lang} {stype}: {len(long_values)} values of {LONG_WORDS}+ words"
