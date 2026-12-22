"""The weights to start from, with the part that encodes a voice.

    python training/weights.py <english_2026-10 or spanish> <revision> <mimi_encoder.onnx> <out.safetensors>

Kyutai publishes the models without the encoder of the codec. Both languages have the same codec, so its weights come from the ONNX encoder that
`artifacts.lock.json` and README.md name.
"""
import sys

import onnx
import torch
from huggingface_hub import hf_hub_download
from onnx import numpy_helper
from safetensors.torch import load_file, save_file

language, revision, encoder, out = sys.argv[1:]
w = load_file(hf_hub_download("kyutai/pocket-tts-without-voice-cloning", f"languages/{language}/model.safetensors", revision=revision))
graph = {i.name: torch.from_numpy(numpy_helper.to_array(i).copy()) for i in onnx.load(encoder).graph.initializer}
assert torch.equal(graph["mimi.downsample.conv.conv.weight"], w["mimi.downsample.conv.conv.weight"].float()), "another codec"
LAYERS = {0: ("val_107", "val_236", "val_239", "val_247"), 1: ("val_254", "val_376", "val_379", "val_387")}  # the matrices the export renamed
for layer, names in LAYERS.items():
    for part, name in zip(("self_attn.in_proj", "self_attn.out_proj", "linear1", "linear2"), names):
        key = f"mimi.encoder_transformer.transformer.layers.{layer}.{part}.weight"
        w[key] = graph[name].T.contiguous().reshape(w[key].shape).to(w[key].dtype)
for key in w:
    if key in graph and not w[key].any():
        w[key] = graph[key].reshape(w[key].shape).contiguous().to(w[key].dtype)
assert not [k for k in w if k.startswith("mimi.enc") and not w[k].any()], "the encoder is not complete"
save_file(w, out)
