"""Speaker verification bench: how often the enrolled person is rejected when one stranger in twenty is accepted.

    uv run python -m cardo_voice.bench_speaker clips --lang en            # cut the test audio once
    uv run python -m cardo_voice.bench_speaker run --lang en --model campplus-en
    uv run python -m cardo_voice.bench_speaker table

The trial copies the app. Each speaker enrols with five recordings, which give five 1.2 s cuts (the wake phrase) and five cuts of
about 3 s (phrase and command). A test cut of 1.0 or 1.5 s is compared with the short set and one of 3 s with the long set; the score
is the mean cosine with the five vectors. Enrolment and test come from different chapters when the speaker has two, and
from different utterances always. Speakers: LibriSpeech (English) and Multilingual LibriSpeech (Spanish), real people reading at home.
"""
from __future__ import annotations

import argparse
import io
import json
import time
from collections import defaultdict

import numpy as np
import soundfile as sf

from .asr_sets import noise_track
from .corpora import DL
from .mix import SR, mix
from .models import OUT_DIR

OUT = OUT_DIR / "speaker"
MODELS = {
    "campplus-en": "3dspeaker_speech_campplus_sv_en_voxceleb_16k.onnx",
    "campplus-zh-en": "3dspeaker_speech_campplus_sv_zh_en_16k-common_advanced.onnx",
    "resnet34-lm": "wespeaker_en_voxceleb_resnet34_LM.onnx",
    "campplus-lm": "wespeaker_en_voxceleb_CAM++_LM.onnx",
}
SPEAKERS, ENROL, TESTS = 100, 5, 6
WINDOWS = (1.0, 1.5, 3.0)
NOISES = ("cafe", "street", "car", "living")
FRAME = SR // 40


def voiced(x: np.ndarray) -> np.ndarray:
    """Without the pauses at both ends (frames more than 30 dB under the loudest one), like `trimSilence` in the app."""
    p = 10 * np.log10((x[: len(x) // FRAME * FRAME].reshape(-1, FRAME) ** 2).mean(1) + 1e-12)
    keep = np.flatnonzero(p >= p.max() - 30)
    return x[keep[0] * FRAME:(keep[-1] + 1) * FRAME]


def cut(x: np.ndarray, seconds: float, rng: np.random.Generator) -> np.ndarray:
    """A piece that starts and ends in speech, chosen as the loudest of four random ones to avoid long pauses."""
    n = int(seconds * SR)
    starts = rng.integers(0, len(x) - n + 1, 4)
    return max((x[s:s + n] for s in starts), key=lambda c: np.median(np.abs(c)))


def clips(lang: str) -> None:
    import pyarrow.parquet as pq

    rng = np.random.default_rng(11)
    files = sorted(DL.glob("librispeech_train-*.parquet" if lang == "en" else "mls_spanish_*.parquet"))
    found: dict[str, dict[str, list[np.ndarray]]] = defaultdict(lambda: defaultdict(list))
    for f in files:
        pf = pq.ParquetFile(f)
        for g in range(0, pf.num_row_groups):
            t = pf.read_row_group(g, columns=["speaker_id", "chapter_id", "audio"])
            who, where = t["speaker_id"].to_pylist(), t["chapter_id"].to_pylist()
            for i, (s, c) in enumerate(zip(who, where)):
                if len(found[str(s)][str(c)]) >= 12 or sum(map(len, found[str(s)].values())) >= 36:
                    continue
                x, rate = sf.read(io.BytesIO(t["audio"][i].as_py()["bytes"]), dtype="float32")
                assert rate == SR
                x = voiced(x)
                if len(x) >= 4 * SR:
                    found[str(s)][str(c)].append((x[: 8 * SR] * 32767).astype(np.int16))
    audio, rows = [], []
    chosen = [s for s, c in sorted(found.items()) if sum(map(len, c.values())) >= ENROL + TESTS]
    rng.shuffle(chosen)
    two = 0
    for k, s in enumerate(chosen[:SPEAKERS]):
        chapters = sorted(found[s].values(), key=len, reverse=True)
        if len(chapters) > 1 and len(chapters[1]) >= ENROL:
            enrol, test = chapters[1][:ENROL], chapters[0]
            two += 1
        else:
            pool = [x for c in chapters for x in c]
            enrol, test = pool[:ENROL], pool[ENROL:]
        for x in enrol:
            x = x.astype(np.float32) / 32768
            for kind, seconds in (("short", 1.2), ("long", 3.0)):
                audio.append(cut(x, seconds, rng))
                rows.append((k, kind, seconds, False))
        for i in range(TESTS):
            x = test[i % len(test)].astype(np.float32) / 32768
            for seconds in WINDOWS:
                c = cut(x, seconds, rng)
                audio += [c, mix(c, noise_track(NOISES[(i + k) % 4], rng, len(c)), 10)]
                rows += [(k, "test", seconds, False), (k, "test", seconds, True)]
    OUT.mkdir(parents=True, exist_ok=True)
    np.savez(OUT / f"clips-{lang}.npz", audio=np.concatenate(audio), ends=np.cumsum([len(a) for a in audio]), rows=json.dumps(rows))
    print(f"{lang}: {len(chosen[:SPEAKERS])} speakers, {two} with two chapters, {len(rows)} cuts", flush=True)


def run(lang: str, name: str) -> None:
    import sherpa_onnx as so

    d = np.load(OUT / f"clips-{lang}.npz")
    path = next((OUT_DIR / "models").rglob(MODELS[name]))
    net = so.SpeakerEmbeddingExtractor(so.SpeakerEmbeddingExtractorConfig(model=str(path), num_threads=1))
    out, seconds, t0 = [], 0.0, time.perf_counter()
    for a in np.split(d["audio"], d["ends"][:-1]):
        s = net.create_stream()
        s.accept_waveform(SR, a)
        s.input_finished()
        e = np.asarray(net.compute(s), np.float32)
        out.append(e / np.linalg.norm(e))
        seconds += len(a) / SR
    rtf = (time.perf_counter() - t0) / seconds
    np.savez(OUT / f"emb-{name}-{lang}.npz", emb=np.stack(out), rtf=rtf)
    print(name, lang, f"RTF {rtf:.4f}", flush=True)


def trials(lang: str, name: str) -> dict[tuple[float, bool], tuple[np.ndarray, np.ndarray]]:
    """(own scores, stranger scores) for each window and noise condition."""
    rows = json.loads(str(np.load(OUT / f"clips-{lang}.npz")["rows"]))
    emb = np.load(OUT / f"emb-{name}-{lang}.npz")["emb"]
    n = 1 + max(r[0] for r in rows)
    sets = {k: np.stack([emb[[i for i, r in enumerate(rows) if r[0] == s and r[1] == k]].mean(0) for s in range(n)])
            for k in ("short", "long")}  # the mean of cosines with unit vectors is the product with their mean
    out = {}
    for w in WINDOWS:
        for noisy in (False, True):
            idx = [i for i, r in enumerate(rows) if r[1] == "test" and r[2] == w and r[3] == noisy]
            score = emb[idx] @ sets["long" if w == 3.0 else "short"].T
            own = np.array([rows[i][0] for i in idx])[:, None] == np.arange(n)[None]
            out[w, noisy] = (score[own], score[~own])
    return out


def rates(own: np.ndarray, other: np.ndarray, accepted: float) -> tuple[float, float]:
    """(threshold, share of own trials rejected) when `accepted` of the strangers get in."""
    th = float(np.quantile(other, 1 - accepted))
    return th, float((own < th).mean())


def eer(own: np.ndarray, other: np.ndarray) -> float:
    ths = np.sort(np.concatenate([own, other]))[::5]
    fr = np.searchsorted(np.sort(own), ths) / len(own)
    fa = 1 - np.searchsorted(np.sort(other), ths) / len(other)
    i = np.abs(fr - fa).argmin()
    return float((fr[i] + fa[i]) / 2)


def table() -> None:
    for lang in ("en", "es"):
        print(f"\n| {lang.upper()} model | RTF | " + " | ".join(f"{w} s{' 10 dB' if n else ''}: EER, FRR@5 %, FRR@1 %, thr 5 % / 1 %"
                                                              for w in WINDOWS for n in (False, True)) + " |")
        print("|" + "---|" * 8)
        for name in MODELS:
            if not (OUT / f"emb-{name}-{lang}.npz").exists():
                continue
            cells = []
            for own, other in trials(lang, name).values():
                (t5, f5), (t1, f1) = rates(own, other, 0.05), rates(own, other, 0.01)
                cells.append(f"{100 * eer(own, other):.1f}, {100 * f5:.1f}, {100 * f1:.1f}, {t5:.2f} / {t1:.2f}")
            print(f"| {name} | {float(np.load(OUT / f'emb-{name}-{lang}.npz')['rtf']):.3f} | " + " | ".join(cells) + " |")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["clips", "run", "table"])
    ap.add_argument("--lang", choices=["en", "es"])
    ap.add_argument("--model", choices=list(MODELS))
    a = ap.parse_args()
    if a.cmd == "clips":
        clips(a.lang)
    elif a.cmd == "run":
        run(a.lang, a.model)
    else:
        table()
