"""Open read-speech corpora (negatives) and the DEMAND environmental noise set.

    uv run python -m cardo_voice.corpora            # download, convert, write the corpus manifest shards
    uv run python -m cardo_voice.corpora --demand-only

* LibriSpeech dev-clean + test-clean (CC BY 4.0, openslr.org/12): all utterances, English.
* Multilingual LibriSpeech Spanish dev + test (CC BY 4.0, openslr.org/94) through the Hugging Face parquet
  copy `facebook/multilingual_librispeech`: a seeded random subset of `--es-hours` hours (default 10).
* DEMAND (https://zenodo.org/records/1227121): a few 16 kHz environment recordings (cafe, street traffic, car,
  living room, town square) used as noise. Zenodo lists CC BY 4.0; the original DEMAND release was CC BY-SA 3.0.

Everything is converted to 16 kHz mono PCM16 wav under `out/fixtures/` and is idempotent (existing files are
skipped, downloads are checksum-verified). Archives are extracted into their own scratch directories, which are
removed afterwards; the archives stay in `out/downloads/corpora/`.
"""
from __future__ import annotations

import argparse
import hashlib
import io
import json
import shutil
import tarfile
import urllib.request
import zipfile
from pathlib import Path

import numpy as np
import soundfile as sf

from .mix import SR

OUT = Path(__file__).resolve().parent.parent / "out"
DL = OUT / "downloads" / "corpora"
FIX = OUT / "fixtures"
SHARDS = FIX / "shards"
NOISE_DIR = OUT / "noise"
SEED = 20261102

OPENSLR = "https://www.openslr.org/resources/12/{}.tar.gz"
LIBRISPEECH = {  # name -> md5 (from openslr.org/12)
    "dev-clean": "42e2234ba48799c1f50f24a7926300a1",
    "test-clean": "32fa31d27d2e1cad72775fee3f4849a9",
}
MLS_URL = "https://huggingface.co/datasets/facebook/multilingual_librispeech/resolve/main/spanish/{}-00000-of-00001.parquet"
MLS = {  # split -> sha256 (computed from our own downloads)
    "dev": "f0ae1ca05f1c5cf40b57177c50c72683b6069705a7fa598e9d5fcc4fbab576c8",
    "test": "ffc32cb4a2d015c9b812a3c1dab3b60d4ea3fd01e3c3f8c9631fd51b730c99f3",
}
DEMAND_URL = "https://zenodo.org/records/1227121/files/{}_16k.zip"
DEMAND = {  # environment -> (md5 from Zenodo, our short noise name)
    "PCAFETER": ("99927d148128254141a9417d051510bb", "cafe"),
    "STRAFFIC": ("2efa87262f272bbf9ba578088e81939c", "street"),
    "TCAR": ("4d930012796bd298932245a26189f973", "car"),
    "DLIVING": ("46741384d9e434a0bd8b3ec1830b6052", "living"),
    "SPSQUARE": ("205d0e7b8fe74504a2f8d252fc414b9e", "square"),
}
DEMAND_CHANNELS = (1, 9)  # two of the 16 array channels per environment

LICENSES = {
    "librispeech": "CC-BY-4.0",
    "mls": "CC-BY-4.0",
    "demand": "CC-BY-4.0 (Zenodo record 1227121; original DEMAND release: CC-BY-SA-3.0)",
}


def _digest(path: Path, algo: str) -> str:
    h = hashlib.new(algo)
    with open(path, "rb") as f:
        while chunk := f.read(1 << 20):
            h.update(chunk)
    return h.hexdigest()


def download(url: str, dest: Path, algo: str, expected: str | None) -> Path:
    """Download `url` to `dest` (skipped if present and valid); verify `expected` digest when known."""
    dest.parent.mkdir(parents=True, exist_ok=True)
    if dest.exists() and (expected is None or _digest(dest, algo) == expected):
        return dest
    part = dest.with_name(dest.name + ".part")
    req = urllib.request.Request(url, headers={"User-Agent": "cardo-voice-bench"})
    with urllib.request.urlopen(req) as r, open(part, "wb") as out:
        shutil.copyfileobj(r, out, 1 << 20)
    got = _digest(part, algo)
    if expected is not None and got != expected:
        part.unlink()
        raise ValueError(f"{algo} mismatch for {url}: expected {expected}, got {got}")
    part.replace(dest)
    print(f"downloaded {dest.name} ({algo} {got})", flush=True)
    return dest


def to_16k_mono(x: np.ndarray, sr: int) -> np.ndarray:
    if x.ndim > 1:
        x = x.mean(axis=1)
    if sr != SR:
        from scipy.signal import resample_poly
        g = np.gcd(SR, sr)
        x = resample_poly(x, SR // g, sr // g)
    return np.clip(x, -1, 1).astype(np.float32)


def write_wav(path: Path, x: np.ndarray) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + ".part")
    sf.write(tmp, x, SR, subtype="PCM_16", format="WAV")
    tmp.replace(path)


def _row(path: Path, text: str, lang: str, speaker: str, dur: float, source: str) -> dict:
    return {"path": str(path.relative_to(FIX)), "text": text, "lang": lang, "speaker": speaker, "snr": None,
            "wake_end_s": None, "kind": "corpus", "source": source, "duration_s": round(dur, 3)}


def _write_shard(name: str, rows: list[dict]) -> None:
    SHARDS.mkdir(parents=True, exist_ok=True)
    tmp = SHARDS / f"{name}.jsonl.part"
    tmp.write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in rows), encoding="utf-8")
    tmp.replace(SHARDS / f"{name}.jsonl")


def convert_librispeech(name: str) -> None:
    shard = f"corpus-librispeech-{name}"
    if (SHARDS / f"{shard}.jsonl").exists():
        return
    archive = download(OPENSLR.format(name), DL / f"{name}.tar.gz", "md5", LIBRISPEECH[name])
    scratch = DL / f"scratch-librispeech-{name}"
    if scratch.exists():
        shutil.rmtree(scratch)
    scratch.mkdir()
    with tarfile.open(archive) as tf:
        tf.extractall(scratch, filter="data")
    rows = []
    for trans in sorted(scratch.rglob("*.trans.txt")):
        for line in trans.read_text(encoding="utf-8").splitlines():
            uid, _, text = line.partition(" ")
            spk = uid.split("-")[0]
            x, sr = sf.read(trans.parent / f"{uid}.flac", dtype="float32")
            x = to_16k_mono(x, sr)
            dest = FIX / "negatives" / "corpus" / "en" / f"ls-{uid}.wav"
            if not dest.exists():
                write_wav(dest, x)
            rows.append(_row(dest, text.lower(), "en", f"librispeech:{spk}", len(x) / SR, f"librispeech-{name}"))
    shutil.rmtree(scratch)
    _write_shard(shard, rows)
    print(f"librispeech {name}: {len(rows)} utterances, {sum(r['duration_s'] for r in rows) / 3600:.2f} h", flush=True)


def convert_mls(hours: float) -> None:
    import pyarrow.parquet as pq
    shard = "corpus-mls-es"
    if (SHARDS / f"{shard}.jsonl").exists():
        return
    meta = ["id", "speaker_id", "transcript", "audio_duration"]
    pool = []  # (split, id, speaker, text, dur)
    files = {}
    for split, sha in MLS.items():
        files[split] = download(MLS_URL.format(split), DL / f"mls_spanish_{split}.parquet", "sha256", sha)
        t = pq.read_table(files[split], columns=meta).to_pydict()
        pool += [(split, i, s, tx, d) for i, s, tx, d in zip(t["id"], t["speaker_id"], t["transcript"], t["audio_duration"])]
    rng = np.random.default_rng(SEED)
    chosen, total = {}, 0.0
    for k in rng.permutation(len(pool)):
        if total >= hours * 3600:
            break
        split, uid, spk, text, dur = pool[k]
        chosen[uid] = (split, spk, text, dur)
        total += dur
    rows = []
    for split, path in files.items():
        pf = pq.ParquetFile(path)
        for g in range(pf.num_row_groups):
            tab = pf.read_row_group(g, columns=["id", "audio"])
            for uid, audio in zip(tab["id"].to_pylist(), tab["audio"].to_pylist()):
                if uid not in chosen:
                    continue
                _, spk, text, _ = chosen[uid]
                x, sr = sf.read(io.BytesIO(audio["bytes"]), dtype="float32")
                x = to_16k_mono(x, sr)
                dest = FIX / "negatives" / "corpus" / "es" / f"mls-{uid}.wav"
                if not dest.exists():
                    write_wav(dest, x)
                rows.append(_row(dest, text, "es", f"mls:{spk}", len(x) / SR, f"mls-spanish-{split}"))
    rows.sort(key=lambda r: r["path"])
    _write_shard(shard, rows)
    print(f"mls spanish: {len(rows)} utterances, {sum(r['duration_s'] for r in rows) / 3600:.2f} h", flush=True)


def fetch_demand() -> dict[str, list[Path]]:
    """Download the selected DEMAND environments; return {noise name: [16 kHz wav, ...]}."""
    result = {}
    for env, (md5, short) in DEMAND.items():
        outs = [NOISE_DIR / "demand" / f"{short}-ch{c:02d}.wav" for c in DEMAND_CHANNELS]
        result[short] = outs
        if all(p.exists() for p in outs):
            continue
        archive = download(DEMAND_URL.format(env), DL / f"{env}_16k.zip", "md5", md5)
        with zipfile.ZipFile(archive) as zf:
            for c, dest in zip(DEMAND_CHANNELS, outs):
                member = next(n for n in zf.namelist() if n.endswith(f"ch{c:02d}.wav"))
                x, sr = sf.read(io.BytesIO(zf.read(member)), dtype="float32")
                write_wav(dest, to_16k_mono(x, sr))
    return result


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--es-hours", type=float, default=10.0, help="hours of MLS Spanish to keep (default 10)")
    ap.add_argument("--demand-only", action="store_true")
    args = ap.parse_args(argv)
    fetch_demand()
    if args.demand_only:
        return
    for name in LIBRISPEECH:
        convert_librispeech(name)
    convert_mls(args.es_hours)


if __name__ == "__main__":
    main()
