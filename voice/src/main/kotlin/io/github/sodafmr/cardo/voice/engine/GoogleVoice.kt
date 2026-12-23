package io.github.sodafmr.cardo.voice.engine

import android.content.Context
import android.media.AudioFormat
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.ParcelFileDescriptor.MODE_WRITE_ONLY
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import io.github.sodafmr.cardo.voice.Speaker
import io.github.sodafmr.cardo.voice.VoiceLanguage
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.TimeoutException

/**
 * A voice of Google's text-to-speech app, which phones with Google's apps have. That app receives the text and turns it into audio on the
 * phone: only the voices that work without internet are used. What it cannot say is said by [own]. After a failure this voice has to be
 * opened again, because Android may have closed or updated that app.
 */
internal class GoogleVoice private constructor(context: Context, language: VoiceLanguage, private val name: String, own: () -> VoiceModel) : VoiceModel {
    private class Event(val id: String, val audio: ByteArray? = null, val failed: Boolean = false)

    private val events = LinkedBlockingQueue<Event>()
    private val started = CompletableFuture<Int>()
    private val engine = TextToSpeech(context, { started.complete(it) }, APP)
    private val spoken = SpokenText(language)
    private val spare = lazy(own)
    private var asked = 0

    /** The voice is on the phone and says nothing, so nobody has to wait for it again. */
    private var silent = false

    override val sampleRate = RATE
    override var spent = false
        private set

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(id: String) = Unit

        override fun onBeginSynthesis(id: String, rate: Int, format: Int, channels: Int) {
            if (rate != RATE || format != AudioFormat.ENCODING_PCM_16BIT || channels != 1) events += Event(id, failed = true)
        }

        override fun onAudioAvailable(id: String, audio: ByteArray) {
            events += Event(id, audio)
        }

        override fun onDone(id: String) {
            events += Event(id)
        }

        @Deprecated("Android still asks for it", ReplaceWith("onError(id, 0)"))
        override fun onError(id: String) = onError(id, TextToSpeech.ERROR)

        override fun onError(id: String, code: Int) {
            events += Event(id, failed = true)
        }
    }

    init {
        engine.setOnUtteranceProgressListener(listener)
        // The pitch and the speed of the phone's settings make these voices sound like a robot.
        engine.setPitch(1f)
        engine.setSpeechRate(1f)
    }

    /**
     * Whether the phone has the voice at this moment. Choosing one it does not have makes Google's app download it, and nobody waits for
     * that. This is looked at before every answer, because for a voice that is gone Google's app sends the text to its servers.
     */
    private fun isHere(): Boolean {
        val voices = engine.voices
        // The connection was there and is lost.
        if (voices == null && started.getNow(TextToSpeech.ERROR) == TextToSpeech.SUCCESS) spent = true
        val voice = voices?.firstOrNull { it.name == name && !it.isNetworkConnectionRequired } ?: return false
        return engine.setVoice(voice) == TextToSpeech.SUCCESS && voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == false
    }

    /** Waits for Google's app and warms its voice up, or Cardo's own while there is no other. */
    private fun warmUp() {
        try {
            if (started.get(START_SECONDS, SECONDS) == TextToSpeech.SUCCESS && isHere()) {
                say(FIRST_WORD, ANSWER_SECONDS) { true }
                return
            }
        } catch (_: TimeoutException) {
            // An app that starts slowly can still speak the next answer.
        } catch (_: IOException) {
            silent = true
        }
        spare.value
    }

    override fun generate(text: String, onAudio: (FloatArray) -> Boolean) {
        var heard = false
        if (!silent && isHere()) {
            try {
                for (part in sentences(spoken.of(text)) { it.length <= LONGEST_TEXT }) {
                    if (!say(part, ANSWER_SECONDS) { heard = true; onAudio(it) }) return
                }
                return
            } catch (_: IOException) {
                spent = true
            }
        }
        if (!heard) spare.value.generate(text, onAudio)
    }

    private fun say(text: String, patience: Long, onAudio: (FloatArray) -> Boolean): Boolean {
        val id = (++asked).toString()
        val slices = Slices(RATE / 50, onAudio)
        val sent = ParcelFileDescriptor.open(File("/dev/null"), MODE_WRITE_ONLY).use { engine.synthesizeToFile(text, Bundle(), it, id) }
        if (sent != TextToSpeech.SUCCESS) throw IOException("not accepted")
        while (true) {
            val event = events.poll(patience, SECONDS) ?: throw IOException("no answer")
            if (event.id != id) continue
            if (event.failed) throw IOException("failed")
            if (event.audio == null) return slices.end()
            if (!slices.add(event.audio)) {
                engine.stop()
                return false
            }
        }
    }

    override fun close() {
        engine.shutdown()
        if (spare.isInitialized()) spare.value.close()
    }

    companion object {
        private const val APP = "com.google.android.tts"
        private const val RATE = 24_000
        private const val START_SECONDS = 5L
        private const val ANSWER_SECONDS = 6L
        private const val LONGEST_TEXT = 300

        /** Never a word of the user. */
        private const val FIRST_WORD = "Hola."
        private val NAMES = mapOf(VoiceLanguage.ES to mapOf(Speaker.WOMAN to "es-es-x-eec-local", Speaker.MAN to "es-es-x-eed-local"))

        /** The voice of Google for [speaker]. [own] speaks while the phone does not have it. Waits for the app, so never on the main thread. */
        fun openOr(context: Context, language: VoiceLanguage, speaker: Speaker, own: () -> VoiceModel): VoiceModel {
            val name = NAMES[language]?.get(speaker) ?: return own()
            return GoogleVoice(context, language, name, own).apply { warmUp() }
        }
    }
}

/** Joins 16-bit audio of any length into pieces that are whole [slice]s, which is how the bloom follows the voice. */
internal class Slices(private val slice: Int, private val onAudio: (FloatArray) -> Boolean) {
    private var rest = ByteArray(0)

    fun add(audio: ByteArray): Boolean {
        val all = rest + audio
        val whole = all.size / (2 * slice) * (2 * slice)
        rest = all.copyOfRange(whole, all.size)
        return whole == 0 || onAudio(floats(all, whole))
    }

    /** What is left, filled with silence. */
    fun end(): Boolean = rest.isEmpty() || onAudio(floats(rest.copyOf(2 * slice), 2 * slice))

    private fun floats(audio: ByteArray, bytes: Int): FloatArray {
        val samples = ByteBuffer.wrap(audio, 0, bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(bytes / 2) { samples[it] / 32768f }
    }
}
