package io.github.sodafmr.cardo.settings

import io.github.sodafmr.cardo.actions.SearchEngine
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.TemperatureUnit
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.voice.Speaker

enum class ListeningMode { ALWAYS, SCREEN_ON_OR_CHARGING, CHARGING_ONLY, OFF }

enum class SensitivityPref { LOW, NORMAL, HIGH }

enum class VoiceFeedback { AUTOMATIC, ALWAYS, NEVER }

enum class LockRule { ALLOW, CONFIRM, UNLOCK }

/** What the user decides for a locked phone: calling a contact, and writing down something new. The rest is not up for choice. */
enum class LockGroup { CALLS, CALENDAR, REMINDERS_NOTES }

val DefaultLockRules: Map<LockGroup, LockRule> = mapOf(
    LockGroup.CALLS to LockRule.ALLOW,
    LockGroup.CALENDAR to LockRule.UNLOCK,
    LockGroup.REMINDERS_NOTES to LockRule.ALLOW,
)

/**
 * @param lang the one language Cardo listens, speaks and shows its screens in. English until the user picks.
 * @param onboardingStep the name of the setup step to come back to, while setup is not finished.
 * @param bareWakeWord also wake on "Cardo" alone, without "Hey" or "Oye".
 * @param onlyMyVoice answer the wake phrase only when the enrolled voice says it.
 * @param speaker whose voice Cardo speaks with, in both languages.
 * @param googleVoice speak with the voice of Google's app where there is one; null is what each app does by itself.
 * @param messageApps the packages, besides the messengers Cardo knows, whose messages it may read.
 * @param sendWithoutConfirming send a dictated message without reading it back first.
 * @param temperatureUnit what the weather is told in; null is the one of the country of the phone.
 * @param musicApp the package of the app that plays music when none is named.
 */
data class CardoPrefs(
    val lang: Lang = Lang.EN,
    val onboardingDone: Boolean = false,
    val onboardingStep: String? = null,
    val listeningMode: ListeningMode = ListeningMode.ALWAYS,
    val sensitivity: SensitivityPref = SensitivityPref.NORMAL,
    val bareWakeWord: Boolean = false,
    val onlyMyVoice: Boolean = true,
    val speaker: Speaker = Speaker.WOMAN,
    val googleVoice: Boolean? = null,
    val speechRate: Float = 1.0f,
    val voiceFeedback: VoiceFeedback = VoiceFeedback.AUTOMATIC,
    val lockRules: Map<LockGroup, LockRule> = DefaultLockRules,
    val earcons: Boolean = true,
    val haptics: Boolean = true,
    val messageApps: Set<String> = emptySet(),
    val sendWithoutConfirming: Boolean = false,
    val calendarId: Long? = null,
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val temperatureUnit: TemperatureUnit? = null,
    val homeCity: String? = null,
    val homeAddress: String? = null,
    val workAddress: String? = null,
    val musicApp: String? = null,
    val historyEnabled: Boolean = false,
    val lowBatteryPause: Boolean = true,
)

/** Whether to speak with the voice of Google's app. Cardo Offline, which only has one of [modes], does it only when asked: that app has internet. */
fun CardoPrefs.wantsGoogleVoice(modes: Set<NetMode>): Boolean = lang == Lang.ES && (googleVoice ?: (modes.size > 1))

/** The longest place name or address Cardo keeps. */
const val MAX_PLACE_LENGTH = 120

/** A place typed by the user: one line with single spaces, at most [MAX_PLACE_LENGTH] characters; null when nothing is left. */
fun cleanPlace(raw: String): String? =
    raw.replace(Regex("[\\s\\p{Cntrl}]+"), " ").trim().take(MAX_PLACE_LENGTH).trim().ifEmpty { null }
