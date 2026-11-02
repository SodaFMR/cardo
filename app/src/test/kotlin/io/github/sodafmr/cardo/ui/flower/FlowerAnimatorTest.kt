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
import io.github.sodafmr.cardo.ui.theme.Motion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Runs [FlowerAnimator] on virtual time: a [MonotonicFrameClock] that ticks every [FRAME_MS] of the test
 * scheduler's clock, so springs and tweens advance exactly as they would at 60 Hz.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FlowerAnimatorTest {

    /**
     * Bracts unfold over 250 ms, then the filaments bloom over 450 ms: no filament moves before 250 ms, and the bud is
     * fully open at the first frame at or after 700 ms. Animation time starts at the clock's first frame (16 ms in).
     */
    @Test
    fun appearUnfoldsBractsThenBloomsAndIsOpenBy700ms() = flowerTest { animator ->
        launch { animator.animateTo(FlowerState.Appear) }
        var bloomedBy300 = false
        while (true) {
            advanceTimeBy(FRAME_MS)
            runCurrent()
            val animMs = currentTime - FRAME_MS
            if (animMs < Motion.BRACTS_MS) {
                assertTrue("bloom started at $animMs ms", animator.bloom.all { it == 0f })
            } else {
                assertEquals("bracts open at $animMs ms", 1f, animator.bractOpen, 0f)
            }
            if (animMs <= 300) bloomedBy300 = animator.bloom.any { it > 0f }
            if (animMs >= 700) break
        }
        assertTrue("filaments bloom right after the bracts", bloomedBy300)
        assertEquals(1f, animator.rise, 0f)
        assertTrue(animator.bloom.joinToString(), animator.bloom.all { it == 1f })
    }

    @Test
    fun appearUnfoldsBractsBeforeFilamentsBloom() = flowerTest { animator ->
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(130)
        assertTrue(animator.bractOpen > 0.3f)
        assertTrue(animator.bloom.all { it == 0f })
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
        assertTrue(animator.bloom.all { it == 0f })
        samples.assertNoJumpsAbove(0.2f)
    }

    @Test
    fun dismissAfterFullBloomRetractsThenSinks() = flowerTest { animator ->
        val samples = sample(animator)
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(800)
        launch { animator.animateTo(FlowerState.Dismiss) }
        advanceTimeBy(1500)
        runCurrent()
        assertEquals(0f, animator.rise, 0f)
        assertEquals(0f, animator.bloomProgress, 0f)
        samples.assertNoJumpsAbove(0.2f, skipBloom = true)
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
        advanceTimeBy(1500)
        samples.assertNoJumpsAbove(0.2f)
        assertEquals(1f, animator.rise, 0f)
        assertTrue(animator.bloom.all { it == 1f })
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
    fun levelOnlyDrivesTheCrownWhileListeningOrSpeaking() = flowerTest { animator ->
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

    @Test
    fun fullMotionSwaysAndReleasesSeeds() = flowerTest { animator ->
        val frames = launch { animator.runFrames() }
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(800)
        launch { animator.animateTo(FlowerState.Listening) }
        var maxSway = 0f
        repeat(150) { advanceTimeBy(FRAME_MS); maxSway = maxOf(maxSway, abs(animator.sway)) }
        assertTrue("sway $maxSway", maxSway in 1f..3f)

        launch { animator.animateTo(FlowerState.Success) }
        var maxSeeds = 0f
        repeat(80) { advanceTimeBy(FRAME_MS); maxSeeds = maxOf(maxSeeds, animator.seedsProgress) }
        assertTrue(maxSeeds > 0.5f)
        frames.cancel()
    }

    @Test
    fun thinkingSendsAHueWaveAroundTheCrown() = flowerTest { animator ->
        val frames = launch { animator.runFrames() }
        launch { animator.animateTo(FlowerState.Thinking) }
        advanceTimeBy(600)
        assertEquals(1f, animator.wave, 0.01f)
        val start = animator.hueShift
        advanceTimeBy(400)
        // ~1.2 rev/s: 0.4 s moves the wave ~0.48 of a turn.
        val moved = ((animator.hueShift - start) % 1f + 1f) % 1f
        assertEquals(0.48f, moved, 0.05f)
        frames.cancel()
    }

    @Test
    fun errorDesaturatesByThirtyPercentAndDroops() = flowerTest { animator ->
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(800)
        launch { animator.animateTo(FlowerState.Error) }
        advanceTimeBy(450)
        assertEquals(0.3f, animator.desaturate, 0.001f)
        assertEquals(1f, animator.droop, 0.001f)
    }

    @Test
    fun reducedMotionHasNoSwayAndSkipsSeedsButStillShowsState() = flowerTest(reducedMotion = true) { animator ->
        val frames = launch { animator.runFrames() }
        launch { animator.animateTo(FlowerState.Appear) }
        advanceTimeBy(800)
        assertEquals(1f, animator.rise, 0f)
        assertEquals(1f, animator.alpha, 0f)
        assertTrue("a static bloom, not a bud", animator.bloom.all { it == 1f })

        launch { animator.animateTo(FlowerState.Listening) }
        animator.setLevel(1f)
        advanceTimeBy(400)
        val listeningGlow = animator.glow
        launch { animator.animateTo(FlowerState.Speaking) }
        advanceTimeBy(400)
        assertEquals("static speaking tint", 1f, animator.speak, 0.01f)
        assertTrue("speaking glows clearly brighter", animator.glow >= listeningGlow + 0.4f)
        launch { animator.animateTo(FlowerState.Listening) }
        repeat(120) {
            advanceTimeBy(FRAME_MS)
            assertEquals(0f, animator.sway, 0f)
            assertEquals(0f, animator.amplitude, 0f)
        }

        launch { animator.animateTo(FlowerState.Thinking) }
        advanceTimeBy(600)
        assertEquals("static thinking tint", 1f, animator.wave, 0.01f)
        val hue = animator.hueShift
        advanceTimeBy(500)
        assertEquals("no travelling wave", hue, animator.hueShift, 0f)

        launch { animator.animateTo(FlowerState.Success) }
        repeat(120) {
            advanceTimeBy(FRAME_MS)
            assertEquals(0f, animator.seedsProgress, 0f)
        }

        launch { animator.animateTo(FlowerState.Error) }
        advanceTimeBy(600)
        assertEquals(0.3f, animator.desaturate, 0.001f)
        assertEquals("no droop motion", 0f, animator.droop, 0f)
        assertTrue("error glow nearly dark", animator.glow <= listeningGlow - 0.4f)

        launch { animator.animateTo(FlowerState.Dismiss) }
        advanceTimeBy(1000)
        assertEquals(0f, animator.alpha, 0f)
        assertEquals(0f, animator.rise, 0f)
        frames.cancel()
    }

    // --- harness -------------------------------------------------------------------------------------

    private class VirtualFrameClock(private val scheduler: TestCoroutineScheduler) : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            delay(FRAME_MS)
            return onFrame(scheduler.currentTime * 1_000_000L)
        }
    }

    private fun flowerTest(reducedMotion: Boolean = false, body: suspend TestScope.(FlowerAnimator) -> Unit) {
        val scheduler = TestCoroutineScheduler()
        runTest(StandardTestDispatcher(scheduler) + VirtualFrameClock(scheduler)) {
            val animator = FlowerAnimator(reducedMotion)
            body(animator)
            coroutineContext[Job]?.children?.forEach { it.cancel() }
        }
    }

    /** Snapshot of every scalar the drawer reads, taken once per frame. */
    private class Samples {
        val frames = mutableListOf<FloatArray>()
        val bloomColumns = mutableListOf<FloatArray>()

        fun assertNoJumpsAbove(limit: Float, skipBloom: Boolean = false) {
            assertTrue(frames.size > 10)
            for (f in 1 until frames.size) {
                frames[f].indices.forEach { k ->
                    val jump = abs(frames[f][k] - frames[f - 1][k])
                    assertTrue("scalar $k jumped $jump at frame $f", jump <= limit)
                }
                if (!skipBloom) {
                    bloomColumns[f].indices.forEach { i ->
                        val jump = abs(bloomColumns[f][i] - bloomColumns[f - 1][i])
                        assertTrue("bloom[$i] jumped $jump at frame $f", jump <= limit)
                    }
                }
            }
        }
    }

    private fun CoroutineScope.sample(a: FlowerAnimator): Samples {
        val samples = Samples()
        launch {
            while (true) {
                samples.frames += floatArrayOf(
                    a.rise, a.bractOpen, a.glow, a.droop, a.desaturate, a.brighten, a.wave, a.alpha, a.sway / 3f,
                )
                samples.bloomColumns += a.bloom.copyOf()
                delay(FRAME_MS)
            }
        }
        return samples
    }

    private companion object {
        const val FRAME_MS = 16L
    }
}
