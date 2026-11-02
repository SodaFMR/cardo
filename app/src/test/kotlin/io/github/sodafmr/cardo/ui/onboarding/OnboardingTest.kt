package io.github.sodafmr.cardo.ui.onboarding

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.CardoDarkColorScheme
import io.github.sodafmr.cardo.ui.theme.CardoLightColorScheme
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.pow

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = PHONE)
class OnboardingTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private val callbacks = object : OnboardingCallbacks {
        override fun next() { calls += "next" }
        override fun back() { calls += "back" }
        override fun requestMicrophone() { calls += "requestMicrophone" }
        override fun openAssistantSettings() { calls += "openAssistantSettings" }
        override fun openBatterySettings() { calls += "openBatterySettings" }
        override fun startTryIt() { calls += "startTryIt" }
        override fun stopTryIt() { calls += "stopTryIt" }
        override fun finish() { calls += "finish" }
    }

    private var state by mutableStateOf(stateAt(OnboardingStep.WELCOME))

    private fun show(initial: OnboardingUiState, reducedMotion: Boolean = false) {
        state = initial
        rule.setContent {
            CardoTheme(darkTheme = false) {
                CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
                    OnboardingScreenContent(state, level = { 0f }, callbacks = callbacks, flowerFrame = ::onboardingFrame)
                }
            }
        }
        rule.waitForIdle()
    }

    // --- primary and secondary actions ---------------------------------------------------------------

    @Test
    fun welcomeGetStartedCallsNextAndHasNoBack() {
        show(stateAt(OnboardingStep.WELCOME))
        rule.onNodeWithTag(OnboardingTags.PRIMARY).assertTextEquals("Get started").assertIsEnabled().performClick()
        assertEquals(listOf("next"), calls)
        rule.onNodeWithContentDescription("Back").assertDoesNotExist()
    }

    @Test
    fun backButtonCallsBack() {
        show(stateAt(OnboardingStep.PRIVACY))
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun systemBackCallsBackExceptOnWelcome() {
        show(stateAt(OnboardingStep.PRIVACY))
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(listOf("back"), calls)

        state = stateAt(OnboardingStep.WELCOME)
        rule.waitForIdle()
        assertTrue("welcome must leave back to the system", !rule.activity.onBackPressedDispatcher.hasEnabledCallbacks())
    }

    @Test
    fun privacyShowsTheNoInternetBadge() {
        show(stateAt(OnboardingStep.PRIVACY))
        rule.onNodeWithText("No internet permission").assertIsDisplayed()
        rule.onNodeWithTag(OnboardingTags.PRIMARY).assertIsEnabled().performClick()
        assertEquals(listOf("next"), calls)
    }

    @Test
    fun continueIsDisabledUntilTheMicrophoneIsGranted() {
        show(stateAt(OnboardingStep.MICROPHONE))
        rule.onNodeWithTag(OnboardingTags.PRIMARY).assertTextEquals("Continue").assertIsNotEnabled().performClick()
        assertEquals(emptyList<String>(), calls)

        state = state.copy(micGranted = true)
        rule.onNodeWithTag(OnboardingTags.PRIMARY).assertIsEnabled().performClick()
        assertEquals(listOf("next"), calls)
    }

    @Test
    fun disabledContinueTellsTalkBackWhy() {
        show(stateAt(OnboardingStep.MICROPHONE))
        rule.onNodeWithTag(OnboardingTags.PRIMARY)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Allow the microphone first"))
        state = state.copy(micGranted = true)
        rule.onNodeWithTag(OnboardingTags.PRIMARY).assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        state = stateAt(OnboardingStep.TRY_IT)
        rule.onNodeWithTag(OnboardingTags.PRIMARY)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Say “Cardo” first"))
    }

    @Test
    fun microphoneAllowRequestsItAndSkipMovesOn() {
        show(stateAt(OnboardingStep.MICROPHONE))
        rule.onNodeWithText("Allow microphone").performScrollTo().performClick()
        rule.onNodeWithTag(OnboardingTags.SECONDARY).assertTextEquals("Set up later").performClick()
        assertEquals(listOf("requestMicrophone", "next"), calls)
    }

    @Test
    fun microphoneGrantedHidesTheAllowButtonAndTheSkipLink() {
        show(stateAt(OnboardingStep.MICROPHONE).copy(micGranted = true))
        rule.onNodeWithText("Allow microphone").assertDoesNotExist()
        rule.onNodeWithText("Allowed").assertIsDisplayed()
        rule.onNodeWithTag(OnboardingTags.SECONDARY).assertDoesNotExist()
    }

    @Test
    fun assistantButtonOpensAssistantSettings() {
        show(stateAt(OnboardingStep.ASSISTANT))
        rule.onNodeWithText("Open Settings").performScrollTo().performClick()
        assertEquals(listOf("openAssistantSettings"), calls)
    }

    /** R14: the assistant step never blocks; Continue works before Cardo is the assistant. */
    @Test
    fun assistantContinueIsEnabledBeforeSetup() {
        show(stateAt(OnboardingStep.ASSISTANT))
        rule.onNodeWithTag(OnboardingTags.PRIMARY).assertTextEquals("Continue").assertIsEnabled().performClick()
        rule.onNodeWithTag(OnboardingTags.SECONDARY).assertDoesNotExist()
        assertEquals(listOf("next"), calls)
    }

    @Test
    fun assistantShowsSelectedOnceCardoIsTheAssistant() {
        show(stateAt(OnboardingStep.ASSISTANT).copy(isDefaultAssistant = true))
        rule.onNodeWithText("Selected").assertIsDisplayed()
        rule.onNodeWithText("Open Settings").assertDoesNotExist()
        rule.onNodeWithTag(OnboardingTags.PRIMARY).assertIsEnabled().performClick()
        assertEquals(listOf("next"), calls)
    }

    @Test
    fun batteryButtonOpensBatterySettings() {
        show(stateAt(OnboardingStep.BATTERY))
        rule.onNodeWithText("Open battery settings").performScrollTo().performClick()
        assertEquals(listOf("openBatterySettings"), calls)
    }

    /** R14: the battery step never blocks (OEM Autostart / never-sleeping state is invisible to the app). */
    @Test
    fun batteryContinueIsEnabledBeforeSetup() {
        show(stateAt(OnboardingStep.BATTERY))
        for (maker in listOf("Xiaomi", "samsung", "Google", "OnePlus")) {
            calls.clear()
            state = state.copy(manufacturer = maker)
            rule.onNodeWithTag(OnboardingTags.PRIMARY).assertTextEquals("Continue").assertIsEnabled().performClick()
            rule.onNodeWithTag(OnboardingTags.SECONDARY).assertDoesNotExist()
            assertEquals(maker, listOf("next"), calls)
        }
    }

    @Test
    fun batteryUnrestrictedEnablesContinue() {
        show(stateAt(OnboardingStep.BATTERY).copy(batteryUnrestricted = true))
        rule.onNodeWithText("Unrestricted").assertIsDisplayed()
        rule.onNodeWithTag(OnboardingTags.PRIMARY).assertIsEnabled()
    }

    @Test
    fun batteryShowsTheGuideForTheMaker() {
        show(stateAt(OnboardingStep.BATTERY).copy(manufacturer = "samsung"))
        rule.onNodeWithText("On your Samsung").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Add Cardo to Never sleeping apps").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun tryItBeforeTheWakeWordOffersToTryLater() {
        show(stateAt(OnboardingStep.TRY_IT))
        rule.onNodeWithText("Say “Cardo”").assertIsDisplayed()
        rule.onNodeWithTag(OnboardingTags.PRIMARY).assertIsNotEnabled()
        rule.onNodeWithTag(OnboardingTags.SECONDARY).assertTextEquals("Try later").performClick()
        assertEquals(listOf("startTryIt", "finish"), calls)
    }

    @Test
    fun tryItHeardShowsTheFinishButton() {
        show(stateAt(OnboardingStep.TRY_IT).copy(heardWake = true))
        rule.onNodeWithText("Cardo heard you").assertIsDisplayed()
        rule.onNodeWithTag(OnboardingTags.PRIMARY).assertTextEquals("Start using Cardo").assertIsEnabled().performClick()
        assertEquals(listOf("startTryIt", "finish"), calls)
    }

    @Test
    fun tryItStartsListeningOnEnterAndStopsOnLeave() {
        show(stateAt(OnboardingStep.BATTERY))
        assertEquals(emptyList<String>(), calls)
        state = stateAt(OnboardingStep.TRY_IT)
        rule.waitForIdle()
        assertEquals(listOf("startTryIt"), calls)
        state = state.copy(heardWake = true)
        rule.waitForIdle()
        assertEquals("hearing the wake word does not restart the session", listOf("startTryIt"), calls)
        state = stateAt(OnboardingStep.BATTERY)
        rule.waitForIdle()
        assertEquals(listOf("startTryIt", "stopTryIt"), calls)
    }

    @Test
    fun progressAnnouncesTheStep() {
        show(stateAt(OnboardingStep.MICROPHONE))
        rule.onNodeWithTag(OnboardingTags.PROGRESS).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Step 3 of 6")),
        )
    }

    // --- motion --------------------------------------------------------------------------------------

    @Test
    fun forwardSlidesInFromTheEnd() {
        val (mid, rest) = titleLeftDuringTransition(OnboardingStep.PRIVACY, OnboardingStep.MICROPHONE, "Let Cardo hear you", reduced = false)
        assertTrue("incoming step should start to the right ($mid vs $rest)", mid > rest + 4.dp)
    }

    @Test
    fun backSlidesInFromTheStart() {
        val (mid, rest) = titleLeftDuringTransition(OnboardingStep.MICROPHONE, OnboardingStep.PRIVACY, "Private by design", reduced = false)
        assertTrue("incoming step should start to the left ($mid vs $rest)", mid < rest - 4.dp)
    }

    @Test
    fun reducedMotionCrossfadesInPlace() {
        val (mid, rest) = titleLeftDuringTransition(OnboardingStep.PRIVACY, OnboardingStep.MICROPHONE, "Let Cardo hear you", reduced = true)
        assertTrue("reduced motion must not slide ($mid vs $rest)", abs((mid - rest).value) < 0.5f)
    }

    /** The left edge of [title] a few frames into the change from [from] to [to], and once settled. */
    private fun titleLeftDuringTransition(from: OnboardingStep, to: OnboardingStep, title: String, reduced: Boolean): Pair<Dp, Dp> {
        show(stateAt(from), reducedMotion = reduced)
        rule.mainClock.autoAdvance = false
        state = stateAt(to)
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(64)
        rule.waitForIdle()
        val mid = rule.onNodeWithText(title).getUnclippedBoundsInRoot().left
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val rest = rule.onNodeWithText(title).getUnclippedBoundsInRoot().left
        return mid to rest
    }

    // --- Review Focus 2: the action bar stays reachable at font scale 2.0 in Spanish -----------------

    @Config(qualifiers = "es-rES-$PHONE", fontScale = 2f)
    @Test
    fun continueStaysOnScreenAtFontScale200() {
        show(stateAt(OnboardingStep.WELCOME).copy(manufacturer = "Xiaomi"))
        for (step in OnboardingStep.entries) {
            state = state.copy(step = step)
            rule.waitForIdle()
            val root = rule.onRoot().getUnclippedBoundsInRoot()
            val button = rule.onNodeWithTag(OnboardingTags.PRIMARY).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$step: primary button clipped (${button.bottom} > ${root.bottom})", button.bottom <= root.bottom)
        }
    }

    // --- contrast: every text colour the onboarding adds, on the surface it sits on ----------------------

    @Test
    fun textContrastInBothThemes() {
        for ((name, scheme) in listOf("light" to CardoLightColorScheme, "dark" to CardoDarkColorScheme)) {
            val card = onboardingCardColor(scheme)
            mapOf(
                "body on background" to (scheme.onSurfaceVariant to scheme.background),
                "text button on background" to (scheme.primary to scheme.background),
                "title on card" to (scheme.onSurface to card),
                "status on card" to (scheme.onSurfaceVariant to card),
                "done status on card" to (scheme.primary to card),
                "step number" to (scheme.onPrimaryContainer to scheme.primaryContainer),
                "badge" to (scheme.onTertiaryContainer to scheme.tertiaryContainer),
                "button on gradient start" to (PanelPalette.OnPrimary to CardoColors.ThistleViolet),
                "button on gradient end" to (PanelPalette.OnPrimary to Color(0xFF9A3FA6)),
                "tonal continue" to if (name == "light") scheme.onPrimaryContainer to scheme.primaryContainer else PanelPalette.Text to PanelPalette.Tonal,
            ).forEach { (pair, colors) ->
                val ratio = contrast(colors.first, colors.second)
                assertTrue("$name $pair: %.2f:1 is below 4.5:1".format(ratio), ratio >= 4.5)
            }
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        fun lin(v: Float) = v.toDouble().let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
        val (hi, lo) = listOf(lum(a), lum(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    @Test
    fun guideHeadingUsesTheBrandsOwnCasing() {
        show(stateAt(OnboardingStep.BATTERY).copy(manufacturer = "poco"))
        mapOf("poco" to "On your POCO", "REDMI" to "On your Redmi", "xiaomi" to "On your Xiaomi", "SAMSUNG" to "On your Samsung", "google" to "On your Pixel")
            .forEach { (maker, heading) ->
                state = state.copy(manufacturer = maker)
                rule.onNodeWithText(heading).performScrollTo().assertIsDisplayed()
            }
    }

    // --- OEM matching ----------------------------------------------------------------------------------

    @Test
    fun oemMatchingIgnoresCase() {
        mapOf(
            "Xiaomi" to BatteryOem.XIAOMI,
            "xiaomi" to BatteryOem.XIAOMI,
            "Redmi" to BatteryOem.XIAOMI,
            "POCO" to BatteryOem.XIAOMI,
            "poco" to BatteryOem.XIAOMI,
            "samsung" to BatteryOem.SAMSUNG,
            "Samsung" to BatteryOem.SAMSUNG,
            "Google" to BatteryOem.PIXEL,
            "google" to BatteryOem.PIXEL,
            " Xiaomi " to BatteryOem.XIAOMI,
            "OnePlus" to BatteryOem.OTHER,
            "motorola" to BatteryOem.OTHER,
            "" to BatteryOem.OTHER,
        ).forEach { (manufacturer, expected) ->
            assertEquals("\"$manufacturer\"", expected, batteryOemFor(manufacturer))
        }
    }
}

internal const val PHONE = "w411dp-h891dp-xhdpi"

internal fun stateAt(step: OnboardingStep) = OnboardingUiState(
    step = step,
    micGranted = false,
    isDefaultAssistant = false,
    batteryUnrestricted = false,
    manufacturer = "Google",
    heardWake = false,
)
