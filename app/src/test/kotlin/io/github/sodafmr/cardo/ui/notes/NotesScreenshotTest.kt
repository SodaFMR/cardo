package io.github.sodafmr.cardo.ui.notes

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Goldens of Notes on a 411 × 891 dp phone, "now" pinned to Tuesday 3 November 2026, 10:15:
 * - the list and the empty state, EN/ES × light/dark;
 * - search (a match, no match), the Undo snackbar after a swipe delete;
 * - the editor sheet for a new and an existing note, with the keyboard-free layout;
 * - a 310-character note;
 * - font scale 2.0, the list and the editor.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class NotesScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun fullEnLight() = shot("full_en_light", ScreenSamples.notesEn)
    @Test fun fullEnDark() = shot("full_en_dark", ScreenSamples.notesEn, dark = true)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun fullEsLight() = shot("full_es_light", ScreenSamples.notesEs)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun fullEsDark() = shot("full_es_dark", ScreenSamples.notesEs, dark = true)

    @Test fun emptyEnLight() = shot("empty_en_light", emptyList())
    @Test fun emptyEnDark() = shot("empty_en_dark", emptyList(), dark = true)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun emptyEsLight() = shot("empty_es_light", emptyList())
    @Config(qualifiers = Devices.PHONE_ES) @Test fun emptyEsDark() = shot("empty_es_dark", emptyList(), dark = true)

    @Test fun searchEnLight() = shot("search_en_light", ScreenSamples.notesEn) { type("den") }
    @Config(qualifiers = Devices.PHONE_ES) @Test fun searchNoMatchEsDark() =
        shot("search_no_match_es_dark", ScreenSamples.notesEs, dark = true) { type("zebra") }
    @Test fun undoEnDark() = shot("undo_en_dark", ScreenSamples.notesEn, dark = true) {
        rule.onNodeWithTag(NotesTags.row(2)).performTouchInput { swipeLeft() }
        rule.mainClock.advanceTimeBy(800)
    }
    @Test fun longNoteEnLight() = shot("long_en_light", listOf(ScreenSamples.longNote) + ScreenSamples.notesEn.take(2))

    // The editor sheet (its own window): new, and an existing note with Delete.
    @Test fun editorNewEnLight() = shot("editor_new_en_light", ScreenSamples.notesEn, sheet = true) { open(NotesTags.NEW) }
    @Test fun editorNewEnDark() = shot("editor_new_en_dark", ScreenSamples.notesEn, dark = true, sheet = true) {
        open(NotesTags.NEW)
        rule.onNodeWithTag(NotesTags.EDITOR_FIELD).performTextInput("Buy a birthday card for Sam and wrap the present")
    }
    @Config(qualifiers = Devices.PHONE_ES) @Test fun editorEditEsLight() = shot("editor_edit_es_light", ScreenSamples.notesEs, sheet = true) { open(NotesTags.row(3)) }
    @Config(qualifiers = Devices.PHONE_ES) @Test fun editorNewEsDark() = shot("editor_new_es_dark", ScreenSamples.notesEs, dark = true, sheet = true) { open(NotesTags.NEW) }

    @Config(qualifiers = Devices.PHONE, fontScale = 2f) @Test fun font200En() = shot("font200_en", ScreenSamples.notesEn)
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200EsDark() = shot("font200_es", ScreenSamples.notesEs, dark = true)
    @Config(qualifiers = Devices.PHONE, fontScale = 2f) @Test fun font200Long() = shot("font200_long_en", listOf(ScreenSamples.longNote) + ScreenSamples.notesEn.take(1))
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200EmptyEs() = shot("font200_empty_es", emptyList())
    @Config(qualifiers = Devices.PHONE, fontScale = 2f) @Test fun font200Editor() = shot("font200_editor_en", ScreenSamples.notesEn, sheet = true) { open(NotesTags.row(1)) }

    private fun type(query: String) {
        rule.onNodeWithTag(NotesTags.SEARCH).performTextInput(query)
    }

    private fun open(tag: String) {
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
    }

    private fun shot(variant: String, notes: List<NoteUi>, dark: Boolean = false, sheet: Boolean = false, act: () -> Unit = {}) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CardoTheme(darkTheme = dark) {
                NotesScreen(notes, onCreate = {}, onUpdate = { _, _ -> }, onDelete = {}, onBack = {}, clock = ScreenSamples.clock)
            }
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        act()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        val node: SemanticsNodeInteraction = if (sheet) rule.onNode(isDialog()) else rule.onRoot()
        node.captureRoboImage(screenshotPath("notes", "Notes", variant))
    }
}
