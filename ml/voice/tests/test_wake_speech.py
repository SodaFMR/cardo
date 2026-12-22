import json

import numpy as np

from cardo_voice import wake_audit
from cardo_voice.foreign import NEAR, adapt
from cardo_voice.spanish_phonemes import phonemes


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
