"""Speech-recognition bench: word error rate, whole-command accuracy and speed of sherpa-onnx recognisers.

    uv run python -m cardo_voice.bench_asr run --model nemotron-3.5-560 --lang es     # cached per model and set
    uv run python -m cardo_voice.bench_asr speed --model nemotron-3.5-560 --lang es   # alone on the machine
    uv run python -m cardo_voice.bench_asr table

Texts are compared after the `:brain` normaliser, with digits spelled out and accents removed in Spanish, so "3" equals
"tres". `exact` is the share of utterances without a single error, which is what matters for a command.

Speed. A streaming model receives the clip in 100 ms pieces as a phone would, and `final` is the compute left once the
last piece has arrived. A non-streaming model starts then, so its `final` is the whole decode.
"""
from __future__ import annotations

import argparse
import json
import re
import statistics
import time
import unicodedata
from functools import cache

import numpy as np

from .asr_sets import load
from .mix import SR
from .models import OUT_DIR
from .normalize import normalize

M = OUT_DIR / "models"
OUT = OUT_DIR / "asr" / "results"
SETS = ("commands", "noisy", "car", "names", "phone", "read")
P = "sherpa-onnx-"
TRANSDUCER = ("encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx")
MODELS: dict[str, tuple[str, str, tuple[str, ...]]] = {  # name -> (directory, engine, languages)
    "nemotron-3.5-160": (P + "nemotron-3.5-asr-streaming-0.6b-160ms-int8-2026-06-11", "online", ("en", "es")),
    "nemotron-3.5-560": (P + "nemotron-3.5-asr-streaming-0.6b-560ms-int8-2026-06-11", "online", ("en", "es")),
    "nemotron-en-160": (P + "nemotron-speech-streaming-en-0.6b-160ms-int8-2026-04-25", "online", ("en",)),
    "nemotron-en-560": (P + "nemotron-speech-streaming-en-0.6b-560ms-int8-2026-04-25", "online", ("en",)),
    "parakeet-unified-560": (P + "nemo-parakeet-unified-en-0.6b-int8-streaming-560ms", "online", ("en",)),
    "fastconformer-en-480": (P + "nemo-streaming-fast-conformer-transducer-en-480ms-int8", "online", ("en",)),
    "fastconformer-en-80": (P + "nemo-streaming-fast-conformer-transducer-en-80ms-int8", "online", ("en",)),
    "kroko-en": (P + "streaming-zipformer-en-kroko-2025-08-06", "online", ("en",)),
    "kroko-es": (P + "streaming-zipformer-es-kroko-2025-08-06", "online", ("es",)),
    "fastconformer-es": (P + "nemo-fast-conformer-transducer-es-1424-int8", "offline", ("es",)),
    "fastconformer-4lang": (P + "nemo-fast-conformer-transducer-en-de-es-fr-14288-int8", "offline", ("en", "es")),
    "parakeet-110m-en": (P + "nemo-parakeet_tdt_transducer_110m-en-36000-int8", "offline", ("en",)),
    "parakeet-0.6b-v3": (P + "nemo-parakeet-tdt-0.6b-v3-int8", "offline", ("en", "es")),
    "parakeet-0.6b-redux": (P + "nemo-parakeet-tdt-0.6b-redux-int8", "offline", ("en", "es")),
    "moonshine-base-en": (P + "moonshine-base-en-quantized-2026-02-27", "moonshine", ("en",)),
    "cohere-nano": (P + "cohere-transcribe-2.0-nano-int8", "cohere", ("en", "es")),
    "canary-180m": (P + "nemo-canary-180m-flash-en-es-de-fr-int8", "canary", ("en", "es")),
    "whisper-base": (P + "whisper-base", "whisper", ("en", "es")),
    "whisper-small": (P + "whisper-small", "whisper", ("en", "es")),
}


class Recogniser:
    def __init__(self, name: str, lang: str, threads: int) -> None:
        import sherpa_onnx as so

        folder, self.engine, _ = MODELS[name]
        d, self.lang, self.prompted = M / folder, lang, name.startswith("nemotron-3.5")
        self.lead = np.random.default_rng(0).normal(0, 3e-4, SR // 2).astype(np.float32)
        tokens = str(d / "tokens.txt")
        if self.engine in ("online", "offline"):
            files = [str(d / f) if (d / f).exists() else str(d / f.replace(".int8", "")) for f in TRANSDUCER]
        if self.engine == "online":
            self.rec = so.OnlineRecognizer.from_transducer(tokens, *files, num_threads=threads)
        elif self.engine == "offline":
            self.rec = so.OfflineRecognizer.from_transducer(*files, tokens, num_threads=threads, model_type="nemo_transducer")
        elif self.engine == "moonshine":
            self.rec = so.OfflineRecognizer.from_moonshine_v2(str(d / "encoder_model.ort"), str(d / "decoder_model_merged.ort"),
                                                              tokens, num_threads=threads)
        elif self.engine == "cohere":
            self.rec = so.OfflineRecognizer.from_cohere_transcribe(str(d / "encoder.int8.onnx"), str(d / "decoder.int8.onnx"),
                                                                   tokens, num_threads=threads, language=lang)
        elif self.engine == "canary":
            self.rec = so.OfflineRecognizer.from_nemo_canary(str(d / "encoder.int8.onnx"), str(d / "decoder.int8.onnx"),
                                                             tokens, src_lang=lang, tgt_lang=lang, num_threads=threads)
        else:
            size = name.split("-")[1]
            self.rec = so.OfflineRecognizer.from_whisper(str(d / f"{size}-encoder.int8.onnx"), str(d / f"{size}-decoder.int8.onnx"),
                                                         str(d / f"{size}-tokens.txt"), language=lang, num_threads=threads)

    @property
    def streaming(self) -> bool:
        return self.engine == "online"

    def text(self, audio: np.ndarray, piece: int = SR // 10) -> tuple[str, float, float, list[tuple[float, str]]]:
        """(text, compute after the last sample arrived, all compute, partial texts with their audio time), in seconds.

        Half a second of faint room noise comes first, as in the app, where the microphone is open before the user speaks.
        """
        audio = np.concatenate([self.lead, audio])
        t0 = time.perf_counter()
        s = self.rec.create_stream()
        if not self.streaming:
            s.accept_waveform(SR, audio)
            self.rec.decode_stream(s)
            dt = time.perf_counter() - t0
            return s.result.text, dt, dt, []
        if self.prompted:
            s.set_option("language", {"en": "en-US", "es": "es-ES"}[self.lang])
        partials: list[tuple[float, str]] = []
        for i in range(0, len(audio), piece):
            s.accept_waveform(SR, audio[i:i + piece])
            while self.rec.is_ready(s):
                self.rec.decode_stream(s)
            now = self.rec.get_result(s)
            if now and (not partials or partials[-1][1] != now):
                partials.append(((i + piece - len(self.lead)) / SR, now))
        t1 = time.perf_counter()
        s.accept_waveform(SR, np.zeros(int(0.7 * SR), np.float32))
        s.input_finished()
        while self.rec.is_ready(s):
            self.rec.decode_stream(s)
        text = self.rec.get_result(s)
        t2 = time.perf_counter()
        return text, t2 - t1, t2 - t0, partials


# ---------------------------------------------------------------- scoring
UNITS = {"en": "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen "
               "eighteen nineteen".split(),
         "es": "cero uno dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciseis diecisiete "
               "dieciocho diecinueve veinte veintiuno veintidos veintitres veinticuatro veinticinco veintiseis veintisiete "
               "veintiocho veintinueve".split()}
TENS = {"en": "_ _ twenty thirty forty fifty sixty seventy eighty ninety".split(),
        "es": "_ _ veinte treinta cuarenta cincuenta sesenta setenta ochenta noventa".split()}
HUNDREDS_ES = "_ ciento doscientos trescientos cuatrocientos quinientos seiscientos setecientos ochocientos novecientos".split()


@cache
def spell(n: int, lang: str) -> str:
    if n < len(UNITS[lang]):
        return UNITS[lang][n]
    if n < 100:
        t, u = divmod(n, 10)
        return TENS[lang][t] + ("" if not u else f" {UNITS[lang][u]}" if lang == "en" else f" y {UNITS[lang][u]}")
    if n < 1000:
        h, r = divmod(n, 100)
        head = f"{UNITS['en'][h]} hundred" if lang == "en" else "cien" if n == 100 else HUNDREDS_ES[h]
        return head + (f" {spell(r, lang)}" if r else "")
    if n < 1_000_000:
        k, r = divmod(n, 1000)
        head = f"{spell(k, lang)} thousand" if lang == "en" else "mil" if k == 1 else f"{spell(k, lang)} mil"
        return head + (f" {spell(r, lang)}" if r else "")
    return " ".join(UNITS[lang][int(c)] for c in str(n))


SAME = {"en": {"whatsapp": "whats app", "wifi": "wi fi", "okay": "ok", "dr": "doctor", "mum": "mom", "%": "percent", "+": "plus"},
        "es": {"wasap": "whatsapp", "wifi": "wi fi", "%": "por ciento", "+": "mas", "dr": "doctor", "dra": "doctora"}}


def words(text: str, lang: str) -> list[str]:
    t = normalize(text)
    t = re.sub(r"(\d+):00\b", r"\1", t)
    t = re.sub(r"(\d)[.,](?=\d{3}\b)", r"\1", t)
    t = re.sub(r"\d+", lambda m: f" {spell(int(m.group()), lang)} ", t)
    t = re.sub(r"[-:.,/'*]", " ", t).replace("%", " % ").replace("+", " + ")
    t = "".join(c for c in unicodedata.normalize("NFD", t) if unicodedata.category(c) != "Mn")
    return " ".join(SAME[lang].get(w, w) for w in t.split()).split()


def score(refs: list[str], hyps: list[str], lang: str) -> dict:
    from rapidfuzz.distance import Levenshtein

    pairs = [(words(r, lang), words(h, lang)) for r, h in zip(refs, hyps)]
    errors = [Levenshtein.distance(r, h) for r, h in pairs]
    glued = [Levenshtein.distance(r, h) == 0 or "".join(r) == "".join(h) for r, h in pairs]
    return {"wer": 100 * sum(errors) / sum(len(r) for r, _ in pairs), "exact": 100 * sum(glued) / len(pairs), "n": len(pairs)}


def path(name: str, lang: str):
    return OUT / f"{name}--{lang}.json"


def run(name: str, lang: str, threads: int, sets: list[str], limit: int) -> None:
    rec = Recogniser(name, lang, threads)
    OUT.mkdir(parents=True, exist_ok=True)
    done = json.loads(path(name, lang).read_text()) if path(name, lang).exists() else {}
    for s in sets:
        if s in done:
            continue
        clips, refs = load(f"{lang}-{s}")
        step = max(1, len(clips) // limit)
        clips, refs = clips[::step][:limit], refs[::step][:limit]
        hyps = [rec.text(c)[0] for c in clips]
        done[s] = {**score(refs, hyps, lang), "hyps": hyps, "refs": refs}
        path(name, lang).write_text(json.dumps(done, ensure_ascii=False, indent=0), encoding="utf-8")
        print(f"{name} {lang} {s}: WER {done[s]['wer']:.1f} exact {done[s]['exact']:.1f} n={len(refs)}", flush=True)


def speed(name: str, lang: str, clips: int = 12) -> None:
    folder = M / MODELS[name][0]
    audio = [c for c in load(f"{lang}-commands")[0] if 2.5 <= len(c) / SR <= 4.5][:clips]
    out = {"disk_mb": sum(f.stat().st_size for f in folder.iterdir() if f.suffix in (".onnx", ".ort", ".txt")) / 1e6}
    for threads in (1, 2, 4):
        rec = Recogniser(name, lang, threads)
        rec.text(audio[0])
        r = [(rec.text(c), len(c) / SR) for c in audio]
        out[f"final_ms_{threads}t"] = 1000 * statistics.median(x[0][1] for x in r)
        out[f"rtf_{threads}t"] = sum(x[0][2] for x in r) / sum(x[1] for x in r)
        if threads == 2 and rec.streaming:
            out["first_partial_s"] = statistics.median(x[0][3][0][0] for x in r if x[0][3])
    p = OUT / f"speed--{name}--{lang}.json"
    p.write_text(json.dumps(out), encoding="utf-8")
    print(name, lang, json.dumps({k: round(v, 3) for k, v in out.items()}), flush=True)


def table() -> None:
    for lang in ("en", "es"):
        print(f"\n| {lang.upper()} model | stream | " + " | ".join(f"{s} WER/exact" for s in SETS) + " | MB | RTF 2t | final 2t ms |")
        print("|" + "---|" * (len(SETS) + 5))
        for name, (_, engine, langs) in MODELS.items():
            if lang not in langs or not path(name, lang).exists():
                continue
            d = json.loads(path(name, lang).read_text(encoding="utf-8"))
            sp = OUT / f"speed--{name}--{lang}.json"
            v = json.loads(sp.read_text()) if sp.exists() else {}
            cells = [f"{x['wer']:.1f} / {x['exact']:.0f}" if (x := (score(d[s]['refs'], d[s]['hyps'], lang) if s in d else None)) else "-"
                     for s in SETS]
            print(f"| {name} | {'yes' if engine == 'online' else 'no'} | " + " | ".join(cells)
                  + (f" | {v['disk_mb']:.0f} | {v['rtf_2t']:.2f} | {v['final_ms_2t']:.0f} |" if v else " | - | - | - |"))


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["run", "speed", "table"])
    ap.add_argument("--model", choices=list(MODELS))
    ap.add_argument("--lang", choices=["en", "es"])
    ap.add_argument("--threads", type=int, default=1)
    ap.add_argument("--sets", nargs="+", default=list(SETS))
    ap.add_argument("--limit", type=int, default=160)
    a = ap.parse_args()
    if a.cmd == "run":
        run(a.model, a.lang, a.threads, a.sets, a.limit)
    elif a.cmd == "speed":
        speed(a.model, a.lang)
    else:
        table()
