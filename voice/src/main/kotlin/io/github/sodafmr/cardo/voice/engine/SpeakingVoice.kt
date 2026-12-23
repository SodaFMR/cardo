package io.github.sodafmr.cardo.voice.engine

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import io.github.sodafmr.cardo.voice.VoiceChoice
import io.github.sodafmr.cardo.voice.audio.levelOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Text to audio for one voice. Called from one thread at a time. */
interface VoiceModel : AutoCloseable {
    val sampleRate: Int

    /** Whether it has to load again before the next text. */
    val spent: Boolean get() = false

    /** Speaks [text] in pieces, in order, until [onAudio] returns false. */
    fun generate(text: String, onAudio: (FloatArray) -> Boolean)
}

/**
 * Plays a [VoiceModel] while it is still generating. The model loads on the first [speak], or before with [prepare], and runs on
 * [dispatcher]. When [choice] is another one or the model is [VoiceModel.spent], it loads again.
 */
class SpeakingVoice(private val dispatcher: CoroutineDispatcher, private val choice: () -> VoiceChoice, private val load: (VoiceChoice) -> VoiceModel) : SpeechSynthesizer {
    private val _level = MutableStateFlow(0f)
    private val _speaking = MutableStateFlow(false)
    override val level = _level.asStateFlow()
    override val speaking = _speaking.asStateFlow()

    /** Where to play, for example the car. Null lets the system choose. Applies from the next [speak]. */
    @Volatile
    var outputDevice: AudioDeviceInfo? = null

    /** How fast to speak, without changing the pitch. 1 is the voice as it is. Applies from the next [speak]. */
    @Volatile
    var speed: Float = 1f

    private val turnLock = Any()
    private var turn = 0
    private var playing: AudioTrack? = null
    private val busy = Mutex()
    private var model: VoiceModel? = null
    private var loaded: VoiceChoice? = null

    @Volatile
    private var unloading = false

    /** Loads the model, so that the first words come sooner. */
    suspend fun prepare() = alone { withContext(dispatcher) { ready() } }

    /** The model is used by one caller at a time. [unload] during [work] happens right after it. */
    private suspend fun <T> alone(work: suspend () -> T): T =
        try {
            busy.withLock { work() }
        } finally {
            if (unloading) unload()
        }

    private fun ready(): VoiceModel {
        val who = choice()
        model?.let {
            if (who == loaded && !it.spent) return it
            it.close()
            model = null
        }
        return load(who).also {
            model = it
            loaded = who
        }
    }

    override suspend fun speak(text: String) {
        if (text.isBlank()) return
        val mine = synchronized(turnLock) {
            silence()
            ++turn
        }
        alone {
            if (mine != synchronized(turnLock) { turn }) return@alone
            try {
                coroutineScope { play(text, mine) }
            } finally {
                synchronized(turnLock) {
                    playing?.release()
                    playing = null
                }
                _speaking.value = false
                _level.value = 0f
            }
        }
    }

    private suspend fun CoroutineScope.play(text: String, mine: Int) = withContext(dispatcher) {
        val voice = ready()
        val track = open(voice.sampleRate)
        val current = synchronized(turnLock) {
            playing = track
            turn == mine
        }
        if (!current) return@withContext
        val slice = voice.sampleRate / SLICES_PER_SECOND
        val levels = ArrayList<Float>()
        val meter = this@play.launch(Dispatchers.Default) {
            while (true) {
                val at = position(mine) / slice
                _level.value = synchronized(levels) { levels.getOrElse(at) { 0f } }
                delay(1000L / SLICES_PER_SECOND)
            }
        }
        var written = 0
        try {
            voice.generate(text) { audio ->
                synchronized(levels) {
                    for (from in 0..audio.size - slice step slice) levels += levelOf(audio, from, slice)
                }
                if (written == 0) {
                    track.play()
                    _speaking.value = true
                }
                val n = track.write(audio, 0, audio.size, AudioTrack.WRITE_BLOCKING)
                written += maxOf(n, 0)
                n == audio.size && isCurrent(mine)
            }
            // The mixer only takes full buffers, so silence pushes the last word out. The position is lost after AudioTrack.stop().
            if (isCurrent(mine)) FloatArray(voice.sampleRate / 5).let { track.write(it, 0, it.size, AudioTrack.WRITE_BLOCKING) }
            while (isCurrent(mine) && position(mine) < written) delay(1000L / SLICES_PER_SECOND)
        } finally {
            meter.cancel()
        }
    }

    private fun isCurrent(mine: Int) = synchronized(turnLock) { turn == mine }

    private fun position(mine: Int) = synchronized(turnLock) { if (turn == mine) playing?.playbackHeadPosition ?: 0 else 0 }

    private fun open(rate: Int): AudioTrack {
        val format = AudioFormat.Builder()
            .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build()
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(format)
            // Two seconds, so that a slow piece of speech does not leave a gap.
            .setBufferSizeInBytes(2 * rate * Float.SIZE_BYTES)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
            .apply {
                // Start with the first piece instead of waiting for a full buffer.
                setStartThresholdInFrames(rate / 10)
                outputDevice?.let { setPreferredDevice(it) }
                speed.takeIf { it != 1f }?.let { playbackParams = PlaybackParams().allowDefaults().setSpeed(it) }
            }
    }

    override fun stop() {
        synchronized(turnLock) {
            silence()
            turn++
        }
    }

    /** Stops the sound at once. A writer that waits for space returns, because the buffer is empty again. */
    private fun silence() {
        playing?.run {
            if (playState != AudioTrack.PLAYSTATE_STOPPED) pause()
            flush()
        }
    }

    override fun unload() {
        stop()
        unloading = true
        if (busy.tryLock()) {
            try {
                unloading = false
                model?.close()
                model = null
            } finally {
                busy.unlock()
            }
        }
    }

    override fun close() = unload()

    private companion object {
        const val SLICES_PER_SECOND = 50
    }
}
