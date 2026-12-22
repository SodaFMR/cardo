"""Synthetic speech for the dedicated wake models: phrases, the bare word and near misses, from many speakers.

    uv run python -m cardo_voice.wake_data --part 0/7        # one of seven independent parts, resumable

Two sets are rendered:

* `train`: Pocket TTS speaking with 228 donated voices (CC0, donated for voice cloning) and 106 VCTK voices (CC BY 4.0). English adds
  the Piper LibriTTS-R and VCTK speakers that `synth.py` does not use. Spanish adds nine Piper voices of Spanish, Basque, Italian,
  Portuguese and Romanian in 24 pitches and speeds (`foreign.py`), Kokoro voices that read Spanish phonemes and a few English voices
  as strong accents.
* `heldout`: whole sentences ("Hey Cardo, set a timer") spoken in one breath by the test speakers of `synth.py`, whose
  synthesizers (Kokoro, Supertonic, ...) are mostly absent from training.

A synthetic voice can say the phrase wrong, so `wake_audit.py` has the recogniser listen to every phrase, and `wake_embed.py` leaves
out the ones it does not understand.

Each voice becomes one `out/wake/speech/<set>-<lang>-<voice>.npz` with `audio` (int16, 16 kHz, clips joined), `ends`
(offset after each clip) and `meta` (JSON: kind, text). Kinds: `phrase`, `phrase_cmd`, `bare`, `bare_cmd`, `near`.
"""
from __future__ import annotations

import argparse
import json
from dataclasses import replace
from pathlib import Path

import numpy as np
import soundfile as sf

from . import synth
from .foreign import adapt
from .mix import SR
from .models import OUT_DIR
from .piper import Piper
from .pocket import PocketTts
from .spanish_phonemes import phonemes

DATA = synth.DATA
SPEECH = OUT_DIR / "wake" / "speech"
VOICES = OUT_DIR / "voices"
PHRASE = {"en": "Hey Cardo", "es": "Oye Cardo"}
PHRASE_SPELLINGS = {
    "en": ["Hey Cardo", "Hey Cardo!", "Hey, Cardo.", "Hey Cardo?", "Hey Cardo..."],
    "es": ["Oye Cardo", "¡Oye Cardo!", "Oye, Cardo.", "¿Oye Cardo?", "Oye Cardo..."],
}
ACCENTED = "Jei Cardo"
BARE_SPELLINGS = ["Cardo", "Cardo!", "Cardo?"]
POCKET = {"en": "pocket-english_2026-10", "es": "pocket-spanish"}
THREADS = 3
LIBRITTS = "piper/en_US-libritts_r-medium"
VCTK = "piper/en_GB-vctk-medium"
LATIN = ("es_ES-davefx", "es_MX-ald", "eu_ES-antton", "eu_ES-maider", "it_IT-paola", "it_IT-serena", "pt_BR-cadu", "pt_BR-edresson",
         "ro_RO-mihai")
COUNTS = {  # clips per voice: phrase, phrase + command, bare, bare + command, near misses
    "pocket": (4, 4, 2, 2, 4), "latin": (4, 3, 2, 2, 4), "accent": (2, 2, 1, 1, 3),
    "piper": (3, 2, 1, 1, 4), "kokoro": (10, 8, 3, 3, 12), "heldout": (0, 1, 0, 0, 0), "names": (0, 0, 0, 0, 8),
}


def script(lang: str, engine: str, rng: np.random.Generator) -> list[tuple[str, str]]:
    """(kind, text) pairs for one voice."""
    commands = [c for c in synth.read_lines(DATA / "commands" / f"{lang}.txt") if len(c.split()) <= 6]
    near = synth.read_lines(DATA / "wake" / f"{'names' if engine == 'names' else 'near'}_{lang}.txt")
    pick = lambda xs, n: [xs[i] for i in rng.choice(len(xs), n, replace=n > len(xs))]  # noqa: E731
    lower = lambda c: c[0].lower() + c[1:]  # noqa: E731
    phrase, phrase_cmd, bare, bare_cmd, misses = COUNTS[engine]
    return ([("phrase", t) for t in pick(PHRASE_SPELLINGS[lang], phrase)]
            + [("phrase_cmd", f"{PHRASE[lang]}, {lower(c)}") for c in pick(commands, phrase_cmd)]
            + [("bare", t) for t in pick(BARE_SPELLINGS, bare)]
            + [("bare_cmd", f"Cardo, {lower(c)}") for c in pick(commands, bare_cmd)]
            + [("near", t) for t in pick(near, misses)])


def save(path: Path, clips: list[np.ndarray], meta: list[dict]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    audio = np.concatenate([np.clip(np.rint(c * 32767), -32768, 32767).astype(np.int16) for c in clips])
    tmp = path.with_suffix(".tmp.npz")
    np.savez(tmp, audio=audio, ends=np.cumsum([len(c) for c in clips]), meta=json.dumps(meta, ensure_ascii=False))
    tmp.rename(path)


def jobs() -> list[tuple[str, str, str, synth.Speaker | Path]]:
    """(output name, engine, language, speaker or reference recording), interleaved so parts are balanced."""
    voices = synth.build_voices()
    out = []
    for lang in synth.LANGS:
        for wav in sorted(VOICES.glob("*/*.wav")):
            out.append((f"train-{lang}-pocket_{wav.parent.name}_{wav.stem}", "pocket", lang, wav))
        for vid, total in ((LIBRITTS, 904), (VCTK, 109)):
            for sid in sorted(set(range(total)) - set(voices[vid].sids)):
                if lang == "en":
                    out.append((f"train-en-{vid.split('-')[1]}_{sid}", "piper", lang, synth.Speaker(vid, sid, lang, f"{vid}:{sid}")))
                elif vid == LIBRITTS and sid % 8 == 0:
                    out.append((f"train-es-accent_{sid}", "accent", lang, synth.Speaker("vits-piper-en_US-libritts_r-medium", sid, lang, "")))
        for i, s in enumerate(synth.make_variants(synth.pairs_for(lang, voices), 240)):
            out.append((f"heldout-{lang}-{i:03d}_{s.key.replace('/', '_').replace(':', '_')}", "heldout", lang, s))
    for name, sid in {**synth.KOKORO_EN, "ef_dora": 28, **{f"other{k}": k for k in range(31, 53)}}.items():  # 29 and 30 are test voices
        voice = f"kokoro/{name}" if sid <= 28 else "kokoro/ef_dora"
        out.append((f"train-es-kokoro_{name}", "kokoro", "es", synth.Speaker(voice, sid, "es", name)))
    for k in range(24):
        pitch, speed = synth.GRID[k % len(synth.GRID)]
        for name in LATIN:
            out.append((f"train-es-latin_{name}_{k}", "latin", "es", synth.Speaker(f"hf-piper-{name}-medium", 0, "es", name, pitch, speed)))
    # The names that sound most like the phrase, from every voice that is quick to render.
    out += [(name.replace(f"-{lang}-", f"-{lang}-names_"), "names", lang, who) for name, engine, lang, who in out
            if engine in ("latin", "kokoro", "piper")]
    return out


def reference(path: Path) -> np.ndarray:
    from scipy.signal import resample_poly

    audio, rate = sf.read(path, dtype="float32")
    audio = audio if audio.ndim == 1 else audio.mean(axis=1)
    g = np.gcd(rate, 24000)
    return resample_poly(audio, 24000 // g, rate // g).astype(np.float32)[: 24000 * 10]


def run(part: int, parts: int, engines: list[str], langs: list[str]) -> None:
    todo = [j for i, j in enumerate(jobs())
            if i % parts == part and j[1] in engines and j[2] in langs and not (SPEECH / f"{j[0]}.npz").exists()]
    todo.sort(key=lambda j: (j[1], j[2], getattr(j[3], "voice", "")))          # one model at a time
    voices = synth.build_voices()
    classic, pocket, pocket_lang = synth.Synth(voices, threads=THREADS), None, None
    piper, folder = None, None
    for n, (name, engine, lang, who) in enumerate(todo, 1):
        rng = np.random.default_rng(synth.seed_for("wake", name))
        lines = script(lang, engine, rng)
        if engine == "pocket":
            if pocket_lang != lang:
                pocket, pocket_lang = PocketTts(OUT_DIR / "models" / POCKET[lang], threads=THREADS, seed=part), lang
            state = pocket.voice(reference(who))
            clips = [synth.trim_silence(synth._resample(pocket.say(text, state), pocket.sample_rate, 0.0)) for _, text in lines]
        elif who.voice.startswith(("hf-piper", "vits-piper")):
            if folder != who.voice:
                piper, folder = Piper(OUT_DIR / "models" / who.voice, who.sid, THREADS, whole=True), who.voice
            if piper.sid:
                piper.sid = {"sid": np.array([who.sid], np.int64)}
            clips = []
            for _, text in lines:
                said = adapt(phonemes(text), piper.about["espeak"]["voice"], rng)
                x = piper.say(said, who.speed * rng.uniform(0.9, 1.1) / 2 ** (who.pitch / 12))
                clips.append(synth.trim_silence(synth._resample(x, piper.rate, who.pitch)))
        else:
            speed = lambda: who.speed * rng.uniform(0.9, 1.1)  # noqa: E731
            clips = [classic.render(who, text, speed()) for _, text in lines]
            if engine == "piper" and lang == "en":  # a Spanish speaker saying the English phrase
                clips.append(classic.render(replace(who, lang="es"), ACCENTED, speed()))
                lines.append(("phrase", ACCENTED))
        keep = [(c, {"kind": k, "text": t}) for c, (k, t) in zip(clips, lines) if len(c) >= SR // 5]
        if keep:
            save(SPEECH / f"{name}.npz", [c for c, _ in keep], [m for _, m in keep])
        if n % 50 == 0:
            print(f"part {part}: {n}/{len(todo)}", flush=True)
    print(f"part {part}: done, {len(todo)} voices", flush=True)


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--part", default="0/1")
    ap.add_argument("--engines", nargs="+", default=list(COUNTS))
    ap.add_argument("--lang", nargs="+", default=list(PHRASE), choices=list(PHRASE))
    args = ap.parse_args()
    run(*map(int, args.part.split("/")), args.engines, args.lang)
