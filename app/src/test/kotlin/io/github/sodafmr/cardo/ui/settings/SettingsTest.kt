package io.github.sodafmr.cardo.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.actions.SearchEngine
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPage
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.TemperatureUnit
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.settings.MAX_PLACE_LENGTH
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.RecordingSettings
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.step
import io.github.sodafmr.cardo.testing.text
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.onboarding.OnboardingTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class SettingsTest {
    @get:Rule val rule = createComposeRule()

    private val host = RecordingSettings()
    private var state by mutableStateOf(SettingsUiState(CardoPrefs(), voiceAvailable = true))
    private var page by mutableStateOf<SettingsPage?>(null)
    private var left = false

    /** The screen as its host shows it: every change comes back as new state. */
    private fun show(first: SettingsPage? = null, edit: SettingsUiState.() -> SettingsUiState = { this }) {
        state = state.edit()
        host.prefs = state.prefs
        page = first
        rule.themed { SettingsScreen(state, tracking, page, { page = it }, { if (page != null) page = null else left = true }) }
        settle()
    }

    /** Feeds the host's settings back into the screen after each change. */
    private val tracking = object : SettingsCallbacks by host {
        override fun update(transform: (CardoPrefs) -> CardoPrefs) {
            host.update(transform)
            state = state.copy(prefs = host.prefs)
        }
    }

    /** While a sheet with a text field is in play the clock is moved by hand: a focused field never comes to rest. */
    private fun settle() {
        if (rule.mainClock.autoAdvance) return rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        settle()
    }

    @Test
    fun theListLeadsToEveryPageAndBackComesBackToIt() {
        show()
        for (target in SettingsPage.entries) {
            rule.onNodeWithTag(SettingsTags.page(target)).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
            settle()
            assertEquals(target, page)
            page = null
            settle()
        }
        assertEquals(false, left)
    }

    @Test
    fun withoutAVoiceEngineThereIsNoVoicePage() {
        show { copy(voiceAvailable = false) }
        assertEquals(0, rule.onAllNodesWithTag(SettingsTags.page(SettingsPage.MY_VOICE)).fetchSemanticsNodes().size)
        rule.onNodeWithTag(SettingsTags.page(SettingsPage.SPEECH)).assertExists()
    }

    @Test
    fun theListShowsWhatIsChosen() {
        show { copy(prefs = CardoPrefs(lang = Lang.ES, bareWakeWord = true, homeCity = "A Coruña"), mode = NetMode.ONLINE_ANSWERS, voiceEnrolled = true) }
        rule.onNodeWithTag(SettingsTags.page(SettingsPage.LANGUAGE)).assertTextContains("Español")
        rule.onNodeWithTag(SettingsTags.page(SettingsPage.WAKE)).assertTextContains("Cardo", substring = true)
        rule.onNodeWithTag(SettingsTags.page(SettingsPage.MY_VOICE)).assertTextContains(text(R.string.settings_voice_known))
        rule.onNodeWithTag(SettingsTags.page(SettingsPage.MODE)).assertTextContains(text(R.string.mode_online))
        rule.onNodeWithTag(SettingsTags.page(SettingsPage.PLACES)).performScrollTo().assertTextContains("A Coruña")
    }

    @Test
    fun theOtherScreensOpenFromTheList() {
        show()
        for (tag in listOf(SettingsTags.PRIVACY, SettingsTags.ABOUT, SettingsTags.LICENSES)) tap(tag)
        assertEquals(listOf(SettingsRoutes.PRIVACY, SettingsRoutes.ABOUT, SettingsRoutes.LICENSES).map { "open $it" }, host.calls)
    }

    @Test
    fun changingTheLanguageAsksFirstInTheNewLanguage() {
        show(SettingsPage.LANGUAGE)
        rule.onNodeWithTag(SettingsTags.language(Lang.EN)).assertIsSelected()
        tap(SettingsTags.language(Lang.ES))
        assertEquals(Lang.EN, host.prefs.lang)
        rule.onNodeWithText("Oye Cardo", substring = true).assertExists()
        rule.onNodeWithTag(CONFIRM_TAG).performClick()
        settle()
        assertEquals(Lang.ES, host.prefs.lang)
        rule.onNodeWithTag(SettingsTags.language(Lang.ES)).assertIsSelected()
    }

    @Test
    fun cancellingTheLanguageQuestionKeepsTheLanguage() {
        show(SettingsPage.LANGUAGE)
        tap(SettingsTags.language(Lang.ES))
        rule.onNodeWithText("Cancelar").performClick()
        settle()
        assertEquals(Lang.EN, host.prefs.lang)
        tap(SettingsTags.language(Lang.EN)) // the chosen one asks nothing
        assertEquals(0, rule.onAllNodesWithTag(CONFIRM_TAG).fetchSemanticsNodes().size)
    }

    @Test
    fun theWakePageChangesThePhraseAndWhenToListen() {
        show(SettingsPage.WAKE)
        rule.onNodeWithTag(SettingsTags.BARE_WAKE).assertIsOff()
        tap(SettingsTags.BARE_WAKE)
        tap(SettingsTags.LOW_BATTERY)
        tap(SettingsTags.LISTENING_MODE)
        rule.onNodeWithText(text(R.string.settings_mode_charging_only)).performClick()
        settle()
        assertEquals(true, host.prefs.bareWakeWord)
        assertEquals(false, host.prefs.lowBatteryPause)
        assertEquals(ListeningMode.CHARGING_ONLY, host.prefs.listeningMode)
    }

    @Test
    fun onlyMyVoiceNeedsAVoiceprint() {
        show(SettingsPage.MY_VOICE)
        rule.onNodeWithTag(SettingsTags.ONLY_MY_VOICE).assertIsOff().assertIsNotEnabled().assertTextContains(text(R.string.settings_only_my_voice_needs))
        assertEquals(0, rule.onAllNodesWithTag(SettingsTags.VOICE_DELETE).fetchSemanticsNodes().size)
        tap(SettingsTags.VOICE_STEP)
        assertEquals(listOf("open ${SettingsRoutes.VOICE_STEP}"), host.calls)
    }

    @Test
    fun theVoiceprintCanBeRepeatedOrDeletedAfterConfirming() {
        show(SettingsPage.MY_VOICE) { copy(voiceEnrolled = true) }
        rule.onNodeWithTag(SettingsTags.ONLY_MY_VOICE).assertIsOn()
        tap(SettingsTags.ONLY_MY_VOICE)
        assertEquals(false, host.prefs.onlyMyVoice)
        rule.onNodeWithTag(SettingsTags.VOICE_STEP).assertTextContains(text(R.string.settings_voice_repeat))
        tap(SettingsTags.VOICE_DELETE)
        assertEquals(emptyList<String>(), host.calls)
        rule.onNodeWithTag(CONFIRM_TAG).performClick()
        assertEquals(listOf("delete voice"), host.calls)
    }

    @Test
    fun theModeIsChosenOnItsPage() {
        show(SettingsPage.MODE) { copy(mode = NetMode.OFFLINE) }
        rule.onNodeWithTag(OnboardingTags.mode(NetMode.OFFLINE)).assertIsSelected()
        tap(OnboardingTags.mode(NetMode.ONLINE_ANSWERS))
        tap(SettingsTags.PRIVACY)
        assertEquals(listOf("mode ONLINE_ANSWERS", "open ${SettingsRoutes.PRIVACY}"), host.calls)
    }

    @Test
    fun theAppWithoutInternetOffersNoMode() {
        show(SettingsPage.MODE) { copy(modes = setOf(NetMode.OFFLINE)) }
        for (mode in NetMode.entries) assertEquals(0, rule.onAllNodesWithTag(OnboardingTags.mode(mode)).fetchSemanticsNodes().size)
        rule.onNodeWithText(text(R.string.badge_no_internet)).assertExists()
    }

    @Test
    fun aVoiceIsHeardWhenItIsChosen() {
        show(SettingsPage.SPEECH)
        rule.onNodeWithText(text(R.string.settings_voice_woman)).assertIsSelected()
        rule.onNodeWithText(text(R.string.settings_voice_man)).performClick()
        settle()
        assertEquals(listOf("speaker MAN: ${text(R.string.settings_voice_sample)}"), host.calls)
    }

    @Test
    fun theVoiceOfGoogleIsOnlyOfferedInSpanish() {
        show(SettingsPage.SPEECH)
        rule.onNodeWithTag(SettingsTags.GOOGLE_VOICE).assertDoesNotExist()
    }

    @Test
    fun theVoiceOfGoogleCanBeTurnedOffAndTheOtherIsHeard() {
        show(SettingsPage.SPEECH) { copy(prefs = prefs.copy(lang = Lang.ES)) }
        rule.onNodeWithTag(SettingsTags.GOOGLE_VOICE).performClick()
        settle()
        assertEquals(false, host.prefs.googleVoice)
        assertEquals(listOf("speaker WOMAN: ${text(R.string.settings_voice_sample)}"), host.calls)
    }

    @Test
    fun theWeatherIsToldInTheUnitOfTheCountryUntilTheUserPicks() {
        show(SettingsPage.PLACES)
        rule.onNodeWithText("Fahrenheit").assertIsSelected() // the phone of the tests is from the United States
        rule.onNodeWithText("Celsius").performClick()
        settle()
        assertEquals(TemperatureUnit.CELSIUS, host.prefs.temperatureUnit)
        rule.onNodeWithText("Celsius").assertIsSelected()
    }

    @Test
    fun theEditionWithoutInternetHasNoTemperatureToChoose() {
        show(SettingsPage.PLACES) { copy(modes = setOf(NetMode.OFFLINE), mode = null) }
        assertEquals(0, rule.onAllNodesWithTag(SettingsTags.TEMPERATURE).fetchSemanticsNodes().size)
        rule.onNodeWithTag(SettingsTags.HOME_CITY).assertExists()
    }

    @Test
    fun aPlaceIsTypedCleanedAndRemoved() {
        rule.mainClock.autoAdvance = false
        show(SettingsPage.PLACES)
        tap(SettingsTags.HOME_CITY)
        assertEquals(0, rule.onAllNodesWithTag(TextSheetTags.REMOVE).fetchSemanticsNodes().size)
        rule.onNodeWithTag(TextSheetTags.FIELD).performTextReplacement("  A   Coruña ")
        settle()
        rule.onNodeWithTag(TextSheetTags.SAVE).performClick()
        settle()
        assertEquals("A Coruña", host.prefs.homeCity)
        assertEquals(0, rule.onAllNodesWithTag(TextSheetTags.FIELD).fetchSemanticsNodes().size)
        rule.onNodeWithTag(SettingsTags.HOME_CITY).assertTextContains("A Coruña")
        tap(SettingsTags.HOME_CITY)
        rule.onNodeWithTag(TextSheetTags.REMOVE).assertHeightIsAtLeast(48.dp).performClick()
        settle()
        assertNull(host.prefs.homeCity)
    }

    @Test
    fun aPlaceThatIsTooLongIsRefusedAndSaysSo() {
        val saved = mutableListOf<String?>()
        rule.themed { TextEditorContent("Work address", null, { saved += it }) }
        rule.onNodeWithTag(TextSheetTags.FIELD).performTextReplacement("x".repeat(MAX_PLACE_LENGTH + 1))
        rule.step() // a focused text field never comes to rest
        rule.onNodeWithText(text(R.string.settings_place_too_long, MAX_PLACE_LENGTH)).assertExists()
        rule.onNodeWithTag(TextSheetTags.SAVE).assertIsNotEnabled().performClick()
        rule.step()
        assertEquals(emptyList<String?>(), saved)
        rule.onNodeWithTag(TextSheetTags.FIELD).performTextReplacement("  Calle   Mayor 2 ")
        rule.step()
        rule.onNodeWithTag(TextSheetTags.SAVE).performClick()
        rule.step()
        assertEquals(listOf<String?>("Calle Mayor 2"), saved)
    }

    @Test
    fun theSearchEngineAndMusicAppAreChosenFromLists() {
        show(SettingsPage.SERVICES) { copy(musicApps = listOf(AppOption("org.example.player", "Player")), permissions = ScreenSamples.permissions(), calendars = ScreenSamples.calendars) }
        tap(SettingsTags.SEARCH_ENGINE)
        rule.onNodeWithText("Startpage").performClick()
        settle()
        tap(SettingsTags.MUSIC_APP)
        rule.onNodeWithText("Player").performClick()
        settle()
        tap(SettingsTags.CALENDAR)
        rule.onNodeWithText("Work").performClick()
        settle()
        assertEquals(SearchEngine.STARTPAGE, host.prefs.searchEngine)
        assertEquals("org.example.player", host.prefs.musicApp)
        assertEquals(2L, host.prefs.calendarId)
    }

    @Test
    fun aMusicAppThatWasUninstalledIsNotShownAsChosen() {
        show(SettingsPage.SERVICES) { copy(prefs = CardoPrefs(musicApp = "gone.app")) }
        rule.onNodeWithTag(SettingsTags.MUSIC_APP).assertTextContains(text(R.string.settings_music_app_ask))
    }

    @Test
    fun withoutCalendarAccessTheRowAsksForIt() {
        show(SettingsPage.SERVICES) { copy(permissions = ScreenSamples.permissions(CardoPermission.CALENDAR)) }
        assertEquals(0, rule.onAllNodesWithTag(SettingsTags.CALENDAR).fetchSemanticsNodes().size)
        rule.onNodeWithText(text(R.string.settings_access_allow)).performScrollTo().performClick()
        assertEquals(listOf("grant CALENDAR"), host.calls)
    }

    @Test
    fun otherMessageAppsNeedNotificationAccessAndSendingAsksByDefault() {
        show(SettingsPage.MESSAGES) { copy(messageApps = listOf(AppOption("org.example.chat", "Conversations")), permissions = ScreenSamples.permissions(CardoPermission.NOTIFICATION_ACCESS)) }
        assertEquals(0, rule.onAllNodesWithTag("settings_message_app_org.example.chat").fetchSemanticsNodes().size)
        rule.onNodeWithTag(SettingsTags.SEND_WITHOUT_CONFIRMING).assertIsOff()
        tap(SettingsTags.SEND_WITHOUT_CONFIRMING)
        assertEquals(true, host.prefs.sendWithoutConfirming)
        state = state.copy(permissions = ScreenSamples.permissions())
        settle()
        rule.onNodeWithTag("settings_message_app_org.example.chat").assertIsOff()
        tap("settings_message_app_org.example.chat")
        assertEquals(setOf("org.example.chat"), host.prefs.messageApps)
    }

    @Test
    fun theCarButtonSaysWhatItOpensAndCanBeChanged() {
        show(SettingsPage.WAKE)
        rule.onNodeWithTag(SettingsTags.CAR_BUTTON).assertTextContains(text(R.string.settings_car_button_none))
        state = state.copy(carButton = AppOption("org.example.other", "Other"))
        settle()
        rule.onNodeWithTag(SettingsTags.CAR_BUTTON).assertTextContains("Other", substring = true)
        tap(SettingsTags.CAR_BUTTON)
        assertEquals(listOf("car button"), host.calls)
    }

    @Test
    fun clearingTheDataAsksFirst() {
        show(SettingsPage.DATA)
        tap(SettingsTags.HISTORY)
        assertEquals(true, host.prefs.historyEnabled)
        tap(SettingsTags.CLEAR_DATA)
        assertEquals(emptyList<String>(), host.calls)
        rule.onNodeWithTag(CONFIRM_TAG).performClick()
        assertEquals(listOf("clear"), host.calls)
    }

    @Test
    fun aSpokenRequestOpensItsPage() {
        assertEquals(SettingsPage.LANGUAGE, SettingsPage.of(CardoPage.LANGUAGE))
        assertEquals(SettingsPage.MY_VOICE, SettingsPage.of(CardoPage.OWNER_VOICE))
        assertEquals(SettingsPage.WAKE, SettingsPage.of(CardoPage.WAKE_PHRASE))
        assertEquals(SettingsPage.MODE, SettingsPage.of(CardoPage.MODE))
        for (name in CardoPage.entries) assertEquals(SettingsPage.of(name), SettingsPage.named(name.name))
        assertEquals(SettingsPage.PLACES, SettingsPage.named("places"))
        assertNull(SettingsPage.named(null))
        assertNull(SettingsPage.named("../../etc"))
    }

    @Config(qualifiers = Devices.TABLET)
    @Test
    fun aWideWindowShowsTheListBesideThePage() {
        show()
        val list = rule.onNodeWithTag(SettingsTags.page(SettingsPage.LANGUAGE)).getUnclippedBoundsInRoot()
        val content = rule.onNodeWithTag(SettingsTags.language(Lang.EN)).getUnclippedBoundsInRoot()
        assertTrue(list.right <= content.left)
        tap(SettingsTags.page(SettingsPage.WAKE))
        rule.onNodeWithTag(SettingsTags.BARE_WAKE).assertExists()
        rule.onNodeWithTag(SettingsTags.page(SettingsPage.LANGUAGE)).assertExists()
    }

    @Config(qualifiers = Devices.PHONE, fontScale = 2f)
    @Test
    fun atDoubleTextEveryRowIsStillReachable() {
        show()
        for (target in SettingsPage.entries) rule.onNodeWithTag(SettingsTags.page(target)).performScrollTo().assertExists()
        rule.onNodeWithTag(SettingsTags.LICENSES).performScrollTo().assertExists()
    }
}
