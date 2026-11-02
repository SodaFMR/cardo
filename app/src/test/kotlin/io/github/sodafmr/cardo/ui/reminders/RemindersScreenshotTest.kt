package io.github.sodafmr.cardo.ui.reminders

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeLeft
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.brain.schema.ReminderItem
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.ui.home.HOME_ES
import io.github.sodafmr.cardo.ui.home.HOME_PHONE
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Goldens of Reminders on a 411 × 891 dp phone, "now" pinned to Tuesday 3 November 2026, 10:15:
 * - the full list and the empty state, EN/ES × light/dark;
 * - a row part-way through each swipe, and the Undo snackbar after one;
 * - a 170-character reminder with a daily repeat (Review Focus 1);
 * - Review Focus 2: font scale 2.0, the list and the empty state.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = HOME_PHONE)
class RemindersScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    @Test fun fullEnLight() = shot("full_en_light", ScreenSamples.remindersEn)
    @Test fun fullEnDark() = shot("full_en_dark", ScreenSamples.remindersEn, dark = true)
    @Config(qualifiers = HOME_ES) @Test fun fullEsLight() = shot("full_es_light", ScreenSamples.remindersEs)
    @Config(qualifiers = HOME_ES) @Test fun fullEsDark() = shot("full_es_dark", ScreenSamples.remindersEs, dark = true)

    @Test fun emptyEnLight() = shot("empty_en_light", emptyList())
    @Test fun emptyEnDark() = shot("empty_en_dark", emptyList(), dark = true)
    @Config(qualifiers = HOME_ES) @Test fun emptyEsLight() = shot("empty_es_light", emptyList())
    @Config(qualifiers = HOME_ES) @Test fun emptyEsDark() = shot("empty_es_dark", emptyList(), dark = true)

    // A swipe held half-way: the row slides, the colour and the label appear behind it.
    @Test fun swipeDoneEnLight() = shot("swipe_done_en_light", ScreenSamples.remindersEn) { dragRow(2, 260f) }
    @Config(qualifiers = HOME_ES) @Test fun swipeDeleteEsDark() =
        shot("swipe_delete_es_dark", ScreenSamples.remindersEs, dark = true) { dragRow(3, -260f) }
    @Test fun swipeDeleteEnLight() = shot("swipe_delete_en_light", ScreenSamples.remindersEn) { dragRow(4, -260f) }
    @Test fun swipeDoneEnDark() = shot("swipe_done_en_dark", ScreenSamples.remindersEn, dark = true) { dragRow(1, 260f) }

    @Test fun undoSnackbarEnLight() = shot("undo_en_light", ScreenSamples.remindersEn) {
        rule.onNodeWithTag(RemindersTags.row(1)).performTouchInput { swipeRight() }
        rule.mainClock.advanceTimeBy(800)
    }
    @Config(qualifiers = HOME_ES) @Test fun undoSnackbarEsDark() = shot("undo_es_dark", ScreenSamples.remindersEs, dark = true) {
        rule.onNodeWithTag(RemindersTags.row(3)).performTouchInput { swipeLeft() }
        rule.mainClock.advanceTimeBy(800)
    }

    @Test fun longEnLight() = shot("long_en_light", listOf(ScreenSamples.longReminder) + ScreenSamples.remindersEn.take(3))

    @Config(qualifiers = HOME_PHONE, fontScale = 2f) @Test fun font200En() = shot("font200_en", ScreenSamples.remindersEn)
    @Config(qualifiers = HOME_ES, fontScale = 2f) @Test fun font200EsDark() = shot("font200_es", ScreenSamples.remindersEs, dark = true)
    @Config(qualifiers = HOME_PHONE, fontScale = 2f) @Test fun font200Long() = shot("font200_long_en", listOf(ScreenSamples.longReminder) + ScreenSamples.remindersEn.take(2))
    @Config(qualifiers = HOME_ES, fontScale = 2f) @Test fun font200EmptyEs() = shot("font200_empty_es", emptyList())

    private fun dragRow(id: Long, dx: Float) {
        rule.onNodeWithTag(RemindersTags.row(id)).performTouchInput {
            down(center)
            moveBy(Offset(dx, 0f))
        }
    }

    private fun shot(variant: String, items: List<ReminderItem>, dark: Boolean = false, act: () -> Unit = {}) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CardoTheme(darkTheme = dark) {
                RemindersScreen(items, onComplete = {}, onDelete = {}, onBack = {}, clock = ScreenSamples.clock)
            }
        }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        act()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        rule.onRoot().captureRoboImage(screenshotPath("reminders", "Reminders", variant))
    }
}
