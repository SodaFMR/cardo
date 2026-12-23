package io.github.sodafmr.cardo.assistant

import android.content.Context
import android.media.AudioDeviceInfo
import android.os.Process
import android.os.SystemClock
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.system.CardoLog
import io.github.sodafmr.cardo.voice.CardoVoicePipeline
import io.github.sodafmr.cardo.voice.VoiceChoice
import io.github.sodafmr.cardo.voice.VoiceLanguage
import io.github.sodafmr.cardo.voice.VoiceModels
import io.github.sodafmr.cardo.voice.audio.AudioSource
import io.github.sodafmr.cardo.voice.audio.MicAudioSource
import io.github.sodafmr.cardo.voice.engine.SpeakingVoice
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Everything that listens and speaks in one language. */
class LoadedVoice internal constructor(val lang: Lang, val models: VoiceModels, val pipeline: CardoVoicePipeline, val speech: SpeakingVoice, internal val running: Job)

/**
 * The voice models of the language in use, the only ones in memory. They load the first time they are needed, away from
 * the main thread, and are swapped when the language changes.
 */
class VoiceEngine(private val context: Context, private val scope: CoroutineScope, private val choice: () -> VoiceChoice) {
    /** The one thread that reads the microphone and uses the listening models. */
    val audio: CoroutineDispatcher = thread("cardo-audio", Process.THREAD_PRIORITY_URGENT_AUDIO)
    private val speaking = thread("cardo-speech", Process.THREAD_PRIORITY_DISPLAY)

    /** The phone's microphone, or the one of [AudioDeviceInfo], such as a car. The end-to-end tests put recorded speech here. */
    @Volatile
    var microphone: (AudioDeviceInfo?) -> AudioSource = { MicAudioSource(context, it) }
        set(value) {
            field = value
            phone = null
        }

    @Volatile
    private var phone: AudioSource? = null

    /** The phone's own microphone. Always the same one: a second recorder would take the microphone from the app that has it. */
    fun phoneMicrophone(): AudioSource = phone ?: microphone(null).also { phone = it }

    private val changing = Mutex()
    private val current = MutableStateFlow<LoadedVoice?>(null)
    val voice: StateFlow<LoadedVoice?> = current.asStateFlow()

    /** The voice of [lang], loaded now when it is not the current one. */
    suspend fun load(lang: Lang): LoadedVoice =
        current.value?.takeIf { it.lang == lang } ?: withContext(NonCancellable) {
            changing.withLock {
                val old = current.value
                if (old?.lang == lang) return@withLock old
                if (old != null) unload(old)
                val from = SystemClock.elapsedRealtime()
                val language = if (lang == Lang.ES) VoiceLanguage.ES else VoiceLanguage.EN
                val models = withContext(audio) { VoiceModels(context, language) }
                val running = Job(scope.coroutineContext.job)
                val pipeline = CardoVoicePipeline(models, scope + running, audio)
                val loaded = LoadedVoice(lang, models, pipeline, VoiceModels.speakingVoice(context, language, speaking, choice), running)
                current.value = loaded
                CardoLog.event(CardoLog.Event.VOICE_LOADED, SystemClock.elapsedRealtime() - from)
                // The first answer should not wait for its voice.
                scope.launch { loaded.speech.prepare() }
                loaded
            }
        }

    private suspend fun unload(old: LoadedVoice) {
        current.value = null
        old.running.cancelAndJoin()
        old.speech.close()
        withContext(audio) { old.models.close() }
    }

    private fun thread(name: String, priority: Int): CoroutineDispatcher =
        Executors.newSingleThreadExecutor { work ->
            Thread({
                Process.setThreadPriority(priority)
                work.run()
            }, name)
        }.asCoroutineDispatcher()
}
