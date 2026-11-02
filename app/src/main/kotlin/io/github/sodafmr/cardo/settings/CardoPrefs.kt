package io.github.sodafmr.cardo.settings

import io.github.sodafmr.cardo.brain.Lang
import java.util.Locale

enum class ListeningMode { ALWAYS, SCREEN_ON_OR_CHARGING, CHARGING_ONLY, OFF }

enum class SensitivityPref { LOW, NORMAL, HIGH }

enum class LanguageMode { AUTO, FIXED }

enum class VoiceFeedback { AUTOMATIC, ALWAYS, NEVER }

enum class LockRule { ALLOW, CONFIRM, UNLOCK }

enum class LockGroup { CALLS, MESSAGES, CALENDAR, REMINDERS_NOTES, APPS }

/** Spanish when the device language is Spanish, English otherwise. */
fun defaultPrimaryLang(locale: Locale): Lang = if (locale.language == "es") Lang.ES else Lang.EN

val DefaultLockRules: Map<LockGroup, LockRule> = mapOf(
    LockGroup.CALLS to LockRule.ALLOW,
    LockGroup.MESSAGES to LockRule.UNLOCK,
    LockGroup.CALENDAR to LockRule.UNLOCK,
    LockGroup.REMINDERS_NOTES to LockRule.ALLOW,
    LockGroup.APPS to LockRule.UNLOCK,
)

data class CardoPrefs(
    val onboardingDone: Boolean = false,
    val listeningMode: ListeningMode = ListeningMode.ALWAYS,
    val sensitivity: SensitivityPref = SensitivityPref.NORMAL,
    val languageMode: LanguageMode = LanguageMode.AUTO,
    val primaryLang: Lang = defaultPrimaryLang(Locale.getDefault()),
    val voiceEn: String? = null,
    val voiceEs: String? = null,
    val speechRate: Float = 1.0f,
    val voiceFeedback: VoiceFeedback = VoiceFeedback.AUTOMATIC,
    val lockRules: Map<LockGroup, LockRule> = DefaultLockRules,
    val earcons: Boolean = true,
    val haptics: Boolean = true,
    val readMessages: Boolean = false,
    val calendarId: Long? = null,
    val historyEnabled: Boolean = false,
    val lowBatteryPause: Boolean = true,
    val searchUrlPrefix: String = "https://duckduckgo.com/?q=",
)
