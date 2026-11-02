from cardo_nlu.catalog import find_repo_root, load_catalog


def test_find_repo_root() -> None:
    assert (find_repo_root() / "settings.gradle.kts").is_file()


def test_load_catalog() -> None:
    cat = load_catalog(find_repo_root())
    assert len(cat.intents) == 50
    assert len(set(cat.intents)) == 50
    assert cat.intents[0] == "call.contact"
    assert cat.intents[-1] == "out_of_scope"
    assert len(cat.slot_types) == 31
    assert cat.slot_types[0] == "contact"
    assert cat.slot_types[-1] == "travel_mode"


def test_slot_tags() -> None:
    cat = load_catalog(find_repo_root())
    assert len(cat.slot_tags) == 63
    assert cat.slot_tags[:3] == ["O", "B-contact", "I-contact"]
    assert cat.slot_tags[-2:] == ["B-travel_mode", "I-travel_mode"]
    assert len(set(cat.slot_tags)) == 63
