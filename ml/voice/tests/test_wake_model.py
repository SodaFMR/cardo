import numpy as np
import pytest
import torch

from cardo_voice.speech_embedding import DIR, SPAN, STEP, load
from cardo_voice.wake_confirm import command
from cardo_voice.wake_embed import KINDS, row_at
from cardo_voice.wake_export import Streaming
from cardo_voice.wake_train import CONTEXT, Head, events, example_loss, when


def test_row_at_is_the_first_row_that_has_heard_the_sample():
    assert row_at(SPAN) == 0
    assert row_at(SPAN + 1) == 1
    assert row_at(SPAN + 3 * STEP) == 3


def test_events_keep_two_seconds_apart():
    p = np.zeros(100)
    p[[10, 11, 20, 40, 90]] = 0.9
    assert events(p, 0.5) == [10, 40, 90]
    assert when(0) == pytest.approx(SPAN / 16000 - 1)


def test_loss_rewards_the_score_only_inside_the_span():
    rows = torch.tensor([[0, 64, KINDS.index("phrase"), 0, 20, 23], [0, 64, KINDS.index("near"), 0, 0, 0]])
    starts = torch.zeros(2, dtype=torch.int64)
    quiet = torch.full((2, 2, 64), -8.0)
    right, wrong = quiet.clone(), quiet.clone()
    right[0, :, 21] = 8
    wrong[0, :, 5] = 8
    good, _ = example_loss(right, rows, starts, 0)
    bad, _ = example_loss(wrong, rows, starts, 0)
    assert good.max() < 0.01
    assert bad[0] > 10 and bad[1] < 0.01
    noisy = quiet.clone()
    noisy[1, 0, 40] = 8
    assert example_loss(noisy, rows, starts, 0)[0][1] > 5


@pytest.mark.skipif(not (DIR / "variables.data").exists(), reason="the speech embedding checkpoint is not downloaded")
def test_streaming_equals_the_whole_clip():
    front = load()
    torch.manual_seed(0)
    head = Head().eval()
    net = Streaming(front, head).eval()
    audio = torch.randn(1, 40 * STEP) * 0.05
    with torch.no_grad():
        state, out = torch.zeros(1, sum(net.sizes)), []
        for i in range(40):
            score, state = net(audio[:, i * STEP:(i + 1) * STEP], state)
            out.append(score[0])
        # A step ends with the frame that starts 400 samples before it, so its rows are aligned to the right end.
        last = 40 * STEP
        rows = 5 + CONTEXT
        clip = audio[:, last - SPAN - (rows - 1) * STEP:last]
        whole = torch.sigmoid(head(front(clip).transpose(1, 2)))[0].T
    assert np.allclose(torch.stack(out[-5:]).numpy(), whole[-5:].numpy(), atol=1e-4)


def test_command_needs_the_phrase_at_the_start():
    assert command("Hey Cardo, set a timer", "en", bare=False)
    assert command("¡Oye, Cardo!", "es", bare=False)
    assert command("Oye car do pon música", "es", bare=False)
    assert not command("Cardo, pon música", "es", bare=False)
    assert command("Cardo, pon música", "es", bare=True)
    assert not command("Llama a Ricardo", "es", bare=True)
    assert not command("I told him hey Cardo", "en", bare=True)
    assert not command("", "en", bare=True)
