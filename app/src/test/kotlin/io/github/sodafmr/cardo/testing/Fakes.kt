package io.github.sodafmr.cardo.testing

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.ui.home.HomeCallbacks
import io.github.sodafmr.cardo.ui.onboarding.OnboardingCallbacks
import io.github.sodafmr.cardo.ui.settings.SettingsCallbacks
import io.github.sodafmr.cardo.ui.voice.OwnerVoice
import io.github.sodafmr.cardo.ui.voice.PhraseResult
import io.github.sodafmr.cardo.voice.Speaker
import kotlinx.coroutines.flow.MutableStateFlow

/** Hosts that write down what each screen asked for, in order. */
internal class RecordingOnboarding : OnboardingCallbacks {
    val calls = mutableListOf<String>()
    override fun next() { calls += "next" }
    override fun back() { calls += "back" }
    override fun chooseLanguage(lang: Lang) { calls += "language $lang" }
    override fun chooseMode(mode: NetMode) { calls += "mode $mode" }
    override fun requestMicrophone() { calls += "microphone" }
    override fun openAssistantSettings() { calls += "assistant" }
    override fun openBatterySettings() { calls += "battery" }
    override fun grant(permission: CardoPermission) { calls += "grant $permission" }
    override fun finish() { calls += "finish" }
}

internal class RecordingHome : HomeCallbacks {
    val calls = mutableListOf<String>()
    override fun setListening(on: Boolean) { calls += "listening $on" }
    override fun allowMicrophone() { calls += "microphone" }
    override fun talk() { calls += "talk" }
    override fun openClock() { calls += "clock" }
    override fun openReminders() { calls += "reminders" }
    override fun openNotes() { calls += "notes" }
    override fun openCreations() { calls += "creations" }
    override fun openSettings() { calls += "settings" }
    override fun openPrivacy() { calls += "privacy" }
    override fun fixAssistant() { calls += "assistant" }
}

/** Applies every change to [prefs], as the real host does, and writes down the rest. */
internal class RecordingSettings(var prefs: CardoPrefs = CardoPrefs()) : SettingsCallbacks {
    val calls = mutableListOf<String>()
    override fun update(transform: (CardoPrefs) -> CardoPrefs) { prefs = transform(prefs) }
    override fun chooseMode(mode: NetMode) { calls += "mode $mode" }
    override fun chooseSpeaker(speaker: Speaker, sample: String) { calls += "speaker $speaker: $sample" }
    override fun grant(permission: CardoPermission) { calls += "grant $permission" }
    override fun chooseCarButton() { calls += "car button" }
    override fun deleteVoice() { calls += "delete voice" }
    override fun clearData() { calls += "clear" }
    override fun open(route: String) { calls += "open $route" }
}

/** A voice engine that answers each phrase with the next of [answers], then accepts everything. */
internal class FakeOwnerVoice(vararg answers: PhraseResult, private val saves: Boolean = true) : OwnerVoice {
    private val waiting = ArrayDeque(answers.toList())
    val heard = mutableListOf<String>()
    var discarded = 0
    override val enrolled = MutableStateFlow(false)

    override suspend fun listen(phrase: String, lang: Lang, onLevel: (Float) -> Unit): PhraseResult {
        heard += phrase
        onLevel(0.6f)
        return waiting.removeFirstOrNull() ?: PhraseResult.ACCEPTED
    }

    override suspend fun save(lang: Lang): Boolean = saves.also { if (it) enrolled.value = true }

    override fun discard() { discarded++ }

    override suspend fun delete() { enrolled.value = false }
}
