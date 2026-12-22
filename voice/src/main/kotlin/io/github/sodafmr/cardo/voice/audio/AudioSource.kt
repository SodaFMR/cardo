package io.github.sodafmr.cardo.voice.audio

import java.io.IOException

/** The sample rate of all audio inside `:voice`. */
const val SAMPLE_RATE = 16_000

/** The device failed or another app has it. */
class AudioUnavailableException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** 16 kHz mono audio as floats in -1..1. [start], [read], [stop] and [close] are called from one thread. */
interface AudioSource : AutoCloseable {
    /** The rate the hardware records at, or null before [start]. An 8 kHz car link is upsampled to [SAMPLE_RATE]. */
    val deviceSampleRate: Int?

    /** True while the system feeds this recorder silence because another app has the microphone. */
    val silenced: Boolean

    /** False when starting now would take the microphone away from another app. */
    val available: Boolean

    /** Opens the source. Throws [AudioUnavailableException] when it cannot record. */
    fun start()

    /** Blocks until [buffer] is full. Returns the samples read, fewer at the end of a file, or -1 after it. */
    fun read(buffer: FloatArray): Int

    /** Releases the device. [start] opens it again. */
    fun stop()

    override fun close() = stop()
}
