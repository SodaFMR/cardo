package io.github.sodafmr.cardo.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.RecordingHome
import io.github.sodafmr.cardo.testing.text
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.components.RestingFlowerFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class HomeTest {
    @get:Rule val rule = createComposeRule()

    private val host = RecordingHome()
    private var state by mutableStateOf(HomeUiState(HomeStatus.LISTENING))

    private fun show(edit: HomeUiState.() -> HomeUiState = { this }) {
        state = state.edit()
        rule.themed { HomeScreenContent(state, { 0f }, host, flowerFrame = RestingFlowerFrame) }
        rule.mainClock.advanceTimeBy(1_500)
    }

    @Test
    fun theStatusIsASwitchThatSaysWhatIsHappening() {
        show()
        val phrase = text(R.string.wake_phrase)
        rule.onNodeWithTag(HomeTags.LISTENING).assertIsOn().assertTextContains(text(R.string.home_listening_title, phrase)).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("listening false"), host.calls)
        state = state.copy(status = HomeStatus.OFF, listeningMode = ListeningMode.OFF)
        rule.mainClock.advanceTimeBy(1_500)
        rule.onNodeWithTag(HomeTags.LISTENING).assertIsOff().assertTextContains(text(R.string.home_off_title)).performClick()
        assertEquals(listOf("listening false", "listening true"), host.calls)
    }

    @Test
    fun everyStatusHasItsOwnWords() {
        show()
        val seen = mutableSetOf<String>()
        for (status in HomeStatus.entries - HomeStatus.NEEDS_MICROPHONE) {
            state = state.copy(status = status)
            rule.mainClock.advanceTimeBy(1_500)
            val node = rule.onNodeWithTag(HomeTags.LISTENING).fetchSemanticsNode()
            seen += node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text }
        }
        assertEquals(HomeStatus.entries.size - 1, seen.size)
    }

    @Test
    fun thePausedStatusStaysOnBecauseItComesBackByItself() {
        show { copy(status = HomeStatus.PAUSED_CALL) }
        rule.onNodeWithTag(HomeTags.LISTENING).assertIsOn().assertTextContains(text(R.string.home_paused_call))
    }

    @Test
    fun withoutTheMicrophoneTheStatusIsTheButtonThatAsksForIt() {
        show { copy(status = HomeStatus.NEEDS_MICROPHONE) }
        assertEquals(0, rule.onAllNodesWithTag(HomeTags.LISTENING).fetchSemanticsNodes().size)
        rule.onNodeWithTag(HomeTags.ALLOW_MIC).assertTextContains(text(R.string.home_needs_mic_title)).performClick()
        assertEquals(listOf("microphone"), host.calls)
    }

    @Test
    fun theBareWakeWordIsTheOneShown() {
        show { copy(bareWakeWord = true) }
        rule.onNodeWithTag(HomeTags.LISTENING).assertTextContains(text(R.string.home_listening_title, text(R.string.wake_word_bare)))
    }

    @Test
    fun theExampleCanBeReadAloudAsItIsWritten() {
        show()
        val example = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources.getStringArray(R.array.try_saying).first()
        val afterWake = text(R.string.home_try_after_wake, text(R.string.wake_phrase), example.replaceFirstChar(Char::lowercaseChar))
        rule.onNodeWithTag(HomeTags.TRY_SAYING).assertTextContains(text(R.string.home_try_saying)).assertTextContains(text(R.string.quoted, afterWake))
        // Nothing listens for the wake phrase: the bloom comes first.
        state = state.copy(status = HomeStatus.OFF)
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag(HomeTags.TRY_SAYING).assertTextContains(text(R.string.home_try_tapping)).assertTextContains(text(R.string.quoted, example))
    }

    @Test
    fun theBloomOpensTheAssistantAndTheBadgeOpensPrivacy() {
        show()
        rule.onNodeWithTag(HomeTags.HERO).assertWidthIsAtLeast(120.dp).performClick()
        rule.onNodeWithTag(HomeTags.BADGE).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("talk", "privacy"), host.calls)
    }

    @Test
    fun theBadgeSaysWhatMayLeaveThePhone() {
        show()
        rule.onNodeWithTag(HomeTags.BADGE).assertTextContains(text(R.string.badge_offline))
        state = state.copy(mode = NetMode.ONLINE_ANSWERS)
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag(HomeTags.BADGE).assertTextContains(text(R.string.badge_online))
        state = state.copy(modes = setOf(NetMode.OFFLINE), mode = null)
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag(HomeTags.BADGE).assertTextContains(text(R.string.badge_no_internet))
    }

    @Test
    fun theBannerShowsOnlyWhileCardoIsNotTheAssistant() {
        show()
        assertEquals(0, rule.onAllNodesWithTag(HomeTags.ASSISTANT_BANNER).fetchSemanticsNodes().size)
        state = state.copy(isDefaultAssistant = false)
        rule.mainClock.advanceTimeBy(1_500)
        rule.onNodeWithTag(HomeTags.ASSISTANT_BANNER).performScrollTo().performClick()
        assertEquals(listOf("assistant"), host.calls)
    }

    @Test
    fun theFourShortcutsOpenTheirScreens() {
        show { copy(upcomingReminders = 3, nextAlarm = "Tomorrow, 7:30") }
        val tiles = listOf(HomeTags.TILE_CLOCK to "clock", HomeTags.TILE_REMINDERS to "reminders", HomeTags.TILE_NOTES to "notes", HomeTags.TILE_SETTINGS to "settings")
        for ((tag, _) in tiles) rule.onNodeWithTag(tag).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(tiles.map { it.second }, host.calls)
        rule.onNodeWithText("Tomorrow, 7:30", substring = true).assertExists()
    }

    @Config(qualifiers = Devices.TABLET)
    @Test
    fun aWideWindowPutsTheBloomBesideTheRest() {
        show()
        val hero = rule.onNodeWithTag(HomeTags.HERO).getUnclippedBoundsInRoot()
        val tile = rule.onNodeWithTag(HomeTags.TILE_CLOCK).getUnclippedBoundsInRoot()
        assertTrue("bloom ${hero.right} left of the shortcuts ${tile.left}", hero.right <= tile.left)
    }

    @Config(qualifiers = Devices.PHONE, fontScale = 2f)
    @Test
    fun atDoubleTextEverythingIsStillReachable() {
        show { copy(isDefaultAssistant = false) }
        for (tag in listOf(HomeTags.LISTENING, HomeTags.ASSISTANT_BANNER, HomeTags.TILE_CLOCK, HomeTags.TILE_SETTINGS)) rule.onNodeWithTag(tag).performScrollTo().assertExists()
    }
}
