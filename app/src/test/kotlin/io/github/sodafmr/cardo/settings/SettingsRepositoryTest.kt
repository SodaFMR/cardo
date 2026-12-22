package io.github.sodafmr.cardo.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.actions.SearchEngine
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.TemperatureUnit
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsRepositoryTest {
    private val store: SharedPreferences =
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("cardo_prefs_test", Context.MODE_PRIVATE)
    private val repo = SettingsRepository(store)

    private fun read() = runBlocking { repo.prefs.first() }

    @Test
    fun defaultsMatchGlobalConstraints() {
        val p = read()
        assertEquals(false, p.onboardingDone)
        assertEquals(ListeningMode.ALWAYS, p.listeningMode)
        assertEquals(SensitivityPref.NORMAL, p.sensitivity)
        assertEquals(Lang.EN, p.lang)
        assertNull(p.onboardingStep)
        assertEquals(false, p.bareWakeWord)
        assertEquals(true, p.onlyMyVoice)
        assertNull(p.voiceEn)
        assertNull(p.voiceEs)
        assertEquals(1.0f, p.speechRate, 0f)
        assertEquals(VoiceFeedback.AUTOMATIC, p.voiceFeedback)
        assertEquals(true, p.earcons)
        assertEquals(true, p.haptics)
        assertEquals(false, p.readMessages)
        assertNull(p.calendarId)
        assertEquals(false, p.historyEnabled)
        assertEquals(true, p.lowBatteryPause)
        assertEquals(SearchEngine.DUCKDUCKGO, p.searchEngine)
        assertEquals(false, p.sendWithoutConfirming)
        assertNull(p.temperatureUnit)
        assertNull(p.homeCity)
        assertNull(p.homeAddress)
        assertNull(p.workAddress)
        assertNull(p.musicApp)
        assertEquals(
            mapOf(
                LockGroup.CALLS to LockRule.ALLOW,
                LockGroup.MESSAGES to LockRule.UNLOCK,
                LockGroup.CALENDAR to LockRule.UNLOCK,
                LockGroup.REMINDERS_NOTES to LockRule.ALLOW,
                LockGroup.APPS to LockRule.UNLOCK,
            ),
            p.lockRules,
        )
    }

    @Test
    fun theVoiceIsTheOneOfTheChosenLanguage() {
        val p = CardoPrefs(voiceEn = "en-1", voiceEs = "es-1")
        assertEquals("en-1", p.voice)
        assertEquals("es-1", p.copy(lang = Lang.ES).voice)
    }

    @Test
    fun aPlaceIsKeptAsOneCleanLine() {
        assertEquals("A Coruña", cleanPlace("  A   Coruña \n"))
        assertEquals("Calle Mayor 2, Madrid", cleanPlace("Calle Mayor 2,\tMadrid"))
        assertNull(cleanPlace("   "))
        assertNull(cleanPlace("\u0000\u0007"))
        assertEquals(MAX_PLACE_LENGTH, cleanPlace("a".repeat(500))!!.length)
    }

    @Test
    fun updateRoundTripsEveryField() {
        val changed = CardoPrefs(
            onboardingDone = true,
            listeningMode = ListeningMode.CHARGING_ONLY,
            sensitivity = SensitivityPref.HIGH,
            lang = Lang.ES,
            onboardingStep = "WAKE",
            bareWakeWord = true,
            onlyMyVoice = false,
            voiceEn = "en-us-x-tpd-local",
            voiceEs = "es-es-x-eed-local",
            speechRate = 1.25f,
            voiceFeedback = VoiceFeedback.NEVER,
            lockRules = mapOf(
                LockGroup.CALLS to LockRule.UNLOCK,
                LockGroup.MESSAGES to LockRule.CONFIRM,
                LockGroup.CALENDAR to LockRule.ALLOW,
                LockGroup.REMINDERS_NOTES to LockRule.CONFIRM,
                LockGroup.APPS to LockRule.ALLOW,
            ),
            earcons = false,
            haptics = false,
            readMessages = true,
            calendarId = 4_000_000_001L,
            historyEnabled = true,
            lowBatteryPause = false,
            sendWithoutConfirming = true,
            searchEngine = SearchEngine.STARTPAGE,
            temperatureUnit = TemperatureUnit.FAHRENHEIT,
            homeCity = "A Coruña",
            homeAddress = "Rúa Real 1, A Coruña",
            workAddress = "Calle Mayor 2, Madrid",
            musicApp = "org.example.player",
        )
        runBlocking { repo.update { changed } }
        assertEquals(changed, read())
    }

    @Test
    fun everyEnumValueSurvivesARoundTrip() {
        for (m in ListeningMode.entries) {
            runBlocking { repo.update { it.copy(listeningMode = m) } }
            assertEquals(m, read().listeningMode)
        }
        for (s in SensitivityPref.entries) {
            runBlocking { repo.update { it.copy(sensitivity = s) } }
            assertEquals(s, read().sensitivity)
        }
        for (l in Lang.entries) {
            runBlocking { repo.update { it.copy(lang = l) } }
            assertEquals(l, read().lang)
        }
        for (e in SearchEngine.entries) {
            runBlocking { repo.update { it.copy(searchEngine = e) } }
            assertEquals(e, read().searchEngine)
        }
        for (u in TemperatureUnit.entries) {
            runBlocking { repo.update { it.copy(temperatureUnit = u) } }
            assertEquals(u, read().temperatureUnit)
        }
        for (f in VoiceFeedback.entries) {
            runBlocking { repo.update { it.copy(voiceFeedback = f) } }
            assertEquals(f, read().voiceFeedback)
        }
        for (g in LockGroup.entries) for (r in LockRule.entries) {
            runBlocking { repo.update { it.copy(lockRules = it.lockRules + (g to r)) } }
            assertEquals(r, read().lockRules.getValue(g))
        }
    }

    @Test
    fun nullableFieldsRoundTripNullAfterBeingSet() {
        runBlocking { repo.update { it.copy(voiceEn = "a", voiceEs = "b", calendarId = 7L, onboardingStep = "MODE", homeCity = "Vigo", homeAddress = "x", workAddress = "y", musicApp = "z") } }
        runBlocking { repo.update { CardoPrefs() } }
        val p = read()
        assertNull(p.onboardingStep)
        assertNull(p.homeCity)
        assertNull(p.homeAddress)
        assertNull(p.workAddress)
        assertNull(p.musicApp)
        assertNull(p.voiceEn)
        assertNull(p.voiceEs)
        assertNull(p.calendarId)
    }

    @Test
    fun updatePersistsAcrossRepositoryInstancesOnTheSameStore() {
        runBlocking { repo.update { it.copy(onboardingDone = true, speechRate = 0.8f) } }
        val again = runBlocking { SettingsRepository(store).prefs.first() }
        assertEquals(true, again.onboardingDone)
        assertEquals(0.8f, again.speechRate, 0f)
    }

    @Test
    fun unknownStoredValuesFallBackToDefaults() {
        store.edit()
            .putString("listening_mode", "SOMETIMES")
            .putString("sensitivity", "EXTREME")
            .putString("lang", "FR")
            .putString("search_engine", "ALTAVISTA")
            .putString("voice_feedback", "LOUD")
            .putString("temperature_unit", "KELVIN")
            .putString("lock_CALLS", "MAYBE")
            .putString("lock_MESSAGES", "CONFIRM")
            .putString("lock_TELEPORT", "ALLOW")
            .commit()
        val p = read()
        val d = CardoPrefs()
        assertEquals(d.listeningMode, p.listeningMode)
        assertEquals(d.sensitivity, p.sensitivity)
        assertEquals(d.lang, p.lang)
        assertEquals(d.searchEngine, p.searchEngine)
        assertEquals(d.voiceFeedback, p.voiceFeedback)
        assertNull(p.temperatureUnit)
        assertEquals(LockRule.ALLOW, p.lockRules.getValue(LockGroup.CALLS))
        assertEquals(LockRule.CONFIRM, p.lockRules.getValue(LockGroup.MESSAGES))
        assertEquals(LockGroup.entries.toSet(), p.lockRules.keys)
    }

    @Test
    fun aValueOfAnotherTypeCountsAsAbsent() {
        store.edit()
            .putString("speech_rate", "fast")
            .putString("calendar_id", "7")
            .putInt("haptics", 1)
            .putBoolean("home_city", true)
            .commit()
        val p = read()
        val d = CardoPrefs()
        assertEquals(d.speechRate, p.speechRate, 0f)
        assertNull(p.calendarId)
        assertEquals(d.haptics, p.haptics)
        assertNull(p.homeCity)
    }

    @Test
    fun aChangeReachesWhoeverIsAlreadyReading() {
        val seen = CopyOnWriteArrayList<CardoPrefs>()
        runBlocking {
            val reading = launch(Dispatchers.Unconfined) { repo.prefs.take(2).toList(seen) }
            withTimeout(5_000) {
                while (seen.isEmpty()) delay(10)
                repo.update { it.copy(homeCity = "Vigo") }
                reading.join()
            }
        }
        assertEquals(listOf(null, "Vigo"), seen.map { it.homeCity })
    }
}
