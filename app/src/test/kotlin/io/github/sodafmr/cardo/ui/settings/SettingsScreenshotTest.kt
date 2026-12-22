package io.github.sodafmr.cardo.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.RecordingSettings
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.record
import io.github.sodafmr.cardo.testing.SheetFrame
import io.github.sodafmr.cardo.testing.themed
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Goldens of Settings: the list and every page on a phone in English (light) and Spanish (dark), the pages of a phone
 * where nothing is set up yet, the app without internet, the dialogs, the sheet a place is typed in, the two panes of a tablet and an open foldable,
 * landscape, and 200 % text.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class SettingsScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private var page by mutableStateOf<SettingsPage?>(null)

    private fun full(lang: Lang) = SettingsUiState(
        prefs = CardoPrefs(
            lang = lang, voiceEn = "en-us-2", voiceEs = "es-es-2", calendarId = 2, messageApps = setOf("org.example.chat"), historyEnabled = true,
            homeCity = "A Coruña", homeAddress = "Rúa Real 12, A Coruña", musicApp = "org.example.player",
        ),
        mode = NetMode.ONLINE_ANSWERS,
        voiceAvailable = true,
        voiceEnrolled = true,
        voices = ScreenSamples.voices.getValue(lang.name.lowercase()),
        calendars = ScreenSamples.calendars,
        musicApps = listOf(AppOption("org.example.player", "Auxio"), AppOption("org.example.other", "Poweramp")),
        messageApps = listOf(AppOption("org.example.chat", "Conversations"), AppOption("org.example.letters", "Letters")),
        carButton = AppOption("io.github.sodafmr.cardo", "Cardo"),
        permissions = ScreenSamples.permissions(),
    )

    private fun bare(lang: Lang) = SettingsUiState(CardoPrefs(lang = lang), voiceAvailable = true, permissions = ScreenSamples.permissions(CardoPermission.CALENDAR, CardoPermission.NOTIFICATION_ACCESS))

    private fun show(state: SettingsUiState, first: SettingsPage?, dark: Boolean) {
        page = first
        rule.themed(dark) { SettingsScreen(state, RecordingSettings(state.prefs), page, { page = it }, {}) }
    }

    /** Records the list and then [pages], one after another in one window. */
    private fun pages(variant: String, state: SettingsUiState, dark: Boolean = false, list: Boolean = true, pages: List<SettingsPage> = SettingsPage.entries) {
        show(state, if (list) null else pages.first(), dark)
        if (list) rule.record("settings", "List", variant)
        for (target in pages) {
            page = target
            rule.record("settings", target.name.lowercase().replaceFirstChar(Char::uppercase), variant)
        }
    }

    private fun dialog(variant: String, state: SettingsUiState, on: SettingsPage, tag: String, dark: Boolean = false) {
        show(state, on, dark)
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.record("settings", "Dialog", variant, dialog = true)
    }

    /** The sheet a place is typed in, with [value] stored and [type] typed over it. */
    private fun textSheet(variant: String, title: Int, value: String?, dark: Boolean = false, type: String? = null) {
        rule.themed(dark) { SheetFrame { TextEditorContent(stringResource(title), value, {}) } }
        if (type != null) rule.onNodeWithTag(TextSheetTags.FIELD).performTextReplacement(type)
        rule.record("settings", "TextSheet", variant)
    }

    private val unset = listOf(SettingsPage.MY_VOICE, SettingsPage.MODE, SettingsPage.PLACES, SettingsPage.SERVICES, SettingsPage.MESSAGES)

    @Test fun enLight() = pages("en_light", full(Lang.EN))

    @Config(qualifiers = Devices.PHONE_ES) @Test fun esDark() = pages("es_dark", full(Lang.ES), dark = true)

    @Test fun bareEnDark() = pages("bare_en_dark", bare(Lang.EN), dark = true, pages = unset)

    @Config(qualifiers = Devices.PHONE_ES) @Test fun bareEsLight() = pages("bare_es_light", bare(Lang.ES), pages = unset)

    @Test fun offlineAppEnLight() = pages("offline_app_en_light", full(Lang.EN).copy(modes = setOf(NetMode.OFFLINE), mode = null), pages = listOf(SettingsPage.MODE))

    @Config(qualifiers = Devices.PHONE_ES) @Test fun offlineAppEsDark() =
        pages("offline_app_es_dark", full(Lang.ES).copy(modes = setOf(NetMode.OFFLINE), mode = null), dark = true, pages = listOf(SettingsPage.MODE))

    @Test fun yourAiEnLight() = pages("your_ai_en_light", full(Lang.EN).copy(modes = NetMode.entries.toSet(), mode = NetMode.YOUR_AI), list = false, pages = listOf(SettingsPage.MODE))

    @Test fun languageDialog() = dialog("language_en_to_es_light", full(Lang.EN), SettingsPage.LANGUAGE, SettingsTags.language(Lang.ES))

    @Config(qualifiers = Devices.PHONE_ES) @Test fun languageDialogEs() = dialog("language_es_to_en_dark", full(Lang.ES), SettingsPage.LANGUAGE, SettingsTags.language(Lang.EN), dark = true)

    @Test fun listeningDialog() = dialog("listening_en_light", full(Lang.EN), SettingsPage.WAKE, SettingsTags.LISTENING_MODE)

    @Config(qualifiers = Devices.PHONE_ES) @Test fun deleteVoiceDialogEs() = dialog("delete_voice_es_dark", full(Lang.ES), SettingsPage.MY_VOICE, SettingsTags.VOICE_DELETE, dark = true)

    @Test fun placeSheet() = textSheet("place_en_light", R.string.settings_home_address, "Rúa Real 12, A Coruña")

    @Config(qualifiers = Devices.PHONE_ES) @Test fun placeTooLongSheetEs() = textSheet("place_too_long_es_dark", R.string.settings_home_city, null, dark = true, type = "Calle ".repeat(25))

    @Config(qualifiers = Devices.TABLET) @Test fun placeSheetTablet() = textSheet("place_tablet_en_dark", R.string.settings_work_address, null, dark = true)

    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun placeSheetFont200Es() = textSheet("place_font200_es_light", R.string.settings_home_address, "Rúa Real 12, A Coruña")

    @Test fun searchEngineDialog() = dialog("search_engine_en_dark", full(Lang.EN), SettingsPage.SERVICES, SettingsTags.SEARCH_ENGINE, dark = true)

    @Config(qualifiers = Devices.PHONE_ES) @Test fun clearDialogEs() = dialog("clear_es_light", full(Lang.ES), SettingsPage.DATA, SettingsTags.CLEAR_DATA)

    @Config(qualifiers = Devices.TABLET) @Test fun tabletEnLight() =
        pages("tablet_en_light", full(Lang.EN), pages = listOf(SettingsPage.WAKE, SettingsPage.MODE, SettingsPage.LOCK))

    @Config(qualifiers = Devices.TABLET_ES) @Test fun tabletEsDark() =
        pages("tablet_es_dark", full(Lang.ES), dark = true, pages = listOf(SettingsPage.MY_VOICE, SettingsPage.SPEECH, SettingsPage.PLACES))

    @Config(qualifiers = Devices.FOLDABLE) @Test fun foldableEnDark() = pages("foldable_en_dark", full(Lang.EN), dark = true, pages = listOf(SettingsPage.MODE))

    @Config(qualifiers = Devices.LANDSCAPE_ES) @Test fun landscapeEsLight() = pages("landscape_es_light", full(Lang.ES), pages = listOf(SettingsPage.WAKE, SettingsPage.SERVICES))

    @Config(qualifiers = Devices.PHONE, fontScale = 2f) @Test fun font200En() =
        pages("font200_en_light", full(Lang.EN), pages = listOf(SettingsPage.LANGUAGE, SettingsPage.WAKE, SettingsPage.SPEECH, SettingsPage.LOCK))

    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200Es() =
        pages("font200_es_dark", full(Lang.ES), dark = true, pages = listOf(SettingsPage.MY_VOICE, SettingsPage.MODE, SettingsPage.MESSAGES))
}
