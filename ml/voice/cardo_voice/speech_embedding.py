"""Google's `speech_embedding` network (Apache-2.0) as a PyTorch module, with its log-mel front end.

Source: https://www.kaggle.com/models/google/speech-embedding (TensorFlow 1 SavedModel, version 1). The weights are read
straight from that checkpoint; batch normalisation is folded into the convolutions. One 96-value embedding describes
775 ms of 16 kHz audio (76 mel frames of 25 ms every 10 ms), and a new one is taken every 80 ms.

    uv run python -m cardo_voice.speech_embedding            # download, convert, check -> out/models/speech-embedding/
"""
from __future__ import annotations

import io
import struct
import tarfile
import urllib.request
from pathlib import Path

import numpy as np
import torch
from torch import nn

from .models import OUT_DIR, sha256_of

URL = "https://www.kaggle.com/api/v1/models/google/speech-embedding/tensorFlow1/speech-embedding/1/download"
DATA_SHA256 = "12a35efcb8c76fbf81a72b6d51a28b85d9ac9565defcb26629b5c0cfd6bb5d11"
DIR = OUT_DIR / "models" / "speech-embedding"

SR, WINDOW, HOP, FFT, MELS = 16000, 400, 160, 512, 32
FRAMES, DIM, STEP = 76, 96, 1280            # mel frames per embedding, embedding size, samples between embeddings
SPAN = (FRAMES - 1) * HOP + WINDOW          # samples needed for one embedding
FLOOR = -0.4                                # activations are clipped below this value


# ---------------------------------------------------------------- reading the checkpoint
def _varint(b: bytes, i: int) -> tuple[int, int]:
    out = shift = 0
    while True:
        out |= (b[i] & 0x7F) << shift
        i, shift = i + 1, shift + 7
        if b[i - 1] < 0x80:
            return out, i


def _fields(b: bytes) -> dict[int, list]:
    out: dict[int, list] = {}
    i = 0
    while i < len(b):
        tag, i = _varint(b, i)
        if tag & 7 == 0:
            v, i = _varint(b, i)
        elif tag & 7 == 2:
            n, i = _varint(b, i)
            v, i = b[i:i + n], i + n
        else:
            v, i = b[i:i + 4], i + 4
        out.setdefault(tag >> 3, []).append(v)
    return out


def _unsnappy(b: bytes) -> bytes:
    _, i = _varint(b, 0)
    out = bytearray()
    while i < len(b):
        tag, i = b[i], i + 1
        if tag & 3 == 0:
            n = tag >> 2
            if n >= 60:
                extra = n - 59
                n, i = int.from_bytes(b[i:i + extra], "little"), i + extra
            out += b[i:i + n + 1]
            i += n + 1
            continue
        if tag & 3 == 1:
            n, back, i = (tag >> 2 & 7) + 4, (tag >> 5) << 8 | b[i], i + 1
        else:
            width = 2 if tag & 3 == 2 else 4
            n, back, i = (tag >> 2) + 1, int.from_bytes(b[i:i + width], "little"), i + width
        for _ in range(n):
            out.append(out[-back])
    return bytes(out)


def _block(b: bytes, offset: int, size: int) -> list[tuple[bytes, bytes]]:
    body = b[offset:offset + size]
    if b[offset + size] == 1:
        body = _unsnappy(body)
    end = len(body) - 4 * (struct.unpack("<I", body[-4:])[0] + 1)
    out, key, i = [], b"", 0
    while i < end:
        shared, i = _varint(body, i)
        fresh, i = _varint(body, i)
        n, i = _varint(body, i)
        key = key[:shared] + body[i:i + fresh]
        out.append((key, body[i + fresh:i + fresh + n]))
        i += fresh + n
    return out


def read_checkpoint(index: bytes, data: bytes) -> dict[str, np.ndarray]:
    """Tensors of a TensorFlow V2 checkpoint (a table of entries plus one data shard), float32 only."""
    footer = index[-48:]
    _, i = _varint(footer, 0)
    _, i = _varint(footer, i)
    offset, i = _varint(footer, i)
    size, _ = _varint(footer, i)
    out = {}
    for _, handle in _block(index, offset, size):
        start, k = _varint(handle, 0)
        length, _ = _varint(handle, k)
        for key, value in _block(index, start, length):
            if not key:
                continue
            f = _fields(value)
            if f.get(1, [0])[0] != 1:
                continue
            shape = [_fields(d).get(1, [0])[0] for d in _fields(f[2][0]).get(2, [])] if 2 in f else []
            at, n = f.get(4, [0])[0], f[5][0]
            out[key.decode()] = np.frombuffer(data[at:at + n], np.float32).reshape(shape)
    return out


# ---------------------------------------------------------------- network
def mel_matrix(n_mels: int = MELS, low: float = 60.0, high: float = 3800.0) -> np.ndarray:
    """TensorFlow's `linear_to_mel_weight_matrix`: triangles linear in HTK mel, no area normalisation."""
    mel = lambda f: 1127.0 * np.log1p(np.asarray(f, np.float64) / 700.0)  # noqa: E731
    bins = mel(np.linspace(0, SR / 2, FFT // 2 + 1)[1:])[:, None]
    edges = np.linspace(mel(low), mel(high), n_mels + 2)
    up = (bins - edges[:-2]) / (edges[1:-1] - edges[:-2])
    down = (edges[2:] - bins) / (edges[2:] - edges[1:-1])
    return np.pad(np.maximum(0, np.minimum(up, down)), [(1, 0), (0, 0)]).astype(np.float32)


class SpeechEmbedding(nn.Module):
    """Waveform windows `[batch, SPAN]` in [-1, 1] -> embeddings `[batch, 96]`."""

    # (kernel, pad the frequency axis, pooling applied after the block)
    LAYERS = [((3, 3), 1, None), ((1, 3), 1, None), ((3, 1), 0, (2, 2)), ((1, 3), 1, None), ((3, 1), 0, None),
              ((1, 3), 1, None), ((3, 1), 0, (1, 2)), ((1, 3), 1, None), ((3, 1), 0, None), ((1, 3), 1, None),
              ((3, 1), 0, (2, 2)), ((1, 3), 1, None), ((3, 1), 0, None), ((1, 3), 1, None), ((3, 1), 0, (1, 2)),
              ((1, 3), 1, None), ((3, 1), 0, None), ((1, 3), 1, None), ((3, 1), 0, (2, 2))]

    def __init__(self, checkpoint: dict[str, np.ndarray]) -> None:
        super().__init__()
        prefix = "embeddings/state/MudpuppyLite/"
        name = lambda stem, i: prefix + (stem if i == 0 else f"{stem}_{i}")  # noqa: E731
        self.convs = nn.ModuleList()
        for i, (kernel, pad, _) in enumerate(self.LAYERS):
            w = checkpoint[prefix + "ZeroMeanConv2d/weights" if i == 0 else name("Conv", i - 1) + "/weights"]
            if i == 0:
                w = w - w.mean(axis=(0, 1), keepdims=True)
            bn = name("BatchNorm", i)
            scale = checkpoint[f"{bn}/gamma"] / np.sqrt(checkpoint[f"{bn}/moving_variance"] + 1e-3) \
                if f"{bn}/gamma" in checkpoint else 1 / np.sqrt(checkpoint[f"{bn}/moving_variance"] + 1e-3)
            conv = nn.Conv2d(w.shape[2], w.shape[3], kernel, padding=(0, pad))
            conv.weight.data = torch.from_numpy((w * scale).transpose(3, 2, 0, 1).copy())
            conv.bias.data = torch.from_numpy(checkpoint[f"{bn}/beta"] - checkpoint[f"{bn}/moving_mean"] * scale)
            self.convs.append(conv)
        w = checkpoint[name("Conv", 18) + "/weights"]
        self.last = nn.Conv2d(96, DIM, (3, 1), bias=False)
        self.last.weight.data = torch.from_numpy(w.transpose(3, 2, 0, 1).copy())

        hann = 0.5 - 0.5 * np.cos(2 * np.pi * np.arange(WINDOW) / WINDOW)
        phase = 2 * np.pi * np.outer(np.arange(FFT // 2 + 1), np.arange(WINDOW)) / FFT
        self.register_buffer("cos", torch.from_numpy((np.cos(phase) * hann).astype(np.float32))[:, None])
        self.register_buffer("sin", torch.from_numpy((np.sin(phase) * hann).astype(np.float32))[:, None])
        self.register_buffer("mel", torch.from_numpy(mel_matrix()))
        self.eval().requires_grad_(False)

    def log_mel(self, audio: torch.Tensor) -> torch.Tensor:
        """`[batch, samples]` -> `[batch, frames, 32]`."""
        x = audio[:, None]
        re, im = nn.functional.conv1d(x, self.cos, stride=HOP), nn.functional.conv1d(x, self.sin, stride=HOP)
        return torch.log(torch.matmul(torch.sqrt(re * re + im * im).transpose(1, 2), self.mel) + 1e-3)

    def embed(self, mel: torch.Tensor) -> torch.Tensor:
        """`[batch, frames, 32]` -> `[batch, n, 96]`; frames beyond 76 give one embedding per 8 frames."""
        x = mel[:, None]
        for conv, (_, _, pool) in zip(self.convs, self.LAYERS):
            x = torch.clamp(nn.functional.leaky_relu(conv(x), 0.2), min=FLOOR)
            if pool:
                x = nn.functional.max_pool2d(x, pool, pool)
        return self.last(x)[..., 0].transpose(1, 2)

    def forward(self, audio: torch.Tensor) -> torch.Tensor:
        return self.embed(self.log_mel(audio))


def load() -> SpeechEmbedding:
    data, index = DIR / "variables.data", DIR / "variables.index"
    if not data.exists():
        DIR.mkdir(parents=True, exist_ok=True)
        with urllib.request.urlopen(urllib.request.Request(URL, headers={"User-Agent": "python"})) as r:
            blob = r.read()
        with tarfile.open(fileobj=io.BytesIO(blob)) as tf:
            index.write_bytes(tf.extractfile("variables/variables.index").read())
            data.write_bytes(tf.extractfile("variables/variables.data-00000-of-00001").read())
    if sha256_of(data) != DATA_SHA256:
        raise ValueError(f"{data}: sha256 mismatch")
    return SpeechEmbedding(read_checkpoint(index.read_bytes(), data.read_bytes()))


if __name__ == "__main__":
    net = load()
    print(sum(p.numel() for p in net.parameters()), "parameters;", tuple(net(torch.zeros(1, SPAN + 15 * STEP)).shape))
