package io.github.sodafmr.cardo.ui.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.FakeOwnerVoice
import io.github.sodafmr.cardo.testing.RecordingOnboarding
import io.github.sodafmr.cardo.testing.runUntil
import io.github.sodafmr.cardo.testing.text
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.components.ActionBarTags
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.voice.PhraseResult
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class OnboardingTest {
    @get:Rule val rule = createComposeRule()

    private val host = RecordingOnboarding()
    private var state by mutableStateOf(OnboardingUiState(OnboardingStep.LANGUAGE))
    private val voice = FakeOwnerVoice()

    private fun show(step: OnboardingStep, edit: OnboardingUiState.() -> OnboardingUiState = { this }) {
        state = OnboardingUiState(step).edit()
        rule.themed { OnboardingScreenContent(state, voice, host) { FlowerFrame(it, 0.35f, 0.2f) } }
        rule.mainClock.advanceTimeBy(1_500)
    }

    private fun primary() = rule.onNodeWithTag(ActionBarTags.PRIMARY)

    private fun secondary() = rule.onNodeWithTag(ActionBarTags.SECONDARY)

    @Test
    fun theFirstScreenOffersTheTwoLanguagesEachInItsOwn() {
        show(OnboardingStep.LANGUAGE)
        rule.onNodeWithText("English").assertExists()
        rule.onNodeWithText("Español").assertExists()
        rule.onNodeWithTag(OnboardingTags.language("en")).assertIsSelected().assertHeightIsAtLeast(48.dp)
        rule.onNodeWithTag(OnboardingTags.language("es")).assertIsNotSelected().performClick()
        assertEquals(listOf("language ES"), host.calls)
        assertEquals(0, rule.onAllNodesWithTag(OnboardingTags.PROGRESS).fetchSemanticsNodes().size)
    }

    @Test
    fun theChosenLanguageIsTheSelectedOne() {
        show(OnboardingStep.LANGUAGE) { copy(lang = Lang.ES) }
        rule.onNodeWithTag(OnboardingTags.language("es")).assertIsSelected()
        rule.onNodeWithTag(OnboardingTags.language("en")).assertIsNotSelected()
    }

    @Test
    fun continueGoesOnAndEveryLaterStepShowsProgress() {
        for (step in OnboardingStep.entries - OnboardingStep.LANGUAGE - OnboardingStep.DONE - OnboardingStep.VOICE) {
            if (step == OnboardingStep.WELCOME) show(step) else state = state.copy(step = step)
            rule.mainClock.advanceTimeBy(1_500)
            rule.onNodeWithTag(OnboardingTags.PROGRESS).assertExists()
            host.calls.clear()
            primary().assertHasClickAction().performClick()
            assertEquals("$step", listOf("next"), host.calls)
        }
    }

    @Test
    fun theModeCanBeChosenOrLeftForLater() {
        show(OnboardingStep.MODE)
        rule.onNodeWithTag(OnboardingTags.mode(NetMode.ONLINE_ANSWERS)).performScrollTo().performClick()
        secondary().performClick()
        assertEquals(listOf("mode ONLINE_ANSWERS", "next"), host.calls)
        state = state.copy(mode = NetMode.OFFLINE)
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag(OnboardingTags.mode(NetMode.OFFLINE)).assertIsSelected()
        assertEquals(0, rule.onAllNodesWithTag(ActionBarTags.SECONDARY).fetchSemanticsNodes().size)
    }

    @Test
    fun yourAiIsOfferedOnlyWhenTheAppHasIt() {
        show(OnboardingStep.MODE)
        assertEquals(0, rule.onAllNodesWithTag(OnboardingTags.mode(NetMode.YOUR_AI)).fetchSemanticsNodes().size)
        state = state.copy(modes = NetMode.entries.toSet())
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag(OnboardingTags.mode(NetMode.YOUR_AI)).assertExists()
    }

    @Test
    fun theAppWithoutInternetHasNothingToChoose() {
        show(OnboardingStep.MODE) { copy(modes = setOf(NetMode.OFFLINE)) }
        for (mode in NetMode.entries) assertEquals(0, rule.onAllNodesWithTag(OnboardingTags.mode(mode)).fetchSemanticsNodes().size)
        rule.onNodeWithText(text(R.string.badge_no_internet)).assertExists()
        primary().performClick()
        assertEquals(listOf("next"), host.calls)
    }

    @Test
    fun theMicrophoneAssistantAndBatteryAreAskedForAndNeverForced() {
        show(OnboardingStep.MICROPHONE)
        rule.onNodeWithText(text(R.string.onboarding_mic_allow)).performScrollTo().performClick()
        state = state.copy(step = OnboardingStep.ASSISTANT)
        rule.mainClock.advanceTimeBy(1_500)
        rule.onNodeWithText(text(R.string.onboarding_assistant_open)).performScrollTo().performClick()
        state = state.copy(step = OnboardingStep.WAKE)
        rule.mainClock.advanceTimeBy(1_500)
        rule.onNodeWithText(text(R.string.onboarding_battery_open)).performScrollTo().performClick()
        primary().performClick()
        assertEquals(listOf("microphone", "assistant", "battery", "next"), host.calls)
    }

    @Test
    fun aDeniedMicrophoneSaysWhereToAllowIt() {
        show(OnboardingStep.MICROPHONE) { copy(micAsked = true) }
        rule.onNodeWithText(text(R.string.onboarding_mic_denied)).assertExists()
        state = state.copy(micGranted = true)
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText(text(R.string.onboarding_mic_allowed)).assertExists()
    }

    @Test
    fun eachOptionalPermissionIsAskedForOnItsOwn() {
        show(OnboardingStep.PERMISSIONS) { copy(permissions = mapOf(CardoPermission.CONTACTS to true)) }
        fun allow(permission: CardoPermission) = rule.onAllNodes(hasClickAction() and hasAnyAncestor(hasTestTag("onboarding_permission_${permission.name.lowercase()}")))
        assertEquals(0, allow(CardoPermission.CONTACTS).fetchSemanticsNodes().size)
        for (permission in SetupPermissions - CardoPermission.CONTACTS) allow(permission).onFirst().performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals((SetupPermissions - CardoPermission.CONTACTS).map { "grant $it" }, host.calls)
    }

    @Test
    fun theVoiceStepWalksTheFivePhrasesAndGoesOn() {
        val picky = FakeOwnerVoice(PhraseResult.TOO_QUIET)
        state = OnboardingUiState(OnboardingStep.VOICE, micGranted = true)
        rule.themed { OnboardingScreenContent(state, picky, host) { FlowerFrame(it, 0.35f, 0.2f) } }
        rule.mainClock.advanceTimeBy(1_500)
        primary().performClick() // start
        rule.mainClock.advanceTimeBy(1_500)
        rule.onNodeWithText(text(R.string.voice_problem_quiet)).assertExists()
        primary().performClick() // again
        rule.runUntil { picky.enrolled.value }
        rule.mainClock.advanceTimeBy(1_500)
        assertEquals(6, picky.heard.size)
        assertEquals(true, picky.enrolled.value)
        primary().performClick()
        assertEquals(listOf("next"), host.calls)
    }

    @Test
    fun theLastStepFinishesSetup() {
        show(OnboardingStep.DONE) { copy(micGranted = true) }
        primary().performClick()
        assertEquals(listOf("finish"), host.calls)
    }
}
