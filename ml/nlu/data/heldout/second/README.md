# Second held-out set

`en.jsonl` and `es.jsonl`, in the format of the first set (see `../README.md`).

## Why there is a second one

The errors of the first model on the first set were read to decide which training sentences were missing. A model
trained after that is no longer judged by unseen questions there. These sentences were written after that reading
and before the new templates, by the author of the templates, and nobody looked at which of them the model gets
wrong.

## What is in it

About 215 sentences per language: one to six for almost every intent, and about 70 that ask for nothing Cardo can do, a third
of the set. Most of those mention alarms, calls, messages, cancellations or deletions ("they cancelled our
flight", "borra mis fotos"), because acting on one of them does the most harm. The proportions are not those of
real use, so read the totals next to the count per group. Sentences that were already in the first set were left
out.

The same rules apply: never used for training, trimming or tuning, and the generator rejects any text equal to one
of these.
