package io.github.sodafmr.cardo.voice.audio

/** The most recent [capacity] samples. */
class RingBuffer(private val capacity: Int) {
    private val data = FloatArray(capacity)
    private var head = 0

    /** Samples kept right now. */
    var size = 0
        private set

    fun write(source: FloatArray, n: Int = source.size) {
        val from = maxOf(0, n - capacity)
        for (i in from until n) {
            data[head] = source[i]
            head = (head + 1) % capacity
        }
        size = minOf(capacity, size + n)
    }

    /** The newest [n] samples in order, or all of them when there are fewer. */
    fun last(n: Int): FloatArray {
        val count = minOf(n, size)
        val start = head - count + capacity
        return FloatArray(count) { data[(start + it) % capacity] }
    }

    /** Forgets the audio and overwrites it. */
    fun clear() {
        data.fill(0f)
        head = 0
        size = 0
    }
}
