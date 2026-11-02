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
- `out/` - generated artifacts (git-ignored).
