package io.github.sodafmr.cardo.voice.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

internal fun wav(samples: ShortArray, rate: Int = SAMPLE_RATE, channels: Int = 1, extraChunk: Boolean = false): ByteArray {
    val extra = if (extraChunk) 8 + 3 + 1 else 0
    val out = ByteBuffer.allocate(44 + extra + samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
    out.put("RIFF".toByteArray()).putInt(36 + extra + samples.size * 2).put("WAVEfmt ".toByteArray()).putInt(16)
    out.putShort(1).putShort(channels.toShort()).putInt(rate).putInt(rate * channels * 2).putShort((channels * 2).toShort()).putShort(16)
    if (extraChunk) out.put("LIST".toByteArray()).putInt(3).put(ByteArray(4))
    out.put("data".toByteArray()).putInt(samples.size * 2)
    samples.forEach { out.putShort(it) }
    return out.array()
}

class AudioTest {
    @Test
    fun `ring buffer keeps the newest samples in order`() {
        val ring = RingBuffer(2000)
        val sound = FloatArray(3000) { it.toFloat() }
        for (from in sound.indices step 300) ring.write(sound.copyOfRange(from, from + 300))
        assertArrayEquals(sound.copyOfRange(2000, 3000), ring.last(1000), 0f)
        assertEquals(2000, ring.last(5000).size)
        ring.write(sound)
        assertArrayEquals(sound.copyOfRange(1000, 3000), ring.last(2000), 0f)
        ring.clear()
        assertEquals(0, ring.last(10).size)
    }

    @Test
    fun `wav source returns the file exactly and then ends`() {
        val tone = ShortArray(1000) { (8000 * sin(2 * PI * 1000 * it / SAMPLE_RATE)).toInt().toShort() }
        val source = WavAudioSource({ ByteArrayInputStream(wav(tone, extraChunk = true)) })
        source.start()
        val block = FloatArray(320)
        val heard = mutableListOf<Float>()
        while (true) {
            val n = source.read(block)
            if (n < 0) break
            heard += block.take(n)
        }
        assertArrayEquals(FloatArray(1000) { tone[it] / 32768f }, heard.toFloatArray(), 0f)
        assertEquals(-1, source.read(block))
    }

    @Test
    fun `wav source rejects other formats and cut files`() {
        val sound = ShortArray(100)
        assertThrows(IllegalArgumentException::class.java) { WavAudioSource.parse(wav(sound, channels = 2)) }
        assertThrows(IllegalArgumentException::class.java) { WavAudioSource.parse(wav(sound, rate = 44_100)) }
        assertThrows(IllegalArgumentException::class.java) { WavAudioSource.parse(ByteArray(50)) }
        assertThrows(java.io.EOFException::class.java) { WavAudioSource.parse(wav(sound).copyOf(100)) }
    }

    @Test
    fun `level goes from silence to loud speech`() {
        assertEquals(0f, levelOf(FloatArray(320)), 0f)
        assertEquals(1f, levelOf(FloatArray(320) { 0.5f }), 0f)
        val quiet = levelOf(FloatArray(320) { 0.01f })
        assertTrue(quiet > 0.3f && quiet < 0.5f)
        assertEquals(0f, levelOf(FloatArray(320) { 1f }, from = 0, n = 0), 0f)
    }
}
