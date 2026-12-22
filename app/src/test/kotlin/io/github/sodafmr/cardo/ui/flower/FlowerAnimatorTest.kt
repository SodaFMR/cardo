package io.github.sodafmr.cardo.ui.flower

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

/**
 * Runs [FlowerAnimator] on virtual time: a [MonotonicFrameClock] that ticks every [FRAME_MS] of the test
 * scheduler's clock, so springs and tweens advance exactly as they would at 60 Hz.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FlowerAnimatorTest {

    /** The closed bud clears the edge first; the bloom then opens on its spring, overshoots once and settles. */
    @Test
    fun appearRisesAsABudThenOpens() = flowerTest { animator ->
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(70)
        assertTrue("bud is rising", animator.rise > 0.05f)
        assertEquals("still closed", 0f, animator.bloom, 0f)
        var peak = 0f
        repeat(120) {
            advanceTimeBy(FRAME_MS)
            peak = maxOf(peak, animator.bloom)
        }
        runCurrent()
        assertTrue("the florets overshoot as they open: $peak", peak > 1.02f && peak < 1.15f)
        assertEquals(1f, animator.rise, 0.01f)
        assertEquals(1f, animator.bloom, 0.01f)
        assertTrue(animator.present)
    }

    @Test
    fun dismissMidAppearSinksBelowTheEdgeWithoutJumps() = flowerTest { animator ->
        val samples = sample(animator)
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(150)
        assertTrue("bud is mid-rise", animator.rise in 0.2f..1.1f)
        launch { animator.animateTo(FlowerState.Dismiss) }
        advanceTimeBy(1500)
        runCurrent()
        assertEquals(0f, animator.rise, 0f)
        assertEquals(0f, animator.bloom, 0.01f)
        assertFalse(animator.present)
        samples.assertNoJumpsAbove(0.2f)
    }

    @Test
    fun dismissAfterFullBloomClosesToABudThenSinks() = flowerTest { animator ->
        val samples = sample(animator)
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(2000)
        launch { animator.animateTo(FlowerState.Dismiss) }
        advanceTimeBy(110)
        assertTrue("closing first: bloom ${animator.bloom}", animator.bloom < 0.8f)
        assertTrue("not sinking yet: rise ${animator.rise}", animator.rise > 0.95f)
        advanceTimeBy(1500)
        runCurrent()
        assertEquals(0f, animator.rise, 0f)
        assertEquals(0f, animator.bloom, 0.01f)
        assertFalse(animator.present)
        samples.assertNoJumpsAbove(0.2f)
    }

    @Test
    fun rapidListeningThinkingSuccessNeverSnaps() = flowerTest { animator ->
        val samples = sample(animator)
        val frames = launch { animator.runFrames() }
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(800)
        launch { animator.animateTo(FlowerState.Listening) }
        advanceTimeBy(50)
        launch { animator.animateTo(FlowerState.Thinking) }
        advanceTimeBy(50)
        launch { animator.animateTo(FlowerState.Success) }
        advanceTimeBy(50)
        launch { animator.animateTo(FlowerState.Thinking) }
        advanceTimeBy(2500)
        samples.assertNoJumpsAbove(0.2f)
        assertEquals(1f, animator.rise, 0.01f)
        assertEquals(1f, animator.bloom, 0.01f)
        frames.cancel()
    }

    @Test
    fun levelAttackIsFastAndReleaseIsSlower() = flowerTest { animator ->
        val frames = launch { animator.runFrames() }
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(800)
        launch { animator.animateTo(FlowerState.Listening) }
        advanceTimeBy(100)
        assertEquals(0f, animator.amplitude, 0.01f)

        animator.setLevel(1f)
        val attackStart = currentTime
        while (animator.amplitude < 0.6f) advanceTimeBy(1)
        val attackMs = currentTime - attackStart
        assertTrue("attack took $attackMs ms", attackMs <= 60)

        advanceTimeBy(400)
        animator.setLevel(0f)
        val releaseStart = currentTime
        while (animator.amplitude > 0.4f) advanceTimeBy(1)
        val releaseMs = currentTime - releaseStart
        assertTrue("release $releaseMs ms vs attack $attackMs ms", releaseMs > attackMs)
        frames.cancel()
    }

    @Test
    fun levelOnlyDrivesTheBloomWhileListeningOrSpeaking() = flowerTest { animator ->
        val frames = launch { animator.runFrames() }
        launch { animator.animateTo(FlowerState.Thinking) }
        animator.setLevel(1f)
        advanceTimeBy(300)
        assertEquals(0f, animator.amplitude, 0.01f)
        launch { animator.animateTo(FlowerState.Speaking) }
        advanceTimeBy(100)
        assertTrue(animator.amplitude > 0.6f)
        frames.cancel()
    }

    /** The waves the florets show are the voice of a moment ago: the rim hears what the core heard before it. */
    @Test
    fun levelHistoryReachesTheRimLater() = flowerTest { animator ->
        val frames = launch { animator.runFrames() }
        launch { animator.animateTo(FlowerState.Listening) }
        advanceTimeBy(600)
        animator.setLevel(1f)
        advanceTimeBy(130)
        val rim = FlowerMotion.HISTORY - 8
        assertTrue("core is loud: ${animator.levelAgo(0)}", animator.levelAgo(0) > 0.7f)
        assertEquals("rim has not heard it yet", 0f, animator.levelAgo(rim), 0.02f)
        advanceTimeBy(600)
        assertTrue("rim is loud now: ${animator.levelAgo(rim)}", animator.levelAgo(rim) > 0.7f)
        assertTrue(animator.levelShift in 0f..1f)
        frames.cancel()
    }

    @Test
    fun successBrightensAndReleasesSeedsOnce() = flowerTest { animator ->
        val frames = launch { animator.runFrames() }
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(800)
        launch { animator.animateTo(FlowerState.Success) }
        var maxSeeds = 0f
        var maxBright = 0f
        repeat(80) {
            advanceTimeBy(FRAME_MS)
            maxSeeds = maxOf(maxSeeds, animator.seedsProgress)
            maxBright = maxOf(maxBright, animator.brighten)
        }
        assertTrue("seeds flew: $maxSeeds", maxSeeds > 0.9f)
        assertTrue("it flashed: $maxBright", maxBright > 0.8f)
        advanceTimeBy(1500)
        assertEquals("the seeds are gone", 0f, animator.seedsProgress, 0f)
        assertEquals("and so is the flash", 0f, animator.brighten, 0.02f)
        frames.cancel()
    }

    @Test
    fun thinkingSendsASwirlAroundTheBloom() = flowerTest { animator ->
        val frames = launch { animator.runFrames() }
        launch { animator.animateTo(FlowerState.Thinking) }
        advanceTimeBy(1200)
        assertEquals(1f, animator.wave, 0.02f)
        val start = animator.swirl
        advanceTimeBy(400)
        // 0.4 rev/s: 0.4 s moves the swirl 0.16 of a turn.
        val moved = ((animator.swirl - start) % 1f + 1f) % 1f
        assertEquals(0.16f, moved, 0.03f)
        frames.cancel()
    }

    @Test
    fun errorDesaturatesByThirtyPercentAndFoldsIn() = flowerTest { animator ->
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(800)
        launch { animator.animateTo(FlowerState.Error) }
        advanceTimeBy(1200)
        assertEquals(0.3f, animator.desaturate, 0.005f)
        assertEquals(1f, animator.fold, 0.02f)
        launch { animator.animateTo(FlowerState.Listening) }
        advanceTimeBy(1500)
        assertEquals("it opens again", 0f, animator.fold, 0.02f)
    }

    /** Idle time is what makes the renderer draw: once the flower is out of sight it must stand still. */
    @Test
    fun timeStopsOnceTheFlowerIsGone() = flowerTest { animator ->
        val frames = launch { animator.runFrames() }
        launch { animator.animateTo(FlowerState.Listening) }
        advanceTimeBy(500)
        val running = animator.time
        advanceTimeBy(200)
        assertTrue(animator.time > running)

        launch { animator.animateTo(FlowerState.Dismiss) }
        advanceTimeBy(2000)
        assertFalse(animator.present)
        val stopped = animator.time
        advanceTimeBy(500)
        assertEquals(stopped, animator.time, 0f)
        frames.cancel()
    }

    @Test
    fun reducedMotionIsAStillBloomThatOnlyChangesColour() = flowerTest(reducedMotion = true) { animator ->
        val frames = launch { animator.runFrames() }
        assertFalse(animator.present)
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(800)
        assertEquals(1f, animator.rise, 0f)
        assertEquals(1f, animator.alpha, 0f)
        assertEquals("an open bloom, not a bud", 1f, animator.bloom, 0f)
        assertTrue(animator.present)

        launch { animator.animateTo(FlowerState.Listening) }
        animator.setLevel(1f)
        advanceTimeBy(400)
        val listeningGlow = animator.glow
        val frozen = animator.time
        launch { animator.animateTo(FlowerState.Speaking) }
        advanceTimeBy(400)
        assertEquals("static speaking tint", 1f, animator.speak, 0.01f)
        assertTrue("speaking glows clearly brighter", animator.glow >= listeningGlow + 0.4f)
        launch { animator.animateTo(FlowerState.Listening) }
        repeat(120) {
            advanceTimeBy(FRAME_MS)
            assertEquals("nothing moves", frozen, animator.time, 0f)
            assertEquals(0f, animator.amplitude, 0f)
        }

        launch { animator.animateTo(FlowerState.Thinking) }
        advanceTimeBy(600)
        assertEquals("static thinking tint", 1f, animator.wave, 0.01f)
        assertEquals("no travelling swirl", 0f, animator.swirl, 0f)

        launch { animator.animateTo(FlowerState.Success) }
        repeat(120) {
            advanceTimeBy(FRAME_MS)
            assertEquals(0f, animator.seedsProgress, 0f)
        }

        launch { animator.animateTo(FlowerState.Error) }
        advanceTimeBy(600)
        assertEquals(0.3f, animator.desaturate, 0.001f)
        assertEquals("no folding motion", 0f, animator.fold, 0f)
        assertTrue("error glow nearly dark", animator.glow <= listeningGlow - 0.4f)

        launch { animator.animateTo(FlowerState.Dismiss) }
        advanceTimeBy(1000)
        assertEquals(0f, animator.alpha, 0f)
        assertEquals(0f, animator.rise, 0f)
        assertFalse(animator.present)
        frames.cancel()
    }

    /**
     * Not a check: with `CARDO_FLOWER_FRAMES=<dir>` set, plays every state on the real animator at 60 Hz and writes
     * what the renderer would be given each frame as JSON (see `FlowerUniformsTest.writesStillsWhenAsked`).
     */
    @Test
    fun writesClipsWhenAsked() {
        val dir = System.getenv("CARDO_FLOWER_FRAMES") ?: return
        val (width, height) = frameSize()
        val lod = FlowerLod.forSize(minOf(width, height))
        val out = FloatArray(FlowerUniforms.SIZE)
        // Syllables in bursts with pauses between words, like speech.
        fun voice(ms: Long): Float {
            val t = ms / 1000f
            val syllable = abs(sin(t * 9.4f)) * (0.55f + 0.45f * sin(t * 2.3f + 1f))
            return (syllable * if (sin(t * 1.1f) > -0.55f) 1f else 0.1f).coerceIn(0f, 1f)
        }
        // Each clip: the states played before recording starts, then the recorded ones, with how long each lasts.
        val clips = listOf(
            Clip("appear", emptyList(), listOf(FlowerState.Appear to 1300L)),
            Clip("listening", listOf(FlowerState.Appear to 1500L), listOf(FlowerState.Listening to 3200L)),
            Clip("listening_quiet", listOf(FlowerState.Appear to 1500L), listOf(FlowerState.Listening to 3200L), loudness = 0.15f),
            Clip("thinking", listOf(FlowerState.Appear to 1200L, FlowerState.Listening to 1200L), listOf(FlowerState.Thinking to 3000L)),
            Clip("speaking", listOf(FlowerState.Appear to 1200L, FlowerState.Thinking to 1200L), listOf(FlowerState.Speaking to 3200L)),
            Clip("success", listOf(FlowerState.Appear to 1500L), listOf(FlowerState.Success to 1600L)),
            Clip("error", listOf(FlowerState.Appear to 1200L, FlowerState.Listening to 800L), listOf(FlowerState.Error to 1600L)),
            Clip("dismiss", listOf(FlowerState.Appear to 1500L), listOf(FlowerState.Dismiss to 500L)),
            Clip(
                "session",
                emptyList(),
                listOf(
                    FlowerState.Appear to 1200L, FlowerState.Listening to 2600L, FlowerState.Thinking to 2000L,
                    FlowerState.Speaking to 2400L, FlowerState.Success to 1400L, FlowerState.Dismiss to 900L,
                ),
            ),
        )
        File(dir).mkdirs()
        for (clip in clips) flowerTest(hz = 60) { animator ->
            val frames = mutableListOf<String>()
            launch { animator.runFrames { clip.loudness * voice(currentTime) } }
            var recording = false
            var frame = 0L
            for ((state, ms) in clip.before + listOf(null to 0L) + clip.recorded) {
                if (state == null) {
                    recording = true
                    continue
                }
                launch { animator.animateTo(state) }
                val until = currentTime + ms
                while (currentTime < until) {
                    frame++
                    advanceTimeBy(frame * 1000 / 60 - currentTime)
                    if (recording) {
                        FlowerUniforms.fill(animator, width, height, lod, out)
                        frames += frameJson("%s_%03d".format(clip.name, frames.size), lod, out)
                    }
                }
            }
            File(dir, clip.name + ".json").writeText(frames.joinToString(",\n", "[", "]"))
        }
    }

    private class Clip(
        val name: String,
        val before: List<Pair<FlowerState, Long>>,
        val recorded: List<Pair<FlowerState, Long>>,
        val loudness: Float = 0.9f,
    )

    // --- harness -------------------------------------------------------------------------------------

    /** Ticks every [FRAME_MS], or on the millisecond nearest each frame of [hz] when given. */
    private class VirtualFrameClock(private val scheduler: TestCoroutineScheduler, private val hz: Int?) : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            if (hz == null) {
                delay(FRAME_MS)
            } else {
                val now = scheduler.currentTime
                var frame = now * hz / 1000 + 1
                while (frame * 1000 / hz <= now) frame++
                delay(frame * 1000 / hz - now)
            }
            return onFrame(scheduler.currentTime * 1_000_000L)
        }
    }

    private fun flowerTest(reducedMotion: Boolean = false, hz: Int? = null, body: suspend TestScope.(FlowerAnimator) -> Unit) {
        val scheduler = TestCoroutineScheduler()
        runTest(StandardTestDispatcher(scheduler) + VirtualFrameClock(scheduler, hz)) {
            val animator = FlowerAnimator(reducedMotion)
            body(animator)
            coroutineContext[Job]?.children?.forEach { it.cancel() }
        }
    }

    /** Snapshot of every scalar the renderer reads, taken once per frame. */
    private class Samples {
        val frames = mutableListOf<FloatArray>()

        fun assertNoJumpsAbove(limit: Float) {
            assertTrue(frames.size > 10)
            for (f in 1 until frames.size) {
                frames[f].indices.forEach { k ->
                    val jump = abs(frames[f][k] - frames[f - 1][k])
                    assertTrue("scalar $k jumped $jump at frame $f", jump <= limit)
                }
            }
        }
    }

    private fun CoroutineScope.sample(a: FlowerAnimator): Samples {
        val samples = Samples()
        launch {
            while (true) {
                samples.frames += floatArrayOf(a.rise, a.bloom, a.glow, a.fold, a.desaturate, a.brighten, a.wave, a.alpha, a.speak)
                delay(FRAME_MS)
            }
        }
        return samples
    }

    private companion object {
        const val FRAME_MS = 16L
    }
}
