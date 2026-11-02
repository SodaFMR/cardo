package io.github.sodafmr.cardo.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.sodafmr.cardo.brain.Lang
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Single process-wide DataStore for the `cardo_prefs` file.
private val Context.cardoDataStore: DataStore<Preferences> by preferencesDataStore(name = "cardo_prefs")

private object Keys {
    val onboardingDone = booleanPreferencesKey("onboarding_done")
    val listeningMode = stringPreferencesKey("listening_mode")
    val sensitivity = stringPreferencesKey("sensitivity")
    val languageMode = stringPreferencesKey("language_mode")
    val primaryLang = stringPreferencesKey("primary_lang")
    val voiceEn = stringPreferencesKey("voice_en")
    val voiceEs = stringPreferencesKey("voice_es")
    val speechRate = floatPreferencesKey("speech_rate")
    val voiceFeedback = stringPreferencesKey("voice_feedback")
    val earcons = booleanPreferencesKey("earcons")
    val haptics = booleanPreferencesKey("haptics")
    val readMessages = booleanPreferencesKey("read_messages")
    val calendarId = longPreferencesKey("calendar_id")
    val historyEnabled = booleanPreferencesKey("history_enabled")
    val lowBatteryPause = booleanPreferencesKey("low_battery_pause")
    val searchUrlPrefix = stringPreferencesKey("search_url_prefix")

    /** One string key per lock group, so a new group never invalidates stored rules. */
    fun lock(group: LockGroup) = stringPreferencesKey("lock_${group.name}")
}

private inline fun <reified E : Enum<E>> Preferences.enumOrNull(key: Preferences.Key<String>): E? =
    this[key]?.let { name -> enumValues<E>().firstOrNull { it.name == name } }

private fun Preferences.toCardoPrefs(): CardoPrefs {
    val d = CardoPrefs()
    return CardoPrefs(
        onboardingDone = this[Keys.onboardingDone] ?: d.onboardingDone,
        listeningMode = enumOrNull<ListeningMode>(Keys.listeningMode) ?: d.listeningMode,
        sensitivity = enumOrNull<SensitivityPref>(Keys.sensitivity) ?: d.sensitivity,
        languageMode = enumOrNull<LanguageMode>(Keys.languageMode) ?: d.languageMode,
        primaryLang = enumOrNull<Lang>(Keys.primaryLang) ?: d.primaryLang,
        voiceEn = this[Keys.voiceEn],
        voiceEs = this[Keys.voiceEs],
        speechRate = this[Keys.speechRate] ?: d.speechRate,
        voiceFeedback = enumOrNull<VoiceFeedback>(Keys.voiceFeedback) ?: d.voiceFeedback,
        lockRules = LockGroup.entries.associateWith { group ->
            enumOrNull<LockRule>(Keys.lock(group)) ?: d.lockRules.getValue(group)
        },
        earcons = this[Keys.earcons] ?: d.earcons,
        haptics = this[Keys.haptics] ?: d.haptics,
        readMessages = this[Keys.readMessages] ?: d.readMessages,
        calendarId = this[Keys.calendarId],
        historyEnabled = this[Keys.historyEnabled] ?: d.historyEnabled,
        lowBatteryPause = this[Keys.lowBatteryPause] ?: d.lowBatteryPause,
        searchUrlPrefix = this[Keys.searchUrlPrefix] ?: d.searchUrlPrefix,
    )
}

private fun <T> MutablePreferences.setOrRemove(
    key: Preferences.Key<T>,
    value: T?,
) {
    if (value == null) remove(key) else this[key] = value
}

private fun MutablePreferences.write(p: CardoPrefs) {
    this[Keys.onboardingDone] = p.onboardingDone
    this[Keys.listeningMode] = p.listeningMode.name
    this[Keys.sensitivity] = p.sensitivity.name
    this[Keys.languageMode] = p.languageMode.name
    this[Keys.primaryLang] = p.primaryLang.name
    setOrRemove(Keys.voiceEn, p.voiceEn)
    setOrRemove(Keys.voiceEs, p.voiceEs)
    this[Keys.speechRate] = p.speechRate
    this[Keys.voiceFeedback] = p.voiceFeedback.name
    for (group in LockGroup.entries) {
        this[Keys.lock(group)] = (p.lockRules[group] ?: DefaultLockRules.getValue(group)).name
    }
    this[Keys.earcons] = p.earcons
    this[Keys.haptics] = p.haptics
    this[Keys.readMessages] = p.readMessages
    setOrRemove(Keys.calendarId, p.calendarId)
    this[Keys.historyEnabled] = p.historyEnabled
    this[Keys.lowBatteryPause] = p.lowBatteryPause
    this[Keys.searchUrlPrefix] = p.searchUrlPrefix
}

class SettingsRepository internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.cardoDataStore)

    val prefs: Flow<CardoPrefs> = store.data.map { it.toCardoPrefs() }

    suspend fun update(transform: (CardoPrefs) -> CardoPrefs) {
        store.edit { current -> current.write(transform(current.toCardoPrefs())) }
    }
}
