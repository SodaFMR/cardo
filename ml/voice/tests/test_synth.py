"""Pure-logic tests for synth.py (no models, no network)."""
from collections import Counter

import numpy as np

from cardo_voice import synth as S


def fake_voices() -> dict[str, S.Voice]:
    v = {}
    for vid, langs, n in [("piper/en_multi", ("en",), 40), ("kokoro/af_bella", ("en",), 1), ("kokoro/af_heart", ("en",), 1),
                          ("piper/en_GB-alba-medium", ("en",), 1), ("piper/es_a", ("es",), 2), ("kokoro/em_alex", ("es",), 1),
                          ("supertonic/v3", ("en", "es"), 10), ("piper/es_ES-davefx-medium", ("es",), 1),
                          ("kokoro/ef_dora", ("es",), 1), ("piper/es_c", ("es",), 1), ("piper/es_d", ("es",), 1)]:
        v[vid] = S.Voice(vid, "piper", vid, langs, tuple(range(n)))
    return v


def test_held_back_is_declared_per_language_and_small():
    en = [h for h in S.HELD_BACK if h in ("kokoro/af_heart", "piper/en_GB-alba-medium", "piper/en_US-joe-medium")]
    es = [h for h in S.HELD_BACK if h not in en]
    assert len(en) <= 3 and len(es) <= 3 and len(en) + len(es) == len(S.HELD_BACK)


def test_held_back_voices_never_become_fixture_speakers():
    v = fake_voices()
    for lang in S.LANGS:
        pairs = S.pairs_for(lang, v)
        assert pairs and not any(S.is_held_back(p.key) for p in pairs)
        assert not {p.voice for p in pairs} & set(S.HELD_BACK)


def test_variants_reach_the_speaker_target_and_stay_in_range():
    v = fake_voices()
    for lang in S.LANGS:
        pairs = S.pairs_for(lang, v)
        spk = S.make_variants(pairs)
        assert len(spk) >= S.MIN_SPEAKERS >= 60
        assert len({s.key for s in spk}) == len(spk)
        assert all(-2 <= s.pitch <= 2 and 0.85 <= s.speed <= 1.2 for s in spk)
        assert len({(s.voice, s.sid) for s in spk}) == len(pairs)   # variants never invent pairs


def test_voice_of_and_speaker_prefix_drop():
    assert S.voice_of("kokoro/af_bella@p+1.0s1.10") == "kokoro/af_bella"
    assert S.voice_of("piper/en_US-libritts_r-medium:123@p-1.5s1.00") == "piper/en_US-libritts_r-medium"
    assert S.is_held_back("kokoro/af_heart@p+0.0s1.00") and not S.is_held_back("kokoro/af_bella@p+0.0s1.00")


def test_hard_negative_language_split():
    assert S.hard_negative_langs("Ricardo") == ("en", "es")
    assert S.hard_negative_langs("Close the car door") == ("en",)
    assert S.hard_negative_langs("Oh no, cardiac arrest") == ("en",)
    assert S.hard_negative_langs("Estoy de acuerdo") == ("es",)
    assert S.hard_negative_langs("Un cuadro muy bonito") == ("es",)
    assert S.hard_negative_langs("Hola Ricardo, ¿cómo estás?") == ("es",)


def test_every_hard_negative_line_gets_20_speakers_per_language():
    spk = S.make_variants(S.pairs_for("es", fake_voices()))
    lines = S.read_lines(S.DATA / "hard_negatives.txt")
    plan = S.plan_hard_negatives("es", spk, lines)
    per_line = Counter(c.text for c in plan)
    assert set(per_line) == {ln for ln in lines if "es" in S.hard_negative_langs(ln)}
    assert all(n == S.HARD_NEG_SPEAKERS for n in per_line.values())
    for line in per_line:
        assert len({c.speaker.key for c in plan if c.text == line}) == S.HARD_NEG_SPEAKERS


def test_positive_plan_covers_speakers_commands_and_wake_phrases():
    spk = S.make_variants(S.pairs_for("es", fake_voices()))
    cmds = S.read_lines(S.DATA / "commands" / "es.txt")
    plan = S.plan_positives("es", spk, cmds, 1600)
    assert len(plan) == 1600 and len({c.id for c in plan}) == 1600
    assert len({c.speaker.key for c in plan}) == len(spk)
    assert {c.wake for c in plan} == {"Cardo", "Oye Cardo", "Hey Cardo"}
    assert len({c.text for c in plan}) == len(cmds)
    assert all(len(c.noises) == 3 and [s for s, _ in c.noises] == list(S.SNRS) for c in plan)
    assert S.plan_positives("es", spk, cmds, 1600) == plan   # deterministic


def test_noise_plan_covers_every_type_at_every_snr():
    seen = {snr: set() for snr in S.SNRS}
    for i in range(len(S.NOISE_TYPES)):
        for snr, t in S.noise_plan(i):
            seen[snr].add(t)
    assert all(v == set(S.NOISE_TYPES) for v in seen.values())


def test_pause_choices_include_zero_and_stay_within_400ms():
    rng = np.random.default_rng(0)
    p = [S.pick_pause_ms(rng) for _ in range(2000)]
    assert 0 in p and max(p) == 400 and set(p) <= set(S.PAUSES_MS)
    assert 0.15 < p.count(0) / len(p) < 0.35


def test_assemble_positive_wake_end_is_exact_with_and_without_pause():
    wake, cmd = np.full(1234, 0.2, np.float32), np.full(4000, 0.1, np.float32)
    floor = np.zeros(S.SR * 40, np.float32)
    for pause in (0, 1600, 6400):
        clip, ws, we, cs = S.assemble_positive(wake, cmd, lead=9000, pause=pause, tail=3000, floor=floor)
        assert (ws, we, cs) == (9000, 9000 + 1234, 9000 + 1234 + pause)
        assert len(clip) == 9000 + 1234 + pause + 4000 + 3000
        assert clip[we - 1] == np.float32(0.2) and clip[we] == (0.1 if pause == 0 else 0.0)
        assert np.all(clip[:ws] == 0)


def test_kokoro_en_phoneme_mapping():
    assert S.kokoro_en_phonemes("kˈɑːɹdoʊ") == "kˈɑɹdO"
    assert S.kokoro_en_phonemes("tˈaɪmɚ") == "tˈIməɹ"
    assert S.kokoro_en_phonemes("ʃˈɛɪ tʃˈɛɹ") == S.kokoro_en_phonemes("ʃˈɛɪ tʃˈɛɹ")  # idempotent on unknowns
    assert "ʧ" in S.kokoro_en_phonemes("tʃ")


def test_chunks_are_one_voice_each_and_names_are_stable():
    v = fake_voices()
    specs = S.plan_all(v, 200)
    chunks = S.chunk_specs(specs)
    assert sum(len(c) for _, c in chunks) == len(specs)
    assert all(len({s.speaker.voice for s in c}) == 1 for _, c in chunks)
    assert [n for n, _ in chunks] == [n for n, _ in S.chunk_specs(S.plan_all(v, 200))]
    assert len({n for n, _ in chunks}) == len(chunks)


def test_word_error_rate():
    assert S.word_error_rate("turn on the flashlight", "Turn on the flashlight.") == 0
    assert S.word_error_rate("a b c d", "a x c") == 0.5
