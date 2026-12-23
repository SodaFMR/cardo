package io.github.sodafmr.cardo.settings

import android.content.Context
import android.content.SharedPreferences
import io.github.sodafmr.cardo.actions.SearchEngine
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.TemperatureUnit
import io.github.sodafmr.cardo.system.CardoLog
import io.github.sodafmr.cardo.voice.Speaker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val FILE = "cardo_prefs"

private object Keys {
    const val LANG = "lang"
    const val ONBOARDING_DONE = "onboarding_done"
    const val ONBOARDING_STEP = "onboarding_step"
    const val LISTENING_MODE = "listening_mode"
    const val SENSITIVITY = "sensitivity"
    const val BARE_WAKE_WORD = "bare_wake_word"
    const val ONLY_MY_VOICE = "only_my_voice"
    const val SPEAKER = "speaker"
    const val GOOGLE_VOICE = "google_voice"
    const val SPEECH_RATE = "speech_rate"
    const val VOICE_FEEDBACK = "voice_feedback"
    const val EARCONS = "earcons"
    const val HAPTICS = "haptics"
    const val MESSAGE_APPS = "message_apps"
    const val SEND_WITHOUT_CONFIRMING = "send_without_confirming"
    const val CALENDAR_ID = "calendar_id"
    const val HISTORY_ENABLED = "history_enabled"
    const val LOW_BATTERY_PAUSE = "low_battery_pause"
    const val SEARCH_ENGINE = "search_engine"
    const val TEMPERATURE_UNIT = "temperature_unit"
    const val HOME_CITY = "home_city"
    const val HOME_ADDRESS = "home_address"
    const val WORK_ADDRESS = "work_address"
    const val MUSIC_APP = "music_app"

    /** One key per lock group, so a new group never invalidates stored rules. */
    fun lock(group: LockGroup) = "lock_${group.name}"
}

// A stored value of another type or with an unknown name counts as absent, so a damaged file gives the defaults.
private inline fun <reified E : Enum<E>> Map<String, *>.enumOrNull(key: String): E? =
    (this[key] as? String)?.let { name -> enumValues<E>().firstOrNull { it.name == name } }

private fun Map<String, *>.toCardoPrefs(): CardoPrefs {
    val d = CardoPrefs()
    return CardoPrefs(
        lang = enumOrNull<Lang>(Keys.LANG) ?: d.lang,
        onboardingDone = this[Keys.ONBOARDING_DONE] as? Boolean ?: d.onboardingDone,
        onboardingStep = this[Keys.ONBOARDING_STEP] as? String,
        listeningMode = enumOrNull<ListeningMode>(Keys.LISTENING_MODE) ?: d.listeningMode,
        sensitivity = enumOrNull<SensitivityPref>(Keys.SENSITIVITY) ?: d.sensitivity,
        bareWakeWord = this[Keys.BARE_WAKE_WORD] as? Boolean ?: d.bareWakeWord,
        onlyMyVoice = this[Keys.ONLY_MY_VOICE] as? Boolean ?: d.onlyMyVoice,
        speaker = enumOrNull<Speaker>(Keys.SPEAKER) ?: d.speaker,
        googleVoice = this[Keys.GOOGLE_VOICE] as? Boolean,
        speechRate = this[Keys.SPEECH_RATE] as? Float ?: d.speechRate,
        voiceFeedback = enumOrNull<VoiceFeedback>(Keys.VOICE_FEEDBACK) ?: d.voiceFeedback,
        lockRules = LockGroup.entries.associateWith { group ->
            enumOrNull<LockRule>(Keys.lock(group)) ?: d.lockRules.getValue(group)
        },
        earcons = this[Keys.EARCONS] as? Boolean ?: d.earcons,
        haptics = this[Keys.HAPTICS] as? Boolean ?: d.haptics,
        messageApps = (this[Keys.MESSAGE_APPS] as? Set<*>)?.filterIsInstance<String>()?.toSet() ?: d.messageApps,
        sendWithoutConfirming = this[Keys.SEND_WITHOUT_CONFIRMING] as? Boolean ?: d.sendWithoutConfirming,
        calendarId = this[Keys.CALENDAR_ID] as? Long,
        historyEnabled = this[Keys.HISTORY_ENABLED] as? Boolean ?: d.historyEnabled,
        lowBatteryPause = this[Keys.LOW_BATTERY_PAUSE] as? Boolean ?: d.lowBatteryPause,
        searchEngine = enumOrNull<SearchEngine>(Keys.SEARCH_ENGINE) ?: d.searchEngine,
        temperatureUnit = enumOrNull<TemperatureUnit>(Keys.TEMPERATURE_UNIT),
        homeCity = this[Keys.HOME_CITY] as? String,
        homeAddress = this[Keys.HOME_ADDRESS] as? String,
        workAddress = this[Keys.WORK_ADDRESS] as? String,
        musicApp = this[Keys.MUSIC_APP] as? String,
    )
}

// Storing null under a text key removes it.
private fun SharedPreferences.Editor.write(p: CardoPrefs) {
    putString(Keys.LANG, p.lang.name)
    putBoolean(Keys.ONBOARDING_DONE, p.onboardingDone)
    putString(Keys.ONBOARDING_STEP, p.onboardingStep)
    putString(Keys.LISTENING_MODE, p.listeningMode.name)
    putString(Keys.SENSITIVITY, p.sensitivity.name)
    putBoolean(Keys.BARE_WAKE_WORD, p.bareWakeWord)
    putBoolean(Keys.ONLY_MY_VOICE, p.onlyMyVoice)
    putString(Keys.SPEAKER, p.speaker.name)
    p.googleVoice?.let { putBoolean(Keys.GOOGLE_VOICE, it) } ?: remove(Keys.GOOGLE_VOICE)
    putFloat(Keys.SPEECH_RATE, p.speechRate)
    putString(Keys.VOICE_FEEDBACK, p.voiceFeedback.name)
    for (group in LockGroup.entries) {
        putString(Keys.lock(group), (p.lockRules[group] ?: DefaultLockRules.getValue(group)).name)
    }
    putBoolean(Keys.EARCONS, p.earcons)
    putBoolean(Keys.HAPTICS, p.haptics)
    putStringSet(Keys.MESSAGE_APPS, p.messageApps)
    putBoolean(Keys.SEND_WITHOUT_CONFIRMING, p.sendWithoutConfirming)
    p.calendarId?.let { putLong(Keys.CALENDAR_ID, it) } ?: remove(Keys.CALENDAR_ID)
    putBoolean(Keys.HISTORY_ENABLED, p.historyEnabled)
    putBoolean(Keys.LOW_BATTERY_PAUSE, p.lowBatteryPause)
    putString(Keys.SEARCH_ENGINE, p.searchEngine.name)
    putString(Keys.TEMPERATURE_UNIT, p.temperatureUnit?.name)
    putString(Keys.HOME_CITY, p.homeCity)
    putString(Keys.HOME_ADDRESS, p.homeAddress)
    putString(Keys.WORK_ADDRESS, p.workAddress)
    putString(Keys.MUSIC_APP, p.musicApp)
}

/**
 * The settings, in the app's private preferences file. Reading and writing happen off the main thread.
 * The app keeps one of these, so every change goes through it and reaches whoever is reading.
 */
class SettingsRepository internal constructor(private val store: SharedPreferences) {
    constructor(context: Context) : this(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    private val writing = Mutex()
    private val written = MutableStateFlow(0)

    /** What is stored now, and again after every change. */
    val prefs: Flow<CardoPrefs> = written.map { store.all.toCardoPrefs() }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /** Changes are applied one after another, each on what the one before left. */
    suspend fun update(transform: (CardoPrefs) -> CardoPrefs) = withContext(Dispatchers.IO) {
        writing.withLock {
            val editor = store.edit()
            editor.write(transform(store.all.toCardoPrefs()))
            // The change already holds in memory and goes to disk with the next one that is written.
            if (!editor.commit()) CardoLog.event(CardoLog.Event.SETTINGS_FAILED)
            written.update { it + 1 }
        }
    }

    companion object {
        /**
         * For a process that is not the main one. Android keeps the settings it has read once in each process, and only
         * looks at the file again when it is asked in this way.
         */
        @Suppress("DEPRECATION")
        fun readAgain(context: Context) = SettingsRepository(context.applicationContext.getSharedPreferences(FILE, Context.MODE_MULTI_PROCESS))
    }
}
