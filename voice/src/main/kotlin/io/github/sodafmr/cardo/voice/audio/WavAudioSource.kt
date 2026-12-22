package io.github.sodafmr.cardo.voice.audio

import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A 16 kHz mono PCM16 WAV file as a source. With [realtime] each [read] takes as long as the audio lasts. */
class WavAudioSource(private val open: () -> InputStream, private val realtime: Boolean = false) : AudioSource {
    private var samples = FloatArray(0)
    private var position = 0

    override val deviceSampleRate = SAMPLE_RATE
    override val silenced = false
    override val available = true

    override fun start() {
        samples = open().use { parse(it.readBytes()) }
        position = 0
    }

    override fun read(buffer: FloatArray): Int {
        val n = minOf(buffer.size, samples.size - position)
        if (n <= 0) return -1
        samples.copyInto(buffer, 0, position, position + n)
        position += n
        if (realtime) Thread.sleep(n * 1000L / SAMPLE_RATE)
        return n
    }

    override fun stop() {
        samples = FloatArray(0)
        position = 0
    }

    companion object {
        /** The samples of a 16 kHz mono PCM16 WAV file. */
        fun parse(bytes: ByteArray): FloatArray {
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.size >= 12 && tag(data) == "RIFF" && data.getInt() >= 0 && tag(data) == "WAVE") { "Not a WAV file" }
            var formatSeen = false
            while (data.remaining() >= 8) {
                val name = tag(data)
                val size = data.getInt()
                if (size < 0 || size > data.remaining()) throw EOFException("The chunk '$name' is cut")
                val next = data.position() + size
                if (name == "fmt ") {
                    val encoding = data.getShort().toInt()
                    val channels = data.getShort().toInt()
                    val rate = data.getInt()
                    data.position(data.position() + 6)
                    val bits = data.getShort().toInt()
                    require(encoding == 1 && channels == 1 && rate == SAMPLE_RATE && bits == 16) {
                        "Only 16 kHz mono PCM16 is supported, got encoding $encoding, $channels channels, $rate Hz, $bits bits"
                    }
                    formatSeen = true
                } else if (name == "data") {
                    require(formatSeen) { "The WAV file has no format" }
                    return FloatArray(size / 2) { data.getShort() / 32768f }
                }
                data.position(minOf(next + (size and 1), data.limit()))
            }
            throw IllegalArgumentException("The WAV file has no audio")
        }

        private fun tag(data: ByteBuffer): String = String(ByteArray(4).also { data.get(it) }, Charsets.ISO_8859_1)
    }
}
