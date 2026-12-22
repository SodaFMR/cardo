package io.github.sodafmr.cardo.voice

import io.github.sodafmr.cardo.voice.VoiceEvent.Dismissed.Reason
import io.github.sodafmr.cardo.voice.audio.AudioSource
import io.github.sodafmr.cardo.voice.audio.AudioUnavailableException
import io.github.sodafmr.cardo.voice.audio.RingBuffer
import io.github.sodafmr.cardo.voice.audio.SAMPLE_RATE
import io.github.sodafmr.cardo.voice.audio.levelOf
import io.github.sodafmr.cardo.voice.engine.EndpointDetector
import io.github.sodafmr.cardo.voice.engine.SpeechRecognizer
import io.github.sodafmr.cardo.voice.engine.WakeWordDetector
import java.time.Duration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield

/** What the pipeline needs to listen in one language. */
interface ListeningEngines {
    val wake: WakeWordDetector
    val endpoint: EndpointDetector
    val recognizer: SpeechRecognizer
    val wakeText: WakeText

    /** What to put before a sentence when nothing was heard before it. The Spanish model loses the first word of a recording that starts with it. */
    val lead: FloatArray get() = FloatArray(0)

    /** Starts the words of one sentence, after [before]. */
    fun sentence(before: FloatArray = lead): SpeechRecognizer.Utterance = recognizer.open().also { if (before.isNotEmpty()) it.accept(before, before.size) }
}

/** Decides whether the voice after a wake phrase is the enrolled one. */
interface VoiceCheck {
    /** A quick look at the wake phrase, before anything is shown. */
    fun atWake(phrase: FloatArray): Boolean

    /** The decision, on the phrase and the command, or on the phrase alone when the user says nothing else. */
    fun atEnd(speech: FloatArray): Boolean
}

/**
 * The listening loop. One coroutine on [audioDispatcher], which must be a single thread, reads 20 ms blocks and owns the source and
 * the engines, so nothing else needs a lock. Times are counted in audio samples.
 *
 * The wake detector gives two kinds of hit. A certain one opens the panel at once. For the others the pipeline listens
 * quietly until the recogniser writes the wake phrase, and goes back to waiting when it does not.
 */
class CardoVoicePipeline(
    private val engines: ListeningEngines,
    scope: CoroutineScope,
    audioDispatcher: CoroutineDispatcher,
) : VoicePipeline {
    /** Set to accept only the enrolled voice after a wake phrase. Never used after [captureNow]. */
    @Volatile
    var voiceCheck: VoiceCheck? = null

    private val _state = MutableStateFlow(VoiceState.IDLE)
    private val _level = MutableStateFlow(0f)
    private val _silenced = MutableStateFlow(false)
    private val _events = MutableSharedFlow<VoiceEvent>(extraBufferCapacity = 64)
    override val state = _state.asStateFlow()
    override val level = _level.asStateFlow()
    override val silenced = _silenced.asStateFlow()
    override val events = _events.asSharedFlow()

    private val commands = Channel<() -> Unit>(Channel.UNLIMITED)
    private val block = FloatArray(BLOCK)
    private val ring = RingBuffer(2 * SAMPLE_RATE)
    private var source: AudioSource? = null
    private var broken = false
    private var reopen = false
    private var capture: Capture? = null

    /** One utterance being heard. [shown] is false while a doubtful wake hit waits for its words. */
    private class Capture(var words: SpeechRecognizer.Utterance, var expectsPhrase: Boolean, var shown: Boolean, val speech: SpeechLog?, val wait: Int) {
        val afterWake = expectsPhrase
        var total = 0
        var silence = 0
        var firstSpeech = -1

        /** Whether the words have had the wake phrase at some point. */
        var confirmed = false
        var partial = ""
    }

    /** The start of the utterance, kept in memory for the voice check. */
    private class SpeechLog(seed: FloatArray) {
        private val samples = seed.copyOf(seed.size + CHECK_LIMIT)
        private var size = seed.size

        fun add(block: FloatArray, n: Int) {
            val fits = minOf(n, samples.size - size)
            block.copyInto(samples, size, 0, fits)
            size += fits
        }

        fun audio() = samples.copyOf(size)

        fun wipe() = samples.fill(0f)
    }

    init {
        scope.launch(audioDispatcher) {
            try {
                run()
            } finally {
                close(VoiceState.IDLE)
            }
        }
    }

    override fun start(source: AudioSource) = post {
        if (this.source !== source) {
            this.source?.close()
            this.source = source
        }
        broken = true
        if (_state.value == VoiceState.IDLE) _state.value = VoiceState.WAKE_LISTENING
        open()
        forget()
    }

    override fun captureNow(wait: Duration) = post {
        if (source == null || (broken && !open())) return@post
        dropCapture()
        begin(expectsPhrase = false, shown = true, seed = null, wait = (wait.toMillis() * SAMPLE_RATE / 1000).toInt())
    }

    override fun pause() = post {
        dropCapture()
        reopen = false
        if (source != null) _state.value = VoiceState.PAUSED
    }

    override fun resume() = post {
        if (source == null) return@post
        dropCapture()
        if (broken) {
            reopen = true
        } else {
            forget()
            _state.value = VoiceState.WAKE_LISTENING
        }
    }

    override fun stop() = post { close(VoiceState.IDLE) }

    private fun post(command: () -> Unit) {
        commands.trySend(command)
    }

    private suspend fun run() {
        while (true) {
            while (true) (commands.tryReceive().getOrNull() ?: break)()
            val current = source
            when {
                current == null || (broken && !reopen) -> commands.receive()()
                broken -> {
                    // Opening while another app records would silence that app.
                    if (current.available && open()) {
                        reopen = false
                        forget()
                        _state.value = VoiceState.WAKE_LISTENING
                    } else {
                        withTimeoutOrNull(REOPEN_WAIT_MS) { commands.receive() }?.invoke()
                    }
                }
                else -> step(current)
            }
            yield()
        }
    }

    private fun open(): Boolean {
        val current = source ?: return false
        return try {
            current.start()
            broken = false
            true
        } catch (e: AudioUnavailableException) {
            fail(e)
            false
        }
    }

    private fun fail(cause: AudioUnavailableException) {
        dropCapture()
        source?.stop()
        broken = true
        reopen = false
        _level.value = 0f
        _state.value = VoiceState.PAUSED
        _events.tryEmit(VoiceEvent.Failed(cause))
    }

    private fun close(next: VoiceState) {
        dropCapture()
        source?.close()
        source = null
        broken = false
        reopen = false
        ring.clear()
        _level.value = 0f
        _silenced.value = false
        _state.value = next
    }

    private fun forget() {
        ring.clear()
        engines.wake.reset()
    }

    private fun step(current: AudioSource) {
        val n = try {
            current.read(block)
        } catch (e: AudioUnavailableException) {
            return fail(e)
        }
        val active = capture
        if (n < 0) {
            if (active != null) end(active, cut = true)
            return close(VoiceState.IDLE)
        }
        _silenced.value = current.silenced
        _level.value = if (_state.value == VoiceState.PAUSED) 0f else levelOf(block, 0, n)
        when {
            active != null -> hear(active, n)
            _state.value == VoiceState.WAKE_LISTENING && !current.silenced -> listen(n)
        }
    }

    private fun listen(n: Int) {
        ring.write(block, n)
        val hit = engines.wake.accept(block, n) ?: return
        if (voiceCheck?.atWake(ring.last(WAKE_CHECK)) == false) return
        begin(expectsPhrase = true, shown = hit.certain, seed = ring.last(PRE_ROLL))
    }

    private fun begin(expectsPhrase: Boolean, shown: Boolean, seed: FloatArray?, wait: Int = SPEECH_WAIT) {
        engines.endpoint.reset()
        val words = engines.sentence(seed ?: engines.lead)
        capture = Capture(words, expectsPhrase, shown = false, speech = seed?.takeIf { voiceCheck != null }?.let(::SpeechLog), wait)
            .also { if (shown) show(it) }
        ring.clear()
    }

    private fun show(c: Capture) {
        c.shown = true
        _state.value = VoiceState.CAPTURING
        if (c.afterWake) _events.tryEmit(VoiceEvent.WakeDetected)
    }

    private fun hear(c: Capture, n: Int) {
        c.speech?.add(block, n)
        val text = command(c, c.words.accept(block, n))
        val talking = engines.endpoint.accept(block, n)
        c.total += n
        c.silence = if (talking) 0 else c.silence + n
        if (talking && c.firstSpeech < 0) c.firstSpeech = c.total
        if (!c.shown) {
            when {
                text != null || engines.wake.accept(block, n)?.certain == true -> show(c)
                c.silence >= END_SILENCE || c.total >= DOUBT_LIMIT -> return settle(c)
                else -> return
            }
        }
        if (!text.isNullOrBlank() && text != c.partial) {
            c.partial = text
            _events.tryEmit(VoiceEvent.Partial(text))
        }
        // Noise can look like speech for ever, so without a single word the limit counts from the start.
        val tooLong = c.total - (if (c.partial.isEmpty()) 0 else c.firstSpeech) >= LONGEST_COMMAND
        if (tooLong || (c.silence >= END_SILENCE && (c.firstSpeech >= 0 || c.afterWake && c.expectsPhrase))) {
            end(c, cut = tooLong)
        } else if (c.silence >= c.wait) {
            end(c, cut = true)
        }
    }

    /** A doubtful hit went quiet before its words were clear. The final text decides. */
    private fun settle(c: Capture) {
        if (command(c, c.words.finish(minOf(c.silence, c.total))) == null) {
            dropCapture()
            engines.wake.reset()
        } else {
            show(c)
            end(c, cut = false)
        }
    }

    /** What [text] asks for, or null while the expected wake phrase is missing. A doubtful hit needs clearer words. */
    private fun command(c: Capture, text: String): String? {
        if (!c.expectsPhrase) return text.trim()
        val limit = if (c.confirmed) WakeText.CONFIRMED else if (c.shown) WakeText.SURE else WakeText.UNSURE
        return engines.wakeText.command(text, limit)?.also { c.confirmed = true }
    }

    /** The user stopped talking. With words this is the command; with only the wake phrase, keep listening for one. */
    private fun end(c: Capture, cut: Boolean) {
        val text = command(c, c.words.finish(minOf(c.silence, c.total)))
        val check = voiceCheck
        when {
            text == null -> conclude(VoiceEvent.Dismissed(Reason.NO_WAKE_PHRASE))
            c.speech != null && check != null && !check.atEnd(c.speech.audio()) -> conclude(VoiceEvent.Dismissed(Reason.OTHER_VOICE))
            text.isNotBlank() -> conclude(VoiceEvent.Transcribed(text, c.afterWake, c.total * 1000L / SAMPLE_RATE))
            cut || c.silence >= c.wait -> conclude(VoiceEvent.NoSpeech)
            else -> {
                c.words.close()
                c.words = engines.sentence()
                c.expectsPhrase = false
                c.firstSpeech = -1
            }
        }
    }

    private fun conclude(event: VoiceEvent) {
        dropCapture()
        _level.value = 0f
        _state.value = VoiceState.PAUSED
        _events.tryEmit(event)
    }

    private fun dropCapture() {
        val c = capture ?: return
        capture = null
        c.words.close()
        c.speech?.wipe()
    }

    companion object {
        private const val BLOCK = SAMPLE_RATE / 50

        /** The recogniser starts this long before the hit, so that it hears the whole phrase. */
        internal const val PRE_ROLL = SAMPLE_RATE * 16 / 10

        /** The quick voice check hears this much audio before the hit. */
        internal const val WAKE_CHECK = SAMPLE_RATE * 12 / 10
        internal const val END_SILENCE = SAMPLE_RATE * 6 / 10
        internal const val SPEECH_WAIT = SAMPLE_RATE * 5
        internal const val LONGEST_COMMAND = SAMPLE_RATE * 15
        private const val DOUBT_LIMIT = SAMPLE_RATE * 2
        private const val CHECK_LIMIT = SAMPLE_RATE * 5
        private const val REOPEN_WAIT_MS = 2_000L
    }
}
