package io.github.sodafmr.cardo.voice

import io.github.sodafmr.cardo.voice.audio.AudioSource
import java.time.Duration
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

enum class VoiceState {
    /** No source is open. */
    IDLE,

    /** Waiting for the wake phrase. */
    WAKE_LISTENING,

    /** Hearing a command. */
    CAPTURING,

    /** The source stays open and its audio is thrown away. */
    PAUSED,
}

sealed interface VoiceEvent {
    /** The wake phrase was heard. Show the panel. */
    data object WakeDetected : VoiceEvent

    /** Words so far, without the wake phrase. They can still change. */
    data class Partial(val text: String) : VoiceEvent

    /** The command, without the wake phrase. [afterWake] is false after [VoicePipeline.captureNow]. */
    data class Transcribed(val text: String, val afterWake: Boolean, val audioMs: Long) : VoiceEvent

    /** Nobody said a command in time. */
    data object NoSpeech : VoiceEvent

    /** Close the panel without a word. */
    data class Dismissed(val reason: Reason) : VoiceEvent {
        enum class Reason { NO_WAKE_PHRASE, OTHER_VOICE }
    }

    /** The source failed. The state is [VoiceState.PAUSED] and [VoicePipeline.resume] opens it again. */
    data class Failed(val cause: Throwable) : VoiceEvent
}

/** From audio to text. All functions return at once and can be called from any thread. */
interface VoicePipeline {
    val state: StateFlow<VoiceState>

    /** Loudness of the audio heard, 0..1, every 20 ms. */
    val level: StateFlow<Float>

    /** True while the system gives Cardo silence because another app has the microphone. */
    val silenced: StateFlow<Boolean>

    val events: SharedFlow<VoiceEvent>

    /**
     * Opens [source] and waits for the wake phrase. While running it changes the source, for example from the phone to the car,
     * and keeps the current state. The previous source is closed.
     */
    fun start(source: AudioSource)

    /**
     * Hears a command without the wake phrase, for the assistant gesture, the car button and follow-up questions. Without a
     * word in [wait] it ends with [VoiceEvent.NoSpeech].
     */
    fun captureNow(wait: Duration = Duration.ofSeconds(4))

    /** Ignores the audio, for example while Cardo speaks. The recorder stays open; [stop] is the one that frees the microphone. */
    fun pause()

    /** Waits for the wake phrase again. After a failure it opens the source once no other app is recording. */
    fun resume()

    /** Closes the source. */
    fun stop()
}
