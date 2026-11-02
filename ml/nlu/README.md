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
- `out/` - generated artifacts (git-ignored).
