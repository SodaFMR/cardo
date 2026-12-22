"""The averaged weights of a checkpoint in the middle of the training: python training/step.py <run folder> <step> <out.safetensors>"""
import sys

import torch
from safetensors.torch import load_file, save_file

run, step, out = sys.argv[1:]
weights = load_file(f"{run}/model.safetensors")
saved = torch.load(f"{run}/checkpoint_{int(step):08d}.pt", map_location="cpu", weights_only=False)
for k in weights:
    v = saved["ema"].get(k, saved["model"].get(k))
    if v is not None:
        weights[k] = v.to(weights[k].dtype).contiguous().clone()
save_file(weights, out)
