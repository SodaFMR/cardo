package io.github.sodafmr.cardo.e2e

import android.os.SystemClock
import io.github.sodafmr.cardo.voice.audio.AudioSource
import io.github.sodafmr.cardo.voice.audio.SAMPLE_RATE
import io.github.sodafmr.cardo.voice.audio.WavAudioSource
import java.io.File
import java.util.Random
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Debug builds only: a microphone in a quiet room, where the only sounds are its own faint noise and the recordings
 * given to [say]. It delivers its audio at the pace of a real one, and [onSaid] is called when the last sample of a
 * recording has been heard.
 */
class SpokenSource(private val said: ConcurrentLinkedQueue<File>, private val onSaid: () -> Unit) : AudioSource {
    override val deviceSampleRate = SAMPLE_RATE
    override val silenced = false
    override val available = true
    private val noise = Random(1)
    private var speaking: WavAudioSource? = null
    private var next = 0L

    override fun start() {
        next = SystemClock.elapsedRealtime()
    }

    override fun read(buffer: FloatArray): Int {
        next += buffer.size * 1000L / SAMPLE_RATE
        val early = next - SystemClock.elapsedRealtime()
        // After a pause of the test machine it goes on from now, as a recorder does when its buffer is full.
        if (early > 0) Thread.sleep(early) else if (early < -BUFFER_MILLIS) next = SystemClock.elapsedRealtime()
        buffer.fill(0f)
        val current = speaking ?: said.poll()?.let { file -> WavAudioSource({ file.inputStream() }, realtime = false).also { it.start() } }.also { speaking = it }
        if (current != null && current.read(buffer) < buffer.size) {
            current.close()
            speaking = null
            onSaid()
        }
        // No microphone gives perfect silence, and the recogniser reads short words worse in it.
        for (i in buffer.indices) buffer[i] += HISS * noise.nextGaussian().toFloat()
        return buffer.size
    }

    override fun stop() {
        speaking?.close()
        speaking = null
    }

    private companion object {
        const val BUFFER_MILLIS = 500L

        /** 66 dB under full scale, as a phone hears a quiet room. */
        const val HISS = 0.0005f
    }
}
