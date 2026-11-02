# cardo-nlu

Training and export code for Cardo's offline EN/ES NLU model: one small
transformer that classifies the intent and tags slots (BIO) for a spoken
command. Intent ids and slot types are read from the Kotlin
`IntentCatalog` at load time, so the two sides cannot drift.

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
