"""Test sets for the recogniser bench, written to `out/asr/sets/<lang>-<set>.npz`.

    uv run python -m cardo_voice.asr_sets

| set | content |
|---|---|
| `commands` | clean synthesized commands (408 texts per language, many voices) |
| `noisy` | the same clips with background noise at 10 dB |
| `car` | the same clips through a hands-free link: 8 kHz narrow band, mu-law, and car noise at 10 dB |
| `names` | contact and artist names, a third of them from the other language |
| `phone` | MInDS-14 (CC BY 4.0): real people making requests by telephone at 8 kHz. Its reference texts are rough |
| `read` | FLEURS dev (CC BY 4.0): real people reading sentences into a phone or laptop. Latin American Spanish |
"""
from __future__ import annotations

import io
import json
import sys
import tarfile

import numpy as np
import soundfile as sf
from scipy.signal import resample_poly

from . import synth
from .corpora import DL
from .mix import SR, mix
from .models import OUT_DIR

SETS = OUT_DIR / "asr" / "sets"
FIX = OUT_DIR / "fixtures"
FLEURS = {"en": "en_us", "es": "es_419"}
MINDS = {"en": "en-US", "es": "es-ES"}
READ_CLIPS, PHONE_CLIPS = 120, 160


def hands_free(x: np.ndarray) -> np.ndarray:
    """8 kHz telephone band with 8-bit mu-law, back at 16 kHz."""
    y = np.clip(resample_poly(x, 1, 2), -1, 1)
    code = np.rint(np.sign(y) * np.log1p(255 * np.abs(y)) / np.log(256) * 127) / 127
    return resample_poly(np.sign(code) * np.expm1(np.abs(code) * np.log(256)) / 255, 2, 1).astype(np.float32)


def save(name: str, clips: list[np.ndarray], texts: list[str]) -> None:
    SETS.mkdir(parents=True, exist_ok=True)
    pcm = [np.clip(np.rint(np.asarray(c) * 32767), -32768, 32767).astype(np.int16) for c in clips]
    np.savez(SETS / f"{name}.npz", audio=np.concatenate(pcm), ends=np.cumsum([len(c) for c in pcm]),
             texts=json.dumps(texts, ensure_ascii=False))
    print(f"{name}: {len(clips)} clips, {sum(map(len, pcm)) / SR / 60:.1f} min", flush=True)


def load(name: str) -> tuple[list[np.ndarray], list[str]]:
    z = np.load(SETS / f"{name}.npz")
    return [c.astype(np.float32) / 32768 for c in np.split(z["audio"], z["ends"][:-1])], json.loads(str(z["texts"]))


def noise_track(kind: str, rng: np.random.Generator, n: int) -> np.ndarray:
    files = sorted((OUT_DIR / "noise").rglob("*.wav"))
    f = [p for p in files if kind in p.name.lower()] or files
    x, _ = sf.read(f[rng.integers(len(f))], dtype="float32")
    i = rng.integers(max(1, len(x) - n))
    return np.resize(x[i:], n)


def commands(lang: str, rng: np.random.Generator) -> dict:
    rows = [json.loads(x) for x in open(FIX / "negatives.jsonl", encoding="utf-8")]
    rs = [r for r in rows if r["kind"] == "command" and r["lang"] == lang and r["snr"] is None]
    clean = [sf.read(FIX / r["path"], dtype="float32")[0] for r in rs]
    texts = [r["text"] for r in rs]
    kinds = ("cafe", "street", "living", "babble", "tv")
    return {"commands": (clean, texts),
            "noisy": ([mix(c, noise_track(kinds[i % 5], rng, len(c)), 10) for i, c in enumerate(clean)], texts),
            "car": ([hands_free(mix(c, noise_track("car", rng, len(c)), 10)) for c in clean], texts)}


def names(lang: str, rng: np.random.Generator) -> dict:
    tts = synth.Synth(synth.build_voices())
    lines = [x.split("|")[1] for x in synth.read_lines(synth.DATA / "names.txt") if x.startswith(lang + "|")]
    spk = synth.make_variants(synth.pairs_for(lang, tts.voices))
    who = [spk[i] for i in rng.permutation(len(spk))]
    todo = sorted(enumerate((t, k) for t in lines for k in range(4)), key=lambda j: who[j[0] % len(who)].key)
    done = [(i, t, np.pad(synth.set_level(tts.render(who[i % len(who)], t, who[i % len(who)].speed), rng), (SR // 4, SR // 4)))
            for i, (t, _) in todo]
    done.sort(key=lambda d: d[0])
    return {"names": ([x for _, _, x in done], [t for _, t, _ in done])}


def phone(lang: str, rng: np.random.Generator) -> dict:
    import pyarrow.parquet as pq

    recs = pq.read_table(DL / f"minds14-{MINDS[lang]}.parquet").to_pylist()
    clips, said = [], []
    for i in rng.permutation(len(recs)):
        x, sr = sf.read(io.BytesIO(recs[i]["audio"]["bytes"]), dtype="float32")
        if 1.5 <= len(x) / sr <= 10 and len(recs[i]["transcription"].split()) >= 3:
            clips.append(resample_poly(x, SR // sr, 1).astype(np.float32))
            said.append(recs[i]["transcription"])
        if len(clips) == PHONE_CLIPS:
            break
    return {"phone": (clips, said)}


def read(lang: str, rng: np.random.Generator) -> dict:
    table = {c[1]: c[2] for c in (ln.split("\t") for ln in open(DL / f"fleurs-{FLEURS[lang]}-dev.tsv", encoding="utf-8"))}
    clips, said = [], []
    with tarfile.open(DL / f"fleurs-{FLEURS[lang]}-dev.tar.gz") as tf:
        for m in tf:
            key = m.name.rsplit("/", 1)[-1]
            if key in table and len(clips) < READ_CLIPS:
                x, _ = sf.read(io.BytesIO(tf.extractfile(m).read()), dtype="float32")
                if len(x) / SR <= 15:
                    clips.append(x)
                    said.append(table[key])
    return {"read": (clips, said)}


def main(langs: list[str]) -> None:
    for lang in langs:
        for build in (commands, phone, read, names):
            if not (SETS / f"{lang}-{build.__name__}.npz").exists():
                for name, (clips, said) in build(lang, np.random.default_rng(7)).items():
                    save(f"{lang}-{name}", clips, said)


if __name__ == "__main__":
    main(sys.argv[1:] or list(synth.LANGS))
