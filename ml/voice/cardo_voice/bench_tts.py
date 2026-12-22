"""Speech synthesis bench: naturalness, intelligibility, accent and speed of the candidate voices.

    uv run python -m cardo_voice.bench_tts render --lang es --system pocket-lola
    uv run python -m cardo_voice.bench_tts mos --lang es --utmos <SpeechMOS checkout> --weights <utmos22_strong.pt>
    uv run python -m cardo_voice.bench_tts wer --lang es
    uv run python -m cardo_voice.bench_tts table

`render` speaks `data/tts_<lang>.txt` (numbers already written as words) with one thread and stores the audio with two
times per sentence: until the first piece of audio and until the end. Both are processor time, which other work on the
machine changes little. `mos` predicts a mean opinion score with UTMOS22 (MIT), a model trained on listening tests, mostly English
and Mandarin, so its Spanish values only rank voices. `wer` transcribes the audio with two recognisers and keeps the lower error.
"""
from __future__ import annotations

import argparse
import json
import sys
import time
from collections.abc import Callable, Iterator
from pathlib import Path

import numpy as np
import soundfile as sf
from scipy.signal import resample_poly

from . import synth
from .bench_asr import Recogniser, score
from .mix import SR
from .models import OUT_DIR

OUT = OUT_DIR / "tts"
M = OUT_DIR / "models"
REFS = OUT_DIR / "voices"
POCKET = {"en": "pocket-english_2026-10", "es": "pocket-spanish"}
SPAIN = "tts-refs/davefx.mp3"
SYSTEMS: dict[str, dict[str, tuple[str, object]]] = {
    "en": {
        **{f"pocket-{v}": ("pocket", f"tts-refs/en-{v}.safetensors")
           for v in ("alba", "cosette", "fantine", "marius", "anna", "jane", "vera", "eve", "george", "michael", "estelle")},
        "kokoro-af_heart": ("sherpa", ("kokoro/af_heart", 3)),
        "kokoro-af_bella": ("sherpa", ("kokoro/af_bella", 2)),
        "piper-alba": ("sherpa", ("piper/en_GB-alba-medium", 0)),
        "piper-joe": ("sherpa", ("piper/en_US-joe-medium", 0)),
        "piper-libritts_r": ("sherpa", ("piper/en_US-libritts_r-medium", 10)),
        "matcha-ljspeech": ("matcha", None),
        "kitten-mini": ("kitten", 1),
        "supertonic-3": ("sherpa", ("supertonic/v3", 5)),
    },
    "es": {
        "pocket-davefx": ("pocket", SPAIN),
        "pocket-enrique": ("pocket", "donation/Enrique_(Spanish).wav"),
        "pocket-andrea": ("pocket", "donation/Andrea_(Spanish).wav"),
        "pocket-andrea2": ("pocket", "donation/Andrea.wav"),
        "pocket-manahen": ("pocket", "donation/Manahen.wav"),
        "piper-davefx": ("sherpa", ("piper/es_ES-davefx-medium", 0)),
        "piper-sharvard-m": ("sherpa", ("piper/es_ES-sharvard-medium", 0)),
        "piper-sharvard-f": ("sherpa", ("piper/es_ES-sharvard-medium", 1)),
        "piper2-davefx": ("piper", ("hf-piper-es_ES-davefx-medium", 0)),
        "piper2-carlfm": ("piper", ("hf-piper-es_ES-carlfm-medium", 0)),
        "piper2-sharvard-m": ("piper", ("hf-piper-es_ES-sharvard-medium", 0)),
        "piper2-sharvard-f": ("piper", ("hf-piper-es_ES-sharvard-medium", 1)),
        "kokoro-ef_dora": ("sherpa", ("kokoro/ef_dora", 28)),
        "supertonic-3": ("sherpa", ("supertonic/v3", 5)),
    },
}
JUDGES = {"en": ("parakeet-110m-en", "whisper-base"), "es": ("fastconformer-es", "kroko-es")}


def reference(path: Path) -> np.ndarray:
    x, rate = sf.read(path, dtype="float32")
    x = x if x.ndim == 1 else x.mean(axis=1)
    g = np.gcd(rate, 24000)
    return resample_poly(x, 24000 // g, rate // g).astype(np.float32)[: 24000 * 10]


def engine(kind: str, arg, lang: str) -> tuple[int, Callable[[str], Iterator[np.ndarray]]]:
    """(sample rate, function that yields the audio of a sentence in pieces)."""
    if kind == "pocket":
        from .pocket import PocketTts

        tts = PocketTts(M / POCKET[lang], threads=1, seed=1)
        published = arg.endswith(".safetensors")
        voice = tts.stored_voice(REFS / arg) if published else tts.voice(reference(REFS / arg))
        return tts.sample_rate, lambda text: tts.stream(text, voice)
    if kind == "piper":
        from .piper import Piper
        from .spanish_phonemes import phonemes

        voice = Piper(M / arg[0], arg[1])
        return voice.rate, lambda text: voice.pieces(voice.plan(phonemes(text)))
    import sherpa_onnx as so

    if kind == "sherpa":
        name, sid = arg
        s = synth.Synth(synth.build_voices(), threads=1)
        who = synth.Speaker(name, sid, lang, name)
        s._load(s.voices[name])
        return SR, lambda text: iter([s.render(who, text, 1.0)])
    if kind == "matcha":
        d = M / "matcha-icefall-en_US-ljspeech"
        c = so.OfflineTtsMatchaModelConfig(acoustic_model=str(d / "model-steps-3.onnx"), vocoder=str(next(M.rglob("vocos-22khz-univ.onnx"))),
                                           tokens=str(d / "tokens.txt"))
        tts = so.OfflineTts(so.OfflineTtsConfig(model=so.OfflineTtsModelConfig(matcha=c, num_threads=1)))
    else:
        d = M / "kitten-mini-en-v0_8"
        c = so.OfflineTtsKittenModelConfig(model=str(d / "model.onnx"), voices=str(d / "voices.bin"), tokens=str(d / "tokens.txt"))
        tts = so.OfflineTts(so.OfflineTtsConfig(model=so.OfflineTtsModelConfig(kitten=c, num_threads=1)))
    phonemes, tokens = synth.Phonemizer(), synth.load_tokens(d / "tokens.txt")

    def say(text: str) -> Iterator[np.ndarray]:
        g = so.GenerationConfig()
        g.sid = arg or 0
        g.phoneme_codepoints = phonemes.codepoints("en-us", text, tokens, form="NFC")
        yield np.asarray(tts.generate(text, g).samples, np.float32)

    return tts.sample_rate, say


def render(lang: str, name: str) -> None:
    kind, arg = SYSTEMS[lang][name]
    rate, say = engine(kind, arg, lang)
    lines = synth.read_lines(synth.DATA / f"tts_{lang}.txt")
    folder = OUT / lang / name
    folder.mkdir(parents=True, exist_ok=True)
    list(say(lines[0]))  # the first run also allocates memory
    times = []
    for i, text in enumerate(lines):
        t0, first, pieces = time.process_time(), None, []
        for piece in say(text):
            first = first or time.process_time() - t0
            pieces.append(piece)
        total = time.process_time() - t0
        x = np.concatenate(pieces)
        times.append((first, total, len(x) / rate))
        sf.write(folder / f"{i:02d}.wav", x, rate, subtype="PCM_16")
    first, total, seconds = np.array(times).T
    out = {"first_ms": 1000 * float(np.median(first)), "first_p90_ms": 1000 * float(np.quantile(first, 0.9)),
           "rtf": float(total.sum() / seconds.sum()), "seconds": float(seconds.sum())}
    (folder / "speed.json").write_text(json.dumps(out))
    print(lang, name, {k: round(v, 3) for k, v in out.items()}, flush=True)


def audio(lang: str, name: str) -> list[np.ndarray]:
    out = []
    for f in sorted((OUT / lang / name).glob("*.wav")):
        x, rate = sf.read(f, dtype="float32")
        g = np.gcd(rate, SR)
        out.append(resample_poly(x, SR // g, rate // g).astype(np.float32) if rate != SR else x)
    return out


def done(lang: str) -> list[str]:
    return [n for n in SYSTEMS[lang] if (OUT / lang / n / "speed.json").exists()]


def mos(lang: str, checkout: str, weights: str) -> None:
    import torch

    sys.path.insert(0, checkout)
    from speechmos.utmos22.strong.model import UTMOS22Strong

    torch.set_num_threads(3)
    net = UTMOS22Strong()
    net.load_state_dict(torch.load(weights, map_location="cpu", weights_only=True))
    net.eval()
    for name in done(lang):
        dest = OUT / lang / name / "mos.json"
        if not dest.exists():
            with torch.inference_mode():
                values = [float(net(torch.from_numpy(x)[None], SR)) for x in audio(lang, name)]
            dest.write_text(json.dumps(values))
            print(lang, name, round(float(np.mean(values)), 2), flush=True)


def wer(lang: str) -> None:
    lines = synth.read_lines(synth.DATA / f"tts_{lang}.txt")
    for judge in JUDGES[lang]:
        rec = None
        for name in done(lang):
            dest = OUT / lang / name / f"wer-{judge}.json"
            if not dest.exists():
                rec = rec or Recogniser(judge, lang, 3)
                hyps = [rec.text(x)[0] for x in audio(lang, name)]
                dest.write_text(json.dumps({**score(lines, hyps, lang), "hyps": hyps}, ensure_ascii=False))
                print(lang, name, judge, round(json.loads(dest.read_text())["wer"], 1), flush=True)


def table() -> None:
    for lang in ("en", "es"):
        print(f"\n| {lang.upper()} voice | UTMOS mean (lowest) | WER % | first audio ms, median (p90) | RTF 1 thread |\n|---|---|---|---|---|")
        for name in done(lang):
            d = OUT / lang / name
            v = json.loads((d / "speed.json").read_text())
            m = json.loads((d / "mos.json").read_text()) if (d / "mos.json").exists() else [float("nan")]
            w = [json.loads(f.read_text())["wer"] for f in d.glob("wer-*.json")] or [float("nan")]
            print(f"| {name} | {np.mean(m):.2f} ({min(m):.2f}) | {min(w):.1f} | {v['first_ms']:.0f} ({v['first_p90_ms']:.0f}) | {v['rtf']:.2f} |")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["render", "mos", "wer", "table"])
    ap.add_argument("--lang", choices=["en", "es"])
    ap.add_argument("--system")
    ap.add_argument("--utmos")
    ap.add_argument("--weights")
    a = ap.parse_args()
    if a.cmd == "render":
        render(a.lang, a.system)
    elif a.cmd == "mos":
        mos(a.lang, a.utmos, a.weights)
    elif a.cmd == "wer":
        wer(a.lang)
    else:
        table()
