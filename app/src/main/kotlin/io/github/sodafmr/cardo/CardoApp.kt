package io.github.sodafmr.cardo

import android.app.Application
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.UserManager
import androidx.core.content.ContextCompat
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.ActionSettings
import io.github.sodafmr.cardo.actions.AndroidPermissionGate
import io.github.sodafmr.cardo.actions.CardoActions
import io.github.sodafmr.cardo.actions.clock.ClockCore
import io.github.sodafmr.cardo.actions.clock.PhoneClock
import io.github.sodafmr.cardo.actions.clock.RingingLook
import io.github.sodafmr.cardo.actions.messages.MessageStore
import io.github.sodafmr.cardo.actions.online.OnlineChoices
import io.github.sodafmr.cardo.ai.YourAi
import io.github.sodafmr.cardo.assistant.CarAudioLink
import io.github.sodafmr.cardo.assistant.CardoSession
import io.github.sodafmr.cardo.assistant.CardoVoiceInteractionService
import io.github.sodafmr.cardo.assistant.Conversation
import io.github.sodafmr.cardo.assistant.Earcons
import io.github.sodafmr.cardo.assistant.LockPolicyExecutor
import io.github.sodafmr.cardo.assistant.SessionLauncher
import io.github.sodafmr.cardo.assistant.VoiceEngine
import io.github.sodafmr.cardo.assistant.Voiceprint
import io.github.sodafmr.cardo.assistant.WakeListener
import io.github.sodafmr.cardo.assistant.loadUnderstanding
import io.github.sodafmr.cardo.brain.schema.ActionExecutor
import io.github.sodafmr.cardo.creations.CreationLibrary
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.net.OnlineServices
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.settings.SettingsRepository
import io.github.sodafmr.cardo.settings.cleanPlace
import io.github.sodafmr.cardo.settings.wantsGoogleVoice
import io.github.sodafmr.cardo.ui.clock.RingingBloom
import io.github.sodafmr.cardo.voice.VoiceChoice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The one of everything: the settings, the user's decision about the internet, and the actions with their stores.
 * The process can start before the first unlock, to ring an alarm. Until then only the alarms and the ringing screen
 * are touched: the settings, the notes and the reminders are in storage that opens with the unlock.
 */
class CardoApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings by lazy { SettingsRepository(this) }
    val choices by lazy { OnlineChoices(this) }
    val permissions by lazy { AndroidPermissionGate(this) }
    val online: OnlineServices by lazy { createOnlineServices(choices, versionName) }

    /** The small apps the user keeps in Cardo; null in Cardo Offline. */
    val creations: CreationLibrary? by lazy { createCreationLibrary(this) }

    /** The user's own AI; null in the app that cannot go online. */
    val yourAi: YourAi? by lazy { createYourAi(this) }

    private val loaded = MutableStateFlow<CardoPrefs?>(null)

    /** The settings as they are stored; null until they have been read, which is never before the first unlock. */
    val prefs: StateFlow<CardoPrefs?> = loaded.asStateFlow()

    /** The service Android runs while Cardo is the phone's assistant; null when it is not. */
    @Volatile var assistant: CardoVoiceInteractionService? = null

    val launcher by lazy { SessionLauncher(this) }
    val car by lazy { CarAudioLink(this) }
    val earcons by lazy { Earcons(this) }
    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }

    val actions by lazy {
        CardoActions(
            ActionEnv(this, PhoneClock, { current.lang }, launcher, permissions, StoredSettings(), { conversation.letGoOfTheSound() }, keyguard::isKeyguardLocked),
            online,
            choices,
        )
    }

    /** The way from a spoken or typed command to [actions], which applies the rules of a locked phone. */
    val executor: ActionExecutor by lazy { LockPolicyExecutor(actions, keyguard::isKeyguardLocked, { current.lockRules }, actions::callee) }

    val engine by lazy { VoiceEngine(this, scope) { VoiceChoice(current.speaker, current.wantsGoogleVoice(online.availableModes)) } }
    val understanding by lazy { loadUnderstanding(this) }
    val conversation by lazy { Conversation(this, engine) }

    /** Learns, stores and checks the owner's voice. */
    val voiceprint by lazy { Voiceprint(this, engine) }

    /** Waits for the wake phrase while Cardo is the phone's assistant. */
    val listener by lazy { WakeListener(this, engine, voiceprint) }

    val versionName: String get() = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

    private val current: CardoPrefs get() = loaded.value ?: CardoPrefs()

    override fun onCreate() {
        super.onCreate()
        // The box of the creations is another process, which has nothing to ring, to read or to listen to.
        if (getProcessName() != packageName) return
        RingingLook.typeface = resources.getFont(R.font.plus_jakarta_sans)
        RingingLook.bloom = { context -> RingingBloom(context) }
        scope.launch { ClockCore.get(this@CardoApp).restore() }
        MessageStore.allowed = { current.messageApps }
        MessageStore.followed = { yourAi?.follows.orEmpty() }
        if (getSystemService(UserManager::class.java).isUserUnlocked) {
            read()
        } else {
            val unlocked = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    unregisterReceiver(this)
                    read()
                }
            }
            ContextCompat.registerReceiver(this, unlocked, IntentFilter(Intent.ACTION_USER_UNLOCKED), ContextCompat.RECEIVER_NOT_EXPORTED)
        }
    }

    private fun read() {
        scope.launch { settings.prefs.collect { loaded.value = it } }
    }

    /** Loads the models in the background, so that they are ready when Cardo is called. */
    fun warmUp() {
        scope.launch { understanding }
        scope.launch { earcons }
        listener.start()
    }

    /** Shows the panel over whatever is in front. With [started] there is already a conversation to show; without it, this starts one. */
    fun showPanel(started: Boolean) {
        assistant?.showSession(Bundle().apply { putBoolean(CardoSession.STARTED, started) }, 0)
    }

    /** Android needs memory for others: only the voice that speaks goes, because it comes back while Cardo thinks. */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (getProcessName() == packageName && level == TRIM_MEMORY_BACKGROUND) engine.voice.value?.speech?.unload()
    }

    /** What may leave the phone from now on. The hosts are the ones the user was told about with this [mode]. */
    fun decide(mode: NetMode) = choices.decide(mode, online.hosts + if (mode == NetMode.YOUR_AI) yourAi?.hosts.orEmpty() else emptySet())

    /** Changes the settings. What reads them next already sees the change, before it is on disk. */
    fun update(transform: (CardoPrefs) -> CardoPrefs) {
        loaded.value?.let { loaded.value = transform(it) }
        scope.launch { settings.update(transform) }
    }

    /** "Clear Cardo's data": every note, every reminder and the messages in memory. Alarms, timers and the settings stay. */
    suspend fun clearData() {
        MessageStore.clear()
        for (note in actions.notes.observe().first()) actions.notes.delete(note.id)
        for (reminder in actions.reminders.observe(this).first()) actions.reminders.delete(reminder.id)
    }

    private inner class StoredSettings : ActionSettings {
        override val calendarId get() = current.calendarId
        override val searchEngine get() = current.searchEngine
        override val sendWithoutConfirming get() = current.sendWithoutConfirming
        override val homeAddress get() = current.homeAddress
        override val workAddress get() = current.workAddress
        override val homeCity get() = current.homeCity
        override val musicApp get() = current.musicApp

        override fun rememberHomeCity(name: String) = update { it.copy(homeCity = cleanPlace(name)) }

        override fun rememberMusicApp(packageName: String) = update { it.copy(musicApp = packageName) }
    }
}
