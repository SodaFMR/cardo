"""Sentences said to somebody else at home: how many held-out voices wake Cardo with each one.

    uv run python -m cardo_voice.wake_people es

Each line has the voices whose score reached the lowest limit, the ones that opened the panel at once and the ones whose words were
accepted, with the rules of `wake_confirm.py`. The names in `wake_text.OTHERS` came from here.
"""
from __future__ import annotations

import sys

import numpy as np
import torch

from . import synth
from .bench_asr import Recogniser
from .mix import SR
from .speech_embedding import load
from .wake_audit import ASR
from .wake_confirm import CONFIRMED, LOWEST, SURE, UNSURE
from .wake_text import closest
from .wake_train import CONTEXT, events, load_head, when

CERTAIN, VOICES = 0.995, 24
TEXTS = {
    "es": ["Oye Carlos, ven un momento", "Oye Carmen, ¿dónde estás?", "Oye Carla, mira esto", "Oye Marcos, ven aquí",
           "Oye cariño, ven un momento", "Carlos, la cena está lista", "Oye Siri, pon música", "Oye Google, pon música",
           "Oye, cuando puedas me llamas", "Oye, ¿cómo estás?", "Oye Pablo, ¿vienes?", "Hoy cargo yo con todo", "Oye, cálmate",
           "Oye Carolina, espera", "Oye Alejandro, ven", "Y Carlos también viene"],
    "en": ["Hey Carlos, come here", "Hey Carter, wait for me", "Hey Carla, look at this", "Hey Carl, how are you?", "Hey Karen, come here",
           "Hey Carol, dinner is ready", "Hey Siri, play some music", "Hey Google, play some music", "Hey Carmen, where are you?",
           "Hey Marco, listen", "Hey, can you help me?", "Hey, call me later", "Hey buddy, come over", "Hey, how's it going?",
           "Hey Harvey, sit down", "A car door was open"],
}


def main(lang: str) -> None:
    torch.set_num_threads(2)
    voices = synth.build_voices()
    pairs = synth.pairs_for(lang, voices)
    speakers = pairs[::len(pairs) // VOICES][:VOICES] if len(pairs) >= VOICES else synth.make_variants(pairs, VOICES)[:VOICES]
    say, embed, head, rec = synth.Synth(voices, threads=2), load(), load_head(lang), Recogniser(ASR[lang], lang, 2)
    rec.lead, rng = rec.lead[:0], np.random.default_rng(1)
    print("| Sentence | Heard | Panel at once | Accepted | Voices |\n|---|---|---|---|---|")
    for text in TEXTS[lang]:
        heard = opened = accepted = 0
        for who in speakers:
            x = say.render(who, text, who.speed)
            x = np.concatenate([np.zeros(2 * SR, np.float32), x / np.abs(x).max() * 0.3, np.zeros(5 * SR // 2, np.float32)])
            x = (x + rng.normal(0, 3e-4, len(x))).astype(np.float32)
            with torch.inference_mode():
                e = embed(torch.from_numpy(x)[None])[0].T[None]
                p = torch.sigmoid(head(torch.cat([e[..., :1].expand(-1, -1, CONTEXT), e], -1)))[0, 0].numpy()
            passed, top = [], [float(p[n:n + 12].max()) for n in events(p, LOWEST)]
            for n, best in zip(events(p, LOWEST), top):
                at = int((when(n) + 1) * SR)
                far = [closest(rec.text(x[max(0, at - 16 * SR // 10):at + 3 * k * SR // 10])[0], lang)[0] for k in range(8)]
                passed.append(min(far) <= (SURE if best >= CERTAIN else UNSURE) and far[-1] <= CONFIRMED)
            heard += bool(top)
            opened += any(best >= CERTAIN for best in top)
            accepted += any(passed)
        print(f"| {text} | {heard} | {opened} | {accepted} | {len(speakers)} |", flush=True)


if __name__ == "__main__":
    main(sys.argv[1])
