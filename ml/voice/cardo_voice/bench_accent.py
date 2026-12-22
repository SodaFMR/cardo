"""Does a Spanish voice say "z" as in Spain? Share of the expected /θ/ that a phoneme recogniser hears as θ and as s.

    uv run --with transformers python -m cardo_voice.bench_accent <model folder> piper2-carlfm kokoro-ef_dora

The recogniser is `facebook/wav2vec2-lv-60-espeak-cv-ft` (Apache-2.0): `config.json`, `vocab.json` and `pytorch_model.bin` in one folder.
It reads the audio that `bench_tts render` stored.
"""
from __future__ import annotations

import json
import sys
from collections import Counter
from collections.abc import Callable
from pathlib import Path

import numpy as np

from . import synth
from .bench_tts import OUT, audio
from .spanish_phonemes import phonemes

VOWELS = set("aeiouɛɔ")


def cost(a: str, b: str) -> float:
    if a == b:
        return 0
    if {a, b} <= set("θsfðzʃt"):
        return 0.5
    return 1 if (a in VOWELS) == (b in VOWELS) else 1.8


def align(a: list[str], b: list[str]) -> list[tuple[str, str]]:
    """Each expected sound with the one heard in its place, or "-"."""
    d = np.zeros((len(a) + 1, len(b) + 1))
    d[:, 0], d[0] = range(len(a) + 1), range(len(b) + 1)
    for i in range(1, len(a) + 1):
        for j in range(1, len(b) + 1):
            d[i, j] = min(d[i - 1, j - 1] + cost(a[i - 1], b[j - 1]), d[i - 1, j] + 1, d[i, j - 1] + 1)
    out, i, j = [], len(a), len(b)
    while i:
        if j and d[i, j] == d[i - 1, j - 1] + cost(a[i - 1], b[j - 1]):
            i, j = i - 1, j - 1
            out.append((a[i], b[j]))
        elif d[i, j] == d[i - 1, j] + 1:
            i -= 1
            out.append((a[i], "-"))
        else:
            j -= 1
    return out


def listener(folder: Path, device: str = "cpu") -> Callable[[np.ndarray], list[str]]:
    """The phoneme recogniser: the sounds that it hears in a recording at 16 kHz."""
    import torch
    from transformers import Wav2Vec2Config, Wav2Vec2ForCTC

    torch.set_num_threads(4)
    net = Wav2Vec2ForCTC(Wav2Vec2Config.from_json_file(folder / "config.json"))
    weights = torch.load(folder / "pytorch_model.bin", map_location="cpu", weights_only=True, mmap=True)
    new = {"weight_g": "parametrizations.weight.original0", "weight_v": "parametrizations.weight.original1"}
    for k in [k for k in weights if "pos_conv_embed" in k and k.split(".")[-1] in new]:
        head, _, tail = k.rpartition(".")
        weights[f"{head}.{new[tail]}"] = weights.pop(k)
    net.load_state_dict(weights)
    net.eval().to(device)
    vocab = {v: k for k, v in json.loads((folder / "vocab.json").read_text()).items()}

    def hear(x: np.ndarray) -> list[str]:
        x = (x - x.mean()) / (x.std() + 1e-7)
        with torch.inference_mode():
            ids = net(torch.from_numpy(x.astype(np.float32))[None].to(device)).logits[0].argmax(-1).tolist()
        return [c for t, last in zip(ids, [-1, *ids]) if t != last and not vocab[t].startswith("<") for c in vocab[t].replace("ː", "")]

    return hear


def zetas(text: str, said: list[str]) -> Counter:
    """What was heard in the place of each "z" and soft "c" of a sentence."""
    return Counter(b for a, b in align([c for c in phonemes(text) if c.isalpha()], said) if a == "θ")


def main() -> None:
    hear = listener(Path(sys.argv[1]))
    lines = synth.read_lines(synth.DATA / "tts_es.txt")
    for name in sys.argv[2:]:
        heard = Counter()
        for x, text in zip(audio("es", name), lines):
            heard += zetas(text, hear(x))
        n = heard.total()
        (OUT / "es" / name / "accent.json").write_text(json.dumps({"n": n, "heard": heard}, ensure_ascii=False))
        print(f"{name}: θ {heard['θ'] / n:.0%}, s {heard['s'] / n:.0%} of {n}", flush=True)


if __name__ == "__main__":
    main()
