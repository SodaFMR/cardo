"""Template banks, slot value lists and the slot policy from the labeling guide.

Layout under the data root (default ``ml/nlu/data``)::

    templates/<lang>/<intent>.txt      one template per line
    values/<lang>/<key>.txt            one value per line
    LABELING.md                        labeling guide; §3 table = slots per intent

In every file, lines are stripped and blank lines or lines starting with ``#`` are skipped.

A template is plain text with ``{key}`` placeholders. ``key`` is a slot type (``{contact}``) or a slot
type plus a variant (``{contact.relation}``). A variant draws its values from
``values/<lang>/contact.relation.txt`` but is labelled with the slot type, so a template can ask for the
value forms that fit its grammar. Values are slot spans exactly as LABELING.md defines them.

``{type=text}`` is a fixed span written in the template itself (``who built the {search_query=pyramids}``),
for sentences whose wording only fits one value.

``<key>`` draws a value that stays unlabelled: ``call <contact> at {phone_number}`` is a call to the number, and
with a fixed name there the model would learn to overlook that name everywhere.
"""

import re
from dataclasses import dataclass
from pathlib import Path

from cardo_nlu.normalize import normalize

LANGS = ("en", "es")
DATA_ROOT = Path(__file__).resolve().parent.parent / "data"
PLACEHOLDER = re.compile(r"\{([^{}]*)\}")
UNLABELLED = re.compile(r"<([a-z_.0-9]+)>")

_POLICY_ROW = re.compile(r"^\|\s*`([a-z_.]+)`\s*\|([^|]*)\|([^|]*)\|")
_BACKTICKED = re.compile(r"`([a-z_]+)`")


def read_lines(path: Path) -> list[str]:
    lines = (line.strip() for line in path.read_text(encoding="utf-8").splitlines())
    return [line for line in lines if line and not line.startswith("#")]


def _load_dir(kind: str, lang: str, data_root: Path | None) -> dict[str, list[str]]:
    if lang not in LANGS:
        raise ValueError(f"unknown language {lang!r}; expected one of {LANGS}")
    directory = (data_root or DATA_ROOT) / kind / lang
    if not directory.is_dir():
        raise FileNotFoundError(directory)
    return {path.stem: read_lines(path) for path in sorted(directory.glob("*.txt"))}


def load_templates(lang: str, data_root: Path | None = None) -> dict[str, list[str]]:
    """``{intent: [template, ...]}`` from ``templates/<lang>/<intent>.txt``."""
    return _load_dir("templates", lang, data_root)


def load_values(lang: str, data_root: Path | None = None) -> dict[str, list[str]]:
    """``{key: [value, ...]}`` from ``values/<lang>/<key>.txt``; ``key`` is a slot type or ``type.variant``."""
    return _load_dir("values", lang, data_root)


def placeholders(template: str) -> list[str]:
    """Placeholder keys in order of appearance, e.g. ``["datetime", "task"]``."""
    return PLACEHOLDER.findall(template)


def literal_value(key: str) -> str | None:
    """The text of a fixed span (``search_query=pyramids`` → ``pyramids``), or None for a drawn value."""
    _, sep, text = key.partition("=")
    return text if sep else None


def slot_type(key: str) -> str:
    """The slot type a placeholder key is labelled with (``contact.relation`` → ``contact``)."""
    return key.partition("=")[0].partition(".")[0]


def split_template(template: str) -> list[str]:
    """Alternating literal text and placeholder keys: even indices are literals, odd ones are keys."""
    return PLACEHOLDER.split(template)


def template_key(template: str) -> str:
    """Normalized template with placeholders kept as ``{slot_type}``, for duplicate detection.

    Fixed spans keep their text, since two templates may differ only in it."""

    def piece(key: str) -> str:
        text = literal_value(key)
        return "{" + slot_type(key) + "}" if text is None else normalize(text)

    pieces = [piece(p) if i % 2 else normalize(p) for i, p in enumerate(split_template(template))]
    return " ".join(p for p in pieces if p)


@dataclass(frozen=True)
class SlotPolicy:
    required: frozenset[str]
    optional: frozenset[str]

    @property
    def allowed(self) -> frozenset[str]:
        return self.required | self.optional


def slot_policy(data_root: Path | None = None) -> dict[str, SlotPolicy]:
    """``{intent: SlotPolicy}`` from the intents table (§3) of ``LABELING.md``."""
    text = ((data_root or DATA_ROOT) / "LABELING.md").read_text(encoding="utf-8")
    policy: dict[str, SlotPolicy] = {}
    for line in text.splitlines():
        m = _POLICY_ROW.match(line)
        if m:
            required, optional = (frozenset(_BACKTICKED.findall(cell)) for cell in m.group(2, 3))
            policy[m.group(1)] = SlotPolicy(required, optional)
    return policy
