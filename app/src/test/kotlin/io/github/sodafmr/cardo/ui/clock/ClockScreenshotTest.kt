package io.github.sodafmr.cardo.ui.clock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.actions.clock.ClockBoard
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.TimerAction
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.SheetFrame
import io.github.sodafmr.cardo.testing.record
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.panel.cards.LocalPanelClock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Goldens of the alarms and timers screen: with timers and alarms and without any, the line that asks for a
 * permission, a timer that is sounding, and the two sheets, in English and Spanish, light and dark, on a phone, in
 * landscape, on an open foldable, on a tablet and at 200 % text.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class ClockScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val host = object : ClockCallbacks {
        override fun saveAlarm(id: Long?, time: LocalTime, days: Set<DayOfWeek>, label: String?) = Unit
        override fun switchAlarm(id: Long, on: Boolean) = Unit
        override fun deleteAlarm(id: Long) = Unit
        override fun startTimer(length: Duration, label: String?) = Unit
        override fun changeTimer(id: Long, action: TimerAction) = Unit
        override fun grant(permission: CardoPermission) = Unit
    }
    private val en = ScreenSamples.board(Lang.EN)
    private val es = ScreenSamples.board(Lang.ES)

    private fun shot(variant: String, board: ClockBoard, dark: Boolean = false, missing: CardoPermission? = null, scrollTo: String? = null) {
        rule.themed(dark) { ClockScreen(board, missing, host, {}, clock = ScreenSamples.clock) }
        rule.mainClock.advanceTimeBy(1_500)
        if (scrollTo != null) rule.onNodeWithTag(scrollTo).performScrollTo()
        rule.record("clock", "Clock", variant)
    }

    private fun sheet(subject: String, variant: String, dark: Boolean = false, content: @Composable () -> Unit) {
        rule.themed(dark) {
            CompositionLocalProvider(LocalPanelClock provides ScreenSamples.clock) { SheetFrame(content) }
        }
        rule.record("clock", subject, variant)
    }

    @Test fun enLight() = shot("en_light", en)
    @Test fun enLightBottom() = shot("en_light_bottom", en, scrollTo = ClockTags.NEW_ALARM)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun esDark() = shot("es_dark", es, dark = true)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun esDarkBottom() = shot("es_dark_bottom", es, dark = true, scrollTo = ClockTags.NEW_ALARM)
    @Test fun emptyEnDark() = shot("empty_en_dark", ClockBoard(), dark = true)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun emptyEsLight() = shot("empty_es_light", ClockBoard())
    @Test fun needsEnLight() = shot("needs_en_light", en, missing = CardoPermission.EXACT_ALARMS)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun needsEsDark() = shot("needs_es_dark", es, dark = true, missing = CardoPermission.NOTIFICATIONS_POST)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun soundingEsLight() = shot("sounding_es_light", es.copy(ringing = setOf(10)))
    @Config(qualifiers = Devices.LANDSCAPE) @Test fun landscapeEnLight() = shot("landscape_en_light", en)
    @Config(qualifiers = Devices.FOLDABLE_ES) @Test fun foldableEsDark() = shot("foldable_es_dark", es, dark = true)
    @Config(qualifiers = Devices.TABLET) @Test fun tabletEnLight() = shot("tablet_en_light", en)
    @Config(qualifiers = Devices.TABLET_ES) @Test fun tabletEsDark() = shot("tablet_es_dark", es, dark = true)
    @Config(qualifiers = Devices.PHONE, fontScale = 2f) @Test fun font200EnLight() = shot("font200_en_light", en)
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200EsDarkBottom() = shot("font200_es_dark_bottom", es, dark = true, scrollTo = ClockTags.NEW_ALARM)

    @Test fun newAlarmEnLight() = sheet("AlarmSheet", "new_en_light") { AlarmEditorContent(null, { _, _, _ -> }, null) }
    @Config(qualifiers = Devices.PHONE_ES) @Test fun editAlarmEsDark() = sheet("AlarmSheet", "edit_es_dark", dark = true) { AlarmEditorContent(es.alarms.first().item, { _, _, _ -> }, {}) }
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun editAlarmFont200() = sheet("AlarmSheet", "edit_font200_es_light") { AlarmEditorContent(es.alarms.first().item, { _, _, _ -> }, {}) }
    @Config(qualifiers = Devices.LANDSCAPE) @Test fun editAlarmLandscape() = sheet("AlarmSheet", "edit_landscape_en_dark", dark = true) { AlarmEditorContent(en.alarms.first().item, { _, _, _ -> }, {}) }
    @Test fun newTimerEnDark() = sheet("TimerSheet", "en_dark", dark = true) { TimerEditorContent({ _, _ -> }) }
    @Config(qualifiers = Devices.PHONE_ES) @Test fun newTimerEsLight() = sheet("TimerSheet", "es_light") { TimerEditorContent({ _, _ -> }) }
}
