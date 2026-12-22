package io.github.sodafmr.cardo.ui.voice

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.ui.components.ActionBar
import io.github.sodafmr.cardo.ui.components.CardoScreen
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState

/**
 * The voice step on its own, opened from Settings to teach Cardo the voice again. The new voiceprint replaces the
 * stored one only when all five phrases were accepted and it was saved; leaving earlier keeps the old one.
 *
 * @param bareWakeWord the wake phrase is "Cardo" alone.
 * @param onClose back, "Not now" and "Done" all lead here.
 */
@Composable
fun VoiceStepScreen(voice: OwnerVoice, lang: Lang, bareWakeWord: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier) =
    VoiceStepContent(voice, lang, bareWakeWord, onClose, modifier, flowerFrame = null)

/** [VoiceStepScreen] with the bloom pinned to fixed frames ([flowerFrame] maps a flower state to a frame) for tests. */
@Composable
internal fun VoiceStepContent(
    voice: OwnerVoice,
    lang: Lang,
    bareWakeWord: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    flowerFrame: ((FlowerState) -> FlowerFrame)?,
) {
    val runner = rememberEnrolmentRunner(voice, lang)
    val wakePhrase = stringResource(if (bareWakeWord) R.string.wake_word_bare else R.string.wake_phrase)
    CardoScreen(stringResource(R.string.settings_my_voice_title), onClose, modifier) {
        Column(Modifier.fillMaxSize()) {
            VoiceEnrolmentPane(runner.state, runner.phrase, wakePhrase, runner.level, Modifier.weight(1f), flowerFrame)
            ActionBar(enrolmentActions(runner, stringResource(R.string.voice_done), onLeave = onClose, onFinish = onClose))
        }
    }
}
