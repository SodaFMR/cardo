from pathlib import Path

import pytest
import torch

from cardo_nlu.catalog import find_repo_root, load_catalog
from cardo_nlu.model import SLOT_IGNORE, Labels, NluModel, joint_loss, starts_word, tiny_encoder_config
from cardo_nlu.tokenizer import BASE_MODELS, MAX_TOKENS, SPECIALS, TrimmedTokenizer, write_tokenizer
from cardo_nlu.train import encode_example

torch.set_num_threads(2)
OUT_TOK = Path(__file__).resolve().parent.parent / "out" / "tok"


@pytest.fixture(scope="module")
def labels() -> Labels:
    return Labels.from_catalog(load_catalog(find_repo_root()))


def test_labels_follow_the_catalog(labels: Labels) -> None:
    assert len(labels.intents) == 63
    assert len(labels.slots) == 71
    assert labels.slots[0] == "O" and labels.slots[1].startswith("B-") and labels.slots[2].startswith("I-")
    assert Labels.from_json(labels.to_json()) == labels


def test_forward_gives_contract_shapes(labels: Labels) -> None:
    model = NluModel(tiny_encoder_config(vocab_size=100), labels).eval()
    ids = torch.tensor([[1, 10, 11, 2] + [0] * 44, [1, 12, 2] + [0] * 45])
    mask = (ids != 0).long()
    mask[:, 0] = 1
    intent, slot = model(ids, mask)
    assert intent.shape == (2, 63)
    assert slot.shape == (2, MAX_TOKENS, 71)


def test_padding_does_not_change_the_prediction(labels: Labels) -> None:
    """Masked pooling + attention mask: trailing pads (dynamic padding in training) are invisible."""
    model = NluModel(tiny_encoder_config(vocab_size=100), labels).eval()
    ids = torch.tensor([[1, 10, 11, 12, 2]])
    short = model(ids, torch.ones_like(ids))
    padded_ids = torch.cat([ids, torch.zeros(1, 43, dtype=torch.long)], 1)
    long = model(padded_ids, (padded_ids != 0).long())
    torch.testing.assert_close(short[0], long[0], atol=1e-5, rtol=1e-5)
    torch.testing.assert_close(short[1], long[1][:, :5], atol=1e-5, rtol=1e-5)


def test_first_piece_labels_the_whole_word(labels: Labels) -> None:
    pieces = [*SPECIALS, "▁pon", "▁7", ":", "30", "▁", "x"]
    assert starts_word(pieces) == [True] * 3 + [False] + [True] * 2 + [False, False, True, False]
    model = NluModel(tiny_encoder_config(vocab_size=len(pieces)), labels, starts_word(pieces)).eval()
    ids = torch.tensor([[1, 4, 5, 6, 7, 8, 9, 2, 0]])  # <s> ▁pon ▁7 : 30 ▁ x </s> <pad>
    sid = labels.slots.index
    logits = torch.zeros(1, 9, 71)
    logits[0, 2, sid("B-datetime")] = 5.0
    logits[0, 3, sid("B-label")] = 9.0  # what a later piece says is not used
    logits[0, 5, sid("I-label")] = 5.0
    tags = [labels.slots[i] for i in model.word_logits(ids, logits)[0].argmax(-1).tolist()]
    assert tags == ["O", "O", "B-datetime", "I-datetime", "I-datetime", "I-label", "I-label", "O", "O"]


def test_joint_loss_ignores_unlabelled_tokens(labels: Labels) -> None:
    torch.manual_seed(0)
    intent, slot = torch.randn(2, 63), torch.randn(2, 48, 71)
    y_slot = torch.full((2, 48), SLOT_IGNORE)
    y_slot[:, 1:3] = 0
    loss = joint_loss(intent, slot, torch.tensor([3, 4]), y_slot)
    y_slot2 = y_slot.clone()
    slot2 = slot.clone()
    slot2[:, 10:] += 100.0  # unlabelled positions must not matter
    loss2 = joint_loss(intent, slot2, torch.tensor([3, 4]), y_slot2)
    torch.testing.assert_close(loss, loss2)
    ce = torch.nn.functional.cross_entropy
    slot_loss = ce(slot.reshape(-1, 71), y_slot.reshape(-1), ignore_index=SLOT_IGNORE)
    expected = ce(intent, torch.tensor([3, 4])) + slot_loss
    torch.testing.assert_close(loss, expected)


def test_encode_example_word_bio_on_first_piece(tmp_path, labels: Labels) -> None:
    pieces = [(s, 0.0) for s in SPECIALS] + [
        ("▁pon", -1.0),
        ("▁una", -1.0),
        ("▁alarma", -1.0),
        ("▁a", -1.0),
        ("▁las", -1.0),
        ("▁7", -1.0),
        (":", -2.0),
        ("30", -2.0),
        ("▁", -3.0),
        ("x", -3.0),
    ]
    tok = write_tokenizer(pieces, list(range(len(pieces))), tmp_path)
    words = ["pon", "una", "alarma", "a", "las", "7:30", "x"]
    tags = ["O", "O", "O", "B-datetime", "I-datetime", "I-datetime", "B-label"]
    ids, mask, y = encode_example(tok, words, tags, labels)
    sid = labels.slots.index
    # <s> ▁pon ▁una ▁alarma ▁a ▁las ▁7 : 30 ▁ x </s>
    assert ids[:12] == [1, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 2]
    assert mask[:12] == [1] * 12 and mask[12:] == [0] * 36
    assert y[0] == SLOT_IGNORE and y[11] == SLOT_IGNORE and set(y[12:]) == {SLOT_IGNORE}
    assert y[1:4] == [sid("O")] * 3
    assert y[4:9] == [sid("B-datetime"), sid("I-datetime"), sid("I-datetime"), SLOT_IGNORE, SLOT_IGNORE]
    assert y[9:11] == [sid("B-label"), SLOT_IGNORE]  # lone "▁" is the word's first piece


def test_encode_example_truncates_labels_with_the_pieces(tmp_path, labels: Labels) -> None:
    pieces = [(s, 0.0) for s in SPECIALS] + [("▁a", -1.0)]
    tok = write_tokenizer(pieces, list(range(len(pieces))), tmp_path)
    words = ["a"] * 60
    tags = ["O"] * 59 + ["B-label"]
    ids, mask, y = encode_example(tok, words, tags, labels)
    assert len(ids) == len(mask) == len(y) == MAX_TOKENS
    assert ids[-1] == 2 and y[-1] == SLOT_IGNORE
    assert y[1:47] == [0] * 46  # the B-label word is past the 46-piece cut


def test_epoch_batches_cover_every_example_once_with_similar_lengths() -> None:
    from cardo_nlu.train import epoch_batches

    lengths = torch.randint(3, 48, (1000,), generator=torch.Generator().manual_seed(1))
    batches = epoch_batches(lengths, torch.Generator().manual_seed(2), batch=64, pool=4)
    flat = torch.cat(batches)
    assert sorted(flat.tolist()) == list(range(1000))
    assert all(len(b) <= 64 for b in batches)
    spread = sum(int(lengths[b].max() - lengths[b].min()) for b in batches) / len(batches)
    assert spread < 20  # random batches of 64 would span ~44
    again = epoch_batches(lengths, torch.Generator().manual_seed(2), batch=64, pool=4)
    assert all(torch.equal(a, b) for a, b in zip(batches, again, strict=True))


@pytest.mark.parametrize("base_id", sorted(BASE_MODELS))
def test_from_base_matches_the_full_base_model(base_id: str, labels: Labels) -> None:
    """Sliced embeddings + pad re-indexed to 0 give the base encoder's hidden states on the same text."""
    from huggingface_hub import try_to_load_from_cache
    from transformers import BertModel

    rev = BASE_MODELS[base_id].revision
    if not isinstance(try_to_load_from_cache(base_id, "model.safetensors", revision=rev), str):
        pytest.skip(f"{base_id} weights not cached")
    if not (OUT_TOK / "vocab.tsv").exists():
        pytest.skip("run cardo_nlu.tokenizer first")
    tok = TrimmedTokenizer(OUT_TOK)
    ours = NluModel.from_base(base_id, tok, labels, layers=2).eval()
    base = BertModel.from_pretrained(base_id, revision=rev, add_pooling_layer=False).eval()
    enc = tok.encode("pon una alarma a las 7:30 para mañana")
    n = sum(enc.mask)
    new_ids = torch.tensor([enc.ids])
    old_ids = torch.tensor([[tok.new_to_old[i] for i in enc.ids[:n]]])
    with torch.no_grad():
        got = ours.encoder(input_ids=new_ids, attention_mask=torch.tensor([enc.mask])).last_hidden_state[0, :n]
        base.encoder.layer = base.encoder.layer[:2]
        base.config.num_hidden_layers = 2
        want = base(input_ids=old_ids).last_hidden_state[0]
    torch.testing.assert_close(got, want, atol=1e-4, rtol=1e-4)
