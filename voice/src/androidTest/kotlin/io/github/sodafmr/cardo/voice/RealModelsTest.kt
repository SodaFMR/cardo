package io.github.sodafmr.cardo.voice

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sodafmr.cardo.voice.audio.AudioSource
import io.github.sodafmr.cardo.voice.audio.SAMPLE_RATE
import io.github.sodafmr.cardo.voice.engine.PocketVoice
import io.github.sodafmr.cardo.voice.speaker.SpeakerProfile
import io.github.sodafmr.cardo.voice.speaker.SpeakerProfileStore
import io.github.sodafmr.cardo.voice.speaker.StoredProfile
import io.github.sodafmr.cardo.voice.speaker.similarity
import io.github.sodafmr.cardo.voice.speaker.unit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The models that ship, on a device, with speech made by Cardo's own voices. */
@RunWith(AndroidJUnit4::class)
class RealModelsTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    /** Speech at 16 kHz with a second of quiet before and two after it. */
    private fun say(language: VoiceLanguage, vararg texts: String): List<FloatArray> {
        val folder = "voice/${language.tag}"
        return PocketVoice(context.assets, language, "$folder/speech", "$folder/voice.bin").use { voice ->
            texts.map { text ->
                val pieces = ArrayList<FloatArray>()
                val start = SystemClock.elapsedRealtime()
                var first = 0L
                voice.generate(text) {
                    if (pieces.isEmpty()) first = SystemClock.elapsedRealtime() - start
                    pieces.add(it)
                }
                val audio = pieces.fold(FloatArray(0)) { all, piece -> all + piece }
                val seconds = audio.size / voice.sampleRate.toFloat()
                val took = (SystemClock.elapsedRealtime() - start) / 1000f
                Log.i(TAG, "${language.tag} voice: first audio $first ms, $seconds s of speech in $took s")
                assertTrue("$seconds s for '$text'", seconds > 0.5f && seconds < 0.15f * text.length + 2)
                val out = FloatArray(3 * SAMPLE_RATE + audio.size * 2 / 3 - 1)
                for (i in 0 until audio.size * 2 / 3 - 1) {
                    val at = i * 1.5f
                    out[SAMPLE_RATE + i] = audio[at.toInt()] + (at - at.toInt()) * (audio[at.toInt() + 1] - audio[at.toInt()])
                }
                out
            }
        }
    }

    private class Recording(private val audio: FloatArray) : AudioSource {
        private var at = 0
        override val deviceSampleRate = SAMPLE_RATE
        override val silenced = false
        override val available = true
        override fun start() = Unit
        override fun stop() = Unit

        /** In real time, then silence for ever, like a microphone. */
        override fun read(buffer: FloatArray): Int {
            Thread.sleep(buffer.size * 1000L / SAMPLE_RATE)
            for (i in buffer.indices) buffer[i] = audio.getOrElse(at++) { 0f }
            return buffer.size
        }
    }

    private fun hears(language: VoiceLanguage, said: String, words: List<String>) = runBlocking {
        val (audio, other) = say(language, said, if (language == VoiceLanguage.EN) "The weather is nice today." else "Hoy hace buen tiempo.")
        val scope = CoroutineScope(SupervisorJob())
        VoiceModels(context, language).use { models ->
            val thread = Dispatchers.Default.limitedParallelism(1)
            val pipeline = CardoVoicePipeline(models, scope, thread)
            try {
                val seen = async(start = CoroutineStart.UNDISPATCHED) {
                    var last: VoiceEvent.Transcribed? = null
                    val before = pipeline.events.takeWhile { last = it as? VoiceEvent.Transcribed; last == null }.toList()
                    before to last!!
                }
                pipeline.start(Recording(other + audio))
                val (before, end) = withTimeout(60_000) { seen.await() }
                Log.i(TAG, "${language.tag} heard '${end.text}' after ${before.size} events")
                assertEquals(1, before.count { it == VoiceEvent.WakeDetected })
                assertTrue("No words while speaking", before.any { it is VoiceEvent.Partial })
                assertTrue(end.afterWake)
                for (word in words) assertTrue("'$word' is not in '${end.text}'", word in end.text.lowercase())
                assertTrue(end.text, "cardo" !in end.text.lowercase())
            } finally {
                scope.cancel()
                // The loop closes its source on its own thread before the models go away.
                withTimeout(5_000) { pipeline.state.first { it == VoiceState.IDLE } }
            }
        }
    }

    @Test
    fun hearsAnEnglishCommand() = hears(VoiceLanguage.EN, "Hey Cardo, set a timer for ten minutes.", listOf("timer", "minutes"))

    @Test
    fun hearsASpanishCommand() = hears(VoiceLanguage.ES, "Oye Cardo, pon un temporizador de diez minutos.", listOf("temporizador", "minutos"))

    @Test
    fun tellsTwoVoicesApart() {
        val (a, b) = say(VoiceLanguage.EN, "Set an alarm for seven in the morning.", "What will the weather be like tomorrow?")
        val (c) = say(VoiceLanguage.ES, "Pon una alarma a las siete de la mañana.")
        VoiceModels(context, VoiceLanguage.EN).use { models ->
            fun print(audio: FloatArray) = unit(models.speakerEmbedder.embed(audio))
            val same = similarity(print(a), listOf(print(b)))
            val other = similarity(print(a), listOf(print(c)))
            Log.i(TAG, "same voice $same, another voice $other")
            assertTrue("same $same, other $other", same > other + 0.2f)
        }
    }

    @Test
    fun playsAndStopsAtOnce() = runBlocking {
        val scope = CoroutineScope(SupervisorJob())
        val voice = VoiceModels.speakingVoice(context, VoiceLanguage.ES, Dispatchers.Default)
        try {
            voice.prepare()
            voice.speak("Hecho.")
            assertEquals(false, voice.speaking.value)
            val done = CompletableDeferred<Unit>()
            scope.launch {
                voice.speak("Mañana en Zaragoza hará sol, con una máxima de 31 °C y una mínima de 12 °C.")
                done.complete(Unit)
            }
            withTimeout(10_000) {
                voice.speaking.first { it }
                voice.level.first { it > 0f }
            }
            delay(300)
            val start = SystemClock.elapsedRealtime()
            voice.stop()
            withTimeout(2_000) { done.await() }
            Log.i(TAG, "stopped in ${SystemClock.elapsedRealtime() - start} ms")
            assertEquals(0f, voice.level.value, 0f)
        } finally {
            voice.close()
            scope.cancel()
        }
    }

    @Test
    fun keepsTheVoiceInTheKeystore() {
        val store = SpeakerProfileStore(context)
        val vector = unit(FloatArray(192) { it - 90f })
        try {
            store.delete()
            store.save(SpeakerProfile(VoiceLanguage.EN, "test", listOf(vector), listOf(vector)))
            val loaded = SpeakerProfileStore(context).load(VoiceLanguage.EN, "test") as StoredProfile.Ready
            assertTrue(vector.contentEquals(loaded.profile.phrases.single()))
            store.delete()
            assertEquals(StoredProfile.None, store.load(VoiceLanguage.EN, "test"))
        } finally {
            store.delete()
        }
    }

    private companion object {
        const val TAG = "CardoVoiceTest"
    }
}
