"""Wake-word bake-off: sherpa-onnx open-vocabulary KWS + a second-stage transcript check.

    uv run python -m cardo_voice.bench_wake keywords                     # write out/wake/kw/*.txt via text2token
    uv run python -m cardo_voice.bench_wake sweep --set posq --models giga-int8 --kwsets K1 K2 \
        --boosts 1 2 --thresholds 0.1 0.2 0.3                               # first stage, cached per config
    uv run python -m cardo_voice.bench_wake stage2 --asr whisper-small --set pos --configs 'giga-int8__K2__b1__*'
    uv run python -m cardo_voice.bench_wake report                       # results.csv / results.json + tables
    uv run python -m cardo_voice.bench_wake rtf --config giga-int8__K2__b1__t0.2

First stage. Each file is streamed through `KeywordSpotter` in 20 ms chunks (8 files per `decode_streams` batch,
1 onnx thread, `WORKERS` processes); a hit is the keyword plus the number of seconds fed when it fired, i.e. the
"hit end sample" the app sees. Hits are cached as `out/wake/hits/<set>/<config>.json`, one file per
(model, keyword set, boost, threshold); a cached config is never rerun. Positives are fed up to
`wake_end_s + POS_TAIL_S` (a hit later than `MAX_LATENCY_S` after the wake phrase is a miss anyway).

Second stage (re-runnable, pluggable ASR). For each cached hit the window [hit - PREROLL_S, end] is decoded by an
offline recognizer with the language auto-detected; `end` is the clip end, or hit + CORPUS_TAIL_S for the long
corpus files. The text passes when `wakecheck.starts_with_wake` accepts it (the `:brain` TextNormalizer + WakeWord rules).
Transcripts are cached per (asr, path, start, end) in `out/wake/asr/<asr>.jsonl`, so another ASR only
needs an `ASR_MODELS` entry and a rerun of `stage2` and `report`.

Sets: `pos` (positives, wake segment >= MIN_WAKE_S), `posq` / `pos16` (every 4th / 16th base clip of `pos`, with all
its SNR copies), `corpus` (LibriSpeech + MLS read speech), `synth` (hard negatives + wake-free commands, clean + one noisy copy).
"""
from __future__ import annotations

import argparse
import csv
import fnmatch
import json
import statistics
import time
from collections import Counter, defaultdict
from dataclasses import dataclass
from pathlib import Path

import numpy as np
import soundfile as sf

from . import models
from .wakecheck import starts_with_wake

SR = 16000
OUT = models.OUT_DIR / "wake"
FIX = models.OUT_DIR / "fixtures"
MODELS_DIR = models.OUT_DIR / "models"

CHUNK = 320            # 20 ms per accept_waveform, like a mic callback
BATCH = 8              # streams per decode_streams call
WORKERS = 6
TAIL_PAD_S = 0.66      # silence appended before input_finished (sherpa-onnx's own examples)
POS_TAIL_S = 2.0       # positives are fed up to wake_end + this
MIN_WAKE_S = 0.25      # shorter wake renders are degenerate
MAX_LATENCY_S = 1.0    # a positive counts as detected by a hit in [wake_start, wake_end + MAX_LATENCY_S]
PREROLL_S = 1.0        # global constraint: ASR window starts 1.0 s before the hit
CORPUS_TAIL_S = 4.0    # ASR window end for corpus hits (clip end otherwise)
THRESHOLDS = (0.05, 0.1, 0.15, 0.2, 0.25, 0.3, 0.35, 0.4, 0.5, 0.6)

# ---------------------------------------------------------------- models and keyword spellings
GIGA = "sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01"
ZHEN = "sherpa-onnx-kws-zipformer-zh-en-3M-2025-12-20"
ESKWS = "sherpa-onnx-kws-zipformer-es-3M-2026-08-08"
KWS_MODELS = {
    # int8 encoder + joiner from the main archive: the size a phone would ship (the separate "-mobile" archive
    # fails in sherpa-onnx 2.0.1 with a static-shape Reshape error in /downsample, so it is not runnable).
    "giga-int8": dict(dir=GIGA, enc="encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                      dec="decoder-epoch-12-avg-2-chunk-16-left-64.onnx",
                      join="joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx", tokens_type="bpe", spell="en"),
    "giga-fp32": dict(dir=GIGA, enc="encoder-epoch-12-avg-2-chunk-16-left-64.onnx",
                      dec="decoder-epoch-12-avg-2-chunk-16-left-64.onnx",
                      join="joiner-epoch-12-avg-2-chunk-16-left-64.onnx", tokens_type="bpe", spell="en"),
    "zhen-int8": dict(dir=ZHEN, enc="encoder-epoch-13-avg-2-chunk-16-left-64.int8.onnx",
                      dec="decoder-epoch-13-avg-2-chunk-16-left-64.onnx",
                      join="joiner-epoch-13-avg-2-chunk-16-left-64.int8.onnx", tokens_type="phone+ppinyin", spell="zhen"),
    # Third-party Spanish KWS (jguerrisi, Hugging Face, Apache-2.0 per its card; trained on
    # MLS Spanish train + Piper-synthesized distress keywords). Added because both official models miss Spanish.
    "es-int8": dict(dir=ESKWS, enc="encoder-epoch-20-avg-2-chunk-16-left-64.int8.onnx",
                    dec="decoder-epoch-20-avg-2-chunk-16-left-64.onnx",
                    join="joiner-epoch-20-avg-2-chunk-16-left-64.int8.onnx", tokens_type="bpe", spell="es"),
}
ESKWS_FILES = {  # sha256 of our download from huggingface.co/jguerrisi/sherpa-onnx-kws-zipformer-es-3M-2026-08-08 (main)
    "encoder-epoch-20-avg-2-chunk-16-left-64.int8.onnx": "9be6dc2de54bd741abd53b45c0563ad27b8facfc375b6f5ff016a8528ee28595",
    "decoder-epoch-20-avg-2-chunk-16-left-64.onnx": "61e75374f546c07b404f93509157a54b1d2f53d00a648bdd5de08599c711a7ae",
    "joiner-epoch-20-avg-2-chunk-16-left-64.int8.onnx": "fe70980bbc5a9e7b40a24b1e3f8fee5400683b88fcd9eec09e69d5be28ac6777",
    "bpe.model": "21661e7892f33bd7495bea5f319f6edf45eed681c1f5afbc0a275b5d30625838",
    "tokens.txt": "556298e4c8e3173076a285f9b9191e2aceb8d476aed02dcb87f25f9db2ac1142",
}

# Spelling name -> text for text2token. BPE models spell words; the zh-en model maps words through a lexicon
# (CMU-style phones, `ZHEN_LEXICON`) and CJK characters through pypinyin.
BPE_SPELLINGS = {
    "CARDO": "CARDO", "HEY_CARDO": "HEY CARDO", "OYE_CARDO": "OYE CARDO",
    "KARDO": "KARDO", "CAR_DO": "CAR DO", "CAR_THOUGH": "CAR THOUGH",          # /ˈkaɾðo/: ð as in "though"
    "OH_YEAH_CARDO": "OH YEAH CARDO", "OY_YEAH_CARDO": "OY YEAH CARDO",       # Spanish "oye" /ˈoʝe/
}
ZHEN_LEXICON = {
    "HEY": "HH EY1", "OYE": "OY1", "OYE_ES": "OW1 Y EY0",
    "CARDO": "K AA1 R D OW0", "CARDO_DH": "K AA1 R DH OW0", "CARDO_O1": "K AA1 R D OW1",
}
ZHEN_SPELLINGS = {
    "CARDO": "CARDO", "HEY_CARDO": "HEY CARDO", "OYE_CARDO": "OYE CARDO",
    "CARDO_DH": "CARDO_DH", "CARDO_O1": "CARDO_O1", "OYE_ES_CARDO": "OYE_ES CARDO", "KADUO": "卡多",
}
ES_SPELLINGS = {  # the Spanish model's BPE is lowercase
    "CARDO": "cardo", "HEY_CARDO": "hey cardo", "OYE_CARDO": "oye cardo", "EY_CARDO": "ey cardo", "CAR_DO": "car do",
}
SPELLINGS = {"en": BPE_SPELLINGS, "zhen": ZHEN_SPELLINGS, "es": ES_SPELLINGS}
BASE_SETS = {"K1": ("CARDO",), "K2": ("CARDO", "HEY_CARDO", "OYE_CARDO")}
# K3 = K2 + the phonetic spellings that helped in the per-spelling screen (see docs/benchmarks/voice-bakeoff.md).
K3_EXTRA = {"en": ("CAR_DO", "CAR_THOUGH"), "zhen": ("CARDO_O1",), "es": ("EY_CARDO", "CAR_DO")}


def spellings_for(model: str) -> dict[str, str]:
    return SPELLINGS[KWS_MODELS[model]["spell"]]


def kwset_members(model: str, kwset: str) -> tuple[str, ...]:
    """`K1`, `K2`, `K3`, or `S:<spelling>` for a single spelling (the screen)."""
    if kwset.startswith("S:"):
        return (kwset[2:],)
    if kwset == "K3":
        return BASE_SETS["K2"] + K3_EXTRA[KWS_MODELS[model]["spell"]]
    return BASE_SETS[kwset]


def keywords_text(model: str, kwset: str) -> str:
    import sherpa_onnx as so

    spec = KWS_MODELS[model]
    d = MODELS_DIR / spec["dir"]
    names = kwset_members(model, kwset)
    texts = [spellings_for(model)[n] for n in names]
    if spec["tokens_type"] == "bpe":
        toks = so.text2token(texts, tokens=str(d / "tokens.txt"), tokens_type="bpe", bpe_model=str(d / "bpe.model"))
    else:
        lex = OUT / "kw" / "zhen-lexicon.txt"
        lex.parent.mkdir(parents=True, exist_ok=True)
        lex.write_text("".join(f"{w} {p}\n" for w, p in ZHEN_LEXICON.items()), encoding="utf-8")
        toks = so.text2token(texts, tokens=str(d / "tokens.txt"), tokens_type="phone+ppinyin", lexicon=str(lex))
    if len(toks) != len(names):
        raise ValueError(f"{model}/{kwset}: some spelling has tokens outside tokens.txt")
    return "".join(f"{' '.join(t)} @{n}\n" for n, t in zip(names, toks))


def keywords_file(model: str, kwset: str) -> Path:
    p = OUT / "kw" / f"{model}__{kwset.replace(':', '-')}.txt"
    text = keywords_text(model, kwset)
    if not p.exists() or p.read_text(encoding="utf-8") != text:
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding="utf-8")
    return p


# ---------------------------------------------------------------- configs
@dataclass(frozen=True)
class Config:
    model: str
    kwset: str
    boost: float
    threshold: float

    @property
    def id(self) -> str:
        return f"{self.model}__{self.kwset.replace(':', '-')}__b{self.boost:g}__t{self.threshold:g}"

    @staticmethod
    def parse(cid: str) -> "Config":
        model, kwset, b, t = cid.split("__")
        if kwset.startswith("S-"):
            kwset = "S:" + kwset[2:]
        return Config(model, kwset, float(b[1:]), float(t[1:]))

    @property
    def family(self) -> str:
        return self.id.rsplit("__t", 1)[0]


def make_spotter(cfg: Config, threads: int = 1):
    import sherpa_onnx as so

    spec = KWS_MODELS[cfg.model]
    d = MODELS_DIR / spec["dir"]
    if spec["dir"] == ESKWS:  # loose files, not a candidates.json archive: check them here
        for name, sha in ESKWS_FILES.items():
            if models.sha256_of(d / name) != sha:
                raise ValueError(f"{d / name}: sha256 mismatch")
    return so.KeywordSpotter(tokens=str(d / "tokens.txt"), encoder=str(d / spec["enc"]), decoder=str(d / spec["dec"]),
                             joiner=str(d / spec["join"]), keywords_file=str(keywords_file(cfg.model, cfg.kwset)),
                             num_threads=threads, keywords_score=cfg.boost, keywords_threshold=cfg.threshold)


# ---------------------------------------------------------------- data sets
def _read_jsonl(path: Path) -> list[dict]:
    with open(path, encoding="utf-8") as f:
        return [json.loads(line) for line in f]


def wake_seconds(row: dict) -> float:
    return row["wake_end_s"] - row["wake_start_s"]


def split_positives(rows: list[dict], min_wake_s: float = MIN_WAKE_S) -> tuple[list[dict], list[dict]]:
    """(kept, excluded): drops degenerate wake renders shorter than `min_wake_s`."""
    kept = [r for r in rows if wake_seconds(r) >= min_wake_s]
    return kept, [r for r in rows if wake_seconds(r) < min_wake_s]


def quarter(rows: list[dict], every: int = 4) -> list[dict]:
    """Every `every`-th base clip (by its number), with all of that clip's SNR copies, so SNRs stay paired."""
    return [r for r in rows if int(r["base_id"].rsplit("-", 1)[1]) % every == 0]


POS_SETS = {"pos": 1, "posq": 4, "pos16": 16}  # name -> keep every n-th base clip
SETS = (*POS_SETS, "corpus", "synth")


def load_set(name: str) -> list[dict]:
    if name in POS_SETS:
        kept, _ = split_positives(_read_jsonl(FIX / "positives.jsonl"))
        return quarter(kept, POS_SETS[name]) if POS_SETS[name] > 1 else kept
    neg = _read_jsonl(FIX / "negatives.jsonl")
    if name == "corpus":
        return [r for r in neg if r["kind"] == "corpus"]
    if name == "synth":
        return [r for r in neg if r["kind"] in ("hard_negative", "command")]
    raise ValueError(name)


# ---------------------------------------------------------------- first stage
def row_id(r: dict) -> str:
    """Positives and synthesized negatives have an `id`; corpus rows are keyed by path."""
    return r.get("id") or r["path"]


_SPOTTERS: dict[str, object] = {}


def _feed_end(row: dict) -> float | None:
    return row["wake_end_s"] + POS_TAIL_S if row.get("kind") == "positive" else None


def spot_files(cfg: Config, rows: list[dict]) -> dict[str, list[list]]:
    """Stream `rows` through the spotter in batches; returns {id: [[seconds_fed, keyword], ...]} (only files with hits)."""
    kws = _SPOTTERS.get(cfg.id)
    if kws is None:
        kws = _SPOTTERS[cfg.id] = make_spotter(cfg)
    hits: dict[str, list[list]] = {}
    for b in range(0, len(rows), BATCH):
        group = rows[b:b + BATCH]
        audio = []
        for r in group:
            a, sr = sf.read(FIX / r["path"], dtype="float32")
            assert sr == SR, r["path"]
            end = _feed_end(r)
            if end is not None:
                a = a[: int(end * SR)]
            audio.append(np.concatenate([a, np.zeros(int(TAIL_PAD_S * SR), np.float32)]))
        streams = [kws.create_stream() for _ in group]
        fed = [0] * len(group)
        while any(f < len(a) for f, a in zip(fed, audio)):
            for k, (s, a) in enumerate(zip(streams, audio)):
                if fed[k] < len(a):
                    s.accept_waveform(SR, a[fed[k]:fed[k] + CHUNK])
                    fed[k] = min(len(a), fed[k] + CHUNK)
                    if fed[k] >= len(a):
                        s.input_finished()
            while True:
                ready = [k for k, s in enumerate(streams) if kws.is_ready(s)]
                if not ready:
                    break
                kws.decode_streams([streams[k] for k in ready])
                for k in ready:
                    kw = kws.get_result(streams[k])
                    if kw:
                        hits.setdefault(row_id(group[k]), []).append([round(fed[k] / SR, 4), kw])
                        kws.reset_stream(streams[k])
    return hits


def _spot_job(job: tuple[str, list[dict]]) -> tuple[str, dict, float]:
    cid, rows = job
    t0 = time.perf_counter()
    hits = spot_files(Config.parse(cid), rows)
    return cid, hits, time.perf_counter() - t0


def hits_path(set_name: str, cid: str) -> Path:
    return OUT / "hits" / set_name / f"{cid}.json"


def _pool(workers: int, initializer=None, initargs=()):
    import multiprocessing as mp

    return mp.get_context("spawn").Pool(workers, initializer=initializer, initargs=initargs)


def sweep(set_name: str, configs: list[Config], workers: int = WORKERS, shard: int = 64) -> None:
    rows = load_set(set_name)
    todo = [c for c in configs if not hits_path(set_name, c.id).exists()]
    print(f"{set_name}: {len(rows)} files, {sum(r['duration_s'] for r in rows) / 3600:.2f} h; "
          f"{len(configs) - len(todo)} cached, {len(todo)} to run", flush=True)
    if not todo:
        return
    for c in todo:
        keywords_file(c.model, c.kwset)  # fail early on bad spellings
    jobs = [(c.id, rows[i:i + shard]) for c in todo for i in range(0, len(rows), shard)]
    left = Counter(cid for cid, _ in jobs)
    acc: dict[str, dict] = defaultdict(dict)
    cpu: Counter = Counter()
    t0 = time.perf_counter()
    with _pool(workers) as pool:
        for cid, hits, dt in pool.imap_unordered(_spot_job, jobs):
            acc[cid].update(hits)
            cpu[cid] += dt
            left[cid] -= 1
            if left[cid] == 0:
                p = hits_path(set_name, cid)
                p.parent.mkdir(parents=True, exist_ok=True)
                p.write_text(json.dumps({"config": cid, "set": set_name, "n_files": len(rows), "cpu_s": round(cpu[cid], 1),
                                         "hits": acc.pop(cid)}), encoding="utf-8")
                print(f"  {cid}: {sum(len(v) for v in json.loads(p.read_text())['hits'].values())} hits, "
                      f"cpu {cpu[cid]:.0f} s, elapsed {time.perf_counter() - t0:.0f} s", flush=True)


def load_hits(set_name: str, cid: str) -> dict[str, list[list]] | None:
    """Cached hits of a config; `a+b` is two spotters running side by side (any hit wakes): the union of both."""
    if "+" in cid:
        parts = [load_hits(set_name, c) for c in cid.split("+")]
        if any(p is None for p in parts):
            return None
        out: dict[str, list[list]] = defaultdict(list)
        for p in parts:
            for fid, hs in p.items():
                out[fid] += hs
        return {fid: sorted(hs) for fid, hs in out.items()}
    p = hits_path(set_name, cid)
    return json.loads(p.read_text(encoding="utf-8"))["hits"] if p.exists() else None


def has_hits(set_name: str, cid: str) -> bool:
    return all(hits_path(set_name, c).exists() for c in cid.split("+"))


def cached_configs(set_name: str) -> list[str]:
    return sorted(p.stem for p in (OUT / "hits" / set_name).glob("*.json"))


# ---------------------------------------------------------------- scoring helpers (pure)
def detecting_hit(hits: list[list], wake_start: float, wake_end: float, max_latency: float = MAX_LATENCY_S) -> float | None:
    """Time of the first hit inside [wake_start, wake_end + max_latency], or None (a miss)."""
    for t, _ in hits:
        if wake_start <= t <= wake_end + max_latency:
            return t
    return None


def asr_window(hit_t: float, clip_s: float, kind: str, preroll: float = PREROLL_S,
               corpus_tail: float = CORPUS_TAIL_S) -> tuple[int, int]:
    """Sample range the second stage decodes for a hit at `hit_t` s."""
    start = max(0.0, hit_t - preroll)
    end = min(clip_s, hit_t + corpus_tail) if kind == "corpus" else clip_s
    return int(round(start * SR)), int(round(end * SR))


def per_hour(count: int, hours: float) -> float:
    return count / hours if hours > 0 else float("nan")


def pick_normal(points: list[dict], min_recall: float, max_fa_h: float) -> dict | None:
    """Among operating points meeting both targets, the one with the most recall, ties to fewer FAs before the
    second stage. Each point needs `recall` and `fa_h_after`, `fa_h_before`."""
    ok = [p for p in points if p["recall"] >= min_recall and p["fa_h_after"] <= max_fa_h]
    return max(ok, key=lambda p: (p["recall"], -p["fa_h_before"])) if ok else None


# ---------------------------------------------------------------- second stage
ASR_MODELS = {
    # name -> (model dir, file prefix); whisper int8, language auto-detected.
    "whisper-tiny": ("sherpa-onnx-whisper-tiny", "tiny"),
    "whisper-base": ("sherpa-onnx-whisper-base", "base"),
    "whisper-small": ("sherpa-onnx-whisper-small", "small"),
}
_REC = None


def make_recognizer(asr: str, threads: int = 1):
    import sherpa_onnx as so

    d, p = ASR_MODELS[asr]
    d = MODELS_DIR / d
    return so.OfflineRecognizer.from_whisper(encoder=str(d / f"{p}-encoder.int8.onnx"), decoder=str(d / f"{p}-decoder.int8.onnx"),
                                             tokens=str(d / f"{p}-tokens.txt"), language="", task="transcribe",
                                             num_threads=threads)


def _asr_init(asr: str) -> None:
    global _REC
    _REC = make_recognizer(asr)


def _asr_job(job: tuple[str, int, int]) -> tuple[str, int, int, str, str]:
    path, s0, s1 = job
    a, _ = sf.read(FIX / path, dtype="float32", start=s0, stop=s1)
    s = _REC.create_stream()
    s.accept_waveform(SR, a)
    _REC.decode_stream(s)
    return path, s0, s1, s.result.text, getattr(s.result, "lang", "")


def asr_cache_path(asr: str) -> Path:
    return OUT / "asr" / f"{asr}.jsonl"


def load_asr_cache(asr: str) -> dict[tuple[str, int, int], str]:
    p = asr_cache_path(asr)
    if not p.exists():
        return {}
    out = {}
    for row in _read_jsonl(p):
        out[(row["path"], row["s0"], row["s1"])] = row["text"]
    return out


def stage2_windows(set_name: str, cid: str, rows_by_id: dict[str, dict]) -> list[tuple[str, int, int]]:
    hits = load_hits(set_name, cid) or {}
    wins = []
    for fid, hs in hits.items():
        r = rows_by_id[fid]
        if r["kind"] == "positive":
            t = detecting_hit(hs, r["wake_start_s"], r["wake_end_s"])
            ts = [] if t is None else [t]
        else:
            ts = [t for t, _ in hs]
        wins += [(r["path"], *asr_window(t, r["duration_s"], r["kind"])) for t in ts]
    return wins


def stage2(asr: str, set_name: str, patterns: list[str], workers: int = WORKERS) -> None:
    rows_by_id = {row_id(r): r for r in load_set(set_name)}
    cids = [c for c in cached_configs(set_name) if any(fnmatch.fnmatch(c, p) for p in patterns)]
    cids += [p for p in patterns if "+" in p and has_hits(set_name, p)]  # combos are given literally
    cache = load_asr_cache(asr)
    todo = sorted({w for c in cids for w in stage2_windows(set_name, c, rows_by_id)} - cache.keys())
    print(f"stage2 {asr} {set_name}: {len(cids)} configs, {len(todo)} windows to decode", flush=True)
    if not todo:
        return
    p = asr_cache_path(asr)
    p.parent.mkdir(parents=True, exist_ok=True)
    t0 = time.perf_counter()
    with open(p, "a", encoding="utf-8") as f, _pool(workers, _asr_init, (asr,)) as pool:
        for i, (path, s0, s1, text, lang) in enumerate(pool.imap_unordered(_asr_job, todo, chunksize=4), 1):
            f.write(json.dumps({"path": path, "s0": s0, "s1": s1, "text": text, "lang": lang}, ensure_ascii=False) + "\n")
            if i % 500 == 0:
                f.flush()
                print(f"  {i}/{len(todo)} in {time.perf_counter() - t0:.0f} s", flush=True)


# ---------------------------------------------------------------- scoring
SNR_KEYS = ("clean", "20", "10", "5")


def snr_key(row: dict) -> str:
    return "clean" if row.get("snr") is None else str(row["snr"])


class Scorer:
    """Turns cached hits (+ cached transcripts of one ASR) into counts. `after` values are None when a needed
    transcript is not in the cache yet (run `stage2` first)."""

    def __init__(self, asr: str | None = None) -> None:
        self.asr = asr
        self.cache = load_asr_cache(asr) if asr else {}
        self._rows: dict[str, dict[str, dict]] = {}

    def rows(self, set_name: str) -> dict[str, dict]:
        if set_name not in self._rows:
            self._rows[set_name] = {row_id(r): r for r in load_set(set_name)}
        return self._rows[set_name]

    def passes(self, r: dict, t: float) -> bool | None:
        """Second stage for a hit at `t` in clip `r`; None if not decoded with this ASR."""
        text = self.cache.get((r["path"], *asr_window(t, r["duration_s"], r["kind"])))
        return None if text is None else starts_with_wake(text)

    def transcript(self, r: dict, t: float) -> str | None:
        return self.cache.get((r["path"], *asr_window(t, r["duration_s"], r["kind"])))

    def positives(self, set_name: str, cid: str) -> dict:
        hits = load_hits(set_name, cid) or {}
        by: dict[tuple[str, str], Counter] = defaultdict(Counter)
        unknown = 0
        for fid, r in self.rows(set_name).items():
            c = by[(r["lang"], snr_key(r))]
            c["n"] += 1
            t = detecting_hit(hits.get(fid, []), r["wake_start_s"], r["wake_end_s"])
            if t is None:
                continue
            c["det"] += 1
            ok = self.passes(r, t)
            unknown += ok is None
            c["e2e"] += bool(ok)
        return {"by": by, "complete": unknown == 0}

    def negatives(self, set_name: str, cid: str) -> dict:
        """Per (kind, lang): files, hours, hits, files with a hit (`trig`), and the same after the second stage."""
        hits = load_hits(set_name, cid) or {}
        by: dict[tuple[str, str], Counter] = defaultdict(Counter)
        phrases: dict[str, Counter] = {"before": Counter(), "after": Counter()}
        unknown = 0
        for fid, r in self.rows(set_name).items():
            c = by[(r["kind"], r["lang"])]
            c["n"] += 1
            c["seconds"] += r["duration_s"]
            hs = hits.get(fid, [])
            if not hs:
                continue
            res = [self.passes(r, t) for t, _ in hs]
            unknown += sum(x is None for x in res)
            n_after = sum(bool(x) for x in res)
            c["hits"] += len(hs)
            c["trig"] += 1
            c["hits_after"] += n_after
            c["trig_after"] += n_after > 0
            if r["kind"] == "hard_negative":
                phrases["before"][f"{r['lang']}: {r['text']}"] += 1
                if n_after:
                    phrases["after"][f"{r['lang']}: {r['text']}"] += 1
        return {"by": by, "phrases": phrases, "complete": unknown == 0}


def config_row(sc: Scorer, cid: str, pos_set: str) -> dict:
    """Recall per lang x SNR (first stage and, if decoded, end-to-end), FA/h on negative speech (corpus + wake-free
    commands) before / after the second stage, and hard-negative trial rates, for one config (or `a+b` combo)."""
    row: dict = {"config": cid, "threshold": "/".join(f"{Config.parse(c).threshold:g}" for c in cid.split("+")),
                 "pos_set": pos_set}
    p = sc.positives(pos_set, cid)
    e2e_ok = p["complete"] and sc.asr is not None
    for (lang, sk), c in p["by"].items():
        row[f"rec_{lang}_{sk}"] = c["det"] / c["n"]
        row[f"e2e_{lang}_{sk}"] = c["e2e"] / c["n"] if e2e_ok else None
        row[f"n_{lang}_{sk}"] = c["n"]
    for key in SNR_KEYS:
        cs = [c for (_, sk), c in p["by"].items() if sk == key]
        n = sum(c["n"] for c in cs)
        row[f"rec_all_{key}"] = sum(c["det"] for c in cs) / n
        row[f"e2e_all_{key}"] = sum(c["e2e"] for c in cs) / n if e2e_ok else None
    if has_hits("corpus", cid) and has_hits("synth", cid):
        neg = sc.negatives("corpus", cid)
        syn = sc.negatives("synth", cid)
        speech = [c for (k, _), c in {**neg["by"], **syn["by"]}.items() if k in ("corpus", "command")]
        hours = sum(c["seconds"] for c in speech) / 3600
        complete = neg["complete"] and syn["complete"] and sc.asr is not None
        row["neg_hours"] = hours
        row["fa_before"] = sum(c["hits"] for c in speech)
        row["fa_h_before"] = per_hour(row["fa_before"], hours)
        row["fa_after"] = sum(c["hits_after"] for c in speech) if complete else None
        row["fa_h_after"] = per_hour(row["fa_after"], hours) if complete else None
        for lang in ("en", "es"):
            c = neg["by"][("corpus", lang)]
            row[f"fa_h_corpus_{lang}"] = per_hour(c["hits"], c["seconds"] / 3600)
            row[f"fa_h_corpus_{lang}_after"] = per_hour(c["hits_after"], c["seconds"] / 3600) if complete else None
            h = syn["by"][("hard_negative", lang)]
            row[f"hn_{lang}_before"] = h["trig"] / h["n"]
            row[f"hn_{lang}_after"] = h["trig_after"] / h["n"] if complete else None
        hn = [c for (k, _), c in syn["by"].items() if k == "hard_negative"]
        row["hn_before"] = sum(c["trig"] for c in hn) / sum(c["n"] for c in hn)
        row["hn_after"] = sum(c["trig_after"] for c in hn) / sum(c["n"] for c in hn) if complete else None
        row["hn_phrases_before"] = syn["phrases"]["before"].most_common(12)
        row["hn_phrases_after"] = syn["phrases"]["after"].most_common(12) if complete else None
    return row


def family_configs(family: str, set_name: str) -> list[str]:
    """Cached config ids of `family` (model__kwset__bBOOST, or `famA+famB` paired by threshold), by threshold."""
    fams = family.split("+")
    thr = sorted({Config.parse(c).threshold for c in cached_configs(set_name) if Config.parse(c).family == fams[0]})
    cids = ["+".join(f"{f}__t{t:g}" for f in fams) for t in thr]
    return [c for c in cids if has_hits(set_name, c)]


def family_table(sc: Scorer, family: str, pos_set: str) -> list[dict]:
    return [config_row(sc, cid, pos_set) for cid in family_configs(family, pos_set)]


def preroll_stats(sc: Scorer, set_name: str, cid: str, preroll: float = PREROLL_S) -> dict:
    """On detected positives: latency (hit - wake_end), needed pre-roll (hit - wake_start), wake duration, and the
    share of hits whose `preroll` window starts at or before the wake phrase, overall and per wake phrase."""
    hits = load_hits(set_name, cid) or {}
    groups: dict[str, list[tuple[float, float, float]]] = defaultdict(list)
    for fid, r in sc.rows(set_name).items():
        t = detecting_hit(hits.get(fid, []), r["wake_start_s"], r["wake_end_s"])
        if t is not None:
            v = (t - r["wake_end_s"], t - r["wake_start_s"], wake_seconds(r))
            groups[f"{r['lang']} {r['wake_text']}"].append(v)
            groups["all"].append(v)

    def q(xs: list[float], p: int) -> float:
        return float(np.percentile(xs, p)) if xs else float("nan")

    out = {}
    for g, vs in sorted(groups.items()):
        lat, need, dur = (list(x) for x in zip(*vs))
        out[g] = {"n": len(vs), "covered": sum(x <= preroll for x in need) / len(vs),
                  "latency_p50": q(lat, 50), "latency_p95": q(lat, 95), "latency_max": max(lat),
                  "need_p50": q(need, 50), "need_p95": q(need, 95), "need_p99": q(need, 99), "need_max": max(need),
                  "wake_p50": q(dur, 50), "wake_p95": q(dur, 95)}
    return out


def first_words(sc: Scorer, set_name: str, cid: str) -> Counter:
    """First normalized word of the transcript for detected positives that FAIL the second stage."""
    from .normalize import normalize

    hits = load_hits(set_name, cid) or {}
    out: Counter = Counter()
    for fid, r in sc.rows(set_name).items():
        t = detecting_hit(hits.get(fid, []), r["wake_start_s"], r["wake_end_s"])
        text = None if t is None else sc.transcript(r, t)
        if text is not None and not starts_with_wake(text):
            words = normalize(text).split(" ")
            out[words[0] if words[0] not in ("hey", "oye", "ok") or len(words) < 2 else " ".join(words[:2])] += 1
    return out


def variant_cost(sc: Scorer, cid: str, word: str) -> dict:
    """What accepting `word` as an extra leading wake spelling would add: positives rescued (all of `pos` sets
    cached for `cid`) and FAs on negative speech / hard negatives."""
    from .normalize import normalize

    def starts(text: str) -> bool:
        ws = normalize(text).split(" ")
        return ws[:1] == [word] or (len(ws) > 1 and ws[0] in ("hey", "hei", "oye", "oie", "ok") and ws[1] == word)

    out = Counter()
    for set_name in ("corpus", "synth"):
        for fid, hs in (load_hits(set_name, cid) or {}).items():
            r = sc.rows(set_name)[fid]
            for t, _ in hs:
                text = sc.transcript(r, t)
                if text is not None and starts(text) and not starts_with_wake(text):
                    out["hard_negative" if r["kind"] == "hard_negative" else "speech"] += 1
    return dict(out)


def write_results(sc: Scorer, families: list[str], pos_set: str, path: Path) -> list[dict]:
    rows = [r for f in families for r in family_table(sc, f, pos_set)]
    path.parent.mkdir(parents=True, exist_ok=True)
    keys = sorted({k for r in rows for k in r if not k.startswith("hn_phrases")})
    with open(path.with_suffix(".csv"), "w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=keys, extrasaction="ignore")
        w.writeheader()
        w.writerows(rows)
    path.with_suffix(".json").write_text(json.dumps(rows, indent=1, ensure_ascii=False), encoding="utf-8")
    return rows


def _pct(x: float | None) -> str:
    return "-" if x is None else f"{100 * x:.1f}"


def _f(x: float | None, nd: int = 2) -> str:
    return "-" if x is None or (isinstance(x, float) and np.isnan(x)) else f"{x:.{nd}f}"


def markdown_table(rows: list[dict]) -> str:
    head = ("| thr | EN clean | EN 20 | EN 10 | EN 5 | ES clean | ES 20 | ES 10 | ES 5 | e2e EN 10 | e2e ES 10 "
            "| FA/h before | FA/h after | hard-neg before | hard-neg after |")
    lines = [head, "|" + "---|" * (head.count("|") - 1)]
    for r in rows:
        lines.append("| " + " | ".join([
            str(r["threshold"]), *(_pct(r.get(f"rec_{l}_{s}")) for l in ("en", "es") for s in SNR_KEYS),
            _pct(r.get("e2e_en_10")), _pct(r.get("e2e_es_10")), _f(r.get("fa_h_before")), _f(r.get("fa_h_after"), 3),
            _pct(r.get("hn_before")), _pct(r.get("hn_after"))]) + " |")
    return "\n".join(lines)


def measure_rtf(cfg: Config, seconds: float = 600.0) -> dict:
    """Real-time factor of the always-on front end on ONE thread: KWS streaming in 20 ms chunks, and silero VAD
    (512-sample windows) over the same long recording (EN + ES corpus files concatenated, half each)."""
    import sherpa_onnx as so

    parts, total = [], 0
    for lang in ("en", "es"):
        got = 0
        for r in (x for x in load_set("corpus") if x["lang"] == lang):
            a, _ = sf.read(FIX / r["path"], dtype="float32")
            parts.append(a)
            got += len(a)
            if got >= seconds / 2 * SR:
                break
        total += got
    audio = np.concatenate(parts)
    kws = make_spotter(cfg, threads=1)
    s = kws.create_stream()
    t0 = time.perf_counter()
    for i in range(0, len(audio), CHUNK):
        s.accept_waveform(SR, audio[i:i + CHUNK])
        while kws.is_ready(s):
            kws.decode_stream(s)
            if kws.get_result(s):
                kws.reset_stream(s)
    t_kws = time.perf_counter() - t0
    vcfg = so.VadModelConfig(silero_vad=so.SileroVadModelConfig(model=str(MODELS_DIR / "silero_vad" / "silero_vad.onnx")),
                             sample_rate=SR, num_threads=1)
    vad = so.VoiceActivityDetector(vcfg, buffer_size_in_seconds=60)
    t0 = time.perf_counter()
    for i in range(0, len(audio), 512):
        vad.accept_waveform(audio[i:i + 512])
        while not vad.empty():
            vad.pop()
    t_vad = time.perf_counter() - t0
    dur = len(audio) / SR
    return {"config": cfg.id, "audio_s": round(dur, 1), "rtf_kws": t_kws / dur, "rtf_vad": t_vad / dur,
            "rtf_total": (t_kws + t_vad) / dur}


# ---------------------------------------------------------------- CLI
def _configs(a: argparse.Namespace) -> list[Config]:
    return [Config(m, k, b, t) for m in a.models for k in a.kwsets for b in a.boosts for t in a.thresholds]


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(prog="cardo_voice.bench_wake")
    sub = ap.add_subparsers(dest="cmd", required=True)
    k = sub.add_parser("keywords", help="write every model's keyword files")
    k.add_argument("--models", nargs="+", default=list(KWS_MODELS))
    s = sub.add_parser("sweep", help="first-stage KWS over a set, one cached hits file per config")
    s.add_argument("--set", required=True, choices=SETS)
    s.add_argument("--models", nargs="+", required=True)
    s.add_argument("--kwsets", nargs="+", required=True)
    s.add_argument("--boosts", nargs="+", type=float, default=[1.0])
    s.add_argument("--thresholds", nargs="+", type=float, default=list(THRESHOLDS))
    s.add_argument("--workers", type=int, default=WORKERS)
    t = sub.add_parser("stage2", help="decode ASR windows for cached hits (resumable cache per ASR)")
    t.add_argument("--asr", required=True, choices=list(ASR_MODELS))
    t.add_argument("--set", required=True, choices=SETS)
    t.add_argument("--configs", nargs="+", required=True, help="fnmatch patterns over config ids, or literal a+b combos")
    t.add_argument("--workers", type=int, default=WORKERS)
    r = sub.add_parser("report", help="results.{csv,json} + markdown tables for config families")
    r.add_argument("--families", nargs="+", required=True, help="fnmatch patterns over model__kwset__bBOOST")
    r.add_argument("--pos-set", default="pos", choices=POS_SETS)
    r.add_argument("--asr", choices=list(ASR_MODELS))
    r.add_argument("--out", default=str(OUT / "results"))
    z = sub.add_parser("analyze", help="pre-roll coverage and second-stage misspellings for one config")
    z.add_argument("--config", required=True)
    z.add_argument("--pos-set", default="pos", choices=POS_SETS)
    z.add_argument("--asr", choices=list(ASR_MODELS))
    z.add_argument("--top", type=int, default=15)
    f = sub.add_parser("rtf", help="1-thread real-time factor of KWS + silero VAD on ~10 min of corpus speech")
    f.add_argument("--config", required=True)
    f.add_argument("--seconds", type=float, default=600.0)
    a = ap.parse_args(argv)
    if a.cmd == "keywords":
        for m in a.models:
            sets = ["K1", "K2", "K3"] + [f"S:{n}" for n in spellings_for(m)]
            for ks in sets:
                print(keywords_file(m, ks))
    elif a.cmd == "sweep":
        sweep(a.set, _configs(a), a.workers)
    elif a.cmd == "stage2":
        stage2(a.asr, a.set, a.configs, a.workers)
    elif a.cmd == "analyze":
        sc = Scorer(a.asr)
        res = {"config": a.config, "pos_set": a.pos_set, "preroll_s": PREROLL_S,
               "preroll": preroll_stats(sc, a.pos_set, a.config)}
        if a.asr:
            words = first_words(sc, a.pos_set, a.config).most_common(a.top)
            res["failed_first_words"] = words
            res["variant_cost"] = {w: variant_cost(sc, a.config, w) for w, _ in words}
        print(json.dumps(res, indent=1, ensure_ascii=False))
        (OUT / f"analyze-{a.config}-{a.asr}.json").write_text(json.dumps(res, indent=1, ensure_ascii=False), encoding="utf-8")
    elif a.cmd == "rtf":
        res = measure_rtf(Config.parse(a.config), a.seconds)
        print(json.dumps(res))
        p = OUT / "rtf.jsonl"
        with open(p, "a", encoding="utf-8") as fh:
            fh.write(json.dumps(res) + "\n")
    elif a.cmd == "report":
        known = sorted({Config.parse(c).family for c in cached_configs(a.pos_set)})
        fams = [f for f in known if any(fnmatch.fnmatch(f, p) for p in a.families)]
        fams += [p for p in a.families if "+" in p]  # combos are given literally
        sc = Scorer(a.asr)
        rows = write_results(sc, fams, a.pos_set, Path(a.out))
        for f in fams:
            print(f"\n### {f} ({a.pos_set}, second stage: {a.asr or 'none'})\n")
            print(markdown_table([x for x in rows if x["config"] in family_configs(f, a.pos_set)]))


if __name__ == "__main__":
    main()
