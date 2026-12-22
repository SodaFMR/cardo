"""Synthesized test audio: wake-word positives, hard negatives, commands, noise banks.

    uv run python -m cardo_voice.synth prepare            # fetch the fixture-only voices
    uv run python -m cardo_voice.synth noise              # babble / TV noise bank (+ DEMAND via corpora)
    uv run python -m cardo_voice.synth clips              # positives + synthesized negatives (+ noisy copies)
    uv run python -m cardo_voice.synth sanity             # render every voice, transcribe with Whisper small
    uv run python -m cardo_voice.synth manifest           # merge shards -> out/fixtures/{positives,negatives}.jsonl, stats.json
    uv run python -m cardo_voice.synth all                # all of the above (corpora are `python -m cardo_voice.corpora`)

Everything is seeded and resumable: a finished chunk of clips leaves a shard in `out/fixtures/shards/` and is
skipped on the next run. CPU only, `--workers` processes (default 6), one TTS model resident per worker.

Phonemes: sherpa-onnx 2.0.1 dropped espeak-ng, so Piper / Kokoro-ES / Kokoro-EN text is phonemized here with
espeak-ng (`phonemizer-fork` + `espeakng-loader`) and handed over as `GenerationConfig.phoneme_codepoints`
in the token set each model's tokens.txt expects. Supertonic takes plain text.

Speakers. A "voice" is a TTS model/voice (`piper/<model>`, `kokoro/<name>`, `supertonic/v3`); a "pair" is
(voice, speaker id); a "speaker" in the manifests is a pair plus a fixed (pitch shift, base speed) variant:
`<voice>[:<sid>]@p<pitch>s<speed>`. Where a language has fewer than `MIN_SPEAKERS` pairs (Spanish), several
variants per pair make up the count; the true number of distinct pairs is recorded in `stats.json`.
`HELD_BACK` voices are never used; drop clips of any other
voice by `speaker` prefix, see `voice_of`.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import math
import re
import unicodedata
from collections import Counter, defaultdict
from dataclasses import dataclass, replace
from pathlib import Path

import numpy as np
import soundfile as sf

from . import corpora, models
from .mix import SR, active_power, brown_noise, mix, pink_noise

PKG = Path(__file__).resolve().parent
DATA = PKG.parent / "data"
OUT = models.OUT_DIR
FIX = OUT / "fixtures"
SHARDS = FIX / "shards"
BANK = OUT / "noise" / "bank"
FIXTURE_VOICES_FILE = PKG / "fixture_voices.json"

SEED = 20261102
LANGS = ("en", "es")
MIN_SPEAKERS = 72            # speaker-variants per language (target is >= 60)
POSITIVES_PER_LANG = 1600    # clean clips per language (target is >= 1500)
HARD_NEG_SPEAKERS = 20       # speakers per hard-negative line (and language)
SNRS = (20, 10, 5)
NOISE_TYPES = ("babble", "tv", "pink", "brown", "cafe", "street", "car", "living", "square")
PAUSES_MS = (0, 50, 100, 150, 200, 250, 300, 350, 400)
CHUNK = 40

# Pre-declared ship pool: the most natural-sounding single-speaker ship candidates per language
# (judged from the voices' model cards and community listening notes, not from this bench). Fixtures never
# use these. If the shipped voice is outside this list, drop that voice's clips.
HELD_BACK = (
    "kokoro/af_heart", "piper/en_GB-alba-medium", "piper/en_US-joe-medium",         # en
    "kokoro/ef_dora", "piper/es_ES-davefx-medium",                                     # es
)

# Kokoro v1.0 (sherpa packaging) speaker ids; names from the model metadata. am_santa(19) is English.
KOKORO_EN = {n: i for i, n in enumerate(
    "af_alloy af_aoede af_bella af_heart af_jessica af_kore af_nicole af_nova af_river af_sarah af_sky "
    "am_adam am_echo am_eric am_fenrir am_liam am_michael am_onyx am_puck am_santa "
    "bf_alice bf_emma bf_isabella bf_lily bm_daniel bm_fable bm_george bm_lewis".split())}
KOKORO_ES = {"ef_dora": 28, "em_alex": 29, "em_santa": 53}
# multi-speaker voices: how many speakers to sample (seeded); None = all. libritts-high shares speakers with
# libritts_r, so it is left out to avoid counting the same people twice.
SAMPLED_SIDS = {"piper/en_US-libritts_r-medium": 40, "piper/en_GB-vctk-medium": 30}
SKIP_VOICES = {"piper/en_US-libritts-high"}
# Voices that failed the intelligibility gate of `synth sanity` (Whisper-small mean WER > SANITY_MAX_WER on four
# short sentences), so their fixtures would mostly test the TTS, not the wake word. Measured 2026-11-02:
# es_MX-ald-medium 0.69. (rhasspy es_ES-mls_9972-low / mls_10246-low, converted for sherpa by hand, scored
# 1.9 and were dropped from the fixture voices before this list existed.)
QUALITY_EXCLUDED = {"piper/es_MX-ald-medium"}
SUPERTONIC = "sherpa-onnx-supertonic-3-tts-int8-2026-05-11"

# (pitch semitones, base speed): spans +-2 semitones and 0.85-1.2
GRID = ((-2.0, 0.85), (-1.5, 1.0), (-1.0, 1.1), (-0.5, 0.9), (0.5, 1.15), (1.0, 0.95),
        (1.5, 1.2), (2.0, 1.05), (0.0, 0.88), (0.0, 1.18), (-2.0, 1.15), (2.0, 0.9))

WAKES = {"en": (("Cardo", 0.5), ("Hey Cardo", 0.5)),
         "es": (("Cardo", 0.55), ("Oye Cardo", 0.35), ("Hey Cardo", 0.10))}

ES_HINTS = set("el la los las un una de del en que yo lo ya se estoy acuerdo hola dile ven hagamos quedamos tengo "
               "dame cuelga ese falta compré llega está es viene vamos oye guardo guardaré mi pared cajón todos "
               "todas cita puntos cuando cargo batería tengo qué cómo".split())


# --------------------------------------------------------------------------- voices and speakers

@dataclass(frozen=True)
class Voice:
    id: str
    engine: str                  # piper | kokoro | supertonic
    model: str                   # directory under out/models
    langs: tuple[str, ...]
    sids: tuple[int, ...]        # speaker ids used for fixtures
    names: tuple[str, ...] = ()  # label per sid (kokoro)
    espeak: str | None = None
    license: str = ""
    ship_candidate: bool = False


@dataclass(frozen=True)
class Speaker:
    voice: str
    sid: int
    lang: str
    label: str                   # voice id, plus ":<sid>" for multi-speaker voices
    pitch: float = 0.0
    speed: float = 1.0

    @property
    def key(self) -> str:
        return f"{self.label}@p{self.pitch:+.1f}s{self.speed:.2f}"


def voice_of(speaker: str) -> str:
    """Voice id of a manifest `speaker` string, e.g. `kokoro/af_bella@p+1.0s1.10` -> `kokoro/af_bella`."""
    return speaker.split("@")[0].split(":")[0]


def is_held_back(speaker: str) -> bool:
    return voice_of(speaker) in HELD_BACK


def _piper_config(model_dir: Path) -> dict:
    return json.loads(next(model_dir.glob("*.onnx.json")).read_text(encoding="utf-8"))


def build_voices(root: Path | None = None) -> dict[str, Voice]:
    """Every fixture-eligible voice (held-back ones included, flagged by HELD_BACK) whose model is on disk."""
    root = root or OUT
    rng = np.random.default_rng(SEED)
    voices: dict[str, Voice] = {}
    ship = {c["name"] for c in models.load_candidates()}
    entries = [c for c in models.load_candidates() if c["kind"] == "tts"]
    entries += json.loads(FIXTURE_VOICES_FILE.read_text(encoding="utf-8"))
    for e in entries:
        name = e["name"]
        mdir = root / "models" / name
        if not (mdir / models.MARKER).exists():
            continue
        if name.startswith("vits-piper-"):
            vid = "piper/" + name.split("piper-", 1)[1]
            cfg = _piper_config(mdir)
            n = cfg["num_speakers"]
            want = SAMPLED_SIDS.get(vid)
            sids = tuple(range(n)) if not want or want >= n else tuple(sorted(int(s) for s in rng.choice(n, want, replace=False)))
            voices[vid] = Voice(vid, "piper", name, (cfg["language"]["family"],), sids, espeak=cfg["espeak"]["voice"],
                                license=e["license"], ship_candidate=name in ship)
        elif name == SUPERTONIC:
            voices["supertonic/v3"] = Voice("supertonic/v3", "supertonic", name, ("en", "es"), tuple(range(10)),
                                            license=e["license"])
        elif name == "kokoro-multi-lang-v1_0":
            for lang, table in (("en", KOKORO_EN), ("es", KOKORO_ES)):
                for vn, sid in table.items():
                    vid = f"kokoro/{vn}"
                    voices[vid] = Voice(vid, "kokoro", name, (lang,), (sid,), names=(vn,),
                                        espeak="en-gb" if vn[:2] in ("bf", "bm") else ("en-us" if lang == "en" else "es"),
                                        license=e["license"], ship_candidate=True)
    return {k: v for k, v in voices.items() if k not in SKIP_VOICES | QUALITY_EXCLUDED}


def pairs_for(lang: str, voices: dict[str, Voice]) -> list[Speaker]:
    """Distinct (voice, sid) pairs usable for fixtures in `lang`, in a stable order; never held-back voices."""
    out = []
    for vid in sorted(voices):
        v = voices[vid]
        if vid in HELD_BACK or lang not in v.langs:
            continue
        for sid in v.sids:
            label = vid if len(v.sids) == 1 else f"{vid}:{sid}"
            out.append(Speaker(vid, sid, lang, label))
    return out


def make_variants(pairs: list[Speaker], min_speakers: int = MIN_SPEAKERS) -> list[Speaker]:
    """Enough (pitch, speed) variants per pair to reach `min_speakers`; ordered variant-major so that any
    run of consecutive speakers covers distinct pairs first."""
    per = max(1, math.ceil(min_speakers / len(pairs)))
    out = []
    for k in range(per):
        for i, p in enumerate(pairs):
            pitch, speed = (0.0, 1.0) if (k == 0 and i % 3 == 0) else GRID[(i * 7 + k * 5 + 1) % len(GRID)]
            out.append(replace(p, pitch=pitch, speed=speed))
    return out


# --------------------------------------------------------------------------- text and planning

def read_lines(path: Path) -> list[str]:
    return [ln.strip() for ln in path.read_text(encoding="utf-8").splitlines() if ln.strip()]


def hard_negative_langs(line: str) -> tuple[str, ...]:
    """Languages a hard-negative line is rendered in: Spanish if it looks Spanish, both for a bare word
    (it is a near-miss in either language), else English."""
    toks = re.findall(r"[a-záéíóúñü]+", line.lower())
    if any(ch in line for ch in "áéíóúñü¿¡") or any(t in ES_HINTS for t in toks) and len(toks) > 1:
        return ("es",)
    return ("en", "es") if len(toks) == 1 or line.lower() == "car door" else ("en",)


def seed_for(*parts: object) -> int:
    return int(hashlib.sha256(":".join(map(str, parts)).encode()).hexdigest()[:12], 16)


def pick_pause_ms(rng: np.random.Generator) -> int:
    """0 ms (run-together) a quarter of the time, else a multiple of 50 ms up to 400."""
    return 0 if rng.random() < 0.25 else int(rng.choice(PAUSES_MS[1:]))


@dataclass(frozen=True)
class ClipSpec:
    id: str
    kind: str                    # positive | hard_negative | command
    lang: str
    speaker: Speaker
    text: str                    # command or hard-negative line (no wake phrase)
    wake: str | None = None
    noises: tuple[tuple[int, str], ...] = ()   # (snr_db, noise type) copies to write besides the clean clip
    index: int = 0


def noise_plan(index: int, snrs: tuple[int, ...] = SNRS) -> tuple[tuple[int, str], ...]:
    return tuple((snr, NOISE_TYPES[(index + 4 * s) % len(NOISE_TYPES)]) for s, snr in enumerate(snrs))


def plan_positives(lang: str, speakers: list[Speaker], commands: list[str], n: int) -> list[ClipSpec]:
    rng = np.random.default_rng(seed_for("positives", lang))
    cmds = [commands[i] for i in rng.permutation(len(commands))]
    spk = [speakers[i] for i in rng.permutation(len(speakers))]
    names, weights = zip(*WAKES[lang])
    return [ClipSpec(f"pos-{lang}-{i:05d}", "positive", lang, spk[i % len(spk)], cmds[i % len(cmds)],
                     wake=str(rng.choice(names, p=weights)), noises=noise_plan(i), index=i) for i in range(n)]


def plan_hard_negatives(lang: str, speakers: list[Speaker], lines: list[str]) -> list[ClipSpec]:
    out, j = [], 0
    for line in lines:
        if lang not in hard_negative_langs(line):
            continue
        start = (j * HARD_NEG_SPEAKERS) % len(speakers)
        for k in range(HARD_NEG_SPEAKERS):
            idx = len(out)
            out.append(ClipSpec(f"hn-{lang}-{idx:05d}", "hard_negative", lang, speakers[(start + k) % len(speakers)], line,
                                noises=noise_plan(idx, SNRS)[idx % 3:idx % 3 + 1], index=idx))
        j += 1
    return out


def plan_commands(lang: str, speakers: list[Speaker], commands: list[str]) -> list[ClipSpec]:
    rng = np.random.default_rng(seed_for("commands", lang))
    spk = [speakers[i] for i in rng.permutation(len(speakers))]
    return [ClipSpec(f"cmd-{lang}-{i:05d}", "command", lang, spk[i % len(spk)], c,
                     noises=noise_plan(i)[i % 3:i % 3 + 1], index=i) for i, c in enumerate(commands)]


def plan_all(voices: dict[str, Voice], n_positives: int = POSITIVES_PER_LANG) -> list[ClipSpec]:
    specs: list[ClipSpec] = []
    for lang in LANGS:
        spk = make_variants(pairs_for(lang, voices))
        specs += plan_positives(lang, spk, read_lines(DATA / "commands" / f"{lang}.txt"), n_positives)
        specs += plan_hard_negatives(lang, spk, read_lines(DATA / "hard_negatives.txt"))
        specs += plan_commands(lang, spk, read_lines(DATA / "commands" / f"{lang}.txt"))
    return specs


def chunk_specs(specs: list[ClipSpec], size: int = CHUNK) -> list[tuple[str, list[ClipSpec]]]:
    """Group by voice (one model load per chunk), `size` clips per chunk; the name hashes the clip ids."""
    by_voice: dict[str, list[ClipSpec]] = defaultdict(list)
    for s in specs:
        by_voice[s.speaker.voice].append(s)
    out = []
    for vid in sorted(by_voice):
        group = sorted(by_voice[vid], key=lambda s: s.id)
        for i in range(0, len(group), size):
            part = group[i:i + size]
            h = hashlib.sha256(",".join(s.id for s in part).encode()).hexdigest()[:8]
            out.append((f"clips-{vid.replace('/', '_')}-{i // size:03d}-{h}", part))
    return out


# --------------------------------------------------------------------------- phonemes

_EN_MAP = (("eɪ", "A"), ("aɪ", "I"), ("oʊ", "O"), ("əʊ", "Q"), ("aʊ", "W"), ("ɔɪ", "Y"), ("tʃ", "ʧ"), ("dʒ", "ʤ"),
           ("ɝː", "ɜɹ"), ("ɝ", "ɜɹ"), ("ɜː", "ɜɹ"), ("ɚ", "əɹ"), ("ː", ""), ("ɐ", "ə"), ("ɫ", "l"), ("ʔ", "t"),
           ("g", "ɡ"), ("r", "ɹ"))


def kokoro_en_phonemes(espeak_ipa: str) -> str:
    """espeak-ng English IPA -> Kokoro/misaki's English set (single-letter diphthongs, no length marks)."""
    ph = unicodedata.normalize("NFC", espeak_ipa)
    for a, b in _EN_MAP:
        ph = ph.replace(a, b)
    return ph


def load_tokens(path: Path) -> dict[str, int]:
    d = {}
    for ln in path.read_text(encoding="utf-8").split("\n"):
        if ln:
            k, v = ln.rsplit(" ", 1)
            d[k] = int(v)
    return d


class Phonemizer:
    def __init__(self) -> None:
        import espeakng_loader
        from phonemizer.backend.espeak.wrapper import EspeakWrapper
        EspeakWrapper.set_library(espeakng_loader.get_library_path())
        EspeakWrapper.set_data_path(espeakng_loader.get_data_path())
        self._backends: dict[str, object] = {}
        self._cache: dict[tuple[str, str], str] = {}
        self.unknown: Counter = Counter()

    def ipa(self, voice: str, text: str) -> str:
        key = (voice, text)
        if key not in self._cache:
            from phonemizer.backend import EspeakBackend
            be = self._backends.get(voice) or self._backends.setdefault(
                voice, EspeakBackend(voice, preserve_punctuation=True, with_stress=True, language_switch="remove-flags"))
            self._cache[key] = be.phonemize([text])[0].strip()
        return self._cache[key]

    def codepoints(self, voice: str, text: str, tokens: dict[str, int], *, form: str, kokoro_en: bool = False) -> list[list[int]]:
        ph = self.ipa(voice, text)
        ph = kokoro_en_phonemes(ph) if kokoro_en else unicodedata.normalize(form, ph)
        keep = [c for c in ph if c in tokens]
        self.unknown.update(c for c in ph if c not in tokens)
        return [[ord(c) for c in keep]]


# --------------------------------------------------------------------------- rendering

def _resample(x: np.ndarray, sr: int, pitch_st: float) -> np.ndarray:
    """Resample to 16 kHz while raising the pitch by `pitch_st` semitones (and shortening by the same factor)."""
    from scipy.signal import resample
    f = 2.0 ** (pitch_st / 12.0)
    n = max(1, int(round(len(x) * SR / (sr * f))))
    return resample(x, n).astype(np.float32)


def trim_silence(x: np.ndarray, margin: int = 64, rel_db: float = 40.0) -> np.ndarray:
    """Cut leading/trailing frames more than `rel_db` below the loudest 10 ms frame; keep `margin` samples."""
    fr = SR // 100
    n = len(x) // fr
    if n == 0:
        return x
    p = np.mean(x[: n * fr].reshape(n, fr) ** 2, axis=1)
    live = np.flatnonzero(p >= p.max() * 10 ** (-rel_db / 10))
    lo, hi = max(0, live[0] * fr - margin), min(len(x), (live[-1] + 1) * fr + margin)
    y = x[lo:hi].copy()
    k = min(32, len(y) // 2)
    ramp = np.linspace(0, 1, k, dtype=np.float32)
    y[:k] *= ramp
    y[len(y) - k:] *= ramp[::-1]
    return y


class Synth:
    """One TTS model resident at a time (RAM is shared); renders text -> trimmed 16 kHz mono float32."""

    def __init__(self, voices: dict[str, Voice], root: Path | None = None, threads: int = 1) -> None:
        self.voices, self.root, self.threads = voices, root or OUT, threads
        self.ph = Phonemizer()
        self._model: str | None = None
        self._tts = None
        self._tokens: dict[str, int] = {}

    def _load(self, v: Voice) -> None:
        if self._model == v.model:
            return
        import sherpa_onnx as so
        self._tts = None
        d = self.root / "models" / v.model
        if v.engine == "piper":
            cfg = so.OfflineTtsVitsModelConfig(model=str(next(d.glob("*.onnx"))), tokens=str(d / "tokens.txt"),
                                               data_dir=str(d / "espeak-ng-data") if (d / "espeak-ng-data").exists() else "")
            mc = so.OfflineTtsModelConfig(vits=cfg, num_threads=self.threads)
        elif v.engine == "kokoro":
            cfg = so.OfflineTtsKokoroModelConfig(model=str(d / "model.onnx"), voices=str(d / "voices.bin"),
                                                 tokens=str(d / "tokens.txt"), data_dir=str(d / "espeak-ng-data"),
                                                 dict_dir=str(d / "dict"), lang="en-us",
                                                 lexicon=f"{d / 'lexicon-us-en.txt'},{d / 'lexicon-zh.txt'}")
            mc = so.OfflineTtsModelConfig(kokoro=cfg, num_threads=self.threads)
        else:
            cfg = so.OfflineTtsSupertonicModelConfig(
                duration_predictor=str(d / "duration_predictor.int8.onnx"), text_encoder=str(d / "text_encoder.int8.onnx"),
                vector_estimator=str(d / "vector_estimator.int8.onnx"), vocoder=str(d / "vocoder.int8.onnx"),
                tts_json=str(d / "tts.json"), unicode_indexer=str(d / "unicode_indexer.bin"), voice_style=str(d / "voice.bin"))
            mc = so.OfflineTtsModelConfig(supertonic=cfg, num_threads=self.threads)
        self._tts = so.OfflineTts(so.OfflineTtsConfig(model=mc))
        self._tokens = load_tokens(d / "tokens.txt") if v.engine != "supertonic" else {}
        self._model = v.model

    def render(self, spk: Speaker, text: str, speed: float) -> np.ndarray:
        import sherpa_onnx as so
        v = self.voices[spk.voice]
        self._load(v)
        f = 2.0 ** (spk.pitch / 12.0)
        g = so.GenerationConfig()
        g.sid, g.speed = spk.sid, speed / f
        if v.engine == "piper":
            # An English voice can read Spanish phonemes (the wake training set uses this for more speakers).
            espeak = "es" if spk.lang == "es" and "es" not in v.langs else v.espeak
            g.phoneme_codepoints = self.ph.codepoints(espeak, text, self._tokens, form="NFD")
        elif v.engine == "kokoro":
            if spk.lang == "en":
                g.phoneme_codepoints = self.ph.codepoints(v.espeak, text, self._tokens, form="NFC", kokoro_en=True)
            else:
                g.phoneme_codepoints = self.ph.codepoints(v.espeak, text, self._tokens, form="NFC")
        else:
            g.extra = {"lang": spk.lang}
            g.num_steps = 5
        a = self._tts.generate(text, g)
        x = np.asarray(a.samples, dtype=np.float32)
        if len(x) == 0:
            raise RuntimeError(f"no audio for {spk.key}: {text!r}")
        return trim_silence(_resample(x, a.sample_rate, spk.pitch))


# --------------------------------------------------------------------------- assembling clips

def assemble_positive(wake: np.ndarray, cmd: np.ndarray, *, lead: int, pause: int, tail: int,
                      floor: np.ndarray) -> tuple[np.ndarray, int, int, int]:
    """lead (noise floor) + wake + `pause` samples of floor + cmd + tail.
    Returns (clip, wake_start, wake_end, command_start) as sample indices; wake_end is exact."""
    n = lead + len(wake) + pause + len(cmd) + tail
    clip = floor[:n].copy()
    clip[lead:lead + len(wake)] += wake
    cmd_start = lead + len(wake) + pause
    clip[cmd_start:cmd_start + len(cmd)] += cmd
    return clip, lead, lead + len(wake), cmd_start


def assemble_plain(speech: np.ndarray, *, lead: int, tail: int, floor: np.ndarray) -> np.ndarray:
    clip = floor[: lead + len(speech) + tail].copy()
    clip[lead:lead + len(speech)] += speech
    return clip


def noise_floor(n: int, rng: np.random.Generator) -> np.ndarray:
    """Very quiet room tone (-80..-65 dBFS white) so 'silence' is not digital zero."""
    return (rng.standard_normal(n) * 10 ** (rng.uniform(-80, -65) / 20)).astype(np.float32)


def set_level(x: np.ndarray, rng: np.random.Generator) -> np.ndarray:
    """Scale to a random active-speech level of -30..-18 dBFS rms (peak limited to 0.95)."""
    target = 10 ** (rng.uniform(-30, -18) / 20)
    y = x * (target / max(np.sqrt(active_power(x)), 1e-9))
    peak = np.abs(y).max()
    return (y * (0.95 / peak) if peak > 0.95 else y).astype(np.float32)


# --------------------------------------------------------------------------- noise bank

class NoiseBank:
    """Noise sources for mixing. pink/brown are generated; cafe/street/car/living/square are DEMAND wavs;
    babble/tv are synthetic-speech tracks from `BANK`, chosen so they exclude the clip's own voice."""

    def __init__(self) -> None:
        self.demand = {k: sorted((OUT / "noise" / "demand").glob(f"{k}-ch*.wav")) for k in ("cafe", "street", "car", "living", "square")}
        self.tracks: dict[tuple[str, str], list[tuple[Path, set[str]]]] = defaultdict(list)
        for meta in sorted(BANK.glob("*.json")):
            m = json.loads(meta.read_text())
            self.tracks[(m["type"], m["lang"])].append((meta.with_suffix(".wav"), set(m["voices"])))

    def source(self, ntype: str, lang: str, voice: str, n: int, rng: np.random.Generator) -> tuple[np.ndarray, str]:
        if ntype == "pink":
            return pink_noise(n, rng), "pink"
        if ntype == "brown":
            return brown_noise(n, rng), "brown"
        if ntype in self.demand:
            path = self.demand[ntype][int(rng.integers(len(self.demand[ntype])))]
            return self._segment(path, n, rng), path.stem
        ok = [p for p, vs in self.tracks[(ntype, lang)] if voice not in vs]
        if not ok:
            raise RuntimeError(f"no {ntype} track for lang {lang} that excludes {voice}; run `synth noise`")
        path = ok[int(rng.integers(len(ok)))]
        return self._segment(path, n, rng), path.stem

    @staticmethod
    def _segment(path: Path, n: int, rng: np.random.Generator) -> np.ndarray:
        total = sf.info(path).frames
        start = int(rng.integers(total))
        x, _ = sf.read(path, start=start, frames=min(n, total - start), dtype="float32")
        while len(x) < n:  # wrap around
            more, _ = sf.read(path, frames=min(n - len(x), total), dtype="float32")
            x = np.concatenate([x, more])
        return x


def _music_bed(n: int, rng: np.random.Generator) -> np.ndarray:
    """Soft synthetic chords (plucked partials), a stand-in for TV background music."""
    out = np.zeros(n, dtype=np.float64)
    t = 0
    scale = [0, 3, 5, 7, 10, 12, 15]
    while t < n:
        dur = int(rng.uniform(1.2, 2.6) * SR)
        root = 110.0 * 2 ** (rng.choice([0, 3, 5, 7, 10]) / 12)
        tt = np.arange(min(dur, n - t)) / SR
        env = np.exp(-tt * 1.6)
        for iv in rng.choice(scale, 3, replace=False):
            f0 = root * 2 ** (iv / 12)
            out[t:t + len(tt)] += env * sum(np.sin(2 * np.pi * f0 * k * tt) / k for k in (1, 2, 3))
        t += dur
    return (out / (np.abs(out).max() + 1e-9)).astype(np.float32)


def _talker(synth: Synth, spk: Speaker, texts: list[str], seconds: float, rng: np.random.Generator,
            gap: tuple[float, float]) -> np.ndarray:
    n = int(seconds * SR)
    out = np.zeros(n, dtype=np.float32)
    t = int(rng.uniform(0, 1.5) * SR)
    while t < n:
        seg = synth.render(spk, texts[int(rng.integers(len(texts)))], float(rng.uniform(0.9, 1.15)))
        out[t:t + len(seg)] += seg[: n - t]
        t += len(seg) + int(rng.uniform(*gap) * SR)
    return out / (np.sqrt(np.mean(out ** 2)) + 1e-9)


def build_track(job: tuple[str, str, int, int]) -> str:
    """One babble / TV track (job = (type, lang, index, n_talkers)). Voices are distinct within a track."""
    ntype, lang, idx, talkers = job
    name = f"{ntype}-{lang}-{idx:02d}"
    if (BANK / f"{name}.json").exists():
        return name
    from scipy.signal import butter, sosfilt
    voices = build_voices()
    rng = np.random.default_rng(seed_for("bank", name))
    pairs = pairs_for(lang, voices)
    by_voice: dict[str, list[Speaker]] = defaultdict(list)
    for p in pairs:
        by_voice[p.voice].append(p)
    if ntype == "tv":  # round-robin: every voice is absent from some track, so every clip can find one without it
        ordered = sorted(by_voice)
        vids = [ordered[(talkers * idx + k) % len(ordered)] for k in range(talkers)]
    else:
        vids = [str(v) for v in rng.permutation(sorted(by_voice))[:talkers]]
    texts = read_lines(DATA / "commands" / f"{lang}.txt") + [t for t in read_lines(DATA / "hard_negatives.txt")
                                                             if lang in hard_negative_langs(t)]
    synth = Synth(voices)
    secs = 40.0 if ntype == "babble" else 60.0
    gap = (0.1, 1.2) if ntype == "babble" else (0.3, 1.5)
    tracks = []
    for vid in vids:
        spk = by_voice[vid][int(rng.integers(len(by_voice[vid])))]
        spk = replace(spk, pitch=float(rng.uniform(-2, 2)))
        tracks.append(_talker(synth, spk, texts, secs, rng, gap))
    x = np.sum(tracks, axis=0)
    if ntype == "tv":
        x = sosfilt(butter(4, [250, 5500], btype="band", fs=SR, output="sos"), x)
        x = x / (np.abs(x).max() + 1e-9)
        x = np.tanh(2.0 * x) * 0.6 + 0.35 * _music_bed(len(x), rng) * 0.6
    x = (x / (np.abs(x).max() + 1e-9) * 0.5).astype(np.float32)
    BANK.mkdir(parents=True, exist_ok=True)
    corpora.write_wav(BANK / f"{name}.wav", x)
    (BANK / f"{name}.json").write_text(json.dumps({"type": ntype, "lang": lang, "voices": vids, "seconds": secs}))
    print(f"noise track {name}: voices {vids}", flush=True)
    return name


# --------------------------------------------------------------------------- generation

def _paths(spec: ClipSpec, snr: int | None) -> tuple[str, str]:
    base = f"positives/{spec.lang}" if spec.kind == "positive" else f"negatives/synth/{spec.kind}/{spec.lang}"
    sub = "clean" if snr is None else f"snr{snr}"
    cid = spec.id if snr is None else f"{spec.id}-snr{snr}"
    return cid, f"{base}/{sub}/{cid}.wav"


def render_clip(synth: Synth, bank: NoiseBank, spec: ClipSpec) -> list[dict]:
    rng = np.random.default_rng(seed_for("clip", spec.id))
    spk = spec.speaker
    speed = float(np.clip(spk.speed * rng.uniform(0.97, 1.03), 0.85, 1.2))
    floor = noise_floor(SR * 40, rng)
    lead = int(rng.uniform(0.5, 1.5) * SR) if spec.kind == "positive" else int(rng.uniform(0.4, 0.9) * SR)
    tail = int(rng.uniform(0.4, 0.8) * SR)
    info: dict = {"kind": spec.kind, "voice": voice_of(spk.key), "pitch_st": spk.pitch, "speed": round(speed, 3)}
    if spec.kind == "positive":
        wake = synth.render(spk, spec.wake, speed)
        cmd = synth.render(spk, spec.text, speed)
        pause_ms = pick_pause_ms(rng)
        both = set_level(np.concatenate([wake, cmd]), rng)  # one gain for the whole utterance
        wake, cmd = both[:len(wake)], both[len(wake):]
        clip, ws, we, cs = assemble_positive(wake, cmd, lead=lead, pause=int(pause_ms * SR / 1000), tail=tail, floor=floor)
        text = f"{spec.wake}, {spec.text}"
        info.update(wake_text=spec.wake, pause_ms=pause_ms, wake_start_s=ws / SR, command_start_s=cs / SR)
        wake_end = we / SR
    else:
        speech = set_level(synth.render(spk, spec.text, speed), rng)
        clip, text, wake_end = assemble_plain(speech, lead=lead, tail=tail, floor=floor), spec.text, None
    clip = np.clip(clip, -1, 1).astype(np.float32)
    rows = []
    for snr in (None,) + tuple(s for s, _ in spec.noises):
        if snr is None:
            audio, noise_name, ntype = clip, None, None
        else:
            ntype = dict(spec.noises)[snr]
            seg, noise_name = bank.source(ntype, spec.lang, voice_of(spk.key), len(clip), rng)
            audio = mix(clip, seg, float(snr))
        cid, rel = _paths(spec, snr)
        dest = FIX / rel
        corpora.write_wav(dest, audio)
        rows.append({"path": rel, "text": text, "lang": spec.lang, "speaker": spk.key, "snr": snr, "wake_end_s": wake_end,
                     "id": cid, "base_id": spec.id, "noise": noise_name, "noise_type": ntype,
                     "duration_s": round(len(audio) / SR, 3), **info})
    return rows


def run_chunk(job: tuple[str, list[ClipSpec]]) -> tuple[str, int, list[str]]:
    name, specs = job
    shard = SHARDS / f"{name}.jsonl"
    if shard.exists():
        return name, 0, []
    synth, bank = Synth(build_voices()), NoiseBank()
    rows = []
    for s in specs:
        rows += render_clip(synth, bank, s)
    corpora._write_shard(name, rows)
    return name, len(specs), [f"{c!r}:{n}" for c, n in synth.ph.unknown.most_common(5)]


def _pool(workers: int):
    import multiprocessing as mp
    return mp.get_context("spawn").Pool(workers, maxtasksperchild=8)


def cmd_prepare(_: argparse.Namespace) -> None:
    fixtures = json.loads(FIXTURE_VOICES_FILE.read_text(encoding="utf-8"))
    for e in fixtures:
        print(e["name"], "->", models.fetch(e["name"], candidates=fixtures), flush=True)
    models.fetch("kokoro-multi-lang-v1_0")
    models.fetch("sherpa-onnx-whisper-small")


def cmd_noise(a: argparse.Namespace) -> None:
    corpora.fetch_demand()
    jobs = [("babble", lang, i, 5 if lang == "en" else 4) for lang in LANGS for i in range(8)]
    jobs += [("tv", lang, i, 2) for lang in LANGS for i in range(4)]
    with _pool(a.workers) as p:
        for name in p.imap_unordered(build_track, jobs):
            pass


def cmd_clips(a: argparse.Namespace) -> None:
    voices = build_voices()
    specs = plan_all(voices, a.n_positives)
    jobs = chunk_specs(specs)
    todo = [j for j in jobs if not (SHARDS / f"{j[0]}.jsonl").exists()]
    print(f"{len(specs)} clips in {len(jobs)} chunks, {len(todo)} to do", flush=True)
    done = 0
    with _pool(a.workers) as p:
        for name, n, unk in p.imap_unordered(run_chunk, todo):
            done += 1
            print(f"[{done}/{len(todo)}] {name} {n} clips" + (f" unknown phonemes {unk}" if unk else ""), flush=True)


def cmd_manifest(a: argparse.Namespace) -> None:
    voices = build_voices()
    specs = plan_all(voices, a.n_positives)
    pos, neg = [], []
    for name, _ in chunk_specs(specs):
        shard = SHARDS / f"{name}.jsonl"
        if not shard.exists():
            raise SystemExit(f"missing shard {shard.name}: run `synth clips`")
        for ln in shard.read_text(encoding="utf-8").splitlines():
            r = json.loads(ln)
            (pos if r["kind"] == "positive" else neg).append(r)
    for shard in sorted(SHARDS.glob("corpus-*.jsonl")):
        neg += [json.loads(ln) for ln in shard.read_text(encoding="utf-8").splitlines()]
    pos.sort(key=lambda r: r["id"] if "id" in r else r["path"])
    neg.sort(key=lambda r: r["path"])
    for fname, rows in (("positives.jsonl", pos), ("negatives.jsonl", neg)):
        (FIX / fname).write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in rows), encoding="utf-8")
    stats = compute_stats(pos, neg, voices)
    (FIX / "stats.json").write_text(json.dumps(stats, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps(stats, indent=2, ensure_ascii=False))


def compute_stats(pos: list[dict], neg: list[dict], voices: dict[str, Voice]) -> dict:
    def counts(rows):
        c: dict = defaultdict(lambda: defaultdict(int))
        for r in rows:
            c[f"{r['lang']}/{r['kind']}"][f"snr{r['snr']}" if r["snr"] is not None else "clean"] += 1
        return {k: dict(v) for k, v in sorted(c.items())}

    def speakers(rows, lang):
        sp = {r["speaker"] for r in rows if r["lang"] == lang and r["kind"] != "corpus"}
        return {"speaker_variants": len(sp), "voice_sid_pairs": len({s.split("@")[0] for s in sp}),
                "voices": len({voice_of(s) for s in sp})}

    out = {"held_back": list(HELD_BACK), "positives": counts(pos), "negatives": counts(neg), "speakers": {}, "hours": {}}
    for lang in LANGS:
        out["speakers"][lang] = speakers(pos, lang)
        out["speakers"][lang]["held_back_used"] = sum(is_held_back(r["speaker"]) for r in pos + neg if r["kind"] != "corpus")
        for kind in ("corpus", "hard_negative", "command"):
            rows = [r for r in neg if r["lang"] == lang and r["kind"] == kind and r["snr"] is None]
            out["hours"][f"{lang}/{kind}"] = round(sum(r["duration_s"] for r in rows) / 3600, 3)
        out["speakers"][lang]["corpus_speakers"] = len({r["speaker"] for r in neg if r["lang"] == lang and r["kind"] == "corpus"})
    out["negatives_hours_total"] = round(sum(v for k, v in out["hours"].items() if "positive" not in k), 3)
    out["positive_hours_clean"] = round(sum(r["duration_s"] for r in pos if r["snr"] is None) / 3600, 3)
    out["voice_licenses"] = {k: v.license for k, v in sorted(voices.items()) if k not in HELD_BACK}
    return out


SANITY_TEXTS = {"en": ("turn on the flashlight", "what time is it now", "open the calendar", "call my mother"),
                "es": ("enciende la linterna", "qué hora es ahora", "abre el calendario", "llama a mi madre")}
SANITY_MAX_WER = 0.6


def word_error_rate(ref: str, hyp: str) -> float:
    norm = lambda t: re.sub(r"[^\w\s]", "", t.lower()).split()
    r, h = norm(ref), norm(hyp)
    d = list(range(len(h) + 1))
    for i, rw in enumerate(r, 1):
        prev, d[0] = d[0], i
        for j, hw in enumerate(h, 1):
            prev, d[j] = d[j], min(d[j] + 1, d[j - 1] + 1, prev + (rw != hw))
    return d[len(h)] / max(len(r), 1)


def cmd_sanity(a: argparse.Namespace) -> None:
    """Render four sentences per language with every voice (first and last fixture sid, held-back ones included)
    and transcribe them with Whisper small: proves the phonemes reach each model in the token set it expects,
    and flags voices too unintelligible for fixtures (mean WER > SANITY_MAX_WER). Writes voice_sanity.json."""
    import sherpa_onnx as so
    voices = build_voices()
    wd = models.fetch("sherpa-onnx-whisper-small")
    synth = Synth(voices)
    rec = {lang: so.OfflineRecognizer.from_whisper(encoder=str(wd / "small-encoder.int8.onnx"), decoder=str(wd / "small-decoder.int8.onnx"),
                                                   tokens=str(wd / "small-tokens.txt"), language=lang, num_threads=4) for lang in LANGS}
    worst: dict[str, float] = {}
    for vid in sorted(voices):
        v = voices[vid]
        for lang in v.langs:
            for sid in sorted({v.sids[0], v.sids[-1]}):
                spk = Speaker(vid, sid, lang, vid if len(v.sids) == 1 else f"{vid}:{sid}")
                wers, hyps = [], []
                for text in SANITY_TEXTS[lang]:
                    x = synth.render(spk, text, 1.0)
                    st = rec[lang].create_stream()
                    st.accept_waveform(SR, x)
                    rec[lang].decode_stream(st)
                    wers.append(word_error_rate(text, st.result.text))
                    hyps.append(st.result.text.strip())
                worst[f"{spk.label}/{lang}"] = float(np.mean(wers))
                print(f"{'HELD ' if vid in HELD_BACK else '     '}{spk.label:42} {lang} wer={np.mean(wers):.2f} {hyps}", flush=True)
    (FIX).mkdir(parents=True, exist_ok=True)
    (FIX / "voice_sanity.json").write_text(json.dumps({"asr": "sherpa-onnx-whisper-small int8", "mean_wer": worst}, indent=1))
    bad = {k: round(w, 2) for k, w in worst.items() if w > SANITY_MAX_WER}
    print(f"voices with mean WER > {SANITY_MAX_WER}: {bad or 'none'}")


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description="Synthesized fixture audio")
    ap.add_argument("command", choices=["prepare", "noise", "clips", "manifest", "sanity", "all"])
    ap.add_argument("--workers", type=int, default=6)
    ap.add_argument("--n-positives", type=int, default=POSITIVES_PER_LANG, help="clean positive clips per language")
    a = ap.parse_args(argv)
    for step in (["prepare", "noise", "clips", "manifest"] if a.command == "all" else [a.command]):
        {"prepare": cmd_prepare, "noise": cmd_noise, "clips": cmd_clips, "manifest": cmd_manifest, "sanity": cmd_sanity}[step](a)


if __name__ == "__main__":
    main()
