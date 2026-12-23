package io.github.sodafmr.cardo.voice.engine

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import io.github.sodafmr.cardo.voice.Speaker
import io.github.sodafmr.cardo.voice.VoiceLanguage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowTextToSpeech
import java.util.Locale
import java.util.concurrent.CompletableFuture

@RunWith(RobolectricTestRunner::class)
class GoogleVoiceTest {
    private val heard = mutableListOf<FloatArray>()
    private val context = RuntimeEnvironment.getApplication()
    private val said = mutableListOf<String>()
    private var closed = 0
    private val own = object : VoiceModel {
        override val sampleRate = 24_000

        override fun generate(text: String, onAudio: (FloatArray) -> Boolean) {
            said += text
        }

        override fun close() {
            closed++
        }
    }

    @Test
    fun `audio of any length comes out in whole slices`() {
        val slices = Slices(2) { heard += it; true }
        slices.add(byteArrayOf(0, 64, 0))
        slices.add(byteArrayOf(-64, 0, 64))
        slices.end()
        assertEquals(listOf(2, 2), heard.map { it.size })
        assertArrayEquals(floatArrayOf(.5f, -.5f), heard[0], 0f)
        assertArrayEquals(floatArrayOf(.5f, 0f), heard[1], 0f)
    }

    @Test
    fun `English has no voice of Google`() {
        assertSame(own, GoogleVoice.openOr(context, VoiceLanguage.EN, Speaker.WOMAN) { own })
    }

    @Test
    fun `Cardo's own voice speaks until Google's comes to the phone`() {
        val missing = mutableSetOf(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        val woman = woman(missing)
        val (voice, app) = open()
        ShadowTextToSpeech.addVoice(woman)
        voice.generate("Son las tres") { true }
        assertEquals(listOf("Son las tres"), said)
        assertFalse(voice.spent)
        // Choosing it makes Google's app download it.
        assertEquals(woman, app.currentVoice)

        missing.clear()
        voice.generate("Son las cuatro") { true }
        // This stand-in for Android has no app that answers, which shows that it was asked now.
        assertTrue(voice.spent)
        assertEquals(listOf("Son las tres", "Son las cuatro"), said)

        voice.close()
        assertTrue(app.isShutdown)
        assertEquals(1, closed)
    }

    @Test
    fun `a voice of Google that is there and says nothing is not asked again`() {
        ShadowTextToSpeech.addVoice(woman(emptySet()))
        val voice = open().first
        voice.generate("Son las tres") { true }
        assertFalse(voice.spent)
        assertEquals(listOf("Son las tres"), said)
    }

    private fun woman(features: Set<String>) = Voice("es-es-x-eec-local", Locale.forLanguageTag("es-ES"), Voice.QUALITY_HIGH, Voice.LATENCY_LOW, false, features)

    private fun open(): Pair<VoiceModel, ShadowTextToSpeech> {
        val opening = CompletableFuture.supplyAsync { GoogleVoice.openOr(context, VoiceLanguage.ES, Speaker.WOMAN) { own } }
        while (ShadowTextToSpeech.getLastTextToSpeechInstance() == null) Thread.sleep(5)
        val app = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        app.onInitListener.onInit(TextToSpeech.SUCCESS)
        return opening.get() to app
    }
}
