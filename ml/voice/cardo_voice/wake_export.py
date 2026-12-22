"""Exports a trained wake model as one streaming ONNX file: `out/wake/export/wake-<lang>.onnx`.

    uv run python -m cardo_voice.wake_export en es

Inputs `audio` `[1, 1280]` (80 ms at 16 kHz, -1 to 1) and `state` `[1, n]`; outputs `score` `[1, 2]` (phrase, bare word) and
`next` `[1, n]`. The state carries the last 240 samples and the last frames that each temporal convolution needs, so every step
computes only the new frames. A stream starts from the state left by two seconds of silence, stored next to it in
`wake-<lang>.state` as little-endian float32.
"""
from __future__ import annotations

import sys
from pathlib import Path

import numpy as np
import torch
from torch import nn

from .mix import SR
from .models import OUT_DIR, sha256_of
from .speech_embedding import FLOOR, HOP, STEP, WINDOW, SpeechEmbedding, load
from .wake_train import Head, load_head

EXPORT = OUT_DIR / "wake" / "export"
OVERLAP = WINDOW - HOP


class Streaming(nn.Module):
    def __init__(self, front: SpeechEmbedding, head: Head) -> None:
        super().__init__()
        self.front, self.head = front, head
        self.shapes: list[tuple[int, ...]] = [(1, OVERLAP)]
        freq = 32
        for conv, (kernel, _, pool) in zip(front.convs, front.LAYERS):
            if kernel[0] == 3:
                self.shapes.append((1, conv.in_channels, 2, freq))
            if pool:
                freq //= pool[1]
        self.shapes.append((1, front.last.in_channels, 2, 1))
        self.shapes += [(1, c.in_channels, 2 * c.dilation[0]) for c in head.convs]
        self.sizes = [int(np.prod(s)) for s in self.shapes]

    def forward(self, audio: torch.Tensor, state: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        old = [p.reshape(s) for p, s in zip(torch.split(state, self.sizes, 1), self.shapes)]
        new = []
        x = torch.cat([old.pop(0), audio], 1)
        new.append(x[:, -OVERLAP:])
        x = self.front.log_mel(x)[:, None]

        def with_past(y: torch.Tensor, keep: int, dim: int) -> torch.Tensor:
            y = torch.cat([old.pop(0), y], dim)
            new.append(y.narrow(dim, y.shape[dim] - keep, keep))
            return y

        for conv, (kernel, _, pool) in zip(self.front.convs, self.front.LAYERS):
            if kernel[0] == 3:
                x = with_past(x, 2, 2)
            x = torch.clamp(nn.functional.leaky_relu(conv(x), 0.2), min=FLOOR)
            if pool:
                x = nn.functional.max_pool2d(x, pool, pool)
        x = self.front.last(with_past(x, 2, 2))[..., 0]
        x = torch.relu(self.head.inp((x - self.head.mean) * self.head.scale))
        for conv, mix in zip(self.head.convs, self.head.mixes):
            y = mix(torch.relu(conv(with_past(x, 2 * conv.dilation[0], 2))))
            x = torch.relu(x + y)
        return torch.sigmoid(self.head.out(x))[..., 0], torch.cat([n.reshape(1, -1) for n in new], 1)


def silence_state(net: Streaming) -> torch.Tensor:
    state = torch.zeros(1, sum(net.sizes))
    for _ in range(2 * SR // STEP):
        _, state = net(torch.zeros(1, STEP), state)
    return state


def export(lang: str) -> Path:
    net = Streaming(load(), load_head(lang)).eval()
    EXPORT.mkdir(parents=True, exist_ok=True)
    dest = EXPORT / f"wake-{lang}.onnx"
    with torch.no_grad():
        state = silence_state(net)
        torch.onnx.export(net, (torch.zeros(1, STEP), state), str(dest), input_names=["audio", "state"],
                          output_names=["score", "next"], opset_version=17, dynamo=False)
    dest.with_suffix(".state").write_bytes(state.numpy().astype("<f4").tobytes())
    print(dest, dest.stat().st_size, sha256_of(dest), "state", state.shape[1], sha256_of(dest.with_suffix(".state")))
    return dest


if __name__ == "__main__":
    for name in sys.argv[1:]:
        export(name)
