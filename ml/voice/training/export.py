"""Puts trained weights into the graphs of the phone and writes a bundle like the ones in the app.

    python training/export.py <trained.safetensors> <fp32 graphs> <bundle to copy from> <mimi_encoder.onnx> <out folder>

The fp32 graphs are flow_lm_main, flow_lm_flow and text_conditioner of the published Spanish conversion, and each weight finds its place by its value.
The graphs of both languages are the same. The bundle gives the audio decoder, the tokenizer and bundle.json, which do not change.
"""
import json
import shutil
import sys
from pathlib import Path

import numpy as np
import onnx
from huggingface_hub import hf_hub_download
from onnx import numpy_helper
from onnxruntime.quantization import QuantType, quantize_dynamic
from safetensors.torch import load_file

SPANISH = "d29db7978e464fb90cb3359ee0c69a273b9142cc"  # the weights inside the fp32 graphs
GRAPHS = ("flow_lm_main", "flow_lm_flow", "text_conditioner")
trained, fp32, bundle, encoder, out = map(Path, sys.argv[1:])
new = {k: v.float().numpy() for k, v in load_file(trained).items()}
old = {k: v.float().numpy() for k, v in load_file(hf_hub_download(
    "kyutai/pocket-tts-without-voice-cloning", "languages/spanish/model.safetensors", revision=SPANISH)).items() if k.startswith("flow_lm.")}
used = set()


def place(t: onnx.TensorProto) -> None:
    a = numpy_helper.to_array(t)
    if a.dtype != np.float32:
        return
    for k, v in old.items():
        if v.size != a.size or (a.size == 1 and k != "flow_lm.out_eos.bias"):
            continue
        turned = v.ndim == 2 and v.T.shape == a.shape and np.allclose(v.T, a, atol=1e-6)
        if turned or np.allclose(v.ravel(), a.ravel(), atol=1e-6) and (v.shape == a.shape or v.ndim < 2):
            w = new[k].T if turned else new[k].reshape(a.shape)
            t.CopyFrom(numpy_helper.from_array(np.ascontiguousarray(w).astype(np.float32), t.name))
            used.add(k)
            return


(out / "fp32").mkdir(parents=True, exist_ok=True)
for name in GRAPHS:
    graph = onnx.load(fp32 / f"{name}.onnx")
    for t in graph.graph.initializer:
        place(t)
    for node in graph.graph.node:
        for at in node.attribute if node.op_type == "Constant" else ():
            if at.name == "value":
                place(at.t)
    onnx.save(graph, out / "fp32" / f"{name}.onnx")
    if name == "text_conditioner":
        shutil.copy(out / "fp32" / f"{name}.onnx", out / f"{name}_int8.onnx")
    else:
        quantize_dynamic(str(out / "fp32" / f"{name}.onnx"), str(out / f"{name}_int8.onnx"), weight_type=QuantType.QInt8)
left = sorted(set(old) - used - {"flow_lm.speaker_proj_weight", "flow_lm.bos_before_voice", "flow_lm.emb_mean", "flow_lm.emb_std"})
print(len(used), "weights placed, without a place:", left)
np.save(out / "bos_before_voice.npy", new["flow_lm.bos_before_voice"].astype(np.float32))
for name in ("mimi_decoder_int8.onnx", "tokenizer.model"):
    shutil.copy(bundle / name, out / name)
# At the end the signal of the trained model passes 8. The published limit, -4, also cuts at a pause in 1 of 25 sentences.
(out / "bundle.json").write_text(json.dumps(json.loads((bundle / "bundle.json").read_text()) | {"end_logit": 3}))
graph = onnx.load(encoder)  # only used to make the voice files: the projection of the speaker is trained too
projection = next(i for i in graph.graph.initializer if i.name == "val_419")
projection.CopyFrom(numpy_helper.from_array(np.ascontiguousarray(new["flow_lm.speaker_proj_weight"].T), projection.name))
onnx.save(graph, out / "mimi_encoder.onnx")
