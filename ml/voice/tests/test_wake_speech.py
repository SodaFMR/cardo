import json

import numpy as np

from cardo_voice import synth, wake_audit, wake_data, wake_embed
from cardo_voice.foreign import NEAR, adapt
from cardo_voice.spanish_phonemes import phonemes
from cardo_voice.wake_data import DATA


def test_other_voices_only_get_sounds_they_know():
    rng = np.random.default_rng(0)
    said = {adapt(phonemes("Oye Cardo"), "it", rng) for _ in range(40)}
    assert len(said) > 3
    assert not any(c in s for s in said for c in "ʝθβɣx")
    assert adapt(phonemes("Oye"), "es-419", rng)[1:] != ""
    assert set(NEAR) >= {"es", "eu", "it", "pt-br", "ro", "en-us"}


def test_leaves_out_what_was_not_understood(tmp_path, monkeypatch):
    monkeypatch.setattr(wake_audit, "HEARD", tmp_path)
    monkeypatch.setattr(wake_audit, "SPEECH", tmp_path)
    kinds = ["phrase", "phrase_cmd", "bare", "near"]
    np.savez(tmp_path / "train-es-x.npz", meta=json.dumps([{"kind": k, "text": ""} for k in kinds]))
    assert wake_audit.wrong("train-es-x") == set()
    (tmp_path / "train-es-x.json").write_text(json.dumps(["Oye cardo.", "A la mesa pon música", "Carro", None]))
    assert wake_audit.wrong("train-es-x") == {1}


def test_other_people_in_the_background(monkeypatch):
    rng = np.random.default_rng(0)
    bank = (rng.normal(0, 0.05, 40000) * 32767).astype(np.int16)
    room = np.zeros((1, 8000), np.float32)
    room[0, 0] = 1
    monkeypatch.setattr(wake_embed, "noise_bank", lambda: bank)
    monkeypatch.setattr(wake_embed, "talk_bank", lambda: bank)
    monkeypatch.setattr(wake_embed, "rir_bank", lambda: room)
    levels = [np.sqrt((wake_embed.talkers(16000, rng) ** 2).mean()) for _ in range(30)]
    assert min(levels) > 0.02 and max(levels) > 2 * min(levels)


def test_similar_names_are_trained_but_never_the_tested_sentences():
    tested = {line.split("|")[-1].strip().lower() for line in synth.read_lines(DATA / "hard_negatives.txt")}
    for lang in ("en", "es"):
        lines = wake_data.script(lang, "names", np.random.default_rng(0))
        assert {kind for kind, _ in lines} == {"near"}
        assert not {text.lower() for text in synth.read_lines(DATA / "wake" / f"names_{lang}.txt")} & tested
