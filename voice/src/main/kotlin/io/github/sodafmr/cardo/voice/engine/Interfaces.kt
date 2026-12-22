package io.github.sodafmr.cardo.voice.engine

import kotlinx.coroutines.flow.StateFlow

/** How easily the wake phrase fires. */
enum class Sensitivity { LOW, NORMAL, HIGH }

/**
 * The wake phrase was heard. With [certain] false the score alone is not enough and the words of the recogniser must confirm it.
 */
data class WakeHit(val score: Float, val certain: Boolean)

/** Listens for the wake phrase of one language. Not thread safe. */
interface WakeWordDetector : AutoCloseable {
    var sensitivity: Sensitivity

    /** Whether the name alone, without "Hey" or "Oye", also wakes Cardo. */
    var bareName: Boolean

    fun accept(samples: FloatArray, n: Int): WakeHit?

    /** Forgets everything heard so far. */
    fun reset()
}

/** Tells speech from silence. Not thread safe. */
interface EndpointDetector : AutoCloseable {
    /** True while somebody speaks. It turns false a moment after the last word. */
    fun accept(samples: FloatArray, n: Int): Boolean

    fun reset()
}

/** Speech to text for one language. [open] starts one utterance; only one is open at a time. */
interface SpeechRecognizer : AutoCloseable {
    fun open(): Utterance

    interface Utterance : AutoCloseable {
        /** Adds audio and returns the text so far, which can change until [finish]. Returns at once. */
        fun accept(samples: FloatArray, n: Int): String

        /** Waits for the final text. The last [silence] samples hold no speech. Nothing can be added afterwards. */
        fun finish(silence: Int = 0): String
    }
}

/** Cardo's voice for one language. */
interface SpeechSynthesizer : AutoCloseable {
    /** Loudness of the audio being played, 0..1. */
    val level: StateFlow<Float>

    val speaking: StateFlow<Boolean>

    /** Speaks [text] and returns when it has been played or [stop] is called. A new call replaces the previous one. */
    suspend fun speak(text: String)

    fun stop()

    /** Frees the model. The next [speak] loads it again. */
    fun unload()
}

/** Turns speech into a vector that describes the voice. Not thread safe. */
interface SpeakerEmbedder : AutoCloseable {
    /** Identifies the model. A stored profile is only valid for the same one. */
    val modelId: String

    fun embed(samples: FloatArray): FloatArray
}
