package io.github.sodafmr.cardo

import android.app.Application
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.UserManager
import androidx.core.content.ContextCompat
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.ActionSettings
import io.github.sodafmr.cardo.actions.AndroidPermissionGate
import io.github.sodafmr.cardo.actions.CardoActions
import io.github.sodafmr.cardo.actions.ContextLauncher
import io.github.sodafmr.cardo.actions.clock.ClockCore
import io.github.sodafmr.cardo.actions.clock.PhoneClock
import io.github.sodafmr.cardo.actions.clock.RingingLook
import io.github.sodafmr.cardo.actions.online.OnlineChoices
import io.github.sodafmr.cardo.assistant.Conversation
import io.github.sodafmr.cardo.assistant.LockPolicyExecutor
import io.github.sodafmr.cardo.assistant.VoiceEngine
import io.github.sodafmr.cardo.assistant.loadUnderstanding
import io.github.sodafmr.cardo.brain.schema.ActionExecutor
import io.github.sodafmr.cardo.net.OnlineServices
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.settings.SettingsRepository
import io.github.sodafmr.cardo.settings.cleanPlace
import io.github.sodafmr.cardo.ui.clock.RingingBloom
import io.github.sodafmr.cardo.ui.home.WakeListening
import io.github.sodafmr.cardo.ui.voice.OwnerVoice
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

    private val loaded = MutableStateFlow<CardoPrefs?>(null)

    /** The settings as they are stored; null until they have been read, which is never before the first unlock. */
    val prefs: StateFlow<CardoPrefs?> = loaded.asStateFlow()

    private val keyguard by lazy { getSystemService(KeyguardManager::class.java) }

    val actions by lazy {
        CardoActions(
            ActionEnv(this, PhoneClock, { current.lang }, ContextLauncher(this), permissions, StoredSettings(), keyguard::isKeyguardLocked),
            online,
            choices,
        )
    }

    /** The way from a spoken or typed command to [actions], which applies the rules of a locked phone. */
    val executor: ActionExecutor by lazy { LockPolicyExecutor(actions, keyguard::isKeyguardLocked, { current.lockRules }, actions::callee) }

    val engine by lazy { VoiceEngine(this, scope) }
    val understanding by lazy { loadUnderstanding(this) }
    val conversation by lazy { Conversation(this, engine) }

    /** The engine that learns the owner's voice; null while this build has none, and the screens then leave the voice step out. */
    @Volatile var ownerVoice: OwnerVoice? = null

    /** What the wake listener is doing; null while nothing listens, and Home then says so. */
    @Volatile var wake: WakeListening? = null

    val versionName: String get() = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()

    private val current: CardoPrefs get() = loaded.value ?: CardoPrefs()

    override fun onCreate() {
        super.onCreate()
        RingingLook.typeface = resources.getFont(R.font.figtree)
        RingingLook.bloom = { context -> RingingBloom(context) }
        scope.launch { ClockCore.get(this@CardoApp).restore() }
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
        scope.launch { engine.load(prefs.filterNotNull().first().lang) }
    }

    /** Changes the settings. What reads them next already sees the change, before it is on disk. */
    fun update(transform: (CardoPrefs) -> CardoPrefs) {
        loaded.value?.let { loaded.value = transform(it) }
        scope.launch { settings.update(transform) }
    }

    /** "Clear Cardo's data": every note and every reminder. Alarms, timers and the settings stay. */
    suspend fun clearData() {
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
