"""Labelled training-data generator: templates + slot values + ASR-style noise.

``generate(lang, n_per_intent, seed)`` returns exactly ``n_per_intent`` examples per intent, two or three times as many for
the open-ended ones (``OPEN_INTENTS``). The banks differ a lot in size, so the intent is chosen first, then a
template: uniformly, except that a line that is nothing but a placeholder counts once per few values.
Values are drawn uniformly from the value file's lines, repeats included: writers repeat lines as sampling
weights, so value files are never deduplicated.

Within an intent a repeated noise-free fill is redrawn a bounded number of times (see ``generate_detailed``
for why the noisy text is not the thing deduplicated), and a text whose normalized form equals a held-out
text is always rejected (the held-out set must stay unseen).

CLI (from ``ml/nlu``)::

    uv run python -m cardo_nlu.generate --out out/data --per-intent 1500 --seed 7

writes ``train.jsonl`` and ``dev.jsonl`` (both languages, 95/5 split stratified by language and intent).
"""

import argparse
import json
import random
import re
import statistics
from collections import Counter
from collections.abc import Collection
from itertools import accumulate
from pathlib import Path

from cardo_nlu.example import Example
from cardo_nlu.heldout import HELDOUT_DIR, SECOND_DIR, load_heldout
from cardo_nlu.noise import (
    EXTENDABLE_SLOTS,
    NOISE_NAMES,
    P_LONG_THIRD_VALUE,
    NoiseRates,
    SpanTypes,
    Tok,
    Tokens,
    apply_noise,
    join_values,
    tokens_to_example_parts,
)
from cardo_nlu.normalize import normalize
from cardo_nlu.templates import (
    LANGS,
    UNLABELLED,
    literal_value,
    load_templates,
    load_values,
    slot_type,
    split_template,
)

DEV_FRACTION = 0.05
DEDUPE_RETRIES = 20  # redraws of a repeated fill within an intent before accepting the repeat
OPEN_INTENTS = {"knowledge.query": 2, "web.search": 2, "out_of_scope": 3}  # any topic, so more examples
VALUES_PER_BARE_LINE = 4  # "{search_query.how}": the values are whole sentences, so they weigh like lines
HELDOUT_RETRIES = 200  # attempts to avoid a held-out text; running out is an error, never a silent leak

_TOKEN = re.compile(r"\S+")


def fill_template(
    template: str, values: dict[str, list[str]], rng: random.Random, lang: str, extend: bool = False
) -> tuple[Tokens, SpanTypes] | None:
    """Fill placeholders into a template and cut the result into ``Tok`` objects.

    ``extend`` appends one or two further values to the first free-text slot (message_body, note_text,
    task), joined with and/y inside the span. Returns None when a slot cannot be cut cleanly (e.g. two
    placeholders glued into one token), so the caller retries.
    """
    parts = split_template(template)
    text_parts: list[str] = []
    owners: list[int | None] = []  # span id per character of the joined text
    span_types: SpanTypes = {}
    extended = False
    for i, part in enumerate(parts):
        if i % 2 == 0:
            text_parts.append(part)
            owners.extend([None] * len(part))
            continue
        fixed = literal_value(part)
        pool = values[part] if fixed is None else [fixed]
        value = rng.choice(pool)
        stype = slot_type(part)
        if extend and not extended and stype in EXTENDABLE_SLOTS:
            extras = [rng.choice(pool)]
            if rng.random() < P_LONG_THIRD_VALUE:
                extras.append(rng.choice(pool))
            value = join_values([value, *extras], lang)
            extended = True
        span = len(span_types)
        span_types[span] = stype
        text_parts.append(value)
        owners.extend([span] * len(value))
    text = "".join(text_parts)
    tokens: Tokens = []
    for m in _TOKEN.finditer(text):
        spans = {owners[k] for k in range(m.start(), m.end()) if owners[k] is not None}
        if len(spans) > 1:
            return None
        tokens.append(Tok(m.group(0), spans.pop() if spans else None))
    if {t.span for t in tokens if t.span is not None} != set(span_types):
        return None
    return tokens, span_types


def template_weights(bank: list[str], values: dict[str, list[str]]) -> list[float]:
    """Sampling weight of every template line (see ``VALUES_PER_BARE_LINE``)."""

    def weight(template: str) -> float:
        parts = split_template(template)
        if len(parts) != 3 or parts[0] or parts[2] or literal_value(parts[1]) is not None:
            return 1.0
        return max(1.0, len(set(values[parts[1]])) / VALUES_PER_BARE_LINE)

    return [weight(t) for t in bank]


def draw_fill(
    template: str, values: dict[str, list[str]], lang: str, rng: random.Random, rates: NoiseRates
) -> tuple[Tokens, SpanTypes, bool] | None:
    """One noise-free fill of ``template``; the flag says a free-text slot was extended (noise "long")."""
    template = UNLABELLED.sub(lambda m: rng.choice(values[m.group(1)]), template)
    has_free_text = any(slot_type(k) in EXTENDABLE_SLOTS for k in split_template(template)[1::2])
    extend = rng.random() < rates.long and has_free_text
    filled = fill_template(template, values, rng, lang, extend)
    return None if filled is None else (*filled, extend)


def finish_example(
    tokens: Tokens,
    span_types: SpanTypes,
    extended: bool,
    intent: str,
    lang: str,
    rng: random.Random,
    rates: NoiseRates,
) -> tuple[Example, frozenset[str]] | None:
    """Apply the ASR-style noise to a fill and turn it into an ``Example``."""
    tokens, applied = apply_noise(tokens, span_types, lang, rng, rates)
    if extended:
        applied.add("long")
    text, words, tags = tokens_to_example_parts(tokens, span_types)
    if words != normalize(text).split():  # token-wise normalization must equal normalizing the joined text
        raise RuntimeError(f"word alignment broke for {text!r}: {words}")
    if not words or sum(t.startswith("B-") for t in tags) != len(span_types):
        return None  # a slot span vanished (no words left)
    return Example(text, words, tags, intent, lang.upper()), frozenset(applied)


def all_heldout_texts() -> set[str]:
    """Normalized held-out texts of every language: a Spanish template equal to an English held-out line
    ("nope", "help", "cancel") would leak just the same, since the model is joint and bilingual."""
    files = [(lang, d / f"{lang}.jsonl") for lang in LANGS for d in (HELDOUT_DIR, SECOND_DIR)]
    return {" ".join(e.words) for lang, file in files for e in load_heldout(lang, file)}


def generate_detailed(
    lang: str,
    n_per_intent: int,
    seed: int,
    *,
    data_root: Path | None = None,
    rates: NoiseRates | None = None,
    heldout: Collection[str] | None = None,
) -> list[tuple[Example, frozenset[str]]]:
    """Like ``generate`` but pairs each example with the names of the noises that fired on it.

    ``heldout`` is a collection of normalized held-out texts to avoid (default: the real held-out set of
    both languages). It is checked on the noise-free fill and again on the final, noisy text.

    Repeats are avoided on the noise-free fill (template + values), never on the noisy text: retrying until
    the *noisy* text is new would favour fillers and stutters in the low-variety intents (cardo.yes, ...) and
    teach the model that disfluency signals an intent. For the same reason a fill that equals a held-out text
    is rejected before noise is applied (so a template identical to a held-out line is simply never used).
    Once ``DEDUPE_RETRIES`` redraws of the fill have
    repeated, the repeat is accepted and gets its own independently drawn noise.
    """
    lang = lang.lower()
    if lang not in LANGS:
        raise ValueError(f"lang must be one of {LANGS}, got {lang!r}")
    rates = rates or NoiseRates()
    templates = load_templates(lang, data_root)
    values = load_values(lang, data_root)
    banned = set(heldout) if heldout is not None else all_heldout_texts()
    rng = random.Random(f"cardo-nlu-generate:{seed}:{lang}")
    out: list[tuple[Example, frozenset[str]]] = []
    for intent in sorted(templates):
        bank = templates[intent]
        cum_weights = list(accumulate(template_weights(bank, values)))
        seen_fills: set[str] = set()
        for _ in range(n_per_intent * OPEN_INTENTS.get(intent, 1)):
            repeats = 0
            for _attempt in range(HELDOUT_RETRIES):
                fill = draw_fill(rng.choices(bank, cum_weights=cum_weights)[0], values, lang, rng, rates)
                if fill is None:
                    continue
                fill_key = " ".join(t.surface for t in fill[0])
                if normalize(fill_key) in banned:
                    continue  # checked before noise too: only noisy variants surviving would skew the noise
                if fill_key in seen_fills and repeats < DEDUPE_RETRIES:
                    repeats += 1
                    continue
                made = finish_example(*fill, intent, lang, rng, rates)
                if made is None or " ".join(made[0].words) in banned:
                    continue
                seen_fills.add(fill_key)
                out.append(made)
                break
            else:
                raise RuntimeError(f"could not generate an acceptable {lang}/{intent} example")
    return out


def generate(
    lang: str,
    n_per_intent: int,
    seed: int,
    *,
    data_root: Path | None = None,
    rates: NoiseRates | None = None,
    heldout: Collection[str] | None = None,
) -> list[Example]:
    """``n_per_intent`` labelled examples (more for ``OPEN_INTENTS``) for every intent that has a template bank in ``lang``."""
    detailed = generate_detailed(lang, n_per_intent, seed, data_root=data_root, rates=rates, heldout=heldout)
    return [ex for ex, _ in detailed]


# --------------------------------------------------------------------------- CLI


def split_train_dev(
    examples: list[Example], seed: int, dev_fraction: float = DEV_FRACTION
) -> tuple[list[Example], list[Example]]:
    """Deterministic split, stratified by (lang, intent), in which a text is wholly in train or wholly in dev.

    The unit that moves is a unique ``(lang, normalized text)``, so no dev line also occurs in train (the
    generator repeats texts in the low-variety intents). Per (lang, intent) whole texts go to dev, in random
    order, while they fit under ``round(len(group) * dev_fraction)`` examples; a text that is shared by two
    intents lands on one side for both. Both outputs are shuffled.
    """
    groups: dict[tuple[str, str], list[Example]] = {}
    for ex in examples:
        groups.setdefault((ex.lang, ex.intent), []).append(ex)
    rng = random.Random(f"cardo-nlu-split:{seed}")
    side: dict[tuple[str, str], str] = {}  # (lang, text) -> "dev" | "train"
    for key in sorted(groups):
        group = groups[key]
        by_text: dict[tuple[str, str], int] = {}
        for ex in group:
            by_text[(ex.lang, " ".join(ex.words))] = by_text.get((ex.lang, " ".join(ex.words)), 0) + 1
        dev_count = sum(n for text, n in by_text.items() if side.get(text) == "dev")
        target = round(len(group) * dev_fraction)
        texts = sorted(t for t in by_text if t not in side)
        rng.shuffle(texts)
        for text in texts:
            if dev_count + by_text[text] <= target:
                side[text] = "dev"
                dev_count += by_text[text]
            else:
                side[text] = "train"
    train = [ex for ex in examples if side[(ex.lang, " ".join(ex.words))] == "train"]
    dev = [ex for ex in examples if side[(ex.lang, " ".join(ex.words))] == "dev"]
    rng.shuffle(train)
    rng.shuffle(dev)
    return train, dev


def _write_jsonl(path: Path, examples: list[Example]) -> None:
    with path.open("w", encoding="utf-8") as f:
        for ex in examples:
            row = {"text": ex.text, "words": ex.words, "tags": ex.tags, "intent": ex.intent, "lang": ex.lang}
            f.write(json.dumps(row, ensure_ascii=False) + "\n")


def _percentile(sorted_values: list[int], q: float) -> int:
    return sorted_values[min(len(sorted_values) - 1, int(q * len(sorted_values)))]


def main(argv: list[str] | None = None) -> None:
    ap = argparse.ArgumentParser(description="Generate the labelled NLU training data.")
    ap.add_argument("--out", type=Path, required=True, help="output directory (train.jsonl, dev.jsonl)")
    ap.add_argument("--per-intent", type=int, default=1500, help="examples per intent per language")
    ap.add_argument("--seed", type=int, default=7)
    args = ap.parse_args(argv)

    detailed: list[tuple[Example, frozenset[str]]] = []
    for lang in LANGS:
        detailed.extend(generate_detailed(lang, args.per_intent, args.seed))
    train, dev = split_train_dev([ex for ex, _ in detailed], args.seed)
    args.out.mkdir(parents=True, exist_ok=True)
    _write_jsonl(args.out / "train.jsonl", train)
    _write_jsonl(args.out / "dev.jsonl", dev)

    print(f"wrote {len(train)} train / {len(dev)} dev examples to {args.out}")
    for lang in LANGS:
        rows = [(ex, applied) for ex, applied in detailed if ex.lang == lang.upper()]
        lengths = sorted(len(ex.words) for ex, _ in rows)
        fired = Counter(name for _, applied in rows for name in applied)
        share = ", ".join(f"{name} {fired[name] / len(rows):.1%}" for name in NOISE_NAMES)
        print(
            f"{lang.upper()}: {len(rows)} examples; words p50={int(statistics.median(lengths))} "
            f"p95={_percentile(lengths, 0.95)} max={lengths[-1]}; noise: {share}"
        )


if __name__ == "__main__":
    main()
