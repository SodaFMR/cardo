"""Trains and measures the dedicated wake model: a small temporal network over the frozen speech embedding.

    uv run python -m cardo_voice.wake_train extra                # more test audio: one-breath commands, Spanish parliament
    uv run python -m cardo_voice.wake_train testset --part 0/3   # embeddings of the test audio, resumable
    uv run python -m cardo_voice.wake_train train --lang en
    uv run python -m cardo_voice.wake_train eval --lang en

One network per language with two outputs per 80 ms: the phrase ("Hey Cardo" or "Oye Cardo") and the bare word. In a
positive clip the highest score inside the span where the phrase may end must be high; in a negative clip the highest score must be
low. Read speech that scores high is drawn more often in the second half of the training.
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path

import numpy as np
import soundfile as sf
import torch
from torch import nn

from .corpora import DL, FIX
from .mix import SR
from .models import OUT_DIR
from .speech_embedding import DIM, SPAN, STEP, load
from .synth import NOISE_TYPES, seed_for
from .wake_data import SPEECH
from .wake_embed import EMB, KINDS, LANGS

OUT = OUT_DIR / "wake"
TEST = OUT / "test"
EXTRA = OUT / "extra"
CONTEXT = 14                 # rows of history the network needs before the current one
WINDOW = 64                  # rows per training example
POSITIVE = {0: ("phrase", "phrase_cmd"), 1: ("phrase", "phrase_cmd", "bare", "bare_cmd")}


class Head(nn.Module):
    """`[batch, 96, rows]` -> logits `[batch, 2, rows - CONTEXT]`."""

    def __init__(self, width: int = 48) -> None:
        super().__init__()
        self.register_buffer("mean", torch.zeros(DIM, 1))
        self.register_buffer("scale", torch.ones(DIM, 1))
        self.inp = nn.Conv1d(DIM, width, 1)
        self.convs = nn.ModuleList(nn.Conv1d(width, width, 3, dilation=d) for d in (1, 2, 4))
        self.mixes = nn.ModuleList(nn.Conv1d(width, width, 1) for _ in range(3))
        self.out = nn.Conv1d(width, 2, 1)
        self.drop = nn.Dropout(0.1)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        x = torch.relu(self.inp((x - self.mean) * self.scale))
        for conv, mix in zip(self.convs, self.mixes):
            y = self.drop(mix(torch.relu(conv(x))))
            x = torch.relu(x[..., -y.shape[-1]:] + y)
        return self.out(x)


# ---------------------------------------------------------------- training
class Pool:
    """Every training sequence in one memory-mapped array, padded on the left with its own first row when cropped."""

    def __init__(self) -> None:
        emb, rows = OUT / "train-emb.npy", OUT / "train-rows.npy"
        files = sorted(EMB.glob("*.npz"))
        stamp = OUT / "train-files.txt"
        names = "\n".join(f.name for f in files)
        if not emb.exists() or not stamp.exists() or stamp.read_text() != names:
            table, at = [], 0
            sizes = [np.load(f)["rows"][-1, 1] for f in files]
            big = np.lib.format.open_memmap(emb, "w+", np.float16, (int(sum(sizes)), DIM))
            for f, n in zip(files, sizes):
                d = np.load(f)
                big[at:at + n] = d["emb"]
                r = d["rows"].copy()
                r[:, :2] += at
                table.append(r)
                at += int(n)
            big.flush()
            np.save(rows, np.concatenate(table))
            stamp.write_text(names)
        self.emb = np.load(emb, mmap_mode="r")
        self.rows = np.load(rows)

    def crops(self, picks: np.ndarray, rng: np.random.Generator) -> tuple[np.ndarray, np.ndarray]:
        """(embeddings `[n, 96, CONTEXT + WINDOW]`, first row of each crop inside its sequence)."""
        out = np.empty((len(picks), CONTEXT + WINDOW, DIM), np.float32)
        starts = np.zeros(len(picks), np.int64)
        for i, p in enumerate(picks):
            a, b = self.rows[p, :2]
            free = b - a - WINDOW
            s = int(rng.integers(0, free + 1)) if free > 0 else 0
            starts[i] = s
            at = np.clip(np.arange(a + s - CONTEXT, a + s + WINDOW), a, b - 1)
            lo, hi = at[0], at[-1] + 1
            out[i] = self.emb[lo:hi][at - lo]
        return out.transpose(0, 2, 1), starts


def example_loss(logits: torch.Tensor, rows: torch.Tensor, starts: torch.Tensor, output: int) -> tuple[torch.Tensor, torch.Tensor]:
    """Loss of each example for one output, and the highest logit of each negative example."""
    kinds = [KINDS.index(k) for k in POSITIVE[output]]
    positive = sum(rows[:, 2] == k for k in kinds).bool()
    t = torch.arange(logits.shape[-1])[None] + starts[:, None]
    z = logits[:, output]
    inside = (t >= rows[:, 4:5]) & (t <= rows[:, 5:6]) & positive[:, None]
    outside = torch.where(positive[:, None], (t < rows[:, 4:5] - 3) | (t > rows[:, 5:6] + 16), torch.ones_like(inside))
    top = torch.where(inside, z, torch.full_like(z, -1e4)).max(1).values
    worst = torch.where(outside, z, torch.full_like(z, -1e4)).max(1).values
    loss = nn.functional.softplus(worst.clamp(min=-30)) + 0.2 * (nn.functional.softplus(z) * outside).mean(1)
    return loss + torch.where(positive, nn.functional.softplus(-top), torch.zeros_like(top)), worst


def train(lang: str, steps: int, batch: int, seed: int, width: int) -> None:
    torch.set_num_threads(6)
    torch.manual_seed(seed)
    rng = np.random.default_rng(seed)
    pool = Pool()
    kind, own = pool.rows[:, 2], pool.rows[:, 3] == LANGS.index(lang)
    of = lambda *names: np.isin(kind, [KINDS.index(n) for n in names])  # noqa: E731
    groups = [(np.flatnonzero(of("phrase", "phrase_cmd") & own), 0.28), (np.flatnonzero(of("bare", "bare_cmd") & own), 0.10),
              (np.flatnonzero(of("near") & own), 0.14), (np.flatnonzero(of("near") & ~own), 0.04),
              (np.flatnonzero(of("speech") & own), 0.28), (np.flatnonzero(of("speech") & ~own), 0.12),
              (np.flatnonzero(of("noise")), 0.04)]
    print({n: len(g) for n, (g, _) in zip(("phrase", "bare", "near", "near other", "speech", "speech other", "noise"), groups)}, flush=True)
    net = Head(width)
    some = pool.emb[np.sort(rng.integers(0, len(pool.emb), 50000))].astype(np.float32)
    net.mean[:] = torch.from_numpy(some.mean(0))[:, None]
    net.scale[:] = torch.from_numpy(1 / (some.std(0) + 1e-3))[:, None]
    slow = {k: v.clone() for k, v in net.state_dict().items()}
    opt = torch.optim.AdamW(net.parameters(), 2e-3, weight_decay=1e-3)
    plan = torch.optim.lr_scheduler.OneCycleLR(opt, 4e-3, steps, pct_start=0.1)
    hardness = np.zeros(len(pool.rows), np.float32)
    mean = 0.0
    for step in range(1, steps + 1):
        picks = []
        for ids, share in groups:
            n = int(batch * share)
            pick = rng.choice(ids, n)
            if step > steps // 4:                 # tournament: of four random examples keep the most difficult one
                rival = rng.choice(ids, (n, 4))
                half = n // 2
                pick[:half] = rival[np.arange(n), hardness[rival].argmax(1)][:half]
            picks.append(pick)
        picks = np.concatenate(picks)
        x, starts = pool.crops(picks, rng)
        rows = torch.from_numpy(pool.rows[picks])
        logits = net(torch.from_numpy(x + rng.normal(0, 0.3, (len(x), DIM, 1)).astype(np.float32)))
        first, worst = example_loss(logits, rows, torch.from_numpy(starts), 0)
        second, _ = example_loss(logits, rows, torch.from_numpy(starts), 1)
        loss = first.mean() + second.mean()
        opt.zero_grad()
        loss.backward()
        nn.utils.clip_grad_norm_(net.parameters(), 1.0)
        opt.step()
        plan.step()
        hardness[picks] = first.detach().numpy()
        mean += (loss.item() - mean) / min(step, 200)
        with torch.no_grad():
            for k, v in net.state_dict().items():
                slow[k].lerp_(v, 0.005) if step > 200 else slow[k].copy_(v)
        if step % 500 == 0:
            print(f"{lang} step {step}: loss {mean:.4f}", flush=True)
            torch.save({"state": slow, "width": width}, OUT / f"head-{lang}.pt")


def load_head(lang: str) -> Head:
    saved = torch.load(OUT / f"head-{lang}.pt", weights_only=True)
    net = Head(saved["width"])
    net.load_state_dict(saved["state"])
    return net.eval().requires_grad_(False)


# ---------------------------------------------------------------- test audio
def extra() -> None:
    """Writes `out/wake/extra/`: the held-out speakers saying phrase and command in one breath, clean and with noise, and the
    VoxPopuli Spanish test set joined into recordings of about ten minutes."""
    import io

    import pyarrow.parquet as pq

    from .mix import mix
    from .synth import NoiseBank

    EXTRA.mkdir(parents=True, exist_ok=True)
    bank = NoiseBank()
    for f in sorted(SPEECH.glob("heldout-*.npz")):
        _, lang, rest = f.stem.split("-", 2)
        index, voice = rest.split("_", 1)
        if (EXTRA / f"breath-{lang}-{index}-5.wav").exists():
            continue
        rng = np.random.default_rng(seed_for("breath", f.stem))
        clip = np.concatenate([np.load(f)["audio"].astype(np.float32) / 32768, np.zeros(SR // 2, np.float32)])
        clip += rng.normal(0, 1e-4, len(clip)).astype(np.float32)
        for k, snr in enumerate((None, 20, 10, 5)):
            kind = NOISE_TYPES[(int(index) + 4 * k) % len(NOISE_TYPES)]
            x = clip if snr is None else mix(clip, bank.source(kind, lang, voice.replace("_", "/", 1), len(clip), rng)[0], float(snr))
            sf.write(EXTRA / f"breath-{lang}-{index}-{'clean' if snr is None else snr}.wav", x, SR)
    out, n, size = None, 0, 0
    for batch in pq.ParquetFile(DL / "voxpopuli_es-test.parquet").iter_batches(20, columns=["audio", "normalized_text"]):
        for audio, words in zip(batch["audio"].to_pylist(), batch["normalized_text"].to_pylist()):
            if "cardo" in words.lower().split():
                continue
            if out is None or size > 600 * SR:
                out, n, size = sf.SoundFile(EXTRA / f"talk-es-{n:02d}.wav", "w", SR, 1, "PCM_16"), n + 1, 0
            x, rate = sf.read(io.BytesIO(audio["bytes"]), dtype="float32")
            assert rate == SR
            out.write(x)
            size += len(x)


def test_items() -> list[tuple[str, dict]]:
    """(set, row) for all test audio. Positives are every fourth base clip of the fixtures with its three noisy copies."""
    from .bench_wake import load_set

    items = [("pos", r) for r in load_set("posq")]
    items += [("corpus", r) for r in load_set("corpus")] + [("hard", r) for r in load_set("synth")]
    items += [("talk", {"path": str(p), "lang": "en"}) for p in sorted(DL.glob("ami-*.wav"))]
    for p in sorted(EXTRA.glob("*.wav")):
        name, lang, _, *snr = p.stem.split("-")
        items.append((name, {"path": str(p), "lang": lang, "snr": int(snr[0]) if snr and snr[0] != "clean" else None}))
    return items


def testset(part: int, parts: int) -> None:
    torch.set_num_threads(3)
    net = load()
    TEST.mkdir(parents=True, exist_ok=True)
    items = test_items()
    blocks = [(i, items[i:i + 400]) for i in range(0, len(items), 400)]
    for k, (i, block) in enumerate(blocks):
        dest = TEST / f"block-{i:06d}.npz"
        if k % parts != part or dest.exists():
            continue
        emb, sizes = [], []
        for _, r in block:
            x, rate = sf.read(FIX / r["path"], dtype="float32")
            assert rate == SR
            x = np.concatenate([np.zeros(SR, np.float32), x if x.ndim == 1 else x.mean(axis=1), np.zeros(SR // 2, np.float32)])
            with torch.inference_mode():
                # One hour at a time would need gigabytes; 60 s pieces overlap by one window so no row is lost.
                size = 750 * STEP
                e = [net(torch.from_numpy(x[a:a + size + SPAN - STEP])[None])[0] for a in range(0, len(x) - SPAN + 1, size)]
            emb.append(torch.cat(e).numpy().astype(np.float16))
            sizes.append(len(emb[-1]))
        np.savez(dest, emb=np.concatenate(emb), sizes=sizes)
        print(dest.name, flush=True)


def scores(lang: str) -> list[tuple[str, dict, np.ndarray]]:
    """(set, row, probabilities `[2, rows]`) with row `n` at `n * 0.08 + 0.775 - 1` s of the file."""
    net, items, out = load_head(lang), test_items(), []
    for i in range(0, len(items), 400):
        d = np.load(TEST / f"block-{i:06d}.npz")
        for (name, r), e in zip(items[i:i + 400], np.split(d["emb"], np.cumsum(d["sizes"])[:-1])):
            if name not in ("pos", "breath") or r["lang"] == lang:
                x = torch.from_numpy(e.astype(np.float32).T)[None]
                x = torch.cat([x[..., :1].expand(-1, -1, CONTEXT), x], -1)
                out.append((name, r, torch.sigmoid(net(x))[0].numpy()))
    return out


def events(p: np.ndarray, threshold: float, pause: int = 25) -> list[int]:
    """Rows where the score reaches the threshold, at least two seconds apart."""
    out: list[int] = []
    for n in np.flatnonzero(p >= threshold):
        if not out or n - out[-1] >= pause:
            out.append(int(n))
    return out


def when(row: int) -> float:
    return row * STEP / SR + SPAN / SR - 1.0


def evaluate(lang: str) -> None:
    from .wake_data import PHRASE

    data = scores(lang)
    report = {}
    for output, text in ((0, PHRASE[lang]), (1, "Cardo")):
        print(f"\n{lang} {text}\n| threshold | clean | 20 dB | 10 dB | 5 dB | one breath clean | 10 dB | 5 dB | p90 delay ms | near miss % | "
              "read own /h | read other /h | talk /h |\n|" + "---|" * 13)
        for th in (0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9, 0.95, 0.98, 0.99, 0.995):
            hit, n, delay, quick = {}, {}, [], {}
            alarms, hours = {}, {}
            for name, r, p in data:
                if name == "pos":
                    if r["wake_text"] != text:
                        continue
                    lo = int((r["wake_start_s"] + 1.0) * SR - SPAN) // STEP
                    hi = int(np.ceil(((r["wake_end_s"] + 2.0) * SR - SPAN) / STEP))
                    found = [e for e in events(p[output][max(0, lo):hi + 1], th)]
                    n[r["snr"]] = n.get(r["snr"], 0) + 1
                    if found:
                        hit[r["snr"]] = hit.get(r["snr"], 0) + 1
                        delay.append(when(found[0] + max(0, lo)) - r["wake_end_s"])
                elif name == "breath":
                    if output == 0:  # the phrase is over well before the third second
                        quick.setdefault(r["snr"], []).append(p[0, :int(4 * SR / STEP)].max() >= th)
                else:
                    key = name if name == "hard" else ("talk" if name == "talk" else "own") if r["lang"] == lang else "other"
                    if key == "hard" and (r["lang"] != lang or "cardo" in r["text"].lower().split()):
                        continue
                    e = len(events(p[output], th))
                    alarms[key] = alarms.get(key, 0) + (e > 0 if key == "hard" else e)
                    hours[key] = hours.get(key, 0) + (1 if key == "hard" else p.shape[1] * STEP / SR / 3600)
            recall = {s: 100 * hit.get(s, 0) / n[s] for s in n}
            quick = {s: 100 * float(np.mean(v)) for s, v in quick.items()}
            row = {"recall": {str(k): v for k, v in recall.items()}, "one_breath": {str(k): v for k, v in quick.items()}, "n": {str(k): v for k, v in n.items()},
                   "delay_ms": 1000 * float(np.quantile(delay, 0.9)) if delay else None,
                   "alarms": alarms, "hours": hours}
            report[f"{text}@{th}"] = row
            cells = [f"{recall.get(s, float('nan')):.1f}" for s in (None, 20, 10, 5)]
            cells += [f"{quick[s]:.1f}" if quick else "-" for s in (None, 10, 5)]
            print(f"| {th} | " + " | ".join(cells) + f" | {row['delay_ms'] or 0:.0f} | "
                  + " | ".join(f"{(100 if k == 'hard' else 1) * alarms.get(k, 0) / hours[k]:.2f}" if k in hours else "-"
                               for k in ("hard", "own", "other", "talk")) + " |")
    (OUT / f"eval-{lang}.json").write_text(json.dumps(report), encoding="utf-8")


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("cmd", choices=["extra", "testset", "train", "eval"])
    ap.add_argument("--part", default="0/1")
    ap.add_argument("--lang", choices=LANGS)
    ap.add_argument("--steps", type=int, default=8000)
    ap.add_argument("--batch", type=int, default=512)
    ap.add_argument("--width", type=int, default=48)
    ap.add_argument("--seed", type=int, default=1)
    a = ap.parse_args()
    if a.cmd == "extra":
        extra()
    elif a.cmd == "testset":
        testset(*map(int, a.part.split("/")))
    elif a.cmd == "train":
        train(a.lang, a.steps, a.batch, a.seed, a.width)
    else:
        evaluate(a.lang)
