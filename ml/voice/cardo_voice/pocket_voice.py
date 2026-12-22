"""Writes the voice file that `PocketVoice.kt` loads: what the Pocket TTS transformer remembers after hearing a speaker.

    uv run python -m cardo_voice.pocket_voice es out/voices/tts-refs/davefx.mp3 voice.bin [--seconds 8]

Layout, little-endian: int32 number of frames, then for each layer its keys and its values as float16 `[frames, 16, 64]`.
"""
from __future__ import annotations

import argparse
from pathlib import Path

import numpy as np

from .bench_tts import M, POCKET, reference
from .pocket import PocketTts

MEMORY = 400  # frames of context, the same as in PocketVoice.kt


def pack(tts: PocketTts, state: dict[str, np.ndarray]) -> bytes:
    parts = tts.meta["flow_lm_state_manifest"]
    frames = int(next(state[p["input_name"]] for p in parts if p["key"] == "step")[0])
    caches = [state[p["input_name"]][:, 0, :frames].astype("<f2") for p in parts if p["key"] == "cache"]
    assert not any(np.isnan(c).any() for c in caches)
    return np.int32(frames).astype("<i4").tobytes() + b"".join(c.tobytes() for c in caches)


def unpack(tts: PocketTts, blob: bytes) -> dict[str, np.ndarray]:
    frames, at = int(np.frombuffer(blob, "<i4", 1)[0]), 4
    state = tts._state(tts.meta["flow_lm_state_manifest"])
    for p in tts.meta["flow_lm_state_manifest"]:
        if p["key"] == "step":
            state[p["input_name"]] = np.array([frames], np.int64)
        elif p["key"] == "cache":
            halves, _, _, heads, size = p["shape"]
            n = halves * frames * heads * size
            state[p["input_name"]][:, 0, :frames] = np.frombuffer(blob, "<f2", n, at).reshape(halves, frames, heads, size)
            at += 2 * n
    assert at == len(blob)
    return state


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("lang", choices=list(POCKET))
    ap.add_argument("audio", type=Path, help="a recording, or a published voice in safetensors format")
    ap.add_argument("out", type=Path)
    ap.add_argument("--seconds", type=float, default=8)
    a = ap.parse_args()
    tts = PocketTts(M / POCKET[a.lang], threads=2, memory=MEMORY)
    state = (tts.stored_voice(a.audio) if a.audio.suffix == ".safetensors"
             else tts.voice(reference(a.audio)[: int(a.seconds * tts.sample_rate)]))
    a.out.write_bytes(pack(tts, state))
    print(a.out, a.out.stat().st_size, "bytes")
