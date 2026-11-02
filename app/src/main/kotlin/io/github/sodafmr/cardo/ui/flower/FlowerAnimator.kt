package io.github.sodafmr.cardo.ui.flower

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import io.github.sodafmr.cardo.ui.theme.Motion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** What the assistant is doing, as the flower shows it. */
enum class FlowerState { Hidden, Appear, Listening, Thinking, Speaking, Success, Error, Dismiss }

/** Every scalar the drawer reads for one frame. Implemented by the live [FlowerAnimator] and by fixed [FlowerFrame]s. */
internal interface FlowerPose {
    /** 0 = entirely below the bottom edge, 1 = resting (springs overshoot slightly). */
    val rise: Float

    /** 0 = closed bud, 1 = bracts open. */
    val bractOpen: Float

    /** Shared bloom timeline 0..1; each filament's own bloom is [FlowerGeometry.bloomAt]. */
    val bloomProgress: Float

    /** Smoothed level 0..1 that lengthens the filaments (up to +35%). */
    val amplitude: Float

    /** Position of the thinking hue wave around the crown, in turns. */
    val hueShift: Float

    /** Strength of the thinking tint: a travelling wave, or a static cool tint under reduced motion. */
    val wave: Float

    /** Glow intensity, about 0..1.4. */
    val glow: Float

    /** 0..1 filament droop (error). */
    val droop: Float

    /** 0..0.3 saturation drop (error). */
    val desaturate: Float

    /** 0..1 success brightening. */
    val brighten: Float

    /** 0..1 thistle-down flight; nothing is drawn at 0 or 1. */
    val seedsProgress: Float

    /** Current sway, degrees (±3). */
    val sway: Float

    /** Seconds of idle motion; drives per-filament noise. */
    val time: Float

    /** 0 = listening-style per-filament waveform, 1 = speaking-style uniform pulse. */
    val speak: Float

    /** Whole-flower opacity, used for reduced-motion crossfades. */
    val alpha: Float

    val reducedMotion: Boolean
}

/**
 * Drives the flower through its [FlowerState]s. All values are snapshot state, so reading them while drawing
 * redraws the flower when they change (draw phase only, no recomposition).
 *
 * - [animateTo] cancels the transition in flight and continues from the current values (and, for the rise, the current
 *   velocity), so Dismiss mid-Appear or Listening → Thinking → Success inside 150 ms never snaps.
 * - [runFrames] is the frame loop: level smoothing (60 ms attack, 150 ms release), idle time for sway, filament noise and the
 *   hue wave, and the seed flight. Keep it running while the flower is on screen.
 * - With [reducedMotion] there is no sway, no seeds, no level motion and no continuous animation: entering and leaving
 *   crossfade, and each state shows a static tint (thinking cooler, error greyer, success brighter).
 */
@Stable
class FlowerAnimator(
    override val reducedMotion: Boolean,
    private val geometry: FlowerGeometry = FlowerGeometry(),
) : FlowerPose {
    private val riseAnim = Animatable(0f)
    private val bractAnim = Animatable(0f)
    private val bloomAnim = Animatable(0f)
    private val glowAnim = Animatable(0f)
    private val waveAnim = Animatable(0f)
    private val droopAnim = Animatable(0f)
    private val desaturateAnim = Animatable(0f)
    private val brightenAnim = Animatable(0f)
    private val swayAnim = Animatable(0f)
    private val speakAnim = Animatable(0f)

    /** Full motion hides the flower below the edge and never fades it; reduced motion only fades. */
    private val alphaAnim = Animatable(if (reducedMotion) 0f else 1f)

    private val mutex = MutatorMutex()
    private var levelTarget = 0f
    private var amplitudeState by mutableFloatStateOf(0f)
    private var seedsState by mutableFloatStateOf(0f)
    private var timeState by mutableFloatStateOf(0f)
    private var clock = 0.0
    private var seedClock = -1f

    /** The state most recently asked for. */
    var state by mutableStateOf(FlowerState.Hidden)
        private set

    /** Per-filament bloom (0..1, briefly overshooting), in [FlowerGeometry] order. */
    val bloom = FloatArray(geometry.filamentCount)

    override val rise get() = riseAnim.value
    override val bractOpen get() = bractAnim.value
    override val bloomProgress get() = bloomAnim.value
    override val amplitude get() = amplitudeState
    override val wave get() = waveAnim.value
    override val droop get() = droopAnim.value
    override val desaturate get() = desaturateAnim.value
    override val brighten get() = brightenAnim.value
    override val seedsProgress get() = seedsState
    override val speak get() = speakAnim.value
    override val alpha get() = alphaAnim.value
    override val time get() = timeState
    override val hueShift get() = if (reducedMotion) 0f else FlowerMotion.hueShift(time)
    override val sway get() = if (reducedMotion) 0f else swayAnim.value * FlowerMotion.sway(time)
    override val glow get() = FlowerMotion.glow(glowAnim.value, wave, time, amplitude, speak, brighten)

    /**
     * Raw level (mic while listening, speech output while speaking), 0..1. The 60 ms attack / 150 ms release smoothing
     * into [amplitude] is applied by [runFrames] on every frame, so the frame loop must be running for the level to show.
     */
    fun setLevel(level: Float) {
        levelTarget = level.coerceIn(0f, 1f)
    }

    /** Moves to [target], interrupting whatever transition is running. Returns when the transition has settled. */
    suspend fun animateTo(target: FlowerState) {
        val riseVelocity = riseAnim.velocity
        mutex.mutate {
            state = target
            coroutineScope {
                if (reducedMotion) crossfadeTo(target) else moveTo(target, riseVelocity)
            }
        }
    }

    /** The frame loop. Reads [level] (if given) every frame. Returns only by cancellation. */
    suspend fun runFrames(level: (() -> Float)? = null) {
        if (reducedMotion) awaitCancellation()
        frameLevel = level
        lastFrameNanos = Long.MIN_VALUE
        try {
            while (true) withFrameNanos(onFrame)
        } finally {
            frameLevel = null
        }
    }

    private var frameLevel: (() -> Float)? = null
    private var lastFrameNanos = Long.MIN_VALUE

    /** Allocated once: the frame loop itself creates nothing per frame. */
    private val onFrame: (Long) -> Unit = { now ->
        val dt = if (lastFrameNanos == Long.MIN_VALUE) 0f else ((now - lastFrameNanos) / 1e9f).coerceIn(0f, MAX_FRAME_S)
        lastFrameNanos = now
        frameLevel?.let { setLevel(it()) }
        step(dt)
    }

    private fun step(dt: Float) {
        val follows = state == FlowerState.Appear || state == FlowerState.Listening || state == FlowerState.Speaking
        val target = if (follows) levelTarget else 0f
        val tau = if (target > amplitudeState) ATTACK_TAU_S else RELEASE_TAU_S
        amplitudeState += (target - amplitudeState) * (1f - exp(-dt / tau))

        // Idle time only runs while the flower can be seen, so a hidden or dismissed flower stops redrawing.
        val gone = (state == FlowerState.Hidden || state == FlowerState.Dismiss) && riseAnim.value <= 0f
        if (!gone) {
            clock = (clock + dt) % TIME_WRAP_S
            timeState = clock.toFloat()
        }

        if (seedClock >= 0f) {
            seedClock += dt
            val p = (seedClock - SEEDS_DELAY_S) / (Motion.SEEDS_MS / 1000f)
            if (p >= 1f) {
                seedClock = -1f
                seedsState = 0f
            } else {
                seedsState = p.coerceAtLeast(0f)
            }
        }
    }

    // --- full motion ---------------------------------------------------------------------------------

    private fun CoroutineScope.moveTo(target: FlowerState, riseVelocity: Float) {
        if (target == FlowerState.Hidden) {
            launch { snapAll(0f) }
            return
        }
        if (target == FlowerState.Dismiss) {
            dismiss(riseVelocity)
            return
        }
        launch { riseAnim.animateTo(1f, Motion.bloomSpring, riseVelocity) }
        val bractsLeft = 1f - bractAnim.value.coerceIn(0f, 1f)
        tweenTo(bractAnim, 1f, (Motion.BRACTS_MS * bractsLeft).roundToInt(), easing = EaseOutCubic)
        // Bracts unfold over 250 ms, then the filaments bloom (staggered) over 450 ms: open by 700 ms.
        tweenTo(
            bloomAnim, 1f, (Motion.BLOOM_MS * (1f - bloomAnim.value.coerceIn(0f, 1f))).roundToInt(),
            delayMs = (Motion.BRACTS_MS * bractsLeft).roundToInt(), easing = Linear,
        ) { refreshBloom() }

        launch { glowAnim.animateTo(restingGlow(target), Soft) }
        launch { waveAnim.animateTo(if (target == FlowerState.Thinking) 1f else 0f, Soft) }
        launch { speakAnim.animateTo(if (target == FlowerState.Speaking) 1f else 0f, Soft) }
        launch { swayAnim.animateTo(if (target == FlowerState.Error) 0.35f else 1f, Soft) }

        if (target == FlowerState.Error) {
            tweenTo(droopAnim, 1f, Motion.ERROR_MS, easing = EaseOutCubic)
            tweenTo(desaturateAnim, FlowerMotion.ERROR_DESATURATION, Motion.ERROR_MS, easing = EaseOutCubic)
        } else {
            launch { droopAnim.animateTo(0f, Soft) }
            launch { desaturateAnim.animateTo(0f, Soft) }
        }

        if (target == FlowerState.Success) {
            seedClock = 0f
            launch {
                brightenAnim.animateTo(1f, tween(BRIGHTEN_UP_MS, easing = FastOutSlowInEasing))
                brightenAnim.animateTo(0f, tween(BRIGHTEN_DOWN_MS, easing = FastOutSlowInEasing))
            }
        } else {
            launch { brightenAnim.animateTo(0f, Soft) }
        }
    }

    private fun CoroutineScope.dismiss(riseVelocity: Float) {
        tweenTo(bloomAnim, 0f, (Motion.RETRACT_MS * bloomAnim.value.coerceIn(0f, 1f)).roundToInt(), easing = FastOutSlowInEasing) {
            refreshBloom()
        }
        tweenTo(bractAnim, 0f, Motion.RETRACT_MS, easing = FastOutSlowInEasing)
        launch {
            // A settled flower first pulls its filaments most of the way in, then sinks; a moving one sinks at once,
            // keeping its momentum.
            val settled = abs(riseVelocity) < 0.5f && riseAnim.value > 0.9f
            if (settled) waitFrames(SINK_HOLD_MS)
            riseAnim.animateTo(0f, Motion.bloomSpring, if (settled) 0f else riseVelocity)
        }
        launch { glowAnim.animateTo(0f, tween(Motion.RETRACT_MS + 120, easing = FastOutSlowInEasing)) }
        launch { swayAnim.animateTo(0f, Soft) }
        launch { waveAnim.animateTo(0f, Soft) }
        launch { speakAnim.animateTo(0f, Soft) }
        launch { droopAnim.animateTo(0f, Soft) }
        launch { desaturateAnim.animateTo(0f, Soft) }
        launch { brightenAnim.animateTo(0f, Soft) }
    }

    // --- reduced motion: crossfades and static tints --------------------------------------------------

    private fun CoroutineScope.crossfadeTo(target: FlowerState) {
        if (target == FlowerState.Hidden) {
            launch { snapAll(0f) }
            return
        }
        if (target == FlowerState.Dismiss) {
            launch {
                alphaAnim.animateTo(0f, Crossfade)
                snapAll(0f)
            }
            return
        }
        launch {
            if (alphaAnim.value == 0f) {
                riseAnim.snapTo(1f)
                bractAnim.snapTo(1f)
                bloomAnim.snapTo(1f)
                refreshBloom()
            }
            alphaAnim.animateTo(1f, Crossfade)
        }
        launch { glowAnim.animateTo(reducedGlow(target), Crossfade) }
        launch { waveAnim.animateTo(if (target == FlowerState.Thinking) 1f else 0f, Crossfade) }
        launch { speakAnim.animateTo(if (target == FlowerState.Speaking) 1f else 0f, Crossfade) }
        launch { desaturateAnim.animateTo(if (target == FlowerState.Error) FlowerMotion.ERROR_DESATURATION else 0f, Crossfade) }
        launch {
            if (target == FlowerState.Success) {
                brightenAnim.animateTo(1f, Crossfade)
                brightenAnim.animateTo(0f, tween(CROSSFADE_MS, delayMillis = REDUCED_SUCCESS_HOLD_MS))
            } else {
                brightenAnim.animateTo(0f, Crossfade)
            }
        }
    }

    // --- helpers -------------------------------------------------------------------------------------

    private suspend fun snapAll(value: Float) {
        listOf(riseAnim, bractAnim, bloomAnim, glowAnim).forEach { it.snapTo(value) }
        alphaAnim.snapTo(if (reducedMotion) value else 1f)
        listOf(waveAnim, droopAnim, desaturateAnim, brightenAnim, swayAnim, speakAnim).forEach { it.snapTo(0f) }
        refreshBloom()
        seedClock = -1f
        seedsState = 0f
        amplitudeState = 0f
    }

    private fun CoroutineScope.tweenTo(
        anim: Animatable<Float, AnimationVector1D>,
        target: Float,
        durationMs: Int,
        delayMs: Int = 0,
        easing: Easing,
        onFrame: () -> Unit = {},
    ) = launch {
        if (anim.value == target) return@launch
        anim.animateTo(target, tween(durationMs.coerceAtLeast(1), delayMs.coerceAtLeast(0), easing)) { onFrame() }
        onFrame()
    }

    private fun refreshBloom() {
        val p = bloomAnim.value
        for (i in bloom.indices) bloom[i] = geometry.bloomAt(i, p)
    }

    /** Waits on the frame clock (not wall time), so tests on a virtual clock and the real choreographer agree. */
    private suspend fun waitFrames(ms: Int) {
        val start = withFrameNanos { it }
        var now = start
        while (now - start < ms * 1_000_000L) now = withFrameNanos { it }
    }

    private companion object {
        /** 60 ms attack: an exponential with a 30 ms time constant is at 86% after 60 ms. */
        const val ATTACK_TAU_S = 0.030f

        /** 150 ms release: 75 ms time constant, 86% of the way down after 150 ms. */
        const val RELEASE_TAU_S = 0.075f

        const val MAX_FRAME_S = 0.1f
        const val TIME_WRAP_S = 3600.0
        const val SINK_HOLD_MS = 140
        const val SEEDS_DELAY_S = 0.12f
        const val BRIGHTEN_UP_MS = 200
        const val BRIGHTEN_DOWN_MS = 520
        const val CROSSFADE_MS = 250
        const val REDUCED_SUCCESS_HOLD_MS = 700

        val Soft: AnimationSpec<Float> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow)
        val Crossfade: AnimationSpec<Float> = tween(CROSSFADE_MS, easing = FastOutSlowInEasing)
        val Linear = Easing { it }
    }
}

internal val EaseOutCubic = Easing { 1f - (1f - it) * (1f - it) * (1f - it) }

private fun restingGlow(state: FlowerState): Float = when (state) {
    FlowerState.Hidden, FlowerState.Dismiss -> 0f
    FlowerState.Thinking, FlowerState.Speaking -> 0.85f
    FlowerState.Success -> 0.9f
    FlowerState.Error -> 0.45f
    else -> FlowerMotion.REST_GLOW
}

/**
 * Reduced motion has no movement to tell states apart, so the glow carries more of it: Speaking glows brightest (with a
 * warm rose tint on the crown), Success bright, Thinking cool, Error nearly dark on top of its 30% colour drop.
 */
private fun reducedGlow(state: FlowerState): Float = when (state) {
    FlowerState.Hidden, FlowerState.Dismiss -> 0f
    FlowerState.Speaking -> 1.3f
    FlowerState.Success -> 1f
    FlowerState.Thinking -> 0.9f
    FlowerState.Error -> 0.15f
    else -> FlowerMotion.REST_GLOW
}

/** Shared formulas, so live animation and fixed frames look identical. */
internal object FlowerMotion {
    const val REST_GLOW = 0.75f

    /** Error: colour drops by 30%. */
    const val ERROR_DESATURATION = 0.3f
    const val SWAY_DEG = 3f
    const val HUE_REV_PER_S = 1.2f
    private const val TAU = (2.0 * PI).toFloat()

    /** ±3° idle sway from two incommensurate sines, so it never looks like a metronome. */
    fun sway(time: Float): Float =
        SWAY_DEG * (0.72f * sin(TAU * time / 3.1f) + 0.28f * sin(TAU * time / 1.7f + 1.3f))

    fun hueShift(time: Float): Float = (time * HUE_REV_PER_S) % 1f

    /** Slow breath used by the thinking glow. */
    fun breath(time: Float): Float = sin(TAU * 0.55f * time)

    fun glow(base: Float, wave: Float, time: Float, amplitude: Float, speak: Float, brighten: Float): Float =
        base * (1f + 0.22f * wave * breath(time)) + amplitude * (0.18f + 0.2f * speak) + 0.35f * brighten

    /** Rise of a spring released from rest towards 1 after [t] seconds ([Motion.bloomSpring]: damping 0.72, stiffness 380). */
    fun springStep(t: Float, damping: Float = 0.72f, stiffness: Float = 380f): Float {
        if (t <= 0f) return 0f
        val w = sqrt(stiffness)
        val wd = w * sqrt(1f - damping * damping)
        return 1f - exp(-damping * w * t) * (cos(wd * t) + damping * w / wd * sin(wd * t))
    }
}

/** A fixed pose for [FlowerFrame]: [FlowerState] at a progress through its own timeline (0..1). */
internal class StaticFlowerPose(frame: FlowerFrame, override val reducedMotion: Boolean) : FlowerPose {
    override var rise = 1f; private set
    override var bractOpen = 1f; private set
    override var bloomProgress = 1f; private set
    override var amplitude = 0f; private set
    override var hueShift = 0f; private set
    override var wave = 0f; private set
    override var glow = 0f; private set
    override var droop = 0f; private set
    override var desaturate = 0f; private set
    override var brighten = 0f; private set
    override var seedsProgress = 0f; private set
    override var sway = 0f; private set
    override var time = 0f; private set
    override var speak = 0f; private set
    override var alpha = 1f; private set

    init {
        val p = frame.progress.coerceIn(0f, 1f)
        val level = frame.level.coerceIn(0f, 1f)
        var base = FlowerMotion.REST_GLOW
        if (reducedMotion) {
            when (frame.state) {
                FlowerState.Hidden -> alpha = 0f
                FlowerState.Appear -> alpha = FastOutSlowInEasing.transform(p)
                FlowerState.Dismiss -> alpha = 1f - FastOutSlowInEasing.transform(p)
                FlowerState.Thinking -> { wave = 1f; base = reducedGlow(FlowerState.Thinking) }
                FlowerState.Speaking -> { speak = 1f; base = reducedGlow(FlowerState.Speaking) }
                FlowerState.Success -> { brighten = 1f; base = reducedGlow(FlowerState.Success) }
                FlowerState.Error -> { desaturate = FlowerMotion.ERROR_DESATURATION; base = reducedGlow(FlowerState.Error) }
                FlowerState.Listening -> Unit
            }
        } else {
            when (frame.state) {
                FlowerState.Hidden -> { rise = 0f; bractOpen = 0f; bloomProgress = 0f; base = 0f }
                FlowerState.Appear -> {
                    val t = p * 0.7f
                    rise = FlowerMotion.springStep(t)
                    bractOpen = EaseOutCubic.transform((t / 0.25f).coerceIn(0f, 1f))
                    bloomProgress = ((t - 0.25f) / 0.45f).coerceIn(0f, 1f)
                    base = FlowerMotion.REST_GLOW * (1f - exp(-t * 6f))
                    amplitude = level * bloomProgress
                    time = t
                }
                FlowerState.Listening -> { amplitude = level; time = 0.4f + p * 2.6f; sway = FlowerMotion.sway(time) }
                FlowerState.Thinking -> {
                    time = 0.3f + p / FlowerMotion.HUE_REV_PER_S
                    hueShift = FlowerMotion.hueShift(time)
                    wave = 1f
                    base = restingGlow(FlowerState.Thinking)
                    sway = FlowerMotion.sway(time)
                }
                FlowerState.Speaking -> {
                    speak = 1f
                    time = 0.2f + p * 2f
                    amplitude = level * (0.55f + 0.45f * abs(sin(PI.toFloat() * 2.5f * p)))
                    base = restingGlow(FlowerState.Speaking)
                    sway = FlowerMotion.sway(time)
                }
                FlowerState.Success -> {
                    val t = p * 1.02f
                    brighten = if (t < 0.2f) {
                        FastOutSlowInEasing.transform(t / 0.2f)
                    } else {
                        1f - FastOutSlowInEasing.transform(((t - 0.2f) / 0.52f).coerceIn(0f, 1f))
                    }
                    seedsProgress = ((t - 0.12f) / 0.9f).coerceIn(0f, 1f)
                    base = restingGlow(FlowerState.Success)
                    time = 1.1f + t
                    sway = FlowerMotion.sway(time)
                }
                FlowerState.Error -> {
                    val e = EaseOutCubic.transform(p)
                    droop = e
                    desaturate = FlowerMotion.ERROR_DESATURATION * e
                    base = FlowerMotion.REST_GLOW + (restingGlow(FlowerState.Error) - FlowerMotion.REST_GLOW) * e
                    time = 0.9f
                    sway = 0.35f * FlowerMotion.sway(time)
                }
                FlowerState.Dismiss -> {
                    val t = p * 0.32f
                    val retract = FastOutSlowInEasing.transform((t / 0.22f).coerceIn(0f, 1f))
                    bloomProgress = 1f - retract
                    bractOpen = 1f - retract
                    rise = 1f - FlowerMotion.springStep(t - 0.14f)
                    base = FlowerMotion.REST_GLOW * (1f - FastOutSlowInEasing.transform((t / 0.34f).coerceIn(0f, 1f)))
                    time = 2f
                }
            }
        }
        glow = FlowerMotion.glow(base, wave, time, amplitude, speak, brighten)
    }
}
