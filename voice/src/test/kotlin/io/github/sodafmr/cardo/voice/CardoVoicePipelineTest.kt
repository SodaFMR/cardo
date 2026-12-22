package io.github.sodafmr.cardo.voice

import io.github.sodafmr.cardo.voice.VoiceEvent.Dismissed.Reason
import io.github.sodafmr.cardo.voice.audio.AudioSource
import io.github.sodafmr.cardo.voice.audio.AudioUnavailableException
import io.github.sodafmr.cardo.voice.audio.SAMPLE_RATE
import io.github.sodafmr.cardo.voice.engine.EndpointDetector
import io.github.sodafmr.cardo.voice.engine.Sensitivity
import io.github.sodafmr.cardo.voice.engine.SpeechRecognizer
import io.github.sodafmr.cardo.voice.engine.WakeHit
import io.github.sodafmr.cardo.voice.engine.WakeWordDetector
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fakes use sound as a script. Each 20 ms block holds one value: 0 is silence, [HIT] fires the wake detector with certainty,
 * [MAYBE] fires it with doubt, and any other value is the index of a spoken word.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CardoVoicePipelineTest {
    private class Script(vararg steps: Pair<Float, Double>) : AudioSource {
        private val blocks = steps.flatMap { (value, seconds) -> List((seconds * 50).toInt()) { value } }
        var at = 0
        var starts = 0
        var open = false
        var failAt = -1
        override var available = true
        override var silenced = false
        override val deviceSampleRate = SAMPLE_RATE

        override fun start() {
            starts++
            open = true
        }

        override fun read(buffer: FloatArray): Int {
            if (at == failAt) {
                failAt = -1
                throw AudioUnavailableException("gone")
            }
            if (at >= blocks.size) return -1
            buffer.fill(blocks[at++])
            return buffer.size
        }

        override fun stop() {
            open = false
        }
    }

    private class Fakes(language: VoiceLanguage) : ListeningEngines {
        val seeds = mutableListOf<Int>()
        var openUtterances = 0

        /** The recogniser may write the beginning in another way when it has heard everything. */
        var rewrite: (String) -> String = { it }

        override val wake = object : WakeWordDetector {
            override var sensitivity = Sensitivity.NORMAL
            override var bareName = false
            override fun accept(samples: FloatArray, n: Int) = when (samples[0]) {
                HIT -> WakeHit(1f, certain = true)
                MAYBE -> WakeHit(0.5f, certain = false)
                else -> null
            }
            override fun reset() = Unit
            override fun close() = Unit
        }
        override val endpoint = object : EndpointDetector {
            override fun accept(samples: FloatArray, n: Int) = samples[0] != 0f
            override fun reset() = Unit
            override fun close() = Unit
        }
        override val recognizer = object : SpeechRecognizer {
            override fun open() = object : SpeechRecognizer.Utterance {
                private val said = LinkedHashSet<String>()

                init {
                    openUtterances++
                    seeds += 0
                }

                override fun accept(samples: FloatArray, n: Int): String {
                    if (n > 320) seeds[seeds.lastIndex] = n
                    for (i in 0 until n step 320) WORDS[samples[i]]?.let { said += it }
                    return said.joinToString(" ")
                }

                override fun finish(silence: Int) = rewrite(said.joinToString(" "))

                override fun close() {
                    openUtterances--
                }
            }

            override fun close() = Unit
        }
        override val wakeText = WakeText(language)
        override var lead = FloatArray(0)
    }

    private class Run(scope: TestScope, val script: Script) {
        val engines = Fakes(VoiceLanguage.EN)
        val events = mutableListOf<VoiceEvent>()
        private val background: CoroutineScope = scope.backgroundScope
        val pipeline = CardoVoicePipeline(engines, background, StandardTestDispatcher(scope.testScheduler))

        init {
            background.launch(UnconfinedTestDispatcher(scope.testScheduler)) { pipeline.events.collect { events += it } }
        }

        val results get() = events.filter { it !is VoiceEvent.Partial }
    }

    @Test
    fun `wake phrase and command`() = runTest {
        val run = Run(this, Script(0f to 2.0, PHRASE to 0.8, HIT to 0.02, 0f to 0.1, TIMER to 1.0, 0f to 1.0))
        run.pipeline.start(run.script)
        assertEquals(VoiceState.IDLE, run.pipeline.state.value)
        runCurrent()
        assertEquals(listOf(VoiceEvent.WakeDetected, VoiceEvent.Transcribed("set a timer", true, 1700)), run.results)
        assertEquals(listOf(VoiceEvent.Partial("set a timer")), run.events - run.results.toSet())
        assertEquals("the recogniser starts 1.6 s before the hit", listOf(CardoVoicePipeline.PRE_ROLL), run.engines.seeds)
        assertEquals(0, run.engines.openUtterances)
    }

    @Test
    fun `the phrase alone waits five seconds for a command`() = runTest {
        val said = Run(this, Script(0f to 2.0, PHRASE to 0.8, HIT to 0.02, 0f to 4.8, TIMER to 1.0, 0f to 1.0))
        said.pipeline.start(said.script)
        val silent = Run(this, Script(0f to 2.0, PHRASE to 0.8, HIT to 0.02, 0f to 7.0))
        silent.pipeline.start(silent.script)
        runCurrent()
        assertEquals("set a timer", (said.results.last() as VoiceEvent.Transcribed).text)
        assertEquals(listOf(VoiceEvent.WakeDetected, VoiceEvent.NoSpeech), silent.results)
    }

    @Test
    fun `a sentence with nothing before it starts after some quiet`() = runTest {
        val asked = Run(this, Script(TIMER to 1.0, 0f to 1.0))
        val woken = Run(this, Script(0f to 2.0, PHRASE to 0.8, HIT to 0.02, 0f to 2.0, TIMER to 1.0, 0f to 1.0))
        for (run in listOf(asked, woken)) {
            run.engines.lead = FloatArray(8000)
            run.pipeline.start(run.script)
        }
        asked.pipeline.captureNow()
        runCurrent()
        assertEquals(listOf(8000), asked.engines.seeds)
        assertEquals("the phrase has the room before it", CardoVoicePipeline.PRE_ROLL, woken.engines.seeds.first())
        assertEquals("the command after a pause does not", 8000, woken.engines.seeds.last())
    }

    @Test
    fun `a doubtful hit needs the words of the phrase`() = runTest {
        val real = Run(this, Script(0f to 2.0, PHRASE to 0.8, MAYBE to 0.02, TIMER to 1.0, 0f to 1.0))
        real.pipeline.start(real.script)
        val false1 = Run(this, Script(0f to 2.0, OTHER to 0.8, MAYBE to 0.02, TIMER to 1.0, 0f to 1.0, PHRASE to 0.8, HIT to 0.02, 0f to 5.0))
        false1.pipeline.start(false1.script)
        runCurrent()
        assertEquals(VoiceEvent.WakeDetected, real.results.first())
        assertEquals("set a timer", (real.results.last() as VoiceEvent.Transcribed).text)
        assertEquals("nothing is shown for the false one", listOf(VoiceEvent.WakeDetected, VoiceEvent.NoSpeech), false1.results)
    }

    @Test
    fun `a certain hit without the phrase in the text closes the panel`() = runTest {
        val run = Run(this, Script(0f to 2.0, OTHER to 0.8, HIT to 0.02, TIMER to 1.0, 0f to 1.0))
        run.pipeline.start(run.script)
        runCurrent()
        assertEquals(listOf(VoiceEvent.WakeDetected, VoiceEvent.Dismissed(Reason.NO_WAKE_PHRASE)), run.results)
    }

    @Test
    fun `a phrase that was read once may change but not into another name`() = runTest {
        fun ending(phrase: String) = Run(this, Script(0f to 2.0, PHRASE to 0.8, MAYBE to 0.02, TIMER to 1.0, 0f to 1.0)).apply {
            engines.rewrite = { it.replace("Hey Cardo,", phrase) }
            pipeline.start(script)
        }
        val garbled = ending("Tay carve,")
        val another = ending("Hey Carlos,")
        runCurrent()
        assertEquals("set a timer", (garbled.results.last() as VoiceEvent.Transcribed).text)
        assertEquals(VoiceEvent.Dismissed(Reason.NO_WAKE_PHRASE), another.results.last())
    }

    @Test
    fun `captureNow needs no phrase and no voice check`() = runTest {
        val run = Run(this, Script(0f to 0.5, TIMER to 1.0, 0f to 1.0))
        run.pipeline.voiceCheck = Check(wake = false, end = false)
        run.pipeline.start(run.script)
        run.pipeline.captureNow()
        runCurrent()
        assertEquals("set a timer", (run.results.single() as VoiceEvent.Transcribed).text)
        assertFalse((run.results.single() as VoiceEvent.Transcribed).afterWake)
    }

    @Test
    fun `another voice is ignored at the phrase or dismissed at the end`() = runTest {
        val steps = arrayOf(0f to 2.0, PHRASE to 0.8, HIT to 0.02, TIMER to 1.0, 0f to 1.0)
        val early = Run(this, Script(*steps))
        early.pipeline.voiceCheck = Check(wake = false, end = true)
        early.pipeline.start(early.script)
        val late = Run(this, Script(*steps))
        val check = Check(wake = true, end = false)
        late.pipeline.voiceCheck = check
        late.pipeline.start(late.script)
        runCurrent()
        assertEquals(emptyList<VoiceEvent>(), early.events)
        assertEquals(VoiceEvent.Dismissed(Reason.OTHER_VOICE), late.results.last())
        assertTrue("the check hears the phrase and the command", check.heard > 2 * SAMPLE_RATE)
    }

    @Test
    fun `long speech is cut at fifteen seconds`() = runTest {
        val run = Run(this, Script(TIMER to 20.0))
        run.pipeline.start(run.script)
        run.pipeline.captureNow()
        runCurrent()
        assertEquals(15_020, (run.results.single() as VoiceEvent.Transcribed).audioMs)
    }

    @Test
    fun `noise without words gives up`() = runTest {
        val run = Run(this, Script(NOISE to 30.0))
        run.pipeline.start(run.script)
        run.pipeline.captureNow()
        runCurrent()
        assertEquals(VoiceEvent.NoSpeech, run.results.single())
    }

    @Test
    fun `it waits for the first word as long as it is told`() = runTest {
        for ((wait, expected) in listOf(2L to VoiceEvent.NoSpeech, 7L to VoiceEvent.Transcribed::class)) {
            val run = Run(this, Script(0f to 5.0, TIMER to 1.0, 0f to 1.0))
            run.pipeline.start(run.script)
            run.pipeline.captureNow(Duration.ofSeconds(wait))
            runCurrent()
            val result = run.results.single()
            assertTrue("$wait: $result", result == expected || result::class == expected)
        }
    }

    @Test
    fun `pause keeps the source open and ignores it`() = runTest {
        val run = Run(this, Script(0f to 1.0, HIT to 1.0, 0f to 1.0))
        run.pipeline.start(run.script)
        run.pipeline.pause()
        runCurrent()
        assertEquals(emptyList<VoiceEvent>(), run.events)
        assertEquals(1, run.script.starts)
        assertEquals("the file was read to its end", 150, run.script.at)
    }

    @Test
    fun `silenced audio is thrown away without closing the source`() = runTest {
        val run = Run(this, Script(HIT to 1.0))
        run.script.silenced = true
        run.pipeline.start(run.script)
        runCurrent()
        assertEquals(emptyList<VoiceEvent>(), run.events)
        assertEquals(1, run.script.starts)
    }

    @Test
    fun `a failure pauses and resume waits until the microphone is free`() = runTest {
        val run = Run(this, Script(0f to 2.0, PHRASE to 0.8, HIT to 0.02, TIMER to 1.0, 0f to 1.0))
        run.script.failAt = 50
        run.pipeline.start(run.script)
        runCurrent()
        assertTrue(run.events.single() is VoiceEvent.Failed)
        assertEquals(VoiceState.PAUSED, run.pipeline.state.value)
        assertFalse(run.script.open)

        run.script.available = false
        run.pipeline.resume()
        testScheduler.advanceTimeBy(10_000)
        runCurrent()
        assertEquals(1, run.script.starts)

        run.script.available = true
        testScheduler.advanceTimeBy(3_000)
        runCurrent()
        assertEquals(2, run.script.starts)
        assertEquals("set a timer", (run.results.last() as VoiceEvent.Transcribed).text)
    }

    @Test
    fun `changing the source keeps the state and closes the old one`() = runTest {
        val phone = Script(0f to 60.0)
        val run = Run(this, phone)
        run.pipeline.start(phone)
        run.pipeline.pause()
        val car = Script(TIMER to 1.0, 0f to 1.0)
        run.pipeline.start(car)
        run.pipeline.captureNow()
        runCurrent()
        assertFalse(phone.open)
        assertEquals("set a timer", (run.results.single() as VoiceEvent.Transcribed).text)
    }

    @Test
    fun `stop closes the source`() = runTest {
        val run = Run(this, Script(0f to 60.0))
        run.pipeline.start(run.script)
        run.pipeline.stop()
        runCurrent()
        assertFalse(run.script.open)
        assertEquals(VoiceState.IDLE, run.pipeline.state.value)
        assertEquals(0f, run.pipeline.level.value)
    }

    private class Check(private val wake: Boolean, private val end: Boolean) : VoiceCheck {
        var heard = 0
        override fun atWake(phrase: FloatArray) = wake
        override fun atEnd(speech: FloatArray): Boolean {
            heard = speech.size
            return end
        }
    }

    private companion object {
        const val HIT = 0.9f
        const val MAYBE = 0.8f
        const val PHRASE = 0.1f
        const val TIMER = 0.2f
        const val OTHER = 0.3f
        const val NOISE = 0.4f
        val WORDS = mapOf(PHRASE to "Hey Cardo,", TIMER to "set a timer", OTHER to "hey Robert")
    }
}
