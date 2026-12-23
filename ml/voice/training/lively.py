"""Reads the sentences in Spanish with life: the training speech of the voices of the app. It can be stopped and started again.

    python training/lively.py <Chatterbox folder> <work folder> <minutes>

Every sentence is said once, in the way of <work folder>/way.wav, and then given the sound of each <work folder>/voices/<voice>.wav, so all the voices
get the same accent. Reads <work folder>/texts.txt into <work folder>/speech/<voice>/<line>.wav. Chatterbox keeps memory after every sentence, about
12 GB in 50 minutes, so run it 20 minutes at a time. The inaudible mark that Chatterbox puts in its audio stays.
"""
import random
import sys
import time
from pathlib import Path

import soundfile as sf
import torch
from chatterbox.models.t3.modules.cond_enc import T3Cond
from chatterbox.mtl_tts import ChatterboxMultilingualTTS, Conditionals
from safetensors.torch import load_file

EVERYDAY = 9000  # the lines of texts_es.py; the ones of texts_lively.py come after them

folder, work, end = Path(sys.argv[1]), Path(sys.argv[2]), time.time() + 60 * float(sys.argv[3])
model = ChatterboxMultilingualTTS.from_local(folder, "cuda", t3_model="v3")  # with the weights for Spain as t3
model.s3gen.load_state_dict(load_file(folder / "s3gen_v3.safetensors"), strict=False)
model.s3gen.to("cuda").eval()
heard, sound = {}, model.s3gen.inference


def listen(**given):
    heard.update(given)
    return sound(**given)


def reference(path: Path) -> Conditionals:
    model.prepare_conditionals(str(path), exaggeration=0.5)
    return model.conds


def again(voice) -> torch.Tensor:
    """The sentence that was just said, with the sound of another [voice]."""
    tokens = heard["speech_tokens"]
    with torch.inference_mode():
        audio = sound(speech_tokens=tokens, ref_dict=voice)[0].squeeze(0).cpu().numpy()
    return model.watermarker.apply_watermark(audio[:max(1, tokens.shape[-1] - 1) * 960], sample_rate=model.sr)


model.s3gen.inference = listen
way = reference(work / "way.wav").t3
voices = {p.stem: reference(p).gen for p in sorted((work / "voices").glob("*.wav"))}
first, *others = voices
for v in voices:
    (work / "speech" / v).mkdir(parents=True, exist_ok=True)
lines = (work / "texts.txt").read_text(encoding="utf-8").splitlines()
lively = range(EVERYDAY, len(lines))
for i in (i for pair in zip(lively, random.Random(3).sample(range(EVERYDAY), len(lively))) for i in pair):
    out = {v: work / "speech" / v / f"{i:05d}.wav" for v in voices}
    if out[first].exists():
        continue
    if time.time() > end:
        break
    emotion = random.Random(i).choice([0.5, 0.7, 0.9] if i >= EVERYDAY else [0.4, 0.6])
    torch.manual_seed(i)
    model.conds = Conditionals(
        T3Cond(speaker_emb=way.speaker_emb, cond_prompt_speech_tokens=way.cond_prompt_speech_tokens, emotion_adv=emotion * torch.ones(1, 1, 1)).to(device="cuda"),
        voices[first])
    audio = model.generate(lines[i], language_id="es", exaggeration=emotion, cfg_weight=0.5 if emotion < 0.8 else 0.4).squeeze().cpu().numpy()
    for v in others:
        sf.write(out[v], again(voices[v]), model.sr, subtype="PCM_16")
    sf.write(out[first], audio, model.sr, subtype="PCM_16")
