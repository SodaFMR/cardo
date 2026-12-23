"""Minimal ONNX Runtime driver for the per-language Pocket TTS bundles (24 kHz, streaming).

A bundle directory holds `bundle.json`, the tokenizer and five graphs: the voice encoder, the text conditioner, the
autoregressive transformer (`flow_lm_main`), the flow head that turns its output into one 80 ms latent, and the codec
decoder. A voice is a transformer state primed with a few seconds of reference audio, so one voice costs one encoder
run and is then reused.
"""
from __future__ import annotations

import json
from collections.abc import Iterator
from pathlib import Path

import numpy as np

FLOATS = {"float32": np.float32, "int64": np.int64, "bool": np.bool_}
EOS_LOGIT = -4.0
PUBLISHED_MEMORY = 1000  # frames of context in the published transformer
DESCRIPTION = 1 << 18    # bytes at the end of its file with the inputs and outputs


class PocketTts:
    def __init__(self, bundle: Path, threads: int = 1, temperature: float = 0.7, steps: int = 1, seed: int = 0,
                 memory: int = 400) -> None:
        import onnxruntime as ort
        import sentencepiece as spm

        self.meta = json.loads((bundle / "bundle.json").read_text(encoding="utf-8"))
        self.sample_rate = self.meta["sample_rate"]
        self.latent_dim = self.meta["latent_dim"]
        self.temperature, self.steps = temperature, steps
        self.rng = np.random.default_rng(seed)
        self.tokenizer = spm.SentencePieceProcessor(model_file=str(bundle / self.meta["tokenizer_file"]))
        self.bos = np.load(bundle / self.meta["bos_before_voice_file"]).astype(np.float32)
        opts = ort.SessionOptions()
        opts.intra_op_num_threads, opts.inter_op_num_threads = threads, 1
        opts.add_session_config_entry("session.intra_op.allow_spinning", "0")

        # Every call copies the whole context, so a shorter one is faster. The transformer works with any size, but its inputs
        # and outputs, described at the end of the file, declare a fixed one.
        for part in self.meta["flow_lm_state_manifest"]:
            part["shape"] = [memory if n == PUBLISHED_MEMORY else n for n in part["shape"]]

        def load(stem: str):
            path = bundle / f"{stem}_int8.onnx"
            graph = (path if path.exists() else bundle / f"{stem}.onnx").read_bytes()
            size = lambda n: b"\x0a\x03\x08" + bytes([n & 127 | 128, n >> 7])  # noqa: E731
            if stem == "flow_lm_main":
                graph = graph[:-DESCRIPTION] + graph[-DESCRIPTION:].replace(size(PUBLISHED_MEMORY), size(memory))
            return ort.InferenceSession(graph, opts, providers=["CPUExecutionProvider"])

        self.encoder, self.conditioner = load("mimi_encoder"), load("text_conditioner")
        self.main, self.flow, self.decoder = load("flow_lm_main"), load("flow_lm_flow"), load("mimi_decoder")

    @staticmethod
    def _state(manifest: list[dict]) -> dict[str, np.ndarray]:
        return {e["input_name"]: np.full(e["shape"], np.nan if e["fill"] == "nan" else e["fill"] == "ones", FLOATS[e["dtype"]])
                for e in manifest}

    @staticmethod
    def _advance(manifest: list[dict], outputs: list[np.ndarray], offset: int) -> dict[str, np.ndarray]:
        return {e["input_name"]: outputs[offset + e["index"]] for e in manifest}

    def _step(self, state: dict, latents: np.ndarray, text: np.ndarray) -> tuple[np.ndarray, float, dict]:
        out = self.main.run(None, {"sequence": latents, "text_embeddings": text, **state})
        return out[0], out[1], self._advance(self.meta["flow_lm_state_manifest"], out, 2)

    def voice(self, audio24k: np.ndarray) -> dict[str, np.ndarray]:
        """Transformer state primed with a reference recording at 24 kHz mono."""
        emb = self.encoder.run(None, {"audio": audio24k.astype(np.float32).reshape(1, 1, -1)})[0]
        frames = -(-len(audio24k) // self.meta["samples_per_frame"])  # some encoders put the start mark before the first frame, others do not
        emb = np.concatenate([self.bos, emb.reshape(1, -1, emb.shape[-1])[:, -frames:].astype(np.float32)], axis=1)
        empty = np.zeros((1, 0, self.latent_dim), np.float32)
        return self._step(self._state(self.meta["flow_lm_state_manifest"]), empty, emb)[2]

    def stored_voice(self, path: Path) -> dict[str, np.ndarray]:
        """A voice published as a transformer state (safetensors with `cache` and `offset` for each layer)."""
        raw = path.read_bytes()
        size = int.from_bytes(raw[:8], "little")
        table, body = json.loads(raw[8:8 + size]), raw[8 + size:]
        types = {"F32": np.float32, "I64": np.int64}
        get = lambda key: np.frombuffer(body[slice(*table[key]["data_offsets"])], types[table[key]["dtype"]]).reshape(table[key]["shape"])  # noqa: E731
        state = self._state(self.meta["flow_lm_state_manifest"])
        for e in self.meta["flow_lm_state_manifest"]:
            if e["key"] == "cache":
                cache = get(f"{e['module']}/cache")
                state[e["input_name"]][:, :, :cache.shape[2]] = cache
            elif e["key"] == "step":
                state[e["input_name"]] = get(f"{e['module']}/offset").reshape(1)
        return state

    def _latents(self, text: str, voice: dict[str, np.ndarray]) -> Iterator[np.ndarray]:
        text = text.strip()
        text = text[0].upper() + text[1:] + ("." if text[-1].isalnum() else "")
        ids = np.array([self.tokenizer.encode(text)], np.int64)
        after_eos = (3 if len(text.split()) <= 4 else 1) + 2
        cond = self.conditioner.run(None, {"token_ids": ids})[0].reshape(1, ids.shape[1], -1)
        _, _, state = self._step(voice, np.zeros((1, 0, self.latent_dim), np.float32), cond)
        no_text = np.zeros((1, 0, cond.shape[-1]), np.float32)
        current, eos = np.full((1, 1, self.latent_dim), np.nan, np.float32), None
        for i in range(int((ids.shape[1] / 3 + 2) * self.meta["frame_rate"])):
            hidden, logit, state = self._step(state, current, no_text)
            if eos is None and logit[0][0] > self.meta.get("end_logit", EOS_LOGIT):
                eos = i
            if eos is not None and i >= eos + after_eos:
                return
            x = self.rng.normal(0.0, np.sqrt(self.temperature), (1, self.latent_dim)).astype(np.float32)
            for k in range(self.steps):
                s, t = (np.array([[v / self.steps]], np.float32) for v in (k, k + 1))
                x = x + self.flow.run(None, {"c": hidden, "s": s, "t": t, "x": x})[0] / self.steps
            current = x.reshape(1, 1, -1).astype(np.float32)
            yield current

    def stream(self, text: str, voice: dict[str, np.ndarray], chunks: tuple[int, ...] = (2, 3, 4, 6, 8)) -> Iterator[np.ndarray]:
        """Audio pieces of `chunks` frames of 80 ms. The first ones are short, so playback can start early."""
        manifest = self.meta["mimi_state_manifest"]
        state, pending, sizes = self._state(manifest), [], list(chunks)
        for latent in self._latents(text, voice):
            pending.append(latent)
            if len(pending) == sizes[0]:
                out = self.decoder.run(None, {"latent": np.concatenate(pending, axis=1), **state})
                state, pending, sizes = self._advance(manifest, out, 1), [], sizes[1:] or sizes
                yield out[0].reshape(-1)
        if pending:
            yield self.decoder.run(None, {"latent": np.concatenate(pending, axis=1), **state})[0].reshape(-1)

    def say(self, text: str, voice: dict[str, np.ndarray]) -> np.ndarray:
        return np.concatenate([*self.stream(text, voice, (12,))] or [np.zeros(0, np.float32)])
