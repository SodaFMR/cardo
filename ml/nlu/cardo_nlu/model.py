"""Joint intent / slot model over a (trimmed, optionally truncated) BERT encoder.

Both candidate bases (``intfloat/multilingual-e5-small``, ``sentence-transformers/paraphrase-multilingual-
MiniLM-L12-v2``) are ``BertModel`` encoders with the XLM-R vocabulary: absolute position embeddings
indexed ``0..T-1`` (independent of the pad id) and a single token type. ``from_base`` slices the word
embedding matrix with the trimmed tokenizer's ``new_to_old`` (HF id space), so pad is id 0 afterwards;
``forward`` passes explicit ``position_ids`` and zero ``token_type_ids``, so nothing depends on the pad
id. ``layers=k`` keeps the bottom ``k`` encoder layers (latency budget, see ``export``).

Heads: intent = masked mean pool -> dropout 0.1 -> linear; slot = per-token linear, decided word by word: the
first piece of a word labels all of it (``word_logits``), so a span never starts or ends inside a word.
Loss = CE(intent, optionally smoothed) + CE(slot, first pieces only). One model serves both languages and is not told
which one it reads; the app knows it from its settings.
"""

import json
from collections.abc import Sequence
from dataclasses import asdict, dataclass

import torch
from torch import nn
from transformers import BertConfig, BertModel

from cardo_nlu.catalog import Catalog
from cardo_nlu.tokenizer import BASE_MODELS, BOS_ID, EOS_ID, PAD_ID, SPACE, TrimmedTokenizer

SLOT_IGNORE = -100  # specials, padding, truncated pieces and all but the first piece of a word
HEAD_DROPOUT = 0.1
NEVER = -1e4  # logit of a tag that cannot occur


def starts_word(pieces: Sequence[str]) -> list[bool]:
    """Per vocabulary id: whether the piece begins a word. The specials stand on their own, except ``<unk>``: it
    always follows the ``▁`` that opens its word."""
    return [i in (PAD_ID, BOS_ID, EOS_ID) or p.startswith(SPACE) for i, p in enumerate(pieces)]


@dataclass(frozen=True)
class Labels:
    """Output label orders; serialized as ``labels.json`` (key order is part of the contract)."""

    intents: list[str]
    slots: list[str]

    @classmethod
    def from_catalog(cls, catalog: Catalog) -> "Labels":
        return cls(list(catalog.intents), list(catalog.slot_tags))

    def to_json(self) -> str:
        return json.dumps(asdict(self), ensure_ascii=False, indent=1) + "\n"

    @classmethod
    def from_json(cls, text: str) -> "Labels":
        d = json.loads(text)
        return cls(d["intents"], d["slots"])


def _encoder_config(config: BertConfig | dict) -> BertConfig:
    if isinstance(config, dict):
        config = BertConfig(**config)
    config._attn_implementation = "eager"  # plain MatMul/Softmax graph: exports and fuses cleanly in ORT
    return config


def tiny_encoder_config(vocab_size: int, layers: int = 2) -> dict:
    """A small random-init encoder config for tests."""
    return {
        "vocab_size": vocab_size,
        "hidden_size": 32,
        "num_hidden_layers": layers,
        "num_attention_heads": 4,
        "intermediate_size": 64,
        "max_position_embeddings": 64,
        "type_vocab_size": 2,
        "pad_token_id": PAD_ID,
    }


class NluModel(nn.Module):
    word_start: torch.Tensor
    begin_tags: torch.Tensor
    inside_tags: torch.Tensor

    def __init__(self, encoder_config: BertConfig | dict, labels: Labels, word_start: Sequence[bool] | None = None):
        """``word_start`` is ``starts_word`` of the vocabulary; without it every piece counts as a word."""
        super().__init__()
        config = _encoder_config(encoder_config)
        self.encoder = BertModel(config, add_pooling_layer=False)
        hidden = config.hidden_size
        self.dropout = nn.Dropout(HEAD_DROPOUT)
        self.intent_head = nn.Linear(hidden, len(labels.intents))
        self.slot_head = nn.Linear(hidden, len(labels.slots))
        starts = [True] * config.vocab_size if word_start is None else list(word_start)
        begin = [i for i, tag in enumerate(labels.slots) if tag.startswith("B-")]
        inside = [labels.slots.index("I-" + labels.slots[i][2:]) for i in begin]
        self.register_buffer("word_start", torch.tensor(starts, dtype=torch.long), persistent=False)
        self.register_buffer("begin_tags", torch.tensor(begin), persistent=False)
        self.register_buffer("inside_tags", torch.tensor(inside), persistent=False)

    @property
    def encoder_config(self) -> dict:
        """JSON-able config that rebuilds this architecture (``NluModel(encoder_config, labels)``)."""
        drop = {
            "architectures",
            "_name_or_path",
            "transformers_version",
            "_attn_implementation",
            "dtype",
            "torch_dtype",
        }
        return {k: v for k, v in self.encoder.config.to_dict().items() if k not in drop}

    def head_parameters(self) -> list[nn.Parameter]:
        return [p for m in (self.intent_head, self.slot_head) for p in m.parameters()]

    def forward(self, input_ids: torch.Tensor, attention_mask: torch.Tensor) -> tuple[torch.Tensor, torch.Tensor]:
        seq = input_ids.shape[1]
        position_ids = torch.arange(seq, device=input_ids.device).unsqueeze(0).expand_as(input_ids)
        hidden = self.encoder(
            input_ids=input_ids,
            attention_mask=attention_mask,
            token_type_ids=torch.zeros_like(input_ids),
            position_ids=position_ids,
        ).last_hidden_state
        m = attention_mask.unsqueeze(-1).to(hidden.dtype)
        pooled = (hidden * m).sum(1) / m.sum(1).clamp(min=1.0)
        return self.intent_head(self.dropout(pooled)), self.word_logits(input_ids, self.slot_head(hidden))

    def word_logits(self, input_ids: torch.Tensor, logits: torch.Tensor) -> torch.Tensor:
        """Gives every piece the slot logits of the first piece of its word, ``B-x`` read as ``I-x`` after it."""
        seq = input_ids.shape[1]
        position = torch.arange(seq, device=input_ids.device)
        before = torch.tril(torch.ones(seq, seq, dtype=torch.long, device=input_ids.device))
        first = ((self.word_start[input_ids] * position).unsqueeze(1) * before).amax(-1)
        word = logits.gather(1, first.unsqueeze(-1).expand(-1, -1, logits.shape[-1]))
        inside = torch.maximum(word[..., self.begin_tags], word[..., self.inside_tags])
        rest = word.index_copy(2, self.inside_tags, inside)
        rest = rest.index_fill(2, self.begin_tags, NEVER)
        return torch.where((first == position).unsqueeze(-1), word, rest)

    @classmethod
    def from_base(cls, base_id: str, tok: TrimmedTokenizer, labels: Labels, layers: int | None = None) -> "NluModel":
        """Pretrained ``base_id`` (pinned revision), embeddings sliced to the trimmed vocabulary, bottom ``layers``."""
        if base_id not in BASE_MODELS:
            raise ValueError(f"unknown base model {base_id!r}; known: {sorted(BASE_MODELS)}")
        base = BertModel.from_pretrained(base_id, revision=BASE_MODELS[base_id].revision, add_pooling_layer=False)
        depth = base.config.num_hidden_layers
        if layers is not None and not 1 <= layers <= depth:
            raise ValueError(f"layers must be in 1..{depth}, got {layers}")
        state = base.state_dict()
        key = "embeddings.word_embeddings.weight"
        state[key] = state[key][torch.tensor(tok.new_to_old)].clone()
        k = layers or depth
        state = {n: t for n, t in state.items() if not n.startswith("encoder.layer.") or int(n.split(".")[2]) < k}
        config = base.config.to_dict() | {"vocab_size": len(tok), "num_hidden_layers": k, "pad_token_id": PAD_ID}
        model = cls(config, labels, starts_word(tok.pieces))
        model.encoder.load_state_dict(state, strict=False)
        missing = set(model.encoder.state_dict()) - set(state)
        if missing:
            raise RuntimeError(f"encoder weights missing from {base_id}: {sorted(missing)[:5]}")
        return model


def joint_loss(
    intent_logits: torch.Tensor,
    slot_logits: torch.Tensor,
    intent: torch.Tensor,
    slots: torch.Tensor,
    smoothing: float = 0.0,
) -> torch.Tensor:
    """``smoothing`` spreads that share of the intent target over all intents, for less extreme confidences."""
    ce = nn.functional.cross_entropy
    slot_loss = ce(slot_logits.reshape(-1, slot_logits.shape[-1]), slots.reshape(-1), ignore_index=SLOT_IGNORE)
    return ce(intent_logits, intent, label_smoothing=smoothing) + slot_loss
