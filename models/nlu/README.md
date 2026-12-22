# Language understanding model

One int8 ONNX model that reads a normalized sentence in English or Spanish and gives its intent and its slots. `ml/nlu` has the code that
trains and exports it, and `docs/benchmarks/nlu.md` has its accuracy.

| File | What it is |
|---|---|
| `model.onnx` | Inputs `input_ids` and `attention_mask` `[1,48]`; outputs `intent_logits` `[1,63]` and `slot_logits` `[1,48,71]` |
| `vocab.tsv` | Tokenizer pieces and scores; the line number is the id |
| `labels.json` | Order of the intents and the slot tags in the outputs |
| `tokenizer-golden.tsv`, `model-golden.jsonl` | Expected tokens and predictions, for the parity tests of the app |
| `model-info.json` | Base model, training size and quantization |

## Licences

| Part | Made by | Licence |
|---|---|---|
| Base model: the bottom layers of [multilingual-e5-small](https://huggingface.co/intfloat/multilingual-e5-small), with its vocabulary cut to English and Spanish | intfloat | MIT |
| Training sentences, fine-tuning and labels | This project | Apache-2.0 |

The word lists that decide which vocabulary pieces are kept ([FrequencyWords](https://github.com/hermitdave/FrequencyWords), CC BY-SA 4.0)
are used only while building. No part of them is in these files.
