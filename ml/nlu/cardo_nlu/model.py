"""Joint intent / slot / language model over a (trimmed, optionally truncated) BERT encoder.

Both candidate bases (``intfloat/multilingual-e5-small``, ``sentence-transformers/paraphrase-multilingual-
MiniLM-L12-v2``) are ``BertModel`` encoders with the XLM-R vocabulary: absolute position embeddings
indexed ``0..T-1`` (independent of the pad id) and a single token type. ``from_base`` slices the word
embedding matrix with the trimmed tokenizer's ``new_to_old`` (HF id space), so pad is id 0 afterwards;
``forward`` passes explicit ``position_ids`` and zero ``token_type_ids``, so nothing depends on the pad
id. ``layers=k`` keeps the bottom ``k`` encoder layers (latency budget, see ``export``).

Heads: intent = masked mean pool -> dropout 0.1 -> linear; lang = masked mean pool -> linear;
slot = per-token linear. Loss = CE(intent) + CE(slot, ignoring unlabelled tokens) + 0.2 * CE(lang).
"""

import json
from dataclasses import asdict, dataclass

import torch
from torch import nn
from transformers import BertConfig, BertModel

from cardo_nlu.catalog import Catalog
from cardo_nlu.tokenizer import BASE_MODELS, PAD_ID

SLOT_IGNORE = -100  # specials, padding and truncated pieces carry no slot label
LANGS = ["EN", "ES"]
LANG_LOSS_WEIGHT = 0.2
HEAD_DROPOUT = 0.1


@dataclass(frozen=True)
class Labels:
    """Output label orders; serialized as ``labels.json`` (key order is part of the contract)."""

    intents: list[str]
    slots: list[str]
    langs: list[str]

    @classmethod
    def from_catalog(cls, catalog: Catalog) -> "Labels":
        return cls(list(catalog.intents), list(catalog.slot_tags), list(LANGS))

    def to_json(self) -> str:
        return json.dumps(asdict(self), ensure_ascii=False, indent=1) + "\n"

    @classmethod
    def from_json(cls, text: str) -> "Labels":
        d = json.loads(text)
        return cls(d["intents"], d["slots"], d["langs"])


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
    def __init__(self, encoder_config: BertConfig | dict, labels: Labels):
        super().__init__()
        config = _encoder_config(encoder_config)
        self.encoder = BertModel(config, add_pooling_layer=False)
        hidden = config.hidden_size
        self.dropout = nn.Dropout(HEAD_DROPOUT)
        self.intent_head = nn.Linear(hidden, len(labels.intents))
        self.slot_head = nn.Linear(hidden, len(labels.slots))
        self.lang_head = nn.Linear(hidden, len(labels.langs))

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
        return [p for m in (self.intent_head, self.slot_head, self.lang_head) for p in m.parameters()]

    def forward(
        self, input_ids: torch.Tensor, attention_mask: torch.Tensor
    ) -> tuple[torch.Tensor, torch.Tensor, torch.Tensor]:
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
        return self.intent_head(self.dropout(pooled)), self.slot_head(hidden), self.lang_head(pooled)

    @classmethod
    def from_base(cls, base_id: str, new_to_old: list[int], labels: Labels, layers: int | None = None) -> "NluModel":
        """Pretrained ``base_id`` (pinned revision), embeddings sliced to the trimmed vocabulary, bottom ``layers``."""
        if base_id not in BASE_MODELS:
            raise ValueError(f"unknown base model {base_id!r}; known: {sorted(BASE_MODELS)}")
        base = BertModel.from_pretrained(base_id, revision=BASE_MODELS[base_id].revision, add_pooling_layer=False)
        depth = base.config.num_hidden_layers
        if layers is not None and not 1 <= layers <= depth:
            raise ValueError(f"layers must be in 1..{depth}, got {layers}")
        state = base.state_dict()
        key = "embeddings.word_embeddings.weight"
        state[key] = state[key][torch.tensor(new_to_old)].clone()
        k = layers or depth
        state = {n: t for n, t in state.items() if not n.startswith("encoder.layer.") or int(n.split(".")[2]) < k}
        config = base.config.to_dict() | {"vocab_size": len(new_to_old), "num_hidden_layers": k, "pad_token_id": PAD_ID}
        model = cls(config, labels)
        model.encoder.load_state_dict(state, strict=False)
        missing = set(model.encoder.state_dict()) - set(state)
        if missing:
            raise RuntimeError(f"encoder weights missing from {base_id}: {sorted(missing)[:5]}")
        return model


def joint_loss(
    intent_logits: torch.Tensor,
    slot_logits: torch.Tensor,
    lang_logits: torch.Tensor,
    intent: torch.Tensor,
    slots: torch.Tensor,
    lang: torch.Tensor,
) -> torch.Tensor:
    ce = nn.functional.cross_entropy
    slot_loss = ce(slot_logits.reshape(-1, slot_logits.shape[-1]), slots.reshape(-1), ignore_index=SLOT_IGNORE)
    return ce(intent_logits, intent) + slot_loss + LANG_LOSS_WEIGHT * ce(lang_logits, lang)
