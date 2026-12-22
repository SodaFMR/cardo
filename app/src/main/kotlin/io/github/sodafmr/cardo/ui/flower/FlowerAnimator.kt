package io.github.sodafmr.cardo.ui.flower

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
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
import kotlin.math.sin
import kotlin.math.sqrt

/** What the assistant is doing, as the flower shows it. */
enum class FlowerState { Hidden, Appear, Listening, Thinking, Speaking, Success, Error, Dismiss }

/** Every scalar the renderer reads for one frame. Implemented by the live [FlowerAnimator] and by fixed [FlowerFrame]s. */
internal interface FlowerPose {
    /** 0 = entirely below the bottom edge, 1 = resting (springs overshoot slightly). */
    val rise: Float

    /** 0 = closed bud, 1 = open bloom (springs overshoot slightly). The florets open from the centre to the rim. */
    val bloom: Float

    /** Smoothed level 0..1 right now. */
    val amplitude: Float

    /** Fraction of a history sample elapsed since [levelAgo] `(0)` was taken, 0..1. */
    val levelShift: Float

    /** Strength of the thinking swirl: travelling light and twist, or a static cool tint under reduced motion. */
    val wave: Float

    /** Where the thinking swirl is around the bloom, in turns. */
    val swirl: Float

    /** Glow intensity, about 0..1.4. */
    val glow: Float

    /** 0..1: the bloom folds in a little (error). */
    val fold: Float

    /** 0..0.3 saturation drop (error). */
    val desaturate: Float

    /** 0..1 success brightening. */
    val brighten: Float

    /** 0..1 flight of the pappus seeds; nothing is drawn at 0 or 1. */
    val seedsProgress: Float

    /** Seconds of idle motion: drives the current the florets bend in, the tilt and the colour drifting inside. */
    val time: Float

    /** 0 = listening (waves run out through the florets), 1 = speaking (soft pulses from the core). */
    val speak: Float

    /** Whole-flower opacity, used for reduced-motion crossfades. */
    val alpha: Float

    val reducedMotion: Boolean

    /** False once nothing of the flower can be seen, so its surface can be released. */
    val present: Boolean

    /** The smoothed level [samples] history samples ago (one sample every [FlowerMotion.SAMPLE_S]), newest at 0. */
    fun levelAgo(samples: Int): Float
}

/**
 * Drives the flower through its [FlowerState]s. All values are snapshot state, so reading them while drawing redraws
 * the flower when they change (draw phase only, no recomposition).
 *
 * - [animateTo] cancels the transition in flight and continues from the current values and velocities: every
 *   transition is a spring, so Dismiss mid-Appear or Listening → Thinking → Success inside 150 ms never snaps.
 * - [runFrames] is the frame loop: level smoothing (60 ms attack, 150 ms release) and its history, the idle time behind
 *   the current, the tilt and the swirl, and the seed flight. Keep it running while the flower is on screen. It idles
 *   once the flower is out of sight.
 * - With [reducedMotion] nothing moves: entering and leaving crossfade, and each state shows a still bloom with its
 *   own colour (thinking cooler, speaking warmer, success brighter, error greyer and dimmer).
 */
@Stable
class FlowerAnimator(override val reducedMotion: Boolean) : FlowerPose {
    private val riseAnim = Animatable(0f)
    private val bloomAnim = Animatable(0f)
    private val glowAnim = Animatable(0f)
    private val waveAnim = Animatable(0f)
    private val foldAnim = Animatable(0f)
    private val desaturateAnim = Animatable(0f)
    private val brightenAnim = Animatable(0f)
    private val speakAnim = Animatable(0f)

    /** Full motion hides the flower below the edge and never fades it; reduced motion only fades. */
    private val alphaAnim = Animatable(if (reducedMotion) 0f else 1f)

    private val mutex = MutatorMutex()
    private var levelTarget = 0f
    private var amplitudeState by mutableFloatStateOf(0f)
    private var seedsState by mutableFloatStateOf(0f)
    private var timeState by mutableFloatStateOf(if (reducedMotion) FlowerMotion.STILL_TIME_S else 0f)
    private var clock = 0.0
    private var seedClock = -1f

    /** Ring of smoothed levels, one every [FlowerMotion.SAMPLE_S]; [historyHead] is the newest. */
    private val history = FloatArray(FlowerMotion.HISTORY)
    private var historyHead = 0
    private var sinceSample = 0f

    /** The state most recently asked for. */
    var state by mutableStateOf(FlowerState.Hidden)
        private set

    override val rise get() = riseAnim.value
    override val bloom get() = bloomAnim.value
    override val amplitude get() = amplitudeState
    override val levelShift get() = (sinceSample / FlowerMotion.SAMPLE_S).coerceIn(0f, 1f)
    override val wave get() = waveAnim.value
    override val fold get() = foldAnim.value
    override val desaturate get() = desaturateAnim.value
    override val brighten get() = brightenAnim.value
    override val seedsProgress get() = seedsState
    override val speak get() = speakAnim.value
    override val alpha get() = alphaAnim.value
    override val time get() = timeState
    override val swirl get() = if (reducedMotion) 0f else FlowerMotion.swirl(time)
    override val glow get() = FlowerMotion.glow(glowAnim.value, wave, time, amplitude, speak, brighten, reducedMotion)
    override val present get() = !gone(state)

    override fun levelAgo(samples: Int): Float =
        history[(historyHead - samples.coerceIn(0, FlowerMotion.HISTORY - 1) + FlowerMotion.HISTORY) % FlowerMotion.HISTORY]

    /**
     * Raw level (mic while listening, speech output while speaking), 0..1. The 60 ms attack / 150 ms release smoothing
     * into [amplitude] is applied by [runFrames] on every frame, so the frame loop must be running for the level to show.
     */
    fun setLevel(level: Float) {
        levelTarget = level.coerceIn(0f, 1f)
    }

    /** Moves to [target], interrupting whatever transition is running. Returns when the transition has settled. */
    suspend fun animateTo(target: FlowerState) {
        mutex.mutate {
            state = target
            coroutineScope {
                if (reducedMotion) crossfadeTo(target) else moveTo(target)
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
        if (gone(state)) return
        clock = (clock + dt) % TIME_WRAP_S
        timeState = clock.toFloat()

        sinceSample += dt
        while (sinceSample >= FlowerMotion.SAMPLE_S) {
            sinceSample -= FlowerMotion.SAMPLE_S
            historyHead = (historyHead + 1) % FlowerMotion.HISTORY
            history[historyHead] = amplitudeState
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

    private fun gone(state: FlowerState): Boolean {
        if (state != FlowerState.Hidden && state != FlowerState.Dismiss) return false
        return if (reducedMotion) alphaAnim.value <= 0f else riseAnim.value <= 0f
    }

    // --- full motion ---------------------------------------------------------------------------------

    private fun CoroutineScope.moveTo(target: FlowerState) {
        if (target == FlowerState.Hidden) {
            launch { snapAll() }
            return
        }
        if (target == FlowerState.Dismiss) {
            dismiss()
            return
        }
        launch { riseAnim.animateTo(1f, Motion.bloomSpring) }
        launch {
            // The bud clears the edge first, then opens. A bloom already under way just carries on.
            if (bloomAnim.value <= 0f && riseAnim.value < BUD_CLEAR_RISE) waitFrames(Motion.BUD_MS)
            bloomAnim.animateTo(1f, Motion.unfurlSpring)
        }

        launch { glowAnim.animateTo(restingGlow(target), Soft) }
        launch { waveAnim.animateTo(if (target == FlowerState.Thinking) 1f else 0f, Soft) }
        launch { speakAnim.animateTo(if (target == FlowerState.Speaking) 1f else 0f, Soft) }
        launch { foldAnim.animateTo(if (target == FlowerState.Error) 1f else 0f, Fold) }
        launch { desaturateAnim.animateTo(if (target == FlowerState.Error) FlowerMotion.ERROR_DESATURATION else 0f, Fold) }

        if (target == FlowerState.Success) {
            seedClock = 0f
            launch {
                brightenAnim.animateTo(1f, Flash)
                brightenAnim.animateTo(0f, Soft)
            }
        } else {
            launch { brightenAnim.animateTo(0f, Soft) }
        }
    }

    private fun CoroutineScope.dismiss() {
        launch { bloomAnim.animateTo(0f, Close) }
        launch {
            // An open flower first closes most of the way, then sinks; one caught mid-move sinks at once, keeping
            // its momentum.
            val settled = abs(riseAnim.velocity) < 0.5f && riseAnim.value > 0.9f
            if (settled) waitFrames(SINK_HOLD_MS)
            riseAnim.animateTo(0f, Motion.bloomSpring)
            // The spring's tail hovers a hair above zero for a long while; nothing is on screen by then.
            riseAnim.snapTo(0f)
        }
        launch { glowAnim.animateTo(0f, Soft) }
        launch { waveAnim.animateTo(0f, Soft) }
        launch { speakAnim.animateTo(0f, Soft) }
        launch { foldAnim.animateTo(0f, Soft) }
        launch { desaturateAnim.animateTo(0f, Soft) }
        launch { brightenAnim.animateTo(0f, Soft) }
    }

    // --- reduced motion: crossfades and static colours ------------------------------------------------

    private fun CoroutineScope.crossfadeTo(target: FlowerState) {
        if (target == FlowerState.Hidden) {
            launch { snapAll() }
            return
        }
        if (target == FlowerState.Dismiss) {
            launch {
                alphaAnim.animateTo(0f, Crossfade)
                snapAll()
            }
            return
        }
        launch {
            if (alphaAnim.value == 0f) {
                riseAnim.snapTo(1f)
                bloomAnim.snapTo(1f)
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

    private suspend fun snapAll() {
        listOf(riseAnim, bloomAnim, glowAnim, waveAnim, foldAnim, desaturateAnim, brightenAnim, speakAnim).forEach { it.snapTo(0f) }
        alphaAnim.snapTo(if (reducedMotion) 0f else 1f)
        seedClock = -1f
        seedsState = 0f
        amplitudeState = 0f
        history.fill(0f)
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
        const val SINK_HOLD_MS = 120

        /** Above this rise the bud is already clear of the edge, so a late bloom need not wait. */
        const val BUD_CLEAR_RISE = 0.5f
        const val SEEDS_DELAY_S = 0.12f
        const val CROSSFADE_MS = 250
        const val REDUCED_SUCCESS_HOLD_MS = 700

        val Soft: AnimationSpec<Float> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow)

        /** Error: about 400 ms to fold in, without a bounce. */
        val Fold: AnimationSpec<Float> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 140f)

        /** Success: the flash is up within about 200 ms. */
        val Flash: AnimationSpec<Float> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 600f)

        /** Dismiss: the bloom closes to a bud in about 250 ms. */
        val Close: AnimationSpec<Float> = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 300f)
        val Crossfade: AnimationSpec<Float> = tween(CROSSFADE_MS, easing = FastOutSlowInEasing)
    }
}

internal val EaseOutCubic = Easing { 1f - (1f - it) * (1f - it) * (1f - it) }

private fun restingGlow(state: FlowerState): Float = when (state) {
    FlowerState.Hidden, FlowerState.Dismiss -> 0f
    FlowerState.Thinking, FlowerState.Speaking -> 0.85f
    FlowerState.Success -> 0.9f
    FlowerState.Error -> 0.3f
    else -> FlowerMotion.REST_GLOW
}

/**
 * Reduced motion has no movement to tell states apart, so the glow carries more of it: Speaking glows brightest (with a
 * warm rose tint), Success bright, Thinking cool, Error nearly dark on top of its 30% colour drop.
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

    /** The thinking swirl goes round a little under once every two seconds. */
    const val SWIRL_REV_PER_S = 0.55f

    /** Level history kept for the waves: [HISTORY] samples, one every [SAMPLE_S] (0.7 s in all). */
    const val HISTORY = 32
    const val SAMPLE_S = 1f / 45f

    /** The moment a reduced-motion bloom is frozen at. */
    const val STILL_TIME_S = 3f
    private const val TAU = (2.0 * PI).toFloat()

    fun swirl(time: Float): Float = (time * SWIRL_REV_PER_S) % 1f

    /** Slow breath used by the thinking glow. */
    fun breath(time: Float): Float = sin(TAU * 0.55f * time)

    fun glow(base: Float, wave: Float, time: Float, amplitude: Float, speak: Float, brighten: Float, still: Boolean): Float =
        base * (1f + if (still) 0f else 0.18f * wave * breath(time)) + amplitude * (0.18f + 0.2f * speak) + 0.35f * brighten

    /** A voice-like level for fixed frames: syllables at about 4 Hz inside slower phrases, 0..1. */
    fun envelope(time: Float): Float {
        val syllable = 0.5f + 0.5f * sin(TAU * 3.7f * time)
        val phrase = 0.5f + 0.5f * sin(TAU * 0.9f * time + 1.1f)
        return (0.25f + 0.75f * phrase) * (0.45f + 0.55f * syllable)
    }

    /** Rise of a spring released from rest towards 1 after [t] seconds ([Motion.bloomSpring] by default). */
    fun springStep(t: Float, damping: Float = 0.72f, stiffness: Float = 380f): Float {
        if (t <= 0f) return 0f
        val w = sqrt(stiffness)
        if (damping >= 1f) return 1f - exp(-w * t) * (1f + w * t)
        val wd = w * sqrt(1f - damping * damping)
        return 1f - exp(-damping * w * t) * (cos(wd * t) + damping * w / wd * sin(wd * t))
    }
}

/** A fixed pose for [FlowerFrame]: [FlowerState] at a progress through its own timeline (0..1). */
internal class StaticFlowerPose(frame: FlowerFrame, override val reducedMotion: Boolean) : FlowerPose {
    override var rise = 1f; private set
    override var bloom = 1f; private set
    override var amplitude = 0f; private set
    override var wave = 0f; private set
    override var swirl = 0f; private set
    override var glow = 0f; private set
    override var fold = 0f; private set
    override var desaturate = 0f; private set
    override var brighten = 0f; private set
    override var seedsProgress = 0f; private set
    override var time = 0f; private set
    override var speak = 0f; private set
    override var alpha = 1f; private set
    override var present = true; private set
    override val levelShift get() = 0f

    /** Level over time, so the waves a frame shows are the ones the moments before it would have sent out. */
    private val level = frame.level.coerceIn(0f, 1f)
    private var voiced = false

    override fun levelAgo(samples: Int): Float =
        if (voiced) level * FlowerMotion.envelope(time - samples * FlowerMotion.SAMPLE_S) else 0f

    init {
        val p = frame.progress.coerceIn(0f, 1f)
        var base = FlowerMotion.REST_GLOW
        if (reducedMotion) {
            time = FlowerMotion.STILL_TIME_S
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
            present = alpha > 0f
        } else {
            when (frame.state) {
                FlowerState.Hidden -> { rise = 0f; bloom = 0f; base = 0f; present = false }
                FlowerState.Appear -> {
                    val t = p * APPEAR_S
                    rise = FlowerMotion.springStep(t)
                    bloom = FlowerMotion.springStep(t - Motion.BUD_MS / 1000f, Motion.unfurlSpring.dampingRatio, Motion.unfurlSpring.stiffness)
                    base = FlowerMotion.REST_GLOW * (1f - exp(-t * 6f))
                    time = t
                    present = p > 0f
                }
                FlowerState.Listening -> { voiced = true; time = 0.4f + p * 2.6f }
                FlowerState.Thinking -> {
                    time = 0.3f + p / FlowerMotion.SWIRL_REV_PER_S
                    swirl = FlowerMotion.swirl(time)
                    wave = 1f
                    base = restingGlow(FlowerState.Thinking)
                }
                FlowerState.Speaking -> {
                    voiced = true
                    speak = 1f
                    time = 0.2f + p * 2.6f
                    base = restingGlow(FlowerState.Speaking)
                }
                FlowerState.Success -> {
                    val t = p * SUCCESS_S
                    brighten = if (t < 0.2f) {
                        FastOutSlowInEasing.transform(t / 0.2f)
                    } else {
                        1f - FastOutSlowInEasing.transform(((t - 0.2f) / 0.6f).coerceIn(0f, 1f))
                    }
                    // The seeds are in mid-flight at the last frame, so a still of it shows them.
                    seedsProgress = ((t - 0.12f) / (Motion.SEEDS_MS / 1000f)).coerceIn(0f, 0.999f)
                    base = restingGlow(FlowerState.Success)
                    time = 1.1f + t
                }
                FlowerState.Error -> {
                    val e = EaseOutCubic.transform(p)
                    fold = e
                    desaturate = FlowerMotion.ERROR_DESATURATION * e
                    base = FlowerMotion.REST_GLOW + (restingGlow(FlowerState.Error) - FlowerMotion.REST_GLOW) * e
                    time = 0.9f + 0.4f * p
                }
                FlowerState.Dismiss -> {
                    val t = p * DISMISS_S
                    bloom = 1f - FlowerMotion.springStep(t, 1f, 300f)
                    rise = 1f - FlowerMotion.springStep(t - 0.12f)
                    if (p >= 1f) rise = 0f
                    base = FlowerMotion.REST_GLOW * (1f - FastOutSlowInEasing.transform((t / 0.4f).coerceIn(0f, 1f)))
                    time = 2f + t
                    present = p < 1f
                }
            }
            amplitude = levelAgo(0)
        }
        glow = FlowerMotion.glow(base, wave, time, amplitude, speak, brighten, reducedMotion)
    }

    private companion object {
        const val APPEAR_S = 1.3f
        const val SUCCESS_S = 1.02f
        const val DISMISS_S = 0.6f
    }
}
