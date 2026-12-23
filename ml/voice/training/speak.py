"""Reads the sentences with the chosen voices, without emotion. For Spanish it only gives the way of speaking that lively.py copies. It can be stopped and
started again.

    python speak.py <folder of Qwen3-TTS 1.7B Base> <work folder> <Spanish or English> <minutes>

Reads <work folder>/texts.txt, one line per voice in turns, into <work folder>/speech/<voice>/<line>.wav. A card with 6 GB makes 4 to 5 hours of
speech in an hour.
"""
import sys
import time
from pathlib import Path

import soundfile as sf
import torch
from qwen_tts import Qwen3TTSModel

BATCH = 12


def main() -> None:
    folder, work, language, minutes = sys.argv[1], Path(sys.argv[2]), sys.argv[3], float(sys.argv[4])
    end = time.time() + 60 * minutes
    model = Qwen3TTSModel.from_pretrained(folder, device_map="cuda:0", dtype=torch.bfloat16, attn_implementation="sdpa")
    codec = model.model.speech_tokenizer
    whole = codec.decode

    def one_by_one(items):  # the codec needs more memory than the model when the whole batch goes in at once
        torch.cuda.empty_cache()
        parts = [whole([x]) for x in items]
        return [p[0][0] for p in parts], parts[0][1]

    codec.decode = one_by_one
    lines = (work / "texts.txt").read_text(encoding="utf-8").splitlines()
    voices = sorted(p.stem for p in (work / "voices").glob("*.wav"))
    known = {v: model.create_voice_clone_prompt(ref_audio=str(work / "voices" / f"{v}.wav"), ref_text=(work / "voices" / f"{v}.txt").read_text().strip())[0]
             for v in voices}
    for v in voices:
        (work / "speech" / v).mkdir(parents=True, exist_ok=True)

    def path(v: str, i: int) -> Path:
        return work / "speech" / v / f"{i:05d}.wav"

    todo = [(voices[i % len(voices)], i) for i in range(len(lines))]
    todo = [x for x in todo if not path(*x).exists()]
    for k in range(0, len(todo), 8 * BATCH):
        window = sorted(todo[k:k + 8 * BATCH], key=lambda x: len(lines[x[1]]))  # sentences of the same length go together
        for j in range(0, len(window), BATCH):
            if time.time() > end:
                return
            batch = window[j:j + BATCH]
            torch.manual_seed(batch[0][1])
            try:
                audio, rate = model.generate_voice_clone(
                    text=[lines[i] for _, i in batch], language=[language] * len(batch), voice_clone_prompt=[known[v] for v, _ in batch],
                    max_new_tokens=int(max(len(lines[i]) for _, i in batch) / 9 * 12.5) + 40)
            except torch.OutOfMemoryError:
                torch.cuda.empty_cache()
                continue
            for x, a in zip(batch, audio):
                sf.write(path(*x), a, rate, subtype="PCM_16")


main()
