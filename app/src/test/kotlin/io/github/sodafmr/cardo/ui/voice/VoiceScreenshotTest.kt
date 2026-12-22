package io.github.sodafmr.cardo.ui.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.FakeOwnerVoice
import io.github.sodafmr.cardo.testing.record
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.voice.Enrolment.Step
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Goldens of the voice step: every state of the five phrases, in both languages, in landscape and at 200 % text. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class VoiceScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private var state by mutableStateOf(Enrolment(5))

    private val states = listOf(
        "intro" to Enrolment(5),
        "listening" to Enrolment(5, Step.LISTENING, index = 1),
        "accepted" to Enrolment(5, Step.ACCEPTED, index = 2),
        "quiet" to Enrolment(5, Step.PROBLEM, index = 2, problem = PhraseResult.TOO_QUIET, failures = 1),
        "noisy" to Enrolment(5, Step.PROBLEM, index = 3, problem = PhraseResult.TOO_NOISY, failures = 2),
        "phrase" to Enrolment(5, Step.PROBLEM, index = 3, problem = PhraseResult.NOT_THE_PHRASE, failures = 3),
        "saving" to Enrolment(5, Step.SAVING, index = 4),
        "done" to Enrolment(5, Step.DONE, index = 4),
        "failed" to Enrolment(5, Step.FAILED, index = 4),
    )

    private fun all(suffix: String, dark: Boolean = false, only: Set<String>? = null) {
        rule.themed(dark) {
            val phrases = stringArrayResource(R.array.voice_phrases)
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                VoiceEnrolmentPane(state, phrases[state.index], stringResource(R.string.wake_phrase), { 0.5f }) { FlowerFrame(it, 0.4f, 0.5f) }
            }
        }
        for ((name, value) in states) {
            if (only != null && name !in only) continue
            state = value
            rule.record("voice", "Voice", "${name}_$suffix")
        }
    }

    @Test fun enLight() = all("en_light")

    @Config(qualifiers = Devices.PHONE_ES) @Test fun esDark() = all("es_dark", dark = true)

    @Config(qualifiers = Devices.LANDSCAPE) @Test fun landscapeEnDark() = all("landscape_en_dark", dark = true, only = setOf("intro", "listening", "phrase", "done"))

    @Config(qualifiers = Devices.TABLET_ES) @Test fun tabletEsLight() = all("tablet_es_light", only = setOf("intro", "listening"))

    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200Es() = all("font200_es_light", only = setOf("intro", "listening", "phrase", "done"))

    /** The step as Settings opens it, with its own title and its way back. */
    private fun step(variant: String, lang: Lang, dark: Boolean = false) {
        rule.themed(dark) { VoiceStepContent(FakeOwnerVoice(), lang, bareWakeWord = false, onClose = {}) { FlowerFrame(it, 0.4f, 0.5f) } }
        rule.record("voice", "VoiceStep", variant)
    }

    @Test fun stepEnLight() = step("en_light", Lang.EN)

    @Config(qualifiers = Devices.PHONE_ES) @Test fun stepEsDark() = step("es_dark", Lang.ES, dark = true)

    @Config(qualifiers = Devices.TABLET) @Test fun stepTabletEnDark() = step("tablet_en_dark", Lang.EN, dark = true)
}
