package io.github.sodafmr.cardo.assistant

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.PowerManager
import androidx.core.content.ContextCompat
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.settings.SensitivityPref
import io.github.sodafmr.cardo.system.CardoLog
import io.github.sodafmr.cardo.ui.home.WakeListening
import io.github.sodafmr.cardo.ui.home.WakeState
import io.github.sodafmr.cardo.ui.panel.PanelPhase
import io.github.sodafmr.cardo.voice.VoiceState
import io.github.sodafmr.cardo.voice.engine.Sensitivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What decides, besides the settings, whether Cardo may listen right now. */
data class PhoneNow(val microphone: Boolean, val charging: Boolean, val battery: Int, val screenOn: Boolean, val inCall: Boolean)

/** Below this the battery is for the rest of the phone. The settings say the same number. */
const val LOW_BATTERY_PERCENT = 10

fun wakeState(prefs: CardoPrefs, phone: PhoneNow): WakeState = when {
    prefs.listeningMode == ListeningMode.OFF || !phone.microphone -> WakeState.STOPPED
    phone.inCall -> WakeState.IN_CALL
    phone.charging -> WakeState.LISTENING
    prefs.lowBatteryPause && phone.battery < LOW_BATTERY_PERCENT -> WakeState.LOW_BATTERY
    prefs.listeningMode == ListeningMode.CHARGING_ONLY -> WakeState.WAITING_FOR_CHARGER
    prefs.listeningMode == ListeningMode.SCREEN_ON_OR_CHARGING && !phone.screenOn -> WakeState.WAITING_FOR_SCREEN_OR_CHARGER
    else -> WakeState.LISTENING
}

/**
 * Waits for the wake phrase while Cardo is the phone's assistant, as the settings say and the phone allows. It has the
 * right models in memory, and tells the conversation whether the microphone is for the wake phrase or closed when
 * nobody is talking to Cardo.
 */
class WakeListener(private val app: CardoApp, private val engine: VoiceEngine, private val voiceprint: Voiceprint) : WakeListening {
    private val now = MutableStateFlow(WakeState.STOPPED)
    override val state: StateFlow<WakeState> = now.asStateFlow()

    /** Between conversations the microphone waits for the wake phrase. */
    @Volatile
    var listens = false
        private set

    private val looks = MutableStateFlow(0)
    private var running: Job? = null

    /** Settings and phone together, so that a change of either is one change. */
    private data class Situation(val prefs: Relevant, val phone: PhoneNow, val recording: Boolean, val enrolled: Boolean)

    /** The settings that matter here; the others change without touching the microphone. */
    private data class Relevant(val all: CardoPrefs) {
        private val key = listOf(all.lang, all.listeningMode, all.sensitivity, all.bareWakeWord, all.onlyMyVoice, all.lowBatteryPause, all.speechRate)

        override fun equals(other: Any?) = other is Relevant && key == other.key

        override fun hashCode() = key.hashCode()
    }

    @Synchronized
    fun start() {
        if (running?.isActive == true) return
        running = app.scope.launch {
            combine(app.prefs.filterNotNull().map(::Relevant), phone(), voiceprint.recording, voiceprint.enrolled, ::Situation)
                .distinctUntilChanged()
                .collectLatest { follow(it) }
        }
    }

    @Synchronized
    fun stop() {
        running?.cancel()
        running = null
        rest(WakeState.STOPPED)
    }

    /** Something Android does not announce, such as a permission, may be different now. */
    fun look() {
        looks.value++
    }

    private fun rest(state: WakeState) {
        listens = false
        now.value = state
        ListeningService.stop(app)
        app.conversation.settle()
    }

    private suspend fun follow(situation: Situation) {
        val prefs = situation.prefs.all
        // The voice step has the microphone, and everything starts again after it.
        if (situation.recording) {
            listens = false
            now.value = WakeState.STOPPED
            return awaitCancellation()
        }
        val voice = try {
            engine.load(prefs.lang)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            CardoLog.event(CardoLog.Event.VOICE_FAILED)
            return rest(WakeState.STOPPED)
        }
        voice.speech.speed = prefs.speechRate
        val wanted = wakeState(prefs, situation.phone)
        val owner = voiceprint.owner(voice, prefs.onlyMyVoice)
        ListeningService.tellToTeachAgain(app, prefs.lang, owner == Owner.Unknown && wanted != WakeState.STOPPED)
        if (wanted == WakeState.STOPPED || owner == Owner.Unknown) return rest(WakeState.STOPPED)
        withContext(engine.audio) {
            voice.models.wake.sensitivity = prefs.sensitivity.level
            voice.models.wake.bareName = prefs.bareWakeWord
        }
        voice.pipeline.voiceCheck = (owner as? Owner.Known)?.check
        now.value = wanted
        ListeningService.start(app)
        listens = wanted == WakeState.LISTENING
        app.conversation.settle()
        if (listens) awake(whileOff = !situation.phone.screenOn) { watch(voice) }
    }

    /** Tells apart listening and waiting for another app to leave the microphone. */
    private suspend fun watch(voice: LoadedVoice) {
        val talking = app.conversation.panel.map { it.phase != PanelPhase.Hidden }.distinctUntilChanged()
        combine(voice.pipeline.silenced, voice.pipeline.state, talking) { silenced, state, busy -> !busy && (silenced || state == VoiceState.PAUSED || state == VoiceState.IDLE) }
            .distinctUntilChanged()
            .collectLatest { waiting ->
                // Between two moments it is neither one nor the other.
                if (waiting) delay(SETTLED_MILLIS)
                now.value = if (waiting) WakeState.MICROPHONE_BUSY else WakeState.LISTENING
            }
    }

    /** With the screen off the processor sleeps, unless something holds it. */
    @SuppressLint("WakelockTimeout") // For as long as the user wants Cardo to listen; it ends with this call.
    private suspend fun awake(whileOff: Boolean, work: suspend () -> Unit) {
        val lock = if (whileOff) app.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cardo:listening") else null
        lock?.acquire()
        try {
            work()
        } finally {
            lock?.release()
        }
    }

    private fun phone(): Flow<PhoneNow> = combine(changes(), looks) { _, _ -> read() }.distinctUntilChanged()

    private fun read(): PhoneNow {
        val battery = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        return PhoneNow(
            microphone = app.permissions.has(CardoPermission.MICROPHONE),
            charging = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
            // A phone that does not say how much is left is not a reason to stop.
            battery = if (level < 0) 100 else level * 100 / scale,
            screenOn = app.getSystemService(PowerManager::class.java).isInteractive,
            inCall = app.getSystemService(AudioManager::class.java).mode in CALLS,
        )
    }

    /** One value now and one each time the battery, the screen or a call changes. */
    private fun changes(): Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }
        val actions = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(app, receiver, actions, ContextCompat.RECEIVER_NOT_EXPORTED)
        val audio = app.getSystemService(AudioManager::class.java)
        val modes = AudioManager.OnModeChangedListener { trySend(Unit) }
        audio.addOnModeChangedListener(Runnable::run, modes)
        trySend(Unit)
        awaitClose {
            app.unregisterReceiver(receiver)
            audio.removeOnModeChangedListener(modes)
        }
    }.conflate()

    private companion object {
        const val SETTLED_MILLIS = 700L
        val CALLS = setOf(AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION)
    }
}

private val SensitivityPref.level: Sensitivity
    get() = when (this) {
        SensitivityPref.LOW -> Sensitivity.LOW
        SensitivityPref.NORMAL -> Sensitivity.NORMAL
        SensitivityPref.HIGH -> Sensitivity.HIGH
    }
