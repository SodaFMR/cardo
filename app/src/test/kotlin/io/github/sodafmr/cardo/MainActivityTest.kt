package io.github.sodafmr.cardo

import android.content.Intent
import android.content.pm.ApplicationInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sodafmr.cardo.actions.AppScreens
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.runUntil
import io.github.sodafmr.cardo.testing.step
import io.github.sodafmr.cardo.testing.text
import io.github.sodafmr.cardo.ui.clock.ClockTags
import io.github.sodafmr.cardo.ui.home.HomeTags
import io.github.sodafmr.cardo.ui.notes.NotesTags
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep
import io.github.sodafmr.cardo.ui.onboarding.OnboardingTags
import io.github.sodafmr.cardo.ui.reminders.RemindersTags
import io.github.sodafmr.cardo.ui.settings.SettingsPage
import io.github.sodafmr.cardo.ui.settings.SettingsTags
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/** The app as it starts: the first run, a run after setup, and a request from another part of Cardo to show a screen. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class MainActivityTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val app: CardoApp get() = ApplicationProvider.getApplicationContext()
    private val ready = CardoPrefs(onboardingDone = true)

    /** Opens the app with [prefs] stored by an earlier run. The live bloom never rests, so the test moves the clock. */
    private fun open(prefs: CardoPrefs = CardoPrefs(), action: String? = null, extra: Pair<String, String>? = null): ActivityScenario<MainActivity> {
        runBlocking { app.settings.update { prefs } }
        val limit = System.currentTimeMillis() + 10_000
        while (app.prefs.value != prefs) {
            check(System.currentTimeMillis() < limit) { "the settings were not read" }
            Thread.sleep(10)
        }
        rule.mainClock.autoAdvance = false
        val scenario = ActivityScenario.launch<MainActivity>(request(action, extra))
        rule.step()
        return scenario
    }

    private fun request(action: String?, extra: Pair<String, String>? = null) =
        (action?.let { AppScreens.intent(app, it) } ?: Intent(app, MainActivity::class.java)).apply { extra?.let { putExtra(it.first, it.second) } }

    private fun shows(tag: String) = rule.runUntil { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun gone(tag: String) = rule.runUntil { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }

    @Test
    fun theFirstRunStartsWithTheLanguagePickerAndEnglishChosen() {
        open()
        rule.onNodeWithTag(OnboardingTags.language("en")).assertIsDisplayed()
        rule.onNodeWithTag(OnboardingTags.language("es")).assertIsDisplayed()
        rule.onAllNodesWithTag(HomeTags.HERO).fetchSemanticsNodes().let { check(it.isEmpty()) }
    }

    @Test
    fun setupComesBackToTheStepItWasLeftAt() {
        open(CardoPrefs(onboardingStep = OnboardingStep.MICROPHONE.name))
        rule.onNodeWithText(text(R.string.onboarding_mic_title)).assertIsDisplayed()
    }

    @Test
    fun afterSetupTheAppOpensAtHome() {
        open(ready)
        rule.onNodeWithTag(HomeTags.HERO).assertIsDisplayed()
    }

    @Test
    fun aRequestForTheAlarmsOpensTheClockAndBackLeadsHome() {
        open(ready, AppScreens.SHOW_ALARMS)
        shows(ClockTags.NEW_ALARM)
        gone(HomeTags.HERO)
        rule.onNodeWithContentDescription(text(R.string.nav_back)).performClick()
        shows(HomeTags.HERO)
        gone(ClockTags.NEW_ALARM)
    }

    @Test
    fun aRequestForTheRemindersOpensThem() {
        open(ready, AppScreens.SHOW_REMINDERS)
        shows(RemindersTags.EMPTY)
    }

    /** The search field is only there once there is a note to find. */
    private fun note(text: String) = runBlocking { app.actions.notes.create(text) }

    @Test
    fun aRequestForNotesAboutSomethingStartsWithThatSearch() {
        note("The wifi password is on the router")
        open(ready, AppScreens.SHOW_NOTES, AppScreens.EXTRA_QUERY to "wifi password")
        shows(NotesTags.SEARCH)
        rule.onNodeWithTag(NotesTags.SEARCH).assertTextContains("wifi password")
    }

    @Test
    fun aSearchLongerThanAnyoneSaysIsCutShort() {
        note("Milk")
        open(ready, AppScreens.SHOW_NOTES, AppScreens.EXTRA_QUERY to "a".repeat(5_000))
        shows(NotesTags.SEARCH)
        rule.onNodeWithTag(NotesTags.SEARCH).assertTextContains("a".repeat(200))
    }

    @Test
    fun aRequestForOnePageOfSettingsOpensThatPage() {
        open(ready, AppScreens.SHOW_SETTINGS, AppScreens.EXTRA_PAGE to "MODE")
        rule.runUntil { rule.onAllNodesWithTag(HomeTags.HERO).fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText(text(R.string.settings_mode_title)).assertIsDisplayed()
        rule.onAllNodesWithTag(SettingsTags.page(SettingsPage.WAKE)).fetchSemanticsNodes().let { check(it.isEmpty()) }
    }

    @Test
    fun aPageThatDoesNotExistOpensTheListOfSettings() {
        open(ready, AppScreens.SHOW_SETTINGS, AppScreens.EXTRA_PAGE to "../../secrets")
        shows(SettingsTags.page(SettingsPage.WAKE))
    }

    /** Any app can start the launcher's activity by name, with any action. */
    @Test
    fun theSameRequestByTheLaunchersDoorOpensHome() {
        val scenario = open(ready)
        val foreign = Intent(app, MainActivity::class.java).setAction(AppScreens.SHOW_ALARMS)
        scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, foreign) }
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag(HomeTags.HERO).assertIsDisplayed()
        rule.onAllNodesWithTag(ClockTags.NEW_ALARM).fetchSemanticsNodes().let { check(it.isEmpty()) }
    }

    /** Neither a cloud backup nor a copy to a new phone may take anything. */
    @Test
    fun noKindOfBackupTakesAnything() {
        val domains = mapOf("cloud-backup" to mutableSetOf<String>(), "device-transfer" to mutableSetOf())
        app.resources.getXml(R.xml.data_extraction_rules).use { xml ->
            var section = ""
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG) continue
                if (xml.name in domains) section = xml.name
                if (xml.name == "exclude") domains.getValue(section) += xml.getAttributeValue(null, "domain")
            }
        }
        val all = setOf("root", "file", "database", "sharedpref", "external", "device_root", "device_file", "device_database", "device_sharedpref")
        assertEquals(mapOf("cloud-backup" to all, "device-transfer" to all), domains)
        assertEquals(0, app.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    @Test
    fun aRequestThatArrivesWhileTheAppIsOpenChangesTheScreen() {
        val scenario = open(ready)
        scenario.onActivity { InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, request(AppScreens.SHOW_ALARMS)) }
        shows(ClockTags.NEW_ALARM)
    }

    @Test
    fun anIntentThatAsksForNothingOpensHome() {
        open(ready, Intent.ACTION_VIEW)
        rule.onNodeWithTag(HomeTags.HERO).assertIsDisplayed()
    }
}
