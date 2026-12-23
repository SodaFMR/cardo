package io.github.sodafmr.cardo.voice.engine

import android.content.Context
import android.media.AudioFormat
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.ParcelFileDescriptor.MODE_WRITE_ONLY
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import io.github.sodafmr.cardo.voice.Speaker
import io.github.sodafmr.cardo.voice.VoiceLanguage
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit.SECONDS

/**
 * A voice of Google's text-to-speech app, which phones with Google's apps have. That app receives the text and turns it into audio on the
 * phone: only the voices that work without internet are used. An answer it cannot say is said by [own], and then
 * this voice has to be opened again, because Android may have closed or updated that app.
 */
internal class GoogleVoice private constructor(context: Context, language: VoiceLanguage, private val name: String, private val own: () -> VoiceModel) : VoiceModel {
    private class Event(val id: String, val audio: ByteArray? = null, val failed: Boolean = false)

    private val events = LinkedBlockingQueue<Event>()
    private val started = CompletableFuture<Int>()
    private val engine = TextToSpeech(context, { started.complete(it) }, APP)
    private val spoken = SpokenText(language)
    private var asked = 0
    private var spare: VoiceModel? = null

    /** False when the phone had the voice before it was asked for a word. If it fails then, it is not a matter of waiting for it. */
    private var awaited = true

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

    private fun voice() = engine.voices?.firstOrNull { it.name == name && !it.isNetworkConnectionRequired }

    private fun Voice.isMissing() = features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != false

    /** Whether the phone has the voice. The first time, Google's app downloads it, and this waits a while for that. */
    private fun choose(): Boolean {
        if (started.get(START_SECONDS, SECONDS) != TextToSpeech.SUCCESS) return false
        engine.setOnUtteranceProgressListener(listener)
        // The pitch and the speed of the phone's settings make these voices sound like a robot.
        engine.setPitch(1f)
        engine.setSpeechRate(1f)
        val voice = voice() ?: return false
        awaited = voice.isMissing()
        if (engine.setVoice(voice) != TextToSpeech.SUCCESS) return false
        // Asking for a word makes the app download the voice, and later it warms it up. It is never a word of the user.
        say(FIRST_WORD, DOWNLOAD_SECONDS) { true }
        return voice()?.isMissing() == false
    }

    /** Whether the voice came after [choose] gave up. Choosing it makes Google's app try its download again, and nobody waits for that. */
    private fun came(): Boolean {
        val voice = voice() ?: return false
        if (voice.isMissing()) engine.setVoice(voice)
        return !voice.isMissing()
    }

    /** Cardo's own voice until Google's comes to the phone. */
    private inner class StandIn(private val own: VoiceModel) : VoiceModel by own {
        override val spent get() = awaited && came()

        override fun close() {
            own.close()
            this@GoogleVoice.close()
        }
    }

    override fun generate(text: String, onAudio: (FloatArray) -> Boolean) {
        var heard = false
        try {
            for (part in sentences(spoken.of(text)) { it.length <= LONGEST_TEXT }) {
                if (!say(part, ANSWER_SECONDS) { heard = true; onAudio(it) }) return
            }
            return
        } catch (_: IOException) {
            spent = true
        }
        if (!heard) (spare ?: own().also { spare = it }).generate(text, onAudio)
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
        spare?.close()
    }

    companion object {
        private const val APP = "com.google.android.tts"
        private const val RATE = 24_000
        private const val START_SECONDS = 5L
        private const val DOWNLOAD_SECONDS = 15L
        private const val ANSWER_SECONDS = 6L
        private const val LONGEST_TEXT = 300
        private const val FIRST_WORD = "Hola."
        private val NAMES = mapOf(VoiceLanguage.ES to mapOf(Speaker.WOMAN to "es-es-x-eec-local", Speaker.MAN to "es-es-x-eed-local"))

        /** The voice of Google for [speaker], or [own] for as long as the phone does not have it. Waits for the app, so never on the main thread. */
        fun openOr(context: Context, language: VoiceLanguage, speaker: Speaker, own: () -> VoiceModel): VoiceModel {
            val name = NAMES[language]?.get(speaker) ?: return own()
            val voice = GoogleVoice(context, language, name, own)
            val ready = runCatching { voice.choose() }.getOrDefault(false)
            return if (ready) voice else voice.StandIn(own())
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
