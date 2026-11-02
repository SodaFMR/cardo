package io.github.sodafmr.cardo.ui.reminders

import androidx.activity.ComponentActivity
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.brain.schema.ReminderItem
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.ui.home.HOME_ES
import io.github.sodafmr.cardo.ui.home.HOME_PHONE
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = HOME_PHONE)
class RemindersTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var items by mutableStateOf(ScreenSamples.remindersEn)
    private var visible by mutableStateOf(true)
    private val calls = mutableListOf<String>()

    private fun show(initial: List<ReminderItem> = ScreenSamples.remindersEn, dropOnCallback: Boolean = false) {
        items = initial
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CardoTheme(darkTheme = false) {
                if (visible) {
                    RemindersScreen(
                        items = items,
                        onComplete = { calls += "complete:$it"; if (dropOnCallback) items = items.filter { r -> r.id != it } },
                        onDelete = { calls += "delete:$it"; if (dropOnCallback) items = items.filter { r -> r.id != it } },
                        onBack = { calls += "back" },
                        clock = ScreenSamples.clock,
                    )
                }
            }
        }
        settle()
    }

    private fun settle(ms: Long = 1_000) {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    private fun swipe(id: Long, right: Boolean) {
        rule.onNodeWithTag(RemindersTags.row(id)).performTouchInput { if (right) swipeRight() else swipeLeft() }
        settle()
    }

    // --- swipe, undo, commit --------------------------------------------------------------------------

    @Test
    fun swipingRightCompletesAndOffersUndoUntilTheSnackbarGoes() {
        show()
        swipe(1, right = true)
        rule.onNodeWithTag(RemindersTags.row(1)).assertDoesNotExist()
        rule.onNodeWithText("Reminder done").assertIsDisplayed()
        rule.onNodeWithText("Undo").assertIsDisplayed()
        assertTrue("nothing is reported while Undo is still possible", calls.isEmpty())
        settle(6_000)
        assertEquals(listOf("complete:1"), calls)
        rule.onNodeWithText("Undo").assertDoesNotExist()
    }

    @Test
    fun swipingLeftDeletesTheSameWay() {
        show()
        swipe(4, right = false)
        rule.onNodeWithTag(RemindersTags.row(4)).assertDoesNotExist()
        rule.onNodeWithText("Reminder deleted").assertIsDisplayed()
        rule.onNodeWithText("Undo").assertIsDisplayed()
        settle(6_000)
        assertEquals(listOf("delete:4"), calls)
    }

    @Test
    fun undoBringsTheReminderBackAndReportsNothing() {
        show()
        swipe(2, right = true)
        rule.onNodeWithText("Undo").performClick()
        settle(6_000)
        rule.onNodeWithTag(RemindersTags.row(2)).assertIsDisplayed()
        assertTrue("undo must cancel the removal, saw $calls", calls.isEmpty())
    }

    @Test
    fun aSecondRemovalCommitsTheFirstAtOnce() {
        show()
        swipe(1, right = true)
        swipe(3, right = false)
        assertEquals(listOf("complete:1"), calls)
        settle(6_000)
        assertEquals(listOf("complete:1", "delete:3"), calls)
    }

    @Test
    fun leavingTheScreenCommitsTheWaitingRemoval() {
        show()
        swipe(1, right = true)
        assertTrue(calls.isEmpty())
        rule.runOnUiThread { visible = false }
        settle(100)
        assertEquals(listOf("complete:1"), calls)
    }

    @Test
    fun theCheckButtonMarksDoneLikeASwipe() {
        show()
        rule.onNodeWithTag(RemindersTags.check(5)).assert(hasClickLabel("Mark done")).performClick()
        settle()
        rule.onNodeWithTag(RemindersTags.row(5)).assertDoesNotExist()
        rule.onNodeWithText("Undo").assertIsDisplayed()
        settle(6_000)
        assertEquals(listOf("complete:5"), calls)
    }

    @Test
    fun removedItemStaysGoneOnceTheCallerDropsIt() {
        show(dropOnCallback = true)
        swipe(1, right = true)
        settle(6_000)
        rule.onNodeWithTag(RemindersTags.row(1)).assertDoesNotExist()
        assertEquals(listOf("complete:1"), calls)
    }

    @Test
    fun talkBackGetsMarkDoneFromTheRingButtonAndDeleteAsTheOnlyCustomAction() {
        show()
        // "Mark done" is the ring button's own click action; the row only adds Delete (no duplicate Mark done).
        rule.onNodeWithTag(RemindersTags.check(1)).assert(hasClickLabel("Mark done"))
        val row = rule.onNodeWithTag(RemindersTags.row(1)).onChildren().onFirst()
        row.assert(
            SemanticsMatcher("only a Delete custom action") { node ->
                node.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.CustomActions).orEmpty().map { it.label } == listOf("Delete")
            },
        )
    }

    @Test
    fun todayMovesOnAtMidnightWhileTheScreenIsOpen() {
        val zone = java.time.ZoneId.of("Europe/Madrid")
        var instant = java.time.LocalDateTime.of(2026, 11, 3, 23, 59, 30).atZone(zone).toInstant()
        val clock = object : java.time.Clock() {
            override fun getZone() = zone
            override fun withZone(z: java.time.ZoneId) = this
            override fun instant() = instant
        }
        val tomorrow = ScreenSamples.remindersEn[2] // tomorrow 09:00
        items = listOf(tomorrow)
        rule.mainClock.autoAdvance = false
        rule.setContent { CardoTheme(darkTheme = false) { RemindersScreen(items, {}, {}, {}, clock = clock) } }
        settle(100)
        rowText(3, "9:00 AM").assertIsDisplayed()
        rule.onNodeWithText("Tomorrow").assertIsDisplayed()
        instant = java.time.LocalDateTime.of(2026, 11, 4, 0, 0, 30).atZone(zone).toInstant()
        settle(61_000)
        rule.onNodeWithText("Tomorrow").assertDoesNotExist()
        rule.onNodeWithText("Today").assertIsDisplayed()
    }

    // --- grouping and rows ----------------------------------------------------------------------------

    @Test
    fun remindersAreGroupedTodayTomorrowLater() {
        show()
        listOf("Today", "Tomorrow", "Later").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        val top = { text: String -> rule.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y }
        assertTrue(top("Today") < top("Call the dentist"))
        assertTrue(top("Call the dentist") < top("Take out the recycling"))
        assertTrue(top("Take out the recycling") < top("Tomorrow"))
        assertTrue(top("Tomorrow") < top("Water the plants"))
    }

    @Test
    fun earlierOpenRemindersSitUnderToday() {
        val overdue = ScreenSamples.remindersEn.first().copy(id = 99, task = "Overdue thing", at = ScreenSamples.remindersEn.first().at.minusDays(2))
        show(listOf(overdue) + ScreenSamples.remindersEn)
        rule.onNodeWithTag(RemindersTags.row(99)).assertIsDisplayed()
        val today = rule.onNodeWithText("Today").fetchSemanticsNode().positionInRoot.y
        val tomorrow = rule.onNodeWithText("Tomorrow").fetchSemanticsNode().positionInRoot.y
        val y = rule.onNodeWithText("Overdue thing").fetchSemanticsNode().positionInRoot.y
        assertTrue(y in today..tomorrow)
    }

    @Test
    fun timesAreShownAndRepeatsAreSaid() {
        show()
        rowText(1, "2:30 PM").assertIsDisplayed()
        rowText(3, "9:00 AM").assertIsDisplayed()
        // A repeat shows how often: day names, or Weekdays.
        rowText(2, "Mon, Tue, Thu").assertIsDisplayed()
        rowText(1, "Mon").assertDoesNotExist()
        rowText(1, "Every").assertDoesNotExist()
    }

    @Test
    fun aSingleItemAtLaterShowsItsDay() {
        show(listOf(ScreenSamples.remindersEn[5]))
        rowText(6, "Nov 14").assertIsDisplayed()
    }

    // --- empty and chrome -----------------------------------------------------------------------------

    @Test
    fun emptyStateSuggestsAskingCardo() {
        show(emptyList())
        rule.onNodeWithText("No reminders yet").assertIsDisplayed()
        rule.onNodeWithText("“Cardo, remind me to call Alex at 6”").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = HOME_ES)
    fun emptyStateIsInSpanish() {
        show(emptyList())
        rule.onNodeWithText("Aún no hay recordatorios").assertIsDisplayed()
        rule.onNodeWithText("«Cardo, recuérdame llamar a Álex a las 6»").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = HOME_ES)
    fun spanishGroupsAndUndo() {
        show(ScreenSamples.remindersEs)
        listOf("Hoy", "Mañana", "Más adelante").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        swipe(1, right = true)
        rule.onNodeWithText("Recordatorio hecho").assertIsDisplayed()
        rule.onNodeWithText("Deshacer").assertIsDisplayed()
    }

    @Test
    fun removingTheLastReminderShowsTheEmptyState() {
        show(listOf(ScreenSamples.remindersEn[0]))
        swipe(1, right = false)
        rule.onNodeWithText("No reminders yet").assertIsDisplayed()
        rule.onNodeWithText("Undo").performClick()
        settle()
        rule.onNodeWithTag(RemindersTags.row(1)).assertIsDisplayed()
    }

    @Test
    fun backButtonCallsBack() {
        show()
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("back"), calls)
    }

    @Test
    @Config(qualifiers = HOME_PHONE, fontScale = 2f)
    fun longReminderStaysInsideTheScreenAtFontScale200() {
        show(listOf(ScreenSamples.longReminder))
        rule.onNodeWithTag(RemindersTags.row(8)).assertIsDisplayed()
        rule.onNodeWithTag(RemindersTags.check(8)).assertIsDisplayed()
        assertEquals(1, rule.onAllNodesWithText("Every day", substring = true).fetchSemanticsNodes().size)
    }

    /** The text of a row lives in the row's merged tile, one level below the swipe container that carries the tag. */
    private fun rowText(id: Long, text: String) =
        rule.onNode(hasText(text, substring = true) and hasAnyAncestor(hasTestTag(RemindersTags.row(id))))

    private fun hasClickLabel(label: String) = SemanticsMatcher("click label $label") {
        it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == label
    }
}
