package io.github.sodafmr.cardo.creations.box

import io.github.sodafmr.cardo.creations.CreationStore

/** What Cardo does for a creation. Called on the thread that reads its messages. */
internal interface Door {
    fun save(text: String)

    fun vibrate(milliseconds: Long)

    fun share(text: String)

    /** It asks so often that something is wrong with it. */
    fun misused()
}

/**
 * The taps on the page, as the window received them from the phone. A page can pretend to its own code that it was
 * tapped, but it cannot write here.
 */
internal class Taps(private val now: () -> Long) {
    @Volatile private var last = NEVER

    /** Whether the page has been touched at all since it opened. */
    @Volatile var any = false
        private set

    fun seen() {
        last = now()
        any = true
    }

    /** True once for each tap, while it is recent. */
    fun take(): Boolean {
        val fresh = last != NEVER && now() - last <= FRESH_MS
        last = NEVER
        return fresh
    }

    private companion object {
        const val FRESH_MS = 2_000L
        const val NEVER = Long.MIN_VALUE
    }
}

/**
 * Counts what a page makes happen in the window around it: words for the console, new titles, questions, windows it may
 * not open. None of it does anything, but each one takes a turn of the main thread.
 */
internal class Noise(private val now: () -> Long) {
    private var windowStart = 0L
    private var heard = 0

    /** Counts one more, and says whether they are too many for the time in which they came. */
    fun tooMuch(): Boolean {
        if (now() - windowStart >= WINDOW_MS) {
            windowStart = now()
            heard = 0
        }
        return ++heard > MOST
    }

    companion object {
        const val WINDOW_MS = 10_000L
        const val MOST = 2_000
    }
}

/**
 * Reads what a creation sends. The messages are plain text, `what:value`, and everything in them is distrusted: what is
 * not understood is ignored, what is too long is ignored, and a creation that never stops sending is stopped.
 */
internal class Bridge(private val door: Door, private val taps: Taps, private val now: () -> Long) {
    private var windowStart = 0L
    private var received = 0
    private var vibrated = 0L
    private var stopped = false

    fun receive(message: String?) {
        if (stopped) return
        if (now() - windowStart >= WINDOW_MS) {
            windowStart = now()
            received = 0
            vibrated = 0
        }
        if (++received > MAX_MESSAGES) {
            stopped = true
            door.misused()
            return
        }
        if (message == null || message.length > MAX_LENGTH) return
        val value = message.substringAfter(':', missingDelimiterValue = "")
        when (message.substringBefore(':')) {
            "save" -> if (value.isNotEmpty()) door.save(value)
            "vibrate" -> {
                val length = value.toLongOrNull()?.coerceIn(0, MAX_VIBRATION_MS) ?: 0
                if (length > 0 && taps.any && vibrated + length <= MAX_VIBRATION_IN_WINDOW_MS) {
                    vibrated += length
                    door.vibrate(length)
                }
            }
            "share" -> if (value.isNotBlank() && value.length <= MAX_SHARED && taps.take()) door.share(value)
        }
    }

    companion object {
        const val WINDOW_MS = 10_000L
        const val MAX_MESSAGES = 400
        const val MAX_VIBRATION_MS = 500L
        const val MAX_VIBRATION_IN_WINDOW_MS = 3_000L
        const val MAX_SHARED = 20_000
        private const val MAX_LENGTH = CreationStore.MAX_DATA_BYTES + 16
    }
}
