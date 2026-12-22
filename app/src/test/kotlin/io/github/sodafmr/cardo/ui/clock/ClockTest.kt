package io.github.sodafmr.cardo.ui.clock

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.actions.clock.ClockBoard
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.TimerAction
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.step
import io.github.sodafmr.cardo.testing.text
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.panel.cards.LocalPanelClock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import androidx.compose.runtime.CompositionLocalProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class ClockTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private val host = object : ClockCallbacks {
        override fun saveAlarm(id: Long?, time: LocalTime, days: Set<DayOfWeek>, label: String?) { calls += "save $id $time ${days.sorted()} $label" }
        override fun switchAlarm(id: Long, on: Boolean) { calls += "switch $id $on" }
        override fun deleteAlarm(id: Long) { calls += "delete $id" }
        override fun startTimer(length: Duration, label: String?) { calls += "start $length $label" }
        override fun changeTimer(id: Long, action: TimerAction) { calls += "timer $id $action" }
        override fun grant(permission: CardoPermission) { calls += "grant $permission" }
    }
    private val board = ScreenSamples.board(Lang.EN)

    private fun show(board: ClockBoard = this.board, missing: CardoPermission? = null) {
        rule.themed { ClockScreen(board, missing, host, { calls += "back" }, clock = ScreenSamples.clock) }
        rule.waitForIdle()
    }

    private fun tap(tag: String) = rule.onNodeWithTag(tag).performScrollTo().performClick()

    private fun editor(content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.themed { CompositionLocalProvider(LocalPanelClock provides ScreenSamples.clock, content = content) }
        rule.waitForIdle()
    }

    @Test
    fun aLengthStartsATimerInOneTap() {
        show()
        for (minutes in TimerPresets) rule.onNodeWithTag(ClockTags.preset(minutes)).performScrollTo().assertHeightIsAtLeast(48.dp).assertHasClickAction()
        tap(ClockTags.preset(5))
        tap(ClockTags.preset(60))
        assertEquals(listOf("start PT5M null", "start PT1H null"), calls)
    }

    @Test
    fun aRunningTimerIsPausedGivenAMinuteAndCancelled() {
        show()
        rule.onNodeWithTag(ClockTags.timer(10)).assertIsDisplayed()
        rule.onNodeWithText("08:42", useUnmergedTree = true).assertExists()
        for (action in listOf(TimerAction.PAUSE, TimerAction.ADD, TimerAction.CANCEL)) {
            rule.onNodeWithTag(ClockTags.timerAction(10, action)).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        }
        assertEquals(listOf("timer 10 PAUSE", "timer 10 ADD", "timer 10 CANCEL"), calls)
        rule.onNodeWithTag(ClockTags.timerAction(10, TimerAction.RESUME)).assertDoesNotExist()
    }

    @Test
    fun aPausedTimerSaysSoAndOffersToResume() {
        show()
        rule.onNodeWithTag(ClockTags.timerAction(11, TimerAction.PAUSE)).assertDoesNotExist()
        tap(ClockTags.timerAction(11, TimerAction.RESUME))
        assertEquals(listOf("timer 11 RESUME"), calls)
        rule.onNodeWithContentDescription("25 min, 12 min left, ${text(R.string.card_timer_paused)}").assertExists()
    }

    @Test
    fun aTimerThatIsSoundingOnlyOffersToStop() {
        show(board.copy(ringing = setOf(10)))
        rule.onNodeWithTag(ClockTags.timerAction(10, TimerAction.PAUSE)).assertDoesNotExist()
        rule.onNodeWithTag(ClockTags.timerAction(10, TimerAction.ADD)).assertDoesNotExist()
        rule.onNodeWithTag(ClockTags.timerAction(10, TimerAction.CANCEL)).assertTextContains(text(R.string.clock_timer_stop)).performClick()
        assertEquals(listOf("timer 10 CANCEL"), calls)
    }

    @Test
    fun anAlarmSaysWhenItRingsAndItsSwitchTurnsItOff() {
        show()
        rule.onNodeWithContentDescription("7:00 AM, Work, Weekdays, in 20 h 45 min").assertExists()
        rule.onNodeWithContentDescription("4:45 PM, Pick up the kids, Today, in 6 h 30 min").assertExists()
        rule.onNodeWithContentDescription("9:30 AM, Weekends, off").assertExists()
        rule.onNodeWithTag(ClockTags.alarmSwitch(2)).performScrollTo().assertIsOff()
        rule.onNodeWithTag(ClockTags.alarmSwitch(1)).performScrollTo().assertIsOn().assertTouchHeightIsEqualTo(48.dp).performClick()
        assertEquals(listOf("switch 1 false"), calls)
    }

    @Test
    fun anEmptyBoardSaysSoAndStillOffersBoth() {
        show(ClockBoard())
        rule.onNodeWithText(text(R.string.clock_no_timers)).assertExists()
        rule.onNodeWithText(text(R.string.clock_no_alarms)).assertExists()
        rule.onNodeWithTag(ClockTags.preset(10)).assertExists()
        rule.onNodeWithTag(ClockTags.OTHER).assertHasClickAction()
        rule.onNodeWithTag(ClockTags.NEW_ALARM).performScrollTo().assertHasClickAction()
    }

    @Test
    fun theMissingPermissionIsNamedAndAskedFor() {
        show(missing = CardoPermission.EXACT_ALARMS)
        rule.onNodeWithText(text(R.string.clock_needs_exact)).assertExists()
        rule.onNodeWithTag(ClockTags.ALLOW).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("grant EXACT_ALARMS"), calls)
    }

    @Test
    fun withNothingMissingThereIsNothingToAllow() {
        show()
        rule.onNodeWithTag(ClockTags.NEEDS).assertDoesNotExist()
    }

    @Test
    fun backGoesBack() {
        show()
        rule.onNodeWithContentDescription(text(R.string.nav_back)).performClick()
        assertEquals(listOf("back"), calls)
    }

    @Test
    @Config(qualifiers = Devices.TABLET)
    fun aWideWindowPutsTheAlarmsBesideTheTimers() {
        show()
        val timers = rule.onNodeWithTag(ClockTags.timer(10)).getUnclippedBoundsInRoot()
        val alarms = rule.onNodeWithTag(ClockTags.alarm(1)).getUnclippedBoundsInRoot()
        assertTrue(alarms.left > timers.right)
    }

    @Test
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f)
    fun everythingIsReachableWithLargeText() {
        show(ScreenSamples.board(Lang.ES))
        for (action in listOf(TimerAction.PAUSE, TimerAction.ADD, TimerAction.CANCEL)) {
            rule.onNodeWithTag(ClockTags.timerAction(10, action)).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        rule.onNodeWithTag(ClockTags.alarmSwitch(3)).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(ClockTags.NEW_ALARM).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun anAlarmIsEditedDayByDayAndSaved() {
        editor { AlarmEditorContent(board.alarms.first().item, { time, days, name -> calls += "save $time ${days.sorted()} $name" }, { calls += "delete" }) }
        rule.onNodeWithTag(ClockSheetTags.REPEAT).assertTextContains("Weekdays")
        rule.onNodeWithTag(ClockSheetTags.day(DayOfWeek.SATURDAY)).assertHeightIsAtLeast(48.dp).assertIsOff().performClick()
        rule.onNodeWithTag(ClockSheetTags.day(DayOfWeek.MONDAY)).assertIsOn().performClick()
        rule.onNodeWithTag(ClockSheetTags.REPEAT).assertTextContains("Tue, Wed, Thu, Fri, Sat")
        rule.onNodeWithTag(ClockSheetTags.SAVE).performScrollTo().performClick()
        assertEquals(listOf("save 07:00 [TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY] Work"), calls)
    }

    @Test
    fun aNewAlarmRingsOnceUntilDaysAreChosenAndCannotBeDeleted() {
        editor { AlarmEditorContent(null, { time, days, name -> calls += "save $time $days '$name'" }, null) }
        rule.onNodeWithTag(ClockSheetTags.REPEAT).assertTextContains(text(R.string.clock_alarm_once))
        rule.onNodeWithTag(ClockSheetTags.DELETE).assertDoesNotExist()
        rule.onNodeWithTag(ClockSheetTags.SAVE).performScrollTo().performClick()
        assertEquals(listOf("save 07:00 [] ''"), calls)
    }

    @Test
    fun anAlarmIsDeletedFromItsSheet() {
        editor { AlarmEditorContent(board.alarms.first().item, { _, _, _ -> calls += "save" }, { calls += "delete" }) }
        rule.onNodeWithTag(ClockSheetTags.DELETE).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("delete"), calls)
    }

    @Test
    fun aTimerOfAnyLengthGetsAName() {
        editor { TimerEditorContent({ length, name -> calls += "start $length $name" }) }
        rule.onNodeWithTag(ClockSheetTags.NAME).performTextReplacement("x".repeat(80))
        rule.step() // a focused text field never comes to rest
        rule.onNodeWithTag(ClockSheetTags.NAME).assertTextContains("x".repeat(60))
        rule.onNodeWithTag(ClockSheetTags.NAME).performTextReplacement("Tea")
        rule.step()
        rule.onNodeWithTag(ClockSheetTags.SAVE).performClick()
        rule.step()
        assertEquals(listOf("start PT10M Tea"), calls)
    }

    @Test
    fun aTimerOfNoLengthCannotBeStarted() {
        editor { TimerEditorContent({ length, name -> calls += "start $length $name" }) }
        // The hours and the minutes are the first two fields; the name is the third.
        rule.onAllNodes(hasSetTextAction())[1].performTextReplacement("00")
        rule.step()
        rule.onNodeWithTag(ClockSheetTags.SAVE).assertIsNotEnabled().performClick()
        rule.step()
        assertEquals(emptyList<String>(), calls)
    }
}
