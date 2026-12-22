"""Piper voices that start to speak before the whole sentence is ready. Host twin of `PiperVoice.kt`.

    uv run python -m cardo_voice.piper out/models/hf-piper-es_ES-sharvard-medium 1      # speed, and the seams against the whole model

A Piper model writes the whole sentence as a plan of 86 frames a second and then turns the plan into audio, which takes most of the
time. Cutting the model between both steps lets the audio come in pieces. Every sample depends on REACH frames to each side, so the
pieces overlap and the seams are exact.
"""
from __future__ import annotations

import json
import sys
import time
from collections.abc import Iterator
from pathlib import Path

import numpy as np
import onnx
import onnxruntime as ort

HOP = 256
REACH = 12
CHUNKS = (16, 24, 40, 60)
PLAN = "/Mul_7_output_0"


def options(threads: int) -> ort.SessionOptions:
    o = ort.SessionOptions()
    o.intra_op_num_threads, o.inter_op_num_threads = threads, 1
    o.add_session_config_entry("session.intra_op.allow_spinning", "0")
    return o


def split(path: Path) -> list[Path]:
    """The model up to the plan, and the rest. Between them go the plan and, if there are several speakers, the chosen one."""
    halves = [path.with_suffix(".plan"), path.with_suffix(".audio")]
    if halves[1].exists():
        return halves
    nodes = onnx.load(path, load_external_data=False).graph.node
    late = {n.name for n in nodes if n.name.startswith("/dec/")}
    audio = {o for n in nodes if n.name in late for o in n.output}
    late |= {n.name for n in nodes if set(n.input) & audio}
    early = {o for n in nodes if n.name not in late for o in n.output}
    cut = sorted({i for n in nodes if n.name in late for i in n.input} & early, key=lambda x: x != PLAN)
    for second, half in enumerate(halves):
        m = onnx.load(path)
        g = m.graph
        keep = [n for n in g.node if (n.name in late) == bool(second)]
        used = {i for n in keep for i in n.input}
        weights = [i for i in g.initializer if i.name in used]
        ends = [onnx.helper.make_tensor_value_info(x, onnx.TensorProto.FLOAT, None) for x in cut]
        del g.node[:], g.initializer[:], g.value_info[:]
        g.node.extend(keep)
        g.initializer.extend(weights)
        side = g.input if second else g.output
        del side[:]
        side.extend(ends)
        half.write_bytes(m.SerializeToString())
    return halves


class Piper:
    def __init__(self, folder: Path, sid: int = 0, threads: int = 1, whole: bool = False) -> None:
        path = next(folder.glob("*.onnx"))
        self.about = json.loads(Path(f"{path}.json").read_text())
        self.ids = {k: v[0] for k, v in self.about["phoneme_id_map"].items()}
        self.rate = self.about["audio"]["sample_rate"]
        self.path, self.threads, self.model = path, threads, None
        if whole:
            self.model = ort.InferenceSession(path, options(threads))
            self.sid = {"sid": np.array([sid], np.int64)} if any(i.name == "sid" for i in self.model.get_inputs()) else {}
            return
        first, second = split(path)
        self.planner = ort.InferenceSession(first, options(threads))
        self.cut = [o.name for o in self.planner.get_outputs()]
        self.sid = {"sid": np.array([sid], np.int64)} if any(i.name == "sid" for i in self.planner.get_inputs()) else {}
        self.decoder = ort.InferenceSession(second, options(threads))

    def inputs(self, phonemes: str, speed: float) -> dict[str, np.ndarray]:
        import unicodedata

        ids = [1, 0]
        s = unicodedata.normalize("NFD", phonemes)
        while s:
            n = 2 if s[:2] in self.ids else 1  # some voices have one number for a diphthong
            ids += [self.ids[s[:n]], 0] if s[:n] in self.ids else []
            s = s[n:]
        ids.append(2)
        x = np.array([ids], np.int64)
        i = self.about["inference"]
        scales = np.array([i["noise_scale"], i["length_scale"] / speed, i["noise_w"]], np.float32)
        return {"input": x, "input_lengths": np.array([len(ids)], np.int64), "scales": scales, **self.sid}

    def say(self, phonemes: str, speed: float = 1.0) -> np.ndarray:
        """The sentence in one go, with a voice opened as `whole`. Older models cannot be cut."""
        return self.model.run(None, self.inputs(phonemes, speed))[0].reshape(-1)

    def plan(self, phonemes: str, speed: float = 1.0) -> list[np.ndarray]:
        return self.planner.run(self.cut, self.inputs(phonemes, speed))

    def audio(self, plan: list[np.ndarray], a: int, b: int) -> np.ndarray:
        return self.decoder.run(None, dict(zip(self.cut, [plan[0][:, :, a:b], *plan[1:]])))[0].reshape(-1)

    def pieces(self, plan: list[np.ndarray]) -> Iterator[np.ndarray]:
        at, k, frames = 0, 0, plan[0].shape[2]
        while at < frames:
            to = min(frames, at + CHUNKS[min(k, len(CHUNKS) - 1)])
            if frames - to < CHUNKS[0] // 2:
                to = frames
            a, b = max(0, at - REACH), min(frames, to + REACH)
            yield self.audio(plan, a, b)[(at - a) * HOP:(to - a) * HOP]
            at, k = to, k + 1


def main() -> None:
    from . import synth
    from .spanish_phonemes import phonemes

    tts = Piper(Path(sys.argv[1]), int(sys.argv[2]) if len(sys.argv) > 2 else 0)
    first, rtf, planning, late, seams = [], [], [], 0, 0.0
    for text in synth.read_lines(synth.DATA / "tts_es.txt"):
        t = time.perf_counter()
        plan = tts.plan(phonemes(text))
        planned = time.perf_counter() - t
        out, done = [], 0.0
        for piece in tts.pieces(plan):
            now = time.perf_counter() - t
            if not out:
                first.append(now)
            elif now - first[-1] > done:
                late += 1
            out.append(piece)
            done += len(piece) / tts.rate
        planning.append(planned)
        rtf.append((time.perf_counter() - t) / done)
        whole = tts.audio(plan, 0, plan[0].shape[2])
        seams = max(seams, float(np.abs(whole - np.concatenate(out)).max()))
    ms = lambda x, q: round(float(np.percentile(x, q)) * 1000)  # noqa: E731
    print(f"first audio {ms(first, 50)} ms (p90 {ms(first, 90)}), plan {ms(planning, 50)} ms, RTF {np.mean(rtf):.3f}, late pieces {late}, seam {seams:.1e}")


if __name__ == "__main__":
    main()
