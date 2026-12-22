package io.github.sodafmr.cardo.ui.notes

import androidx.activity.ComponentActivity
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class NotesTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var notes by mutableStateOf(ScreenSamples.notesEn)
    private val calls = mutableListOf<String>()

    private fun show(initial: List<NoteUi> = ScreenSamples.notesEn) {
        notes = initial
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CardoTheme(darkTheme = false) {
                NotesScreen(
                    notes = notes,
                    onCreate = { calls += "create:$it" },
                    onUpdate = { id, text -> calls += "update:$id:$text" },
                    onDelete = { calls += "delete:$it" },
                    onBack = { calls += "back" },
                    clock = ScreenSamples.clock,
                )
            }
        }
        settle()
    }

    private fun settle(ms: Long = 1_000) {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    private fun noteText(id: Long, text: String) =
        rule.onNode(hasText(text, substring = true) and hasAnyAncestor(hasTestTag(NotesTags.row(id))))

    // --- create ---------------------------------------------------------------------------------------

    @Test
    fun creatingANoteCallsOnCreateWithTheTrimmedText() {
        show()
        rule.onNodeWithTag(NotesTags.NEW).performClick()
        settle()
        // The sheet is a window of its own, laid out one turn after it is asked for.
        settle()
        rule.onNode(hasText("New note") and isHeading()).assertIsDisplayed()
        rule.onNodeWithTag(NotesTags.EDITOR_FIELD).performTextInput("  Call the plumber about the tap \n")
        rule.onNodeWithTag(NotesTags.EDITOR_SAVE).performClick()
        settle()
        assertEquals(listOf("create:Call the plumber about the tap"), calls)
        // The sheet is gone and nothing was deleted.
        rule.onNodeWithTag(NotesTags.EDITOR_FIELD).assertDoesNotExist()
    }

    @Test
    fun saveStaysDisabledForABlankNote() {
        show()
        rule.onNodeWithTag(NotesTags.NEW).performClick()
        settle()
        rule.onNodeWithTag(NotesTags.EDITOR_SAVE).assertIsNotEnabled()
        rule.onNodeWithTag(NotesTags.EDITOR_FIELD).performTextInput("   ")
        rule.onNodeWithTag(NotesTags.EDITOR_SAVE).assertIsNotEnabled()
        rule.onNodeWithTag(NotesTags.EDITOR_DELETE).assertDoesNotExist()
    }

    @Test
    fun emptyStateInvitesAndTheButtonStillWorks() {
        show(emptyList())
        rule.onNodeWithText("No notes yet").assertIsDisplayed()
        rule.onNodeWithText("“Hey Cardo, take a note: buy oat milk”").assertIsDisplayed()
        rule.onNodeWithTag(NotesTags.SEARCH).assertDoesNotExist()
        rule.onNodeWithTag(NotesTags.NEW).performClick()
        settle()
        rule.onNodeWithTag(NotesTags.EDITOR_FIELD).performTextInput("First note")
        rule.onNodeWithTag(NotesTags.EDITOR_SAVE).performClick()
        settle()
        assertEquals(listOf("create:First note"), calls)
    }

    @Test
    fun doubleTappingSaveCreatesOneNote() {
        show()
        rule.onNodeWithTag(NotesTags.NEW).performClick()
        settle()
        rule.onNodeWithTag(NotesTags.EDITOR_FIELD).performTextInput("Only once")
        rule.onNodeWithTag(NotesTags.EDITOR_SAVE).performClick()
        // The sheet is still sliding away: Save must already be inert.
        rule.onNodeWithTag(NotesTags.EDITOR_SAVE).performClick()
        settle()
        assertEquals(listOf("create:Only once"), calls)
    }

    @Test
    fun doubleTappingDeleteDeletesOnceAndUndoStillWorks() {
        show()
        rule.onNodeWithTag(NotesTags.row(2)).performClick()
        settle()
        rule.onNodeWithTag(NotesTags.EDITOR_DELETE).performClick()
        rule.onNodeWithTag(NotesTags.EDITOR_DELETE).performClick()
        settle()
        rule.onNodeWithText("Undo").assertIsDisplayed()
        assertTrue("nothing is reported while Undo is possible, saw $calls", calls.isEmpty())
        settle(6_000)
        assertEquals(listOf("delete:2"), calls)
    }

    @Test
    fun doubleTappingDeleteThenUndoRestoresTheNote() {
        show()
        rule.onNodeWithTag(NotesTags.row(2)).performClick()
        settle()
        rule.onNodeWithTag(NotesTags.EDITOR_DELETE).performClick()
        rule.onNodeWithTag(NotesTags.EDITOR_DELETE).performClick()
        settle()
        rule.onNodeWithText("Undo").performClick()
        settle(6_000)
        rule.onNodeWithTag(NotesTags.row(2)).assertIsDisplayed()
        assertTrue("undo must cancel the delete, saw $calls", calls.isEmpty())
    }

    @Test
    @Config(qualifiers = Devices.PHONE_ES)
    fun searchIgnoresAccentsAndCase() {
        show(listOf(NoteUi(1, "Reunión con Álvaro", ScreenSamples.notesEs[0].createdAt), NoteUi(2, "Comprar pan", ScreenSamples.notesEs[1].createdAt)))
        rule.onNodeWithTag(NotesTags.SEARCH).performTextInput("REUNION")
        settle()
        rule.onNodeWithTag(NotesTags.row(1)).assertIsDisplayed()
        rule.onNodeWithTag(NotesTags.row(2)).assertDoesNotExist()
        rule.onNodeWithContentDescription("Borrar la búsqueda").performClick()
        settle()
        rule.onNodeWithTag(NotesTags.SEARCH).performTextInput("alvaro")
        settle()
        rule.onNodeWithTag(NotesTags.row(1)).assertIsDisplayed()
    }

    // --- edit -----------------------------------------------------------------------------------------

    @Test
    fun tappingANoteOpensItAndSavingCallsOnUpdate() {
        show()
        rule.onNodeWithTag(NotesTags.row(4)).performClick()
        settle()
        rule.onAllNodesWithText("Edit note").assertCountEquals(1)
        rule.onNodeWithTag(NotesTags.EDITOR_FIELD).performTextReplacement("Dentist is on the 15th, bring the X-rays")
        rule.onNodeWithTag(NotesTags.EDITOR_SAVE).performClick()
        settle()
        assertEquals(listOf("update:4:Dentist is on the 15th, bring the X-rays"), calls)
    }

    @Test
    fun savingAnUnchangedNoteReportsNothing() {
        show()
        rule.onNodeWithTag(NotesTags.row(1)).performClick()
        settle()
        rule.onNodeWithTag(NotesTags.EDITOR_SAVE).performClick()
        settle()
        assertTrue(calls.isEmpty())
    }

    @Test
    fun deletingFromTheEditorUsesTheUndoSnackbar() {
        show()
        rule.onNodeWithTag(NotesTags.row(2)).performClick()
        settle()
        rule.onNodeWithTag(NotesTags.EDITOR_DELETE).performClick()
        settle()
        rule.onNodeWithTag(NotesTags.row(2)).assertDoesNotExist()
        rule.onNodeWithText("Note deleted").assertIsDisplayed()
        rule.onNodeWithText("Undo").assertIsDisplayed()
        assertTrue(calls.isEmpty())
        settle(6_000)
        assertEquals(listOf("delete:2"), calls)
    }

    // --- delete by swipe ------------------------------------------------------------------------------

    @Test
    fun swipingLeftDeletesWithUndo() {
        show()
        rule.onNodeWithTag(NotesTags.row(5)).performTouchInput { swipeLeft() }
        settle()
        rule.onNodeWithTag(NotesTags.row(5)).assertDoesNotExist()
        rule.onNodeWithText("Undo").performClick()
        settle(6_000)
        rule.onNodeWithTag(NotesTags.row(5)).assertIsDisplayed()
        assertTrue("undo must cancel the delete, saw $calls", calls.isEmpty())
    }

    @Test
    fun swipeDeleteIsReportedWhenTheSnackbarGoes() {
        show()
        rule.onNodeWithTag(NotesTags.row(5)).performTouchInput { swipeLeft() }
        settle(6_000)
        assertEquals(listOf("delete:5"), calls)
    }

    // --- search ---------------------------------------------------------------------------------------

    @Test
    fun searchFiltersAsYouTypeIgnoringCase() {
        show()
        rule.onNodeWithTag(NotesTags.SEARCH).performTextInput("DENTIST")
        settle()
        rule.onNodeWithTag(NotesTags.row(4)).assertIsDisplayed()
        rule.onNodeWithTag(NotesTags.row(1)).assertDoesNotExist()
        rule.onNodeWithTag(NotesTags.row(3)).assertDoesNotExist()
    }

    @Test
    fun noMatchSaysSoAndClearingRestoresTheList() {
        show()
        rule.onNodeWithTag(NotesTags.SEARCH).performTextInput("zebra")
        settle()
        rule.onNodeWithText("No notes match “zebra”").assertIsDisplayed()
        rule.onNodeWithContentDescription("Clear search").performClick()
        settle()
        rule.onNodeWithTag(NotesTags.row(1)).assertIsDisplayed()
        rule.onNodeWithTag(NotesTags.NO_MATCH).assertDoesNotExist()
    }

    // --- order, dates, chrome -------------------------------------------------------------------------

    @Test
    fun newestNoteIsFirstAndDatesAreRelativeToTheClock() {
        show()
        val y = { id: Long -> rule.onNodeWithTag(NotesTags.row(id)).fetchSemanticsNode().positionInRoot.y }
        assertTrue(y(1) < y(2) && y(2) < y(3) && y(3) < y(4))
        noteText(1, "Today, 8:15 AM").assertIsDisplayed()
        noteText(2, "Yesterday").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = Devices.PHONE_ES)
    fun spanishScreen() {
        show(ScreenSamples.notesEs)
        rule.onNodeWithText("Notas").assertIsDisplayed()
        rule.onNodeWithText("Nueva nota", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag(NotesTags.NEW).performClick()
        settle()
        rule.onNodeWithTag(NotesTags.EDITOR_FIELD).performTextInput("Llamar al fontanero")
        rule.onNodeWithText("Guardar").performClick()
        settle()
        assertEquals(listOf("create:Llamar al fontanero"), calls)
    }

    @Test
    @Config(qualifiers = Devices.PHONE_ES)
    fun spanishEmptyState() {
        show(emptyList())
        rule.onNodeWithText("Aún no hay notas").assertIsDisplayed()
        rule.onNodeWithText("“Oye Cardo, apunta: comprar leche de avena”").assertIsDisplayed()
    }

    @Test
    fun backButtonCallsBack() {
        show()
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("back"), calls)
    }

    @Test
    @Config(qualifiers = Devices.PHONE, fontScale = 2f)
    fun longNoteStaysInsideTheScreenAtFontScale200() {
        show(listOf(ScreenSamples.longNote))
        rule.onNodeWithTag(NotesTags.row(6)).assertIsDisplayed()
        rule.onNodeWithTag(NotesTags.NEW).assertIsDisplayed()
    }
}
