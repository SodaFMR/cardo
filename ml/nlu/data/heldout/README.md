# Held-out evaluation set

`en.jsonl` and `es.jsonl`: the independent evaluation set for the Cardo NLU model.

## Provenance

The sentences for the first 50 intents were written independently of the training-data generator: separate
authors wrote them by domain without seeing the templates or value lists, following only `../LABELING.md`.

The sentences for the later intents and slots (alarm, timer, reminder and calendar changes, lists, contacts,
translation, briefing, parking, web search, public knowledge and others) were written before the templates for
them, but by the author of those templates. Treat the accuracy on those intents as less independent.

Parts were concatenated, exact duplicates (same normalized text) removed, then sorted by intent (catalog
order), keeping authoring order within an intent. The generator rejects any training text equal to a held-out
text.

## Rules

Never used for training, trimming, or tuning (no hyperparameter or threshold selection on it). It is for
final evaluation only.

## Line format

```
{"text": "...", "intent": "<intent id>", "slots": [{"type": "<slot type>", "text": "<substring of text>"}]}
```

Slot text is matched on the normalized text (`cardo_nlu.normalize.normalize`), on whole words, first
occurrence wins. Load with `cardo_nlu.heldout.load_heldout("en" | "es")`, which returns word-level BIO
`Example`s.

## Language

Each file has one language only. Sentences that mixed English and Spanish grammar were removed, because the user
fixes the language and the recogniser never produces them.
