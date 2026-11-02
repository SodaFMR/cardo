package io.github.sodafmr.cardo.ui.onboarding

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.ASSISTANT
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.BATTERY
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.MICROPHONE
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.PRIVACY
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.TRY_IT
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.WELCOME
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Goldens of the six onboarding steps on a 411 × 891 dp phone:
 * - every step in English and Spanish, light and dark;
 * - the "done" state of each setup step (microphone allowed, Cardo selected, battery unrestricted, wake word heard);
 * - the battery guide for each maker (Xiaomi/Redmi/POCO, Samsung, Pixel, any other phone);
 * - Review Focus 2: font scale 2.0 on the longest steps, the action bar still pinned and reachable.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = PHONE)
class OnboardingScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    // --- every step, EN/ES × light/dark -------------------------------------------------------------

    @Test fun welcomeEnLight() = shot(WELCOME, "en_light")
    @Test fun welcomeEnDark() = shot(WELCOME, "en_dark", dark = true)
    @Config(qualifiers = ES) @Test fun welcomeEsLight() = shot(WELCOME, "es_light")
    @Config(qualifiers = ES) @Test fun welcomeEsDark() = shot(WELCOME, "es_dark", dark = true)

    @Test fun privacyEnLight() = shot(PRIVACY, "en_light")
    @Test fun privacyEnDark() = shot(PRIVACY, "en_dark", dark = true)
    @Config(qualifiers = ES) @Test fun privacyEsLight() = shot(PRIVACY, "es_light")
    @Config(qualifiers = ES) @Test fun privacyEsDark() = shot(PRIVACY, "es_dark", dark = true)

    @Test fun microphoneEnLight() = shot(MICROPHONE, "en_light")
    @Test fun microphoneEnDark() = shot(MICROPHONE, "en_dark", dark = true)
    @Config(qualifiers = ES) @Test fun microphoneEsLight() = shot(MICROPHONE, "es_light")
    @Config(qualifiers = ES) @Test fun microphoneEsDark() = shot(MICROPHONE, "es_dark", dark = true)

    @Test fun assistantEnLight() = shot(ASSISTANT, "en_light")
    @Test fun assistantEnDark() = shot(ASSISTANT, "en_dark", dark = true)
    @Config(qualifiers = ES) @Test fun assistantEsLight() = shot(ASSISTANT, "es_light")
    @Config(qualifiers = ES) @Test fun assistantEsDark() = shot(ASSISTANT, "es_dark", dark = true)

    @Test fun batteryEnLight() = shot(BATTERY, "en_light")
    @Test fun batteryEnDark() = shot(BATTERY, "en_dark", dark = true)
    @Config(qualifiers = ES) @Test fun batteryEsLight() = shot(BATTERY, "es_light")
    @Config(qualifiers = ES) @Test fun batteryEsDark() = shot(BATTERY, "es_dark", dark = true)

    @Test fun tryItEnLight() = shot(TRY_IT, "en_light")
    @Test fun tryItEnDark() = shot(TRY_IT, "en_dark", dark = true)
    @Config(qualifiers = ES) @Test fun tryItEsLight() = shot(TRY_IT, "es_light")
    @Config(qualifiers = ES) @Test fun tryItEsDark() = shot(TRY_IT, "es_dark", dark = true)

    // --- done states ----------------------------------------------------------------------------------

    @Test fun microphoneGrantedEn() = shot(MICROPHONE, "granted_en_light") { copy(micGranted = true) }
    @Config(qualifiers = ES) @Test fun microphoneGrantedEs() = shot(MICROPHONE, "granted_es_dark", dark = true) { copy(micGranted = true) }

    @Test fun assistantSelectedEn() = shot(ASSISTANT, "selected_en_light") { copy(isDefaultAssistant = true) }
    @Test fun assistantSelectedEnDark() = shot(ASSISTANT, "selected_en_dark", dark = true) { copy(isDefaultAssistant = true) }
    @Config(qualifiers = ES) @Test fun assistantSelectedEs() = shot(ASSISTANT, "selected_es_dark", dark = true) { copy(isDefaultAssistant = true) }

    @Test fun batteryUnrestrictedEn() = shot(BATTERY, "unrestricted_en_light") { copy(batteryUnrestricted = true) }
    @Config(qualifiers = ES) @Test fun batteryUnrestrictedEs() = shot(BATTERY, "unrestricted_es_dark", dark = true) { copy(batteryUnrestricted = true) }

    @Test fun tryItHeardEn() = shot(TRY_IT, "heard_en_light") { copy(heardWake = true) }
    @Test fun tryItHeardEnDark() = shot(TRY_IT, "heard_en_dark", dark = true) { copy(heardWake = true) }
    @Config(qualifiers = ES) @Test fun tryItHeardEs() = shot(TRY_IT, "heard_es_light") { copy(heardWake = true) }

    // --- OEM battery guides (the plain battery shots above are the Pixel guide) ---------------------

    @Test fun batteryXiaomiEn() = shot(BATTERY, "xiaomi_en_light") { copy(manufacturer = "Xiaomi") }
    @Config(qualifiers = ES) @Test fun batteryXiaomiEs() = shot(BATTERY, "xiaomi_es_dark", dark = true) { copy(manufacturer = "POCO") }
    @Test fun batterySamsungEn() = shot(BATTERY, "samsung_en_light") { copy(manufacturer = "samsung") }
    @Config(qualifiers = ES) @Test fun batterySamsungEs() = shot(BATTERY, "samsung_es_dark", dark = true) { copy(manufacturer = "samsung") }
    @Test fun batteryOtherEn() = shot(BATTERY, "other_en_light") { copy(manufacturer = "OnePlus") }
    @Config(qualifiers = ES) @Test fun batteryOtherEs() = shot(BATTERY, "other_es_dark", dark = true) { copy(manufacturer = "motorola") }

    // --- Review Focus 2: font scale 2.0 ---------------------------------------------------------------

    @Config(qualifiers = PHONE, fontScale = 2f) @Test fun welcomeFont200() = shot(WELCOME, "font200_en")
    @Config(qualifiers = PHONE, fontScale = 2f) @Test fun privacyFont200() = shot(PRIVACY, "font200_en")
    @Config(qualifiers = ES, fontScale = 2f) @Test fun microphoneFont200Es() = shot(MICROPHONE, "font200_es")
    @Config(qualifiers = ES, fontScale = 2f) @Test fun assistantFont200Es() = shot(ASSISTANT, "font200_es", dark = true)
    @Config(qualifiers = ES, fontScale = 2f) @Test fun batteryFont200Es() = shot(BATTERY, "font200_es") { copy(manufacturer = "Xiaomi") }
    @Config(qualifiers = ES, fontScale = 2f) @Test fun tryItFont200Es() = shot(TRY_IT, "font200_es", dark = true) { copy(heardWake = true) }

    // --- helpers --------------------------------------------------------------------------------------

    private fun shot(step: OnboardingStep, variant: String, dark: Boolean = false, edit: OnboardingUiState.() -> OnboardingUiState = { this }) {
        val state = stateAt(step).edit()
        rule.setContent {
            CardoTheme(darkTheme = dark) {
                OnboardingScreenContent(state, level = { 0.5f }, callbacks = NoCallbacks, flowerFrame = ::onboardingFrame)
            }
        }
        rule.mainClock.advanceTimeBy(3_000)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(screenshotPath("onboarding", subject(step), variant))
    }

    private fun subject(step: OnboardingStep) = when (step) {
        WELCOME -> "Welcome"
        PRIVACY -> "Privacy"
        MICROPHONE -> "Microphone"
        ASSISTANT -> "Assistant"
        BATTERY -> "Battery"
        TRY_IT -> "TryIt"
    }
}

private const val ES = "es-rES-$PHONE"

private object NoCallbacks : OnboardingCallbacks {
    override fun next() = Unit
    override fun back() = Unit
    override fun requestMicrophone() = Unit
    override fun openAssistantSettings() = Unit
    override fun openBatterySettings() = Unit
    override fun startTryIt() = Unit
    override fun stopTryIt() = Unit
    override fun finish() = Unit
}

/** Fixed flower frames: the welcome bloom at rest, try-it listening mid-word, and the success seeds rising. */
internal fun onboardingFrame(state: FlowerState): FlowerFrame = when (state) {
    FlowerState.Listening -> FlowerFrame(state, progress = 0.35f, level = 0.55f)
    FlowerState.Success -> FlowerFrame(state, progress = 0.45f, level = 0f)
    else -> FlowerFrame(state, progress = 1f, level = 0f)
}
