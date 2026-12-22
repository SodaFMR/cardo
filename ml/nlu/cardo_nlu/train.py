"""Fine-tune the joint intent/slot model on the generated data (CPU).

CLI (from ``ml/nlu``; CPU only)::

    CUDA_VISIBLE_DEVICES="" uv run python -m cardo_nlu.train --base <id> --data out/data --out out/run-<name> \
        [--layers 4] [--epochs 6] [--resume]
    # smoke: ... --limit-train 4000 --limit-dev 500 --max-steps 60 --epochs 1

AdamW, lr 5e-5 for the encoder and 1e-3 for the heads, weight decay 0.01, linear warm-up (6% of the
planned steps) then linear decay; batch 64, length-bucketed (``epoch_batches``) with dynamic padding (trailing pads are
masked, so this equals the static ``[*,48]`` runtime input); at most ``--epochs`` epochs, early stop when dev intent accuracy
(ties broken by dev slot exact-match) has not improved for ``--patience`` epochs. Dev drives early stopping
only; the held-out set is never read here.

Run dir: ``run.json`` (base, revision, licence, layers, encoder config, data sizes, best dev metrics),
``labels.json``, ``tok/`` (copy of the trimmed tokenizer), ``best.pt`` (best-epoch weights),
``last.pt`` (weights, optimizer, scheduler and position, every ``--save-every`` steps
and after each epoch, for ``--resume``), ``metrics.jsonl`` (one line per
epoch) and ``train.log`` (progress lines with examples/s and ETA).
"""

import argparse
import bisect
import json
import math
import random
import shutil
import sys
import time
from collections.abc import Sequence
from pathlib import Path

import torch

from cardo_nlu.catalog import find_repo_root, load_catalog
from cardo_nlu.evaluate import decode_slots, gold_slots, same_slots
from cardo_nlu.model import SLOT_IGNORE, Labels, NluModel, joint_loss
from cardo_nlu.tokenizer import BASE_MODELS, ID_MAP_FILE, MAX_TOKENS, MODEL_FILE, VOCAB_FILE, TrimmedTokenizer

DEFAULT_LAYERS = 4  # accuracy against latency, see README
BATCH = 64
LR_ENCODER = 5e-5
LR_HEADS = 1e-3
WEIGHT_DECAY = 0.01
WARMUP_FRACTION = 0.06
SMOOTHING = 0.05  # keeps wrong intents under the confidence at which the app acts
MAX_THREADS = 8
BUCKET_POOL = 50  # batches per length-sorting pool


def encode_example(
    tok: TrimmedTokenizer, words: Sequence[str], tags: Sequence[str], labels: Labels
) -> tuple[list[int], list[int], list[int]]:
    """ids[48], mask[48], slot label ids[48]: the first piece of a word carries the word's BIO tag; its other
    pieces, specials, padding and truncated pieces ``SLOT_IGNORE``."""
    normalized = " ".join(words)
    starts, pos = [], 0
    for w in words:
        starts.append(pos)
        pos += len(w) + 1
    enc = tok.encode(normalized)
    index = {t: i for i, t in enumerate(labels.slots)}
    y = [SLOT_IGNORE] * MAX_TOKENS
    prev = -1
    for i, off in enumerate(enc.offsets):
        if off is None:
            continue
        w = bisect.bisect_right(starts, off[0]) - 1
        if w != prev:
            y[i] = index[tags[w]]
        prev = w
    return enc.ids, enc.mask, y


def read_jsonl(path: Path, limit: int | None = None, seed: int = 0) -> list[dict]:
    rows = [json.loads(line) for line in Path(path).read_text(encoding="utf-8").splitlines() if line]
    if limit is not None and limit < len(rows):
        rows = random.Random(seed).sample(rows, limit)
    return rows


class Encoded:
    """Tensors for a list of generated rows (``words``/``tags``/``intent``)."""

    def __init__(self, rows: list[dict], tok: TrimmedTokenizer, labels: Labels):
        enc = [encode_example(tok, r["words"], r["tags"], labels) for r in rows]
        self.rows = rows
        self.ids = torch.tensor([e[0] for e in enc], dtype=torch.int32)
        self.mask = torch.tensor([e[1] for e in enc], dtype=torch.int8)
        self.slots = torch.tensor([e[2] for e in enc], dtype=torch.int16)
        self.intent = torch.tensor([labels.intents.index(r["intent"]) for r in rows])

    def __len__(self) -> int:
        return len(self.rows)

    def batch(self, idx: torch.Tensor) -> tuple[torch.Tensor, ...]:
        mask = self.mask[idx]
        width = int(mask.sum(1).max())
        return (
            self.ids[idx, :width].long(),
            mask[:, :width].long(),
            self.slots[idx, :width].long(),
            self.intent[idx],
        )


@torch.no_grad()
def dev_metrics(model: NluModel, dev: Encoded, tok: TrimmedTokenizer, labels: Labels) -> dict[str, float]:
    """Dev intent accuracy and slot exact-match (runtime span decoding)."""
    model.eval()
    n_intent = n_slot = 0
    loss_sum = 0.0
    for start in range(0, len(dev), 256):
        idx = torch.arange(start, min(start + 256, len(dev)))
        ids, mask, slots, intent = dev.batch(idx)
        il, sl = model(ids, mask)
        loss_sum += float(joint_loss(il, sl, intent, slots)) * len(idx)
        n_intent += int((il.argmax(-1) == intent).sum())
        tags = sl.argmax(-1).tolist()
        for j, i in enumerate(idx.tolist()):
            row = dev.rows[i]
            normalized = " ".join(row["words"])
            offsets = tok.encode(normalized).offsets[: len(tags[j])]
            pred = decode_slots(tags[j], offsets, normalized, labels.slots)
            n_slot += same_slots(pred, gold_slots(row["words"], row["tags"]))
    model.train()
    n = len(dev)
    return {
        "dev_loss": loss_sum / n,
        "dev_intent_acc": n_intent / n,
        "dev_slot_em": n_slot / n,
    }


def save_run(run_dir: Path, model: NluModel, labels: Labels, tok: TrimmedTokenizer, meta: dict) -> None:
    """Write ``run.json``, ``labels.json``, ``tok/`` and ``best.pt`` (also used by tests)."""
    run_dir = Path(run_dir)
    (run_dir / "tok").mkdir(parents=True, exist_ok=True)
    for f in (VOCAB_FILE, MODEL_FILE, ID_MAP_FILE):
        if (tok.out_dir / f).resolve() != (run_dir / "tok" / f).resolve():
            shutil.copyfile(tok.out_dir / f, run_dir / "tok" / f)
    (run_dir / "labels.json").write_text(labels.to_json(), encoding="utf-8")
    write_meta(run_dir, {"encoder_config": model.encoder_config} | meta)
    torch.save(model.state_dict(), run_dir / "best.pt")


def write_meta(run_dir: Path, meta: dict) -> None:
    (run_dir / "run.json").write_text(json.dumps(meta, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")


def epoch_batches(lengths: torch.Tensor, gen: torch.Generator, batch: int = BATCH, pool: int = BUCKET_POOL) -> list:
    """Length-bucketed batches: shuffle, sort each pool of ``pool`` batches by length, cut, shuffle batches.

    Keeps the epoch random while padding each batch only to similar lengths (much less compute on CPU)."""
    order = torch.randperm(len(lengths), generator=gen)
    batches = []
    for c in range(0, len(order), batch * pool):
        chunk = order[c : c + batch * pool]
        chunk = chunk[torch.argsort(lengths[chunk], stable=True)]
        batches += list(chunk.split(batch))
    return [batches[i] for i in torch.randperm(len(batches), generator=gen).tolist()]


def _lr_lambda(total: int, warmup: int):
    def f(step: int) -> float:
        if step < warmup:
            return (step + 1) / warmup
        return max(0.0, (total - step) / max(1, total - warmup))

    return f


def _fmt_secs(s: float) -> str:
    s = int(s)
    return f"{s // 3600:d}:{s % 3600 // 60:02d}:{s % 60:02d}"


def train(args: argparse.Namespace) -> dict:
    torch.set_num_threads(min(MAX_THREADS, args.threads))
    torch.manual_seed(args.seed)
    run = Path(args.out)
    run.mkdir(parents=True, exist_ok=True)
    log_file = (run / "train.log").open("a", encoding="utf-8")

    def log(msg: str) -> None:
        line = f"{time.strftime('%H:%M:%S')} {msg}"
        print(line, flush=True)
        log_file.write(line + "\n")
        log_file.flush()

    labels = Labels.from_catalog(load_catalog(find_repo_root()))
    tok = TrimmedTokenizer(args.tok)
    train_rows = read_jsonl(args.data / "train.jsonl", args.limit_train, args.seed)
    dev_rows = read_jsonl(args.data / "dev.jsonl", args.limit_dev, args.seed)
    t0 = time.time()
    train_set, dev_set = Encoded(train_rows, tok, labels), Encoded(dev_rows, tok, labels)
    log(f"encoded {len(train_set)} train / {len(dev_set)} dev in {time.time() - t0:.1f}s")

    model = NluModel.from_base(args.base, tok, labels, args.layers)
    head_ids = {id(p) for p in model.head_parameters()}
    enc_params = [p for p in model.parameters() if id(p) not in head_ids]
    optimizer = torch.optim.AdamW(
        [{"params": enc_params, "lr": LR_ENCODER}, {"params": model.head_parameters(), "lr": LR_HEADS}],
        weight_decay=WEIGHT_DECAY,
    )
    lengths = train_set.mask.sum(1)
    steps_per_epoch = math.ceil(len(train_set) / BATCH)
    if args.max_steps:
        steps_per_epoch = min(steps_per_epoch, args.max_steps)
    total = steps_per_epoch * args.epochs
    scheduler = torch.optim.lr_scheduler.LambdaLR(optimizer, _lr_lambda(total, max(1, int(WARMUP_FRACTION * total))))

    meta = {
        "base": args.base,
        "revision": BASE_MODELS[args.base].revision,
        "licence": BASE_MODELS[args.base].licence,
        "layers": model.encoder.config.num_hidden_layers,
        "train_examples": len(train_set),
        "dev_examples": len(dev_set),
        "batch": BATCH,
        "lr_encoder": LR_ENCODER,
        "lr_heads": LR_HEADS,
        "smoothing": args.smoothing,
        "epochs_max": args.epochs,
        "seed": args.seed,
    }
    start_epoch, start_step, best_key, bad_epochs = 1, 0, None, 0
    if args.resume and (run / "last.pt").exists():
        ck = torch.load(run / "last.pt", map_location="cpu", weights_only=False)
        model.load_state_dict(ck["model"])
        optimizer.load_state_dict(ck["optimizer"])
        scheduler.load_state_dict(ck["scheduler"])
        torch.set_rng_state(ck["torch_rng"])
        start_epoch, start_step = ck["epoch"], ck["step"]  # the next step to run
        best_key, bad_epochs = ck["best_key"], ck["bad_epochs"]
        meta = json.loads((run / "run.json").read_text(encoding="utf-8")) | {"resumed_at_epoch": start_epoch}
        log(f"resumed at epoch {start_epoch} step {start_step} (best {best_key}, {bad_epochs} epochs without improvement)")
    else:
        save_run(run, model, labels, tok, meta)

    log(
        f"base {args.base} layers {meta['layers']} threads {torch.get_num_threads()} "
        f"steps/epoch {steps_per_epoch} epochs {args.epochs}"
    )

    def checkpoint(epoch: int, step: int) -> None:
        """Everything ``--resume`` needs to go on at ``step`` of ``epoch``; replaced atomically."""
        state = {
            "model": model.state_dict(),
            "optimizer": optimizer.state_dict(),
            "scheduler": scheduler.state_dict(),
            "torch_rng": torch.get_rng_state(),
            "epoch": epoch,
            "step": step,
            "best_key": best_key,
            "bad_epochs": bad_epochs,
        }
        torch.save(state, run / "last.pt.tmp")
        (run / "last.pt.tmp").replace(run / "last.pt")

    gen = torch.Generator().manual_seed(args.seed)
    for _ in range(1, start_epoch):  # keep the per-epoch shuffles identical across resumes
        epoch_batches(lengths, gen)
    model.train()
    for epoch in range(start_epoch, args.epochs + 1):
        if bad_epochs >= args.patience:
            break
        batches = epoch_batches(lengths, gen)[:steps_per_epoch]
        t_epoch, seen, loss_ema = time.time(), 0, None
        for step, idx in enumerate(batches):
            if step < start_step:
                continue
            ids, mask, slots, intent = train_set.batch(idx)
            loss = joint_loss(*model(ids, mask), intent, slots, args.smoothing)
            optimizer.zero_grad(set_to_none=True)
            loss.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            optimizer.step()
            scheduler.step()
            seen += len(idx)
            value = loss.item()
            loss_ema = value if loss_ema is None else 0.98 * loss_ema + 0.02 * value
            if (step + 1) % args.log_every == 0 or step + 1 == steps_per_epoch:
                el = time.time() - t_epoch
                rate = seen / el
                left = (steps_per_epoch - step - 1) * BATCH / rate
                left_all = left + (args.epochs - epoch) * steps_per_epoch * BATCH / rate
                log(
                    f"epoch {epoch} step {step + 1}/{steps_per_epoch} loss {loss_ema:.4f} {rate:.0f} ex/s "
                    f"eta-epoch {_fmt_secs(left)} eta-max {_fmt_secs(left_all)}"
                )
            if (step + 1) % args.save_every == 0 and step + 1 < steps_per_epoch:
                checkpoint(epoch, step + 1)
        start_step = 0
        train_secs = time.time() - t_epoch
        m = dev_metrics(model, dev_set, tok, labels)
        key = [m["dev_intent_acc"], m["dev_slot_em"]]
        improved = best_key is None or key > best_key
        record = {"epoch": epoch, "train_examples_per_sec": seen / max(train_secs, 1e-9), "train_secs": train_secs} | m
        record["improved"] = improved
        with (run / "metrics.jsonl").open("a", encoding="utf-8") as f:
            f.write(json.dumps(record) + "\n")
        log("dev " + " ".join(f"{k} {v:.4f}" if isinstance(v, float) else f"{k} {v}" for k, v in record.items()))
        if improved:
            best_key, bad_epochs = key, 0
            meta |= {"best_epoch": epoch} | {k: m[k] for k in ("dev_intent_acc", "dev_slot_em")}
            save_run(run, model, labels, tok, meta)
        else:
            bad_epochs += 1
        checkpoint(epoch + 1, 0)
    log(f"done; best epoch {meta.get('best_epoch')} dev intent {meta.get('dev_intent_acc')}")
    log_file.close()
    return meta


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description="Train the joint intent/slot NLU model (CPU).")
    ap.add_argument("--base", required=True, choices=sorted(BASE_MODELS))
    ap.add_argument("--data", type=Path, default=Path("out/data"))
    ap.add_argument("--tok", type=Path, default=Path("out/tok"))
    ap.add_argument("--out", type=Path, required=True, help="run dir, e.g. out/run-e5")
    ap.add_argument("--layers", type=int, default=DEFAULT_LAYERS, help="keep the bottom k encoder layers")
    ap.add_argument("--epochs", type=int, default=6)
    ap.add_argument("--smoothing", type=float, default=SMOOTHING, help="label smoothing of the intent loss")
    ap.add_argument("--patience", type=int, default=2, help="epochs without dev improvement before stopping")
    ap.add_argument("--threads", type=int, default=MAX_THREADS)
    ap.add_argument("--seed", type=int, default=13)
    ap.add_argument("--resume", action="store_true", help="continue from <out>/last.pt")
    ap.add_argument("--log-every", type=int, default=50)
    ap.add_argument("--save-every", type=int, default=250, help="steps between checkpoints inside an epoch")
    ap.add_argument("--max-steps", type=int, help="cap steps per epoch (smoke runs)")
    ap.add_argument("--limit-train", type=int, help="random subset of train (smoke runs)")
    ap.add_argument("--limit-dev", type=int, help="random subset of dev (smoke runs)")
    args = ap.parse_args(argv)
    if args.threads > MAX_THREADS:
        sys.exit(f"--threads must be <= {MAX_THREADS}")
    train(args)


if __name__ == "__main__":
    main()
