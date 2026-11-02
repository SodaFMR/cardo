package io.github.sodafmr.cardo.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.settings.SensitivityPref
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.ui.home.HOME_ES
import io.github.sodafmr.cardo.ui.home.HOME_PHONE
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Goldens of Settings on a 411 × 891 dp phone. The screen scrolls, so each variant shows a stretch of it:
 * - top (wake word, language), voice, lock screen, messages and calendar, privacy and about;
 * - English and Spanish, light and dark;
 * - the dialogs (listening mode, clear data);
 * - Review Focus 2: font scale 2.0, where the Spanish lock-screen options stack instead of cutting a word.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = HOME_PHONE)
class SettingsScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private val en = CardoPrefs(primaryLang = Lang.EN)
    private val es = CardoPrefs(primaryLang = Lang.ES)

    // --- top: wake word and language ------------------------------------------------------------------

    @Test fun topEnLight() = shot("top_en_light", en)
    @Test fun topEnDark() = shot("top_en_dark", en, dark = true)
    @Config(qualifiers = HOME_ES) @Test fun topEsLight() = shot("top_es_light", es)
    @Config(qualifiers = HOME_ES) @Test fun topEsDark() = shot("top_es_dark", es, dark = true)

    // --- voice ----------------------------------------------------------------------------------------

    @Test fun voiceEnLight() = shot("voice_en_light", en.copy(voiceEn = "en-gb-1", speechRate = 1.2f), scrollTo = SettingsTags.FEEDBACK)
    @Config(qualifiers = HOME_ES) @Test fun voiceEsDark() =
        shot("voice_es_dark", es.copy(voiceEs = "es-mx-1", speechRate = 0.8f), dark = true, scrollTo = SettingsTags.FEEDBACK)

    // --- lock screen ----------------------------------------------------------------------------------

    @Test fun lockEnLight() = shot("lock_en_light", en, scrollTo = "settings_lock_apps")
    @Test fun lockEnDark() = shot("lock_en_dark", en, dark = true, scrollTo = "settings_lock_apps")
    @Config(qualifiers = HOME_ES) @Test fun lockEsLight() = shot("lock_es_light", es, scrollTo = "settings_lock_apps")
    @Config(qualifiers = HOME_ES) @Test fun lockEsDark() = shot("lock_es_dark", es, dark = true, scrollTo = "settings_lock_apps")

    // --- messages and calendar ------------------------------------------------------------------------

    @Test fun messagesMissingEnLight() =
        shot("messages_missing_en_light", en, permissions = emptyMap(), scrollTo = "settings_calendar_access")
    @Config(qualifiers = HOME_ES) @Test fun messagesMissingEsDark() =
        shot("messages_missing_es_dark", es, dark = true, permissions = emptyMap(), scrollTo = "settings_calendar_access")
    @Test fun messagesGrantedEnDark() =
        shot("messages_granted_en_dark", en.copy(readMessages = true, calendarId = 2), dark = true, scrollTo = SettingsTags.EARCONS)
    @Config(qualifiers = HOME_ES) @Test fun messagesGrantedEsLight() =
        shot("messages_granted_es_light", es.copy(readMessages = true, calendarId = 3), scrollTo = SettingsTags.EARCONS)

    // --- privacy and about ----------------------------------------------------------------------------

    @Test fun bottomEnLight() = shot("bottom_en_light", en, scrollTo = SettingsTags.LICENSES)
    @Test fun bottomEnDark() = shot("bottom_en_dark", en.copy(historyEnabled = true), dark = true, scrollTo = SettingsTags.LICENSES)
    @Config(qualifiers = HOME_ES) @Test fun bottomEsLight() = shot("bottom_es_light", es, scrollTo = SettingsTags.LICENSES)
    @Config(qualifiers = HOME_ES) @Test fun bottomEsDark() = shot("bottom_es_dark", es, dark = true, scrollTo = SettingsTags.LICENSES)

    // --- dialogs --------------------------------------------------------------------------------------

    @Test fun modeDialogEnLight() =
        shot("mode_dialog_en_light", en.copy(listeningMode = ListeningMode.CHARGING_ONLY), open = SettingsTags.LISTENING_MODE, dialog = true)
    @Config(qualifiers = HOME_ES) @Test fun modeDialogEsDark() =
        shot("mode_dialog_es_dark", es, dark = true, open = SettingsTags.LISTENING_MODE, dialog = true)
    @Test fun clearDialogEnLight() = shot("clear_dialog_en_light", en, open = SettingsTags.CLEAR_DATA, dialog = true)
    @Config(qualifiers = HOME_ES) @Test fun clearDialogEsDark() = shot("clear_dialog_es_dark", es, dark = true, open = SettingsTags.CLEAR_DATA, dialog = true)

    // --- sensitivity high, reduced motion -------------------------------------------------------------

    @Test fun topHighSensitivityEnLight() = shot("top_high_en_light", en.copy(sensitivity = SensitivityPref.HIGH, listeningMode = ListeningMode.OFF), reduced = true)

    // --- Review Focus 2: font scale 2.0 ---------------------------------------------------------------

    @Config(qualifiers = HOME_PHONE, fontScale = 2f) @Test fun font200TopEn() = shot("font200_top_en", en)
    @Config(qualifiers = HOME_ES, fontScale = 2f) @Test fun font200TopEs() = shot("font200_top_es", es, dark = true)
    @Config(qualifiers = HOME_ES, fontScale = 2f) @Test fun font200LockEs() = shot("font200_lock_es", es, scrollTo = "settings_lock_messages")
    @Config(qualifiers = HOME_PHONE, fontScale = 2f) @Test fun font200LockEn() = shot("font200_lock_en", en, dark = true, scrollTo = "settings_lock_messages")
    @Config(qualifiers = HOME_ES, fontScale = 2f) @Test fun font200BottomEs() = shot("font200_bottom_es", es, scrollTo = SettingsTags.LICENSES)
    @Config(qualifiers = HOME_PHONE, fontScale = 2f) @Test fun font200MessagesEn() =
        shot("font200_messages_en", en, permissions = emptyMap(), scrollTo = "settings_calendar_access")

    private fun shot(
        variant: String,
        prefs: CardoPrefs,
        dark: Boolean = false,
        reduced: Boolean = false,
        permissions: Map<CardoPermission, Boolean> = mapOf(CardoPermission.NOTIFICATION_ACCESS to true, CardoPermission.CALENDAR to true),
        scrollTo: String? = null,
        open: String? = null,
        dialog: Boolean = false,
    ) {
        rule.setContent {
            CardoTheme(darkTheme = dark) {
                CompositionLocalProvider(LocalReducedMotion provides reduced) {
                    SettingsScreen(
                        prefs = prefs,
                        voices = ScreenSamples.voices,
                        calendars = ScreenSamples.calendars,
                        permissionStatus = permissions,
                        onUpdate = {},
                        onTestWake = {},
                        onGrant = {},
                        onClearData = {},
                        onOpen = {},
                        onBack = {},
                    )
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
        if (scrollTo != null) rule.onNodeWithTag(scrollTo).performScrollTo()
        if (open != null) {
            rule.onNodeWithTag(open).performScrollTo().performClick()
            rule.mainClock.advanceTimeBy(1_000)
        }
        rule.waitForIdle()
        val path = screenshotPath("settings", "Settings", variant)
        // A dialog lives in its own window: capture that one.
        val node = if (dialog) rule.onNode(isDialog()) else rule.onRoot()
        node.captureRoboImage(path)
    }
}
