package io.github.sodafmr.cardo.ui.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.FakeOwnerVoice
import io.github.sodafmr.cardo.testing.RecordingOnboarding
import io.github.sodafmr.cardo.testing.record
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.ABILITIES
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.ASSISTANT
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.DONE
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.LANGUAGE
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.MICROPHONE
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.MODE
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.PERMISSIONS
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.WAKE
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.WELCOME
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Goldens of setup. Every step on a phone in English (light) and Spanish (dark), as a new user meets it; the same
 * steps once they are done; the mode step of the app without internet and of the one with "Your AI"; and a choice of
 * steps in landscape, on an open foldable, on a tablet and at 200 % text.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class OnboardingScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private var state by mutableStateOf(OnboardingUiState(LANGUAGE))

    private val fresh = OnboardingUiState(LANGUAGE, manufacturer = "Google")
    private val done = fresh.copy(
        mode = NetMode.ONLINE_ANSWERS, micGranted = true, micAsked = true, isDefaultAssistant = true, batteryUnrestricted = true,
        permissions = mapOf(CardoPermission.NOTIFICATIONS_POST to true, CardoPermission.CONTACTS to true),
    )

    /** Records [steps] one after another in one window, as [variant]. */
    private fun steps(variant: String, base: OnboardingUiState, steps: List<OnboardingStep> = OnboardingStep.entries, dark: Boolean = false, lang: Lang = Lang.EN) {
        state = base.copy(step = steps.first(), lang = lang)
        rule.themed(dark) { OnboardingScreenContent(state, FakeOwnerVoice(), RecordingOnboarding()) { FlowerFrame(it, 0.35f, 0.25f) } }
        for (step in steps) {
            state = state.copy(step = step)
            rule.record("onboarding", step.name.lowercase().replaceFirstChar(Char::uppercase), variant)
        }
    }

    @Test fun enLight() = steps("en_light", fresh)

    @Config(qualifiers = Devices.PHONE_ES) @Test fun esDark() = steps("es_dark", fresh, dark = true, lang = Lang.ES)

    @Test fun doneEnDark() = steps("done_en_dark", done, listOf(MODE, MICROPHONE, ASSISTANT, WAKE, PERMISSIONS, DONE), dark = true)

    @Config(qualifiers = Devices.PHONE_ES) @Test fun doneEsLight() = steps("done_es_light", done, listOf(MODE, MICROPHONE, ASSISTANT, WAKE, PERMISSIONS, DONE), lang = Lang.ES)

    @Test fun offlineEnLight() = steps("offline_en_light", fresh.copy(modes = setOf(NetMode.OFFLINE)), listOf(ABILITIES, MODE))

    @Config(qualifiers = Devices.PHONE_ES) @Test fun offlineEsDark() = steps("offline_es_dark", fresh.copy(modes = setOf(NetMode.OFFLINE)), listOf(ABILITIES, MODE), dark = true, lang = Lang.ES)

    @Test fun yourAiEnLight() = steps("your_ai_en_light", fresh.copy(modes = NetMode.entries.toSet(), mode = NetMode.YOUR_AI), listOf(MODE))

    @Test fun deniedMicrophoneEnLight() = steps("denied_en_light", fresh.copy(micAsked = true), listOf(MICROPHONE))

    @Test fun batteryGuideEnLight() = steps("samsung_en_light", fresh.copy(manufacturer = "samsung"), listOf(WAKE))

    @Config(qualifiers = Devices.LANDSCAPE) @Test fun landscapeEnLight() = steps("landscape_en_light", fresh, listOf(LANGUAGE, WELCOME, MODE, MICROPHONE, PERMISSIONS, DONE))

    @Config(qualifiers = Devices.LANDSCAPE_ES) @Test fun landscapeEsDark() = steps("landscape_es_dark", done, listOf(LANGUAGE, ABILITIES, WAKE), dark = true, lang = Lang.ES)

    @Config(qualifiers = Devices.FOLDABLE_ES) @Test fun foldableEsLight() = steps("foldable_es_light", fresh, listOf(LANGUAGE, ABILITIES, MODE, DONE), lang = Lang.ES)

    @Config(qualifiers = Devices.TABLET) @Test fun tabletEnDark() = steps("tablet_en_dark", fresh, listOf(LANGUAGE, WELCOME, MODE, PERMISSIONS), dark = true)

    @Config(qualifiers = Devices.PHONE, fontScale = 2f) @Test fun font200En() = steps("font200_en_light", fresh, listOf(LANGUAGE, WELCOME, MODE, MICROPHONE, PERMISSIONS, DONE))

    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200Es() = steps("font200_es_dark", done, listOf(LANGUAGE, ABILITIES, ASSISTANT, WAKE), dark = true, lang = Lang.ES)
}
