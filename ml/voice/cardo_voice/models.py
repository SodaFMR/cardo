"""Candidate model registry and verified, idempotent downloader.

`candidates.json` is the single source of truth. `fetch(name)` downloads the
archive into `out/downloads/`, verifies its sha256, extracts it to
`out/models/<name>/` (a lone top-level directory is stripped) and writes a
`.sha256` marker so a second call is a no-op.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import shutil
import tarfile
import urllib.request
import zipfile
from pathlib import Path

PKG_DIR = Path(__file__).resolve().parent
OUT_DIR = PKG_DIR.parent / "out"
CANDIDATES_FILE = PKG_DIR / "candidates.json"
MARKER = ".sha256"
_CHUNK = 1 << 20


def load_candidates() -> list[dict]:
    return json.loads(CANDIDATES_FILE.read_text(encoding="utf-8"))


def sha256_of(path: Path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while chunk := f.read(_CHUNK):
            h.update(chunk)
    return h.hexdigest()


def _download(url: str, dest: Path) -> None:
    req = urllib.request.Request(url, headers={"User-Agent": "cardo-voice-bench"})
    with urllib.request.urlopen(req) as resp, open(dest, "wb") as out:
        shutil.copyfileobj(resp, out, _CHUNK)


def _safe_target(base: Path, member_name: str) -> Path:
    target = (base / member_name).resolve()
    if base.resolve() not in target.parents and target != base.resolve():
        raise ValueError(f"unsafe archive member: {member_name}")
    return target


def _extract(archive: Path, dest: Path) -> None:
    dest.mkdir(parents=True)
    name = archive.name
    if name.endswith(".zip"):
        with zipfile.ZipFile(archive) as zf:
            for member in zf.namelist():
                _safe_target(dest, member)
            zf.extractall(dest)
    elif ".tar" in name or name.endswith((".tgz", ".tbz2")):
        with tarfile.open(archive) as tf:
            for member in tf.getmembers():
                _safe_target(dest, member.name)
            tf.extractall(dest, filter="data")
    else:  # a bare model file such as silero_vad.onnx
        shutil.copy2(archive, dest / name)


def _strip_single_top_dir(dest: Path) -> None:
    entries = list(dest.iterdir())
    if len(entries) == 1 and entries[0].is_dir():
        inner = entries[0]
        for child in list(inner.iterdir()):
            child.rename(dest / child.name)
        inner.rmdir()


def fetch(name: str, *, candidates: list[dict] | None = None, root: Path | None = None) -> Path:
    """Download, verify and extract candidate `name`; return its directory."""
    entry = next((c for c in (candidates if candidates is not None else load_candidates())
                  if c["name"] == name), None)
    if entry is None:
        raise KeyError(f"unknown candidate: {name}")
    root = Path(root) if root is not None else OUT_DIR
    final = root / "models" / name
    marker = final / MARKER
    if marker.exists() and marker.read_text(encoding="utf-8").strip() == entry["sha256"]:
        return final

    downloads = root / "downloads"
    downloads.mkdir(parents=True, exist_ok=True)
    archive = downloads / entry["url"].rsplit("/", 1)[-1]
    if not archive.exists() or sha256_of(archive) != entry["sha256"]:
        part = archive.with_name(archive.name + ".part")
        _download(entry["url"], part)
        actual = sha256_of(part)
        if actual != entry["sha256"]:
            part.unlink()
            raise ValueError(f"sha256 mismatch for {name}: expected {entry['sha256']}, got {actual}")
        part.replace(archive)

    staging = final.with_name(f".{name}.partial")
    for stale in (staging, final):
        if stale.exists():
            shutil.rmtree(stale)
    try:
        _extract(archive, staging)
        _strip_single_top_dir(staging)
        (staging / MARKER).write_text(entry["sha256"] + "\n", encoding="utf-8")
        staging.rename(final)
    finally:
        if staging.exists():
            shutil.rmtree(staging)
    return final


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description="Fetch bench candidate models into out/models/")
    ap.add_argument("names", nargs="*", help="candidate names (default: all, or --kind)")
    ap.add_argument("--kind", choices=["kws", "vad", "asr", "tts", "speaker"])
    ap.add_argument("--list", action="store_true", help="list candidates and exit")
    args = ap.parse_args(argv)
    cands = load_candidates()
    if args.list:
        for c in cands:
            print(f'{c["kind"]:4} {c["size_bytes"] / 1e6:8.1f} MB  {",".join(c["langs"]):6} {c["license"]:11} {c["name"]}')
        return
    wanted = args.names or [c["name"] for c in cands if args.kind in (None, c["kind"])]
    for n in wanted:
        print(f"{n} -> {fetch(n, candidates=cands)}", flush=True)


if __name__ == "__main__":
    main()
