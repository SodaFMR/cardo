# cardo-nlu

Training and export code for Cardo's offline EN/ES NLU model: one small
transformer that classifies the intent and tags slots (BIO) for a spoken
command. Intent ids and slot types are read from the Kotlin
`IntentCatalog` at load time, so the two sides cannot drift. One model reads
both languages. It is not told which one: the app knows the language from its
settings and uses it for everything that follows.

Python 3.12, managed with [uv](https://docs.astral.sh/uv/).

## Run the tests

```
cd ml/nlu
uv run pytest
```

## Layout

- `cardo_nlu/normalize.py` - text normalization, mirrors Kotlin `TextNormalizer`.
- `cardo_nlu/catalog.py` - intent / slot catalog loader (`find_repo_root`, `load_catalog`).
- `cardo_nlu/templates.py` - template / value loader (`load_templates`, `load_values`) and the
  per-intent slot policy read from the labeling guide (`slot_policy`).
- `data/LABELING.md` - labeling guide: intents, slot span conventions, boundary rules.
- `data/templates/<lang>/<intent>.txt`, `data/values/<lang>/<slot_type>[.<variant>].txt` -
  template banks and slot values (format in `templates.py`).
- `cardo_nlu/tokenizer.py` - trimmed bilingual SentencePiece tokenizer and golden parity file
  (its module docstring is the exact tokenization contract the Kotlin `UnigramTokenizer` mirrors).
- `cardo_nlu/model.py` - joint intent / slot model over a trimmed, bottom-k BERT encoder.
- `cardo_nlu/train.py` - CPU fine-tuning, early stopping on dev, resumable run dirs.
- `cardo_nlu/export.py` - int8 ONNX export + `vocab.tsv` / `labels.json` / `model-golden.jsonl`.
- `cardo_nlu/evaluate.py` - held-out report, decoded exactly like the Kotlin runtime.
- `out/` - generated artifacts (git-ignored).

## Tokenizer

```
uv run python -m cardo_nlu.generate --out out/data --per-intent 1500 --seed 7   # if out/data is missing
uv run python -m cardo_nlu.tokenizer --data out/data --out out/tok [--golden PATH] [--base MODEL_ID]
```

Writes `out/tok/vocab.tsv` (`piece<TAB>score`, line index = id, ids 0-3 = `<pad>`, `<s>`, `</s>`,
`<unk>`), `out/tok/trimmed.model` (SentencePiece unigram, identity normalizer), `out/tok/id_map.json`
(`new_to_old`: new id -> HF model id, for slicing the embedding matrix), `out/tok/stats.json`, and the
golden file (default `out/tok/tokenizer-golden.tsv`, 2,000 lines `normalized_text<TAB>48 ids`; none is a
held-out text). The vocabulary keeps every piece the base model uses on the generated train+dev texts and
the word lists, every single character seen, `▁` and the specials; the held-out set is never used.

Base models (both ship the identical XLM-R `sentencepiece.bpe.model`, sha256 `cfc8146a…0db2865`, so one
trimmed tokenizer serves both; revisions pinned in `tokenizer.py`):

- `intfloat/multilingual-e5-small` - MIT.
- `sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2` - Apache-2.0.

Word lists: `hermitdave/FrequencyWords`, OpenSubtitles 2018 `en_50k.txt` / `es_50k.txt` at pinned commit
`525f9b5` (sha256-checked). Content licence CC-BY-SA-4.0 (code MIT). The lists are downloaded to
`out/wordlists/raw/`, normalized and deduplicated into `out/wordlists/{en,es}.txt` (~50k words each);
they only decide which subword pieces are kept and are never committed or shipped.

## Model: train, export, evaluate

CPU only: torch comes from the PyTorch CPU wheel index (`[tool.uv.sources]`). Export
`CUDA_VISIBLE_DEVICES=""` for every command that imports torch.

```
export CUDA_VISIBLE_DEVICES=""
# train one candidate (run dir: run.json, labels.json, tok/, best.pt, last.pt, metrics.jsonl, train.log)
uv run python -m cardo_nlu.train --base intfloat/multilingual-e5-small --data out/data --out out/run-e5 \
    [--layers 4] [--epochs 6] [--threads 8] [--resume]
uv run python -m cardo_nlu.train --base sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2 \
    --data out/data --out out/run-minilm
# smoke run: --limit-train 12800 --limit-dev 500 --max-steps 120 --epochs 1

# export (int8 model.onnx, vocab.tsv, labels.json, model-golden.jsonl, model-info.json; float model stays in the run)
uv run python -m cardo_nlu.export --run out/run-e5 [--out ../../models/nlu] [--data out/data]

# held-out report (prints it; --report writes markdown)
uv run python -m cardo_nlu.evaluate --model ../../models/nlu [--report ../../docs/benchmarks/nlu.md]

# latency probe: an untrained base at depth k through the same export path, then 1-thread latency
uv run python -m cardo_nlu.export --untrained intfloat/multilingual-e5-small --layers 3 --out out/probe/e5-L3
uv run python -m cardo_nlu.evaluate --model out/probe/e5-L3 --latency-only
```

- Model: encoder embeddings sliced with `out/tok/id_map.json` `new_to_old` (pad becomes id 0; both bases are
  `BertModel`s with absolute positions `0..T-1`), bottom `--layers` encoder layers kept. Heads: intent = masked
  mean pool -> dropout 0.1 -> linear 63; slot = per token -> linear 71. The first piece of a word decides its tag and
  the graph copies it to the rest of the word (`B-x` becomes `I-x`), so a slot never ends inside a word and the app
  can keep reading one tag per piece. Loss = CE(intent, label smoothing `--smoothing` 0.05) + CE(slot, first pieces only).
  Smoothing makes wrong intents less certain, because the app acts without asking from 0.85.
- Training: AdamW lr 5e-5 (heads 1e-3), batch 64, length-bucketed batches with dynamic padding, <= 6 epochs,
  early stop (patience 2) on dev intent accuracy (ties: dev slot exact-match). A progress line (examples/s, ETA)
  is printed and appended to `train.log` every `--log-every` steps; `--resume` continues from
  `last.pt`, which is written every `--save-every` steps (250) and after each epoch.
  The held-out sets are never read by training or export.
- Held-out: the report covers `data/heldout/` and the smaller `data/heldout/second/`, written after the errors of an
  earlier model on the first had been read. Compare models on both.
- Depth: the full 12-layer encoder runs at p95 ~23-29 ms (int8, 1 thread, development machine), far over the 8 ms budget.
  `--layers` defaults to 4, which measures p95 5.6 ms. `docs/benchmarks/nlu.md` has the figure of the model in use.
- Export: `torch.onnx.export` (TorchScript exporter, opset 17, static `[1,48]`) -> `quantize_dynamic` QInt8, 7 bits per channel
  (MatMul weights and the embedding Gather; int8 embeddings save ~25 MB). onnxruntime is pinned to 1.31.1, the
  version the app uses.
- Tests: `tests/test_export.py` checks the contract on a tiny random-init export; with a real export at
  `CARDO_NLU_EXPORT` (default `models/nlu`) whose `model-info.json` names a run dir under
  `out/` holding `model-float.onnx`, it also checks the size (<= 40 MB) and quantized-vs-float intent agreement on dev (>= 99%).
