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


def main(langs: list[str]) -> None:
    rng = np.random.default_rng(7)
    rows = [json.loads(x) for x in open(FIX / "negatives.jsonl", encoding="utf-8")]
    tts = synth.Synth(synth.build_voices())
    for lang in langs:
        rs = [r for r in rows if r["kind"] == "command" and r["lang"] == lang and r["snr"] is None]
        clean = [sf.read(FIX / r["path"], dtype="float32")[0] for r in rs]
        texts = [r["text"] for r in rs]
        save(f"{lang}-commands", clean, texts)
        kinds = ("cafe", "street", "living", "babble", "tv")
        save(f"{lang}-noisy", [mix(c, noise_track(kinds[i % 5], rng, len(c)), 10) for i, c in enumerate(clean)], texts)
        save(f"{lang}-car", [hands_free(mix(c, noise_track("car", rng, len(c)), 10)) for c in clean], texts)

        lines = [x.split("|")[1] for x in synth.read_lines(synth.DATA / "names.txt") if x.startswith(lang + "|")]
        spk = synth.make_variants(synth.pairs_for(lang, tts.voices))
        who = [spk[i] for i in rng.permutation(len(spk))]
        clips, said = [], []
        for i, (t, k) in enumerate((t, k) for t in lines for k in range(4)):
            x = tts.render(who[i % len(who)], t, who[i % len(who)].speed)
            clips.append(np.pad(synth.set_level(x, rng), (SR // 4, SR // 4)))
            said.append(t)
        save(f"{lang}-names", clips, said)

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
        save(f"{lang}-phone", clips, said)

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
        save(f"{lang}-read", clips, said)


if __name__ == "__main__":
    main(sys.argv[1:] or list(synth.LANGS))
