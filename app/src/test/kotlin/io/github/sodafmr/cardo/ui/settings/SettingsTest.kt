package io.github.sodafmr.cardo.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.settings.LanguageMode
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.settings.LockGroup
import io.github.sodafmr.cardo.settings.LockRule
import io.github.sodafmr.cardo.settings.SensitivityPref
import io.github.sodafmr.cardo.settings.VoiceFeedback
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.ui.home.HOME_ES
import io.github.sodafmr.cardo.ui.home.HOME_PHONE
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = HOME_PHONE)
class SettingsTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** The settings as the screen sees them: every `onUpdate` function is applied, like the repository would. */
    private var prefs by mutableStateOf(CardoPrefs(primaryLang = Lang.EN))
    private val calls = mutableListOf<String>()
    private var updates = 0

    private fun show(
        initial: CardoPrefs = CardoPrefs(primaryLang = Lang.EN),
        permissions: Map<CardoPermission, Boolean> = mapOf(CardoPermission.NOTIFICATION_ACCESS to true, CardoPermission.CALENDAR to true),
        calendars: List<CalendarOption> = ScreenSamples.calendars,
    ) {
        prefs = initial
        rule.setContent {
            CardoTheme(darkTheme = false) {
                SettingsScreen(
                    prefs = prefs,
                    voices = ScreenSamples.voices,
                    calendars = calendars,
                    permissionStatus = permissions,
                    onUpdate = { change -> updates++; prefs = change(prefs) },
                    onTestWake = { calls += "testWake" },
                    onGrant = { calls += "grant:$it" },
                    onClearData = { calls += "clear" },
                    onOpen = { calls += "open:$it" },
                    onBack = { calls += "back" },
                )
            }
        }
        rule.waitForIdle()
    }

    private fun tap(tag: String) = rule.onNodeWithTag(tag).performScrollTo().performClick()
    private fun inDialog(text: String) = rule.onNode(hasText(text) and hasAnyAncestor(isDialog()))
    private fun tapText(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()

    // --- wake word ------------------------------------------------------------------------------------

    @Test
    fun defaultsShowAlwaysAndNormalSensitivity() {
        show()
        rule.onNodeWithTag(SettingsTags.LISTENING_MODE).assert(hasText("Always", substring = true))
        rule.onNode(hasText("Normal") and hasAnyAncestor(hasTestTag(SettingsTags.SENSITIVITY))).assertIsSelected()
        rule.onNode(hasText("Low") and hasAnyAncestor(hasTestTag(SettingsTags.SENSITIVITY))).assertIsNotSelected()
    }

    @Test
    fun choosingChargingOnlyUpdatesTheListeningMode() {
        show()
        tap(SettingsTags.LISTENING_MODE)
        // All four modes are offered, with what each one means.
        listOf("Always", "Screen on or charging", "Charging only", "Off").forEach { inDialog(it).assertIsDisplayed() }
        inDialog("Only while charging").assertIsDisplayed()
        inDialog("Charging only").performClick()
        assertEquals(ListeningMode.CHARGING_ONLY, prefs.listeningMode)
        assertEquals(1, updates)
        // The dialog closes and the row shows the new value.
        rule.onNodeWithText("Cancel").assertDoesNotExist()
        rule.onNodeWithTag(SettingsTags.LISTENING_MODE).assert(hasText("Charging only", substring = true))
    }

    @Test
    fun dismissingTheModeDialogChangesNothing() {
        show()
        tap(SettingsTags.LISTENING_MODE)
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(0, updates)
        assertEquals(ListeningMode.ALWAYS, prefs.listeningMode)
    }

    @Test
    fun sensitivitySegmentsAreARadioGroupThatUpdates() {
        show()
        val high = rule.onNode(hasText("High") and hasAnyAncestor(hasTestTag(SettingsTags.SENSITIVITY)))
        high.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)).performScrollTo().performClick()
        assertEquals(SensitivityPref.HIGH, prefs.sensitivity)
        high.assertIsSelected()
    }

    @Test
    fun testWakeWordButtonCallsBack() {
        show()
        tap(SettingsTags.TEST_WAKE)
        assertEquals(listOf("testWake"), calls)
    }

    // --- language -------------------------------------------------------------------------------------

    @Test
    fun turningDetectionOffFixesTheLanguageAndTheMainLanguageIsChosen() {
        show()
        rule.onNodeWithTag(SettingsTags.LANGUAGE_AUTO).assertIsOn()
        tap(SettingsTags.LANGUAGE_AUTO)
        assertEquals(LanguageMode.FIXED, prefs.languageMode)
        rule.onNodeWithTag(SettingsTags.LANGUAGE_AUTO).assertIsOff()
        rule.onNodeWithText("Cardo listens for this language only.").assertIsDisplayed()
        tapText("Español")
        assertEquals(Lang.ES, prefs.primaryLang)
        rule.onNodeWithText("Español").assertIsSelected()
    }

    // --- voice ----------------------------------------------------------------------------------------

    @Test
    fun voicePickerOffersDefaultAndEveryVoiceOfThatLanguage() {
        show()
        rule.onNodeWithTag("settings_voice_es").assert(hasText("Default", substring = true))
        tap("settings_voice_es")
        inDialog("Spanish voice").assertExists()
        ScreenSamples.voices.getValue("es").forEach { inDialog(it.label).assertIsDisplayed() }
        inDialog("Español (México), voz 1").performClick()
        assertEquals("es-mx-1", prefs.voiceEs)
        assertNull(prefs.voiceEn)
        rule.onNodeWithTag("settings_voice_es").assert(hasText("Español (México), voz 1", substring = true))
        // Back to the default voice.
        tap("settings_voice_es")
        inDialog("Default").performClick()
        assertNull(prefs.voiceEs)
    }

    @Test
    fun languageWithoutVoicesHasNoVoiceRow() {
        prefs = CardoPrefs()
        rule.setContent {
            CardoTheme(darkTheme = false) {
                SettingsScreen(prefs, mapOf("en" to ScreenSamples.voices.getValue("en")), emptyList(), emptyMap(), { }, { }, { }, { }, { }, { })
            }
        }
        rule.onNodeWithTag("settings_voice_en").assertExists()
        rule.onNodeWithTag("settings_voice_es").assertDoesNotExist()
    }

    @Test
    fun speechRateIsCommittedWhenTheThumbIsReleased() {
        show()
        rule.onNodeWithTag(SettingsTags.SPEECH_RATE).performScrollTo()
        rule.onNodeWithText("1.0×").assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.SPEECH_RATE).performSemanticsAction(SemanticsActions.SetProgress) { it(1.2f) }
        assertEquals(1.2f, prefs.speechRate, 0.001f)
        rule.onNodeWithText("1.2×").assertIsDisplayed()
    }

    @Test
    fun voiceFeedbackChoices() {
        show()
        listOf("Always" to VoiceFeedback.ALWAYS, "Never" to VoiceFeedback.NEVER, "Automatic" to VoiceFeedback.AUTOMATIC).forEach { (label, expected) ->
            rule.onNode(hasText(label) and hasAnyAncestor(hasTestTag(SettingsTags.FEEDBACK))).performScrollTo().performClick()
            assertEquals(expected, prefs.voiceFeedback)
        }
    }

    // --- lock screen ----------------------------------------------------------------------------------

    @Test
    fun everyLockGroupHasAllowConfirmUnlockAndDefaultsAreSelected() {
        show()
        val defaults = mapOf(
            LockGroup.CALLS to "Allow", LockGroup.MESSAGES to "Unlock", LockGroup.CALENDAR to "Unlock",
            LockGroup.REMINDERS_NOTES to "Allow", LockGroup.APPS to "Unlock",
        )
        LockGroup.entries.forEach { group ->
            val tag = "settings_lock_${group.name.lowercase()}"
            listOf("Allow", "Confirm", "Unlock").forEach { label ->
                val node = rule.onNode(hasText(label) and hasAnyAncestor(hasTestTag(tag))).performScrollTo()
                if (label == defaults.getValue(group)) node.assertIsSelected() else node.assertIsNotSelected()
            }
        }
    }

    @Test
    fun changingOneLockRuleLeavesTheOthersAlone() {
        show()
        rule.onNode(hasText("Confirm") and hasAnyAncestor(hasTestTag("settings_lock_messages"))).performScrollTo().performClick()
        assertEquals(LockRule.CONFIRM, prefs.lockRules[LockGroup.MESSAGES])
        assertEquals(LockRule.ALLOW, prefs.lockRules[LockGroup.CALLS])
        assertEquals(LockRule.UNLOCK, prefs.lockRules[LockGroup.APPS])
        assertEquals(LockGroup.entries.size, prefs.lockRules.size)
    }

    // --- messages and calendar ------------------------------------------------------------------------

    @Test
    fun withoutNotificationAccessTheTileGrantsAndReadingIsDisabled() {
        show(permissions = emptyMap())
        rule.onNodeWithTag("settings_notification_access").performScrollTo().assert(hasText("Not allowed", substring = true))
        rule.onNodeWithTag(SettingsTags.READ_MESSAGES).performScrollTo().assertIsNotEnabled()
        rule.onNodeWithText("Allow notification access first").assertIsDisplayed()
        tap("settings_notification_access")
        assertEquals(listOf("grant:NOTIFICATION_ACCESS"), calls)
    }

    @Test
    fun withNotificationAccessReadingMessagesCanBeTurnedOn() {
        show()
        rule.onNodeWithTag("settings_notification_access").performScrollTo().assert(hasText("Allowed", substring = true))
        rule.onNodeWithTag(SettingsTags.READ_MESSAGES).assertIsEnabled().assertIsOff()
        tap(SettingsTags.READ_MESSAGES)
        assertTrue(prefs.readMessages)
        rule.onNodeWithTag(SettingsTags.READ_MESSAGES).assertIsOn()
        // Granting does not call back once granted.
        assertTrue(calls.isEmpty())
    }

    @Test
    fun calendarPickerListsTheCalendarsAndStoresTheChoice() {
        show()
        rule.onNodeWithTag(SettingsTags.CALENDAR).performScrollTo().assert(hasText("Choose a calendar", substring = true))
        tap(SettingsTags.CALENDAR)
        ScreenSamples.calendars.forEach { inDialog(it.label).assertIsDisplayed() }
        inDialog("Work").performClick()
        assertEquals(2L, prefs.calendarId)
        rule.onNodeWithTag(SettingsTags.CALENDAR).assert(hasText("Work", substring = true))
    }

    @Test
    fun calendarWithoutAccessAsksForIt() {
        show(permissions = emptyMap())
        tap("settings_calendar_access")
        assertEquals(listOf("grant:CALENDAR"), calls)
    }

    @Test
    fun noCalendarsIsSaidPlainly() {
        show(calendars = emptyList())
        rule.onNodeWithTag(SettingsTags.CALENDAR).performScrollTo().assertIsNotEnabled().assert(hasText("No calendars on this phone", substring = true))
    }

    // --- sounds, privacy, about -----------------------------------------------------------------------

    @Test
    fun soundsAndHapticsToggle() {
        show()
        rule.onNodeWithTag(SettingsTags.EARCONS).performScrollTo().assertIsOn()
        tap(SettingsTags.EARCONS)
        tap(SettingsTags.HAPTICS)
        assertEquals(false, prefs.earcons)
        assertEquals(false, prefs.haptics)
        assertEquals(true, prefs.copy().lowBatteryPause)
    }

    @Test
    fun privacyDefaultsAndToggles() {
        show()
        rule.onNodeWithTag(SettingsTags.HISTORY).performScrollTo().assertIsOff()
        rule.onNodeWithTag(SettingsTags.LOW_BATTERY).performScrollTo().assertIsOn()
        tap(SettingsTags.HISTORY)
        tap(SettingsTags.LOW_BATTERY)
        assertTrue(prefs.historyEnabled)
        assertEquals(false, prefs.lowBatteryPause)
        rule.onNodeWithText("No internet permission").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun privacyBadgeTileOpensThePrivacyScreen() {
        show()
        tap(SettingsTags.PRIVACY_DETAILS)
        assertEquals(listOf("open:privacy"), calls)
    }

    @Test
    fun clearingDataNeedsConfirmation() {
        show()
        tap(SettingsTags.CLEAR_DATA)
        rule.onNodeWithText("Clear all data?").assertIsDisplayed()
        assertTrue(calls.isEmpty())
        rule.onNodeWithText("Cancel").performClick()
        assertTrue("cancelling must not clear", calls.isEmpty())
        rule.onNodeWithText("Clear all data?").assertDoesNotExist()
        tap(SettingsTags.CLEAR_DATA)
        rule.onNodeWithText("Clear data").performClick()
        assertEquals(listOf("clear"), calls)
        rule.onNodeWithText("Clear all data?").assertDoesNotExist()
    }

    @Test
    fun aboutAndLicensesOpenTheirScreens() {
        show()
        tap(SettingsTags.ABOUT)
        tap(SettingsTags.LICENSES)
        assertEquals(listOf("open:about", "open:licenses"), calls)
    }

    @Test
    fun backButtonIsLabelledAndCallsBack() {
        show()
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun quickSuccessiveChangesAreAppliedToTheLatestSettings() {
        show()
        tap(SettingsTags.EARCONS)
        tap(SettingsTags.HAPTICS)
        tap(SettingsTags.HISTORY)
        assertEquals(3, updates)
        assertEquals(false, prefs.earcons)
        assertEquals(false, prefs.haptics)
        assertEquals(true, prefs.historyEnabled)
    }

    // --- Spanish and large text -----------------------------------------------------------------------

    @Test
    @Config(qualifiers = HOME_ES)
    fun everyChoiceIsLocalizedInSpanish() {
        show()
        rule.onNodeWithText("Ajustes").assertIsDisplayed()
        rule.onNodeWithTag(SettingsTags.LISTENING_MODE).assert(hasText("Siempre", substring = true))
        tap(SettingsTags.LISTENING_MODE)
        listOf("Siempre", "Pantalla encendida o cargando", "Solo cargando", "Desactivado").forEach { inDialog(it).assertIsDisplayed() }
        inDialog("Solo cargando").performClick()
        assertEquals(ListeningMode.CHARGING_ONLY, prefs.listeningMode)
        rule.onNode(hasText("Desbloquear") and hasAnyAncestor(hasTestTag("settings_lock_apps"))).performScrollTo().assertIsSelected()
        rule.onNodeWithTag(SettingsTags.SPEECH_RATE).performScrollTo()
        rule.onNodeWithText("1,0×").assertExists()
    }

    @Test
    @Config(qualifiers = HOME_ES, fontScale = 2f)
    fun spanishLockRulesStillWorkAtFontScale200() {
        show()
        // Too wide to sit side by side: the options stack, and each is still a labelled, tappable radio.
        val confirm = rule.onNode(hasText("Confirmar") and hasAnyAncestor(hasTestTag("settings_lock_calls"))).performScrollTo()
        confirm.assertIsDisplayed().performClick()
        assertEquals(LockRule.CONFIRM, prefs.lockRules[LockGroup.CALLS])
        rule.onNode(hasText("Desbloquear") and hasAnyAncestor(hasTestTag("settings_lock_calls"))).performScrollTo().assertIsDisplayed()
    }
}
