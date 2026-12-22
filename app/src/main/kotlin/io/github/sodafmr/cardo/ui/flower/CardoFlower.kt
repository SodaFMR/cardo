package io.github.sodafmr.cardo.ui.flower

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.min
import kotlin.math.roundToInt

/** A fixed frame of the flower for screenshots and tests: [state] at [progress] (0..1) through its timeline, at [level]. */
data class FlowerFrame(val state: FlowerState, val progress: Float, val level: Float)

/**
 * Cardo's face: a thistle bloom seen from above, straight down its axis. Hundreds of pale lobes and slender,
 * pollen-tipped styles radiate from a glowing core; they bend in a slow current, the bloom tilts and breathes, and
 * light drifts through it. It is rendered in 3D with OpenGL ES 3.0 (see [FlowerRenderer]) on a transparent surface,
 * so it sits over whatever is behind it.
 *
 * **Placement.** The bloom is centred in its bounds. At rest its body is about 0.56 of the shorter side across
 * (loud florets, strays, glow and the rising seeds use the rest), so give it a box about one and three quarters times
 * the bloom you want to see. While `rise` is below 1 the bloom is lower, and at 0 it is entirely below the bottom edge of
 * the bounds: it comes up from there as a closed bud and opens. Nothing is drawn outside the bounds.
 * - Assistant panel: a square box at the bottom centre of the screen; the bud rises out of the bottom edge.
 * - Home hero / onboarding: a square box; the resting bloom sits in its middle.
 *
 * A still of the same bloom, rendered by the same shaders, stands in where nothing moves or OpenGL ES is not
 * available (a [frameOverride], layout previews, JVM screenshot tests, a device that fails to create a context); it
 * follows the state with size, position and colour.
 *
 * @param state what the assistant is doing; changes animate (or crossfade under reduced motion) from the current look.
 * @param level live level 0..1, read every frame: the microphone while listening, speech output while speaking.
 * @param frameOverride shows a fixed [FlowerFrame] with the still instead of animating (screenshots, illustrations).
 */
@Composable
fun CardoFlower(
    state: FlowerState,
    level: () -> Float,
    modifier: Modifier = Modifier,
    frameOverride: FlowerFrame? = null,
) {
    val reducedMotion = LocalReducedMotion.current
    var gl by remember { mutableStateOf(Gl.Starting) }
    // A fixed frame never moves, so it is the still: an illustration does not get a GL context of its own.
    val rendered = frameOverride == null && !LocalInspectionMode.current && gl != Gl.Failed
    val pose: FlowerPose = if (frameOverride != null) {
        remember(frameOverride, reducedMotion) { StaticFlowerPose(frameOverride, reducedMotion) }
    } else {
        val animator = remember(reducedMotion) { FlowerAnimator(reducedMotion) }
        val currentLevel by rememberUpdatedState(level)
        LaunchedEffect(animator) { animator.runFrames { currentLevel() } }
        LaunchedEffect(animator, state) {
            // Give the renderer a moment to come up before the bud starts to rise, so its first frames are seen.
            if (state.shows && !animator.present && gl == Gl.Starting) {
                withTimeoutOrNull(GL_WAIT_MS) { snapshotFlow { gl }.first { it != Gl.Starting } }
            }
            animator.animateTo(state)
        }
        animator
    }
    // The surface exists only while there is something to see (or about to be), so a closed panel holds no GL memory.
    val present by remember(pose) { derivedStateOf { pose.present } }
    val wanted = present || (frameOverride == null && state.shows)
    var view by remember { mutableStateOf<FlowerGlView?>(null) }

    // Reading the pose in the draw phase redraws exactly when something in it changed: one frame is handed to the
    // renderer per change, and none while the bloom is still or hidden.
    Box(modifier.drawBehind { view?.submit(pose) }) {
        if (gl != Gl.Live || !rendered) FlowerStill(pose, Modifier.matchParentSize())
        if (rendered && wanted) {
            AndroidView(
                factory = { context ->
                    FlowerGlView(context).apply {
                        onFirstFrame = { gl = Gl.Live }
                        onFailed = { gl = Gl.Failed }
                        view = this
                    }
                },
                modifier = Modifier.matchParentSize(),
                onRelease = {
                    view = null
                    if (gl == Gl.Live) gl = Gl.Starting
                },
            )
        }
    }
}

/** Where the OpenGL view stands: not drawn yet, drawing, or unable to. */
private enum class Gl { Starting, Live, Failed }

private val FlowerState.shows get() = this != FlowerState.Hidden && this != FlowerState.Dismiss

/** Longest wait for the renderer's first frame before the flower appears anyway. */
private const val GL_WAIT_MS = 200L

/** The pre-rendered bloom, moved, sized and tinted after [pose]. */
@Composable
private fun FlowerStill(pose: FlowerPose, modifier: Modifier = Modifier) {
    val image = ImageBitmap.imageResource(R.drawable.flower_still)
    val painter = remember(image) { StillPainter(image) }
    Spacer(modifier.drawBehind { with(painter) { draw(pose) } })
}

/**
 * Draws the still so that it stands where the rendered bloom would: same centre, same size at rest, lower while
 * rising, smaller as a bud. Colour carries the state: cooler when thinking, warmer when speaking, brighter on
 * success, greyer and dimmer on error.
 */
private class StillPainter(private val image: ImageBitmap) {
    private val matrix = ColorMatrix()
    private val key = FloatArray(4) { Float.NaN }
    private var filter: ColorFilter? = null

    fun DrawScope.draw(p: FlowerPose) {
        val alpha = p.alpha.coerceIn(0f, 1f)
        if (!p.present || alpha <= 0f) return
        val shorter = min(size.width, size.height)
        val open = p.bloom.coerceIn(0f, 1.1f)
        val side = shorter * (0.26f + 0.74f * open) * (1f + 0.07f * p.amplitude - 0.05f * p.fold)
        val drop = (1f - p.rise) * (size.height / 2f + 1.35f * FlowerUniforms.FIT * shorter / 2f)
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f + drop
        drawImage(
            image = image,
            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
            dstSize = IntSize(side.roundToInt(), side.roundToInt()),
            alpha = alpha,
            colorFilter = tint(p),
            filterQuality = FilterQuality.Medium,
        )
    }

    private fun tint(p: FlowerPose): ColorFilter? {
        val gain = 0.78f + 0.30f * p.glow + 0.20f * p.brighten
        val cool = p.wave * if (p.reducedMotion) 0.6f else 0.35f
        val warm = p.speak * if (p.reducedMotion) 0.7f else 0.2f
        if (gain == key[0] && cool == key[1] && warm == key[2] && p.desaturate == key[3]) return filter
        key[0] = gain
        key[1] = cool
        key[2] = warm
        key[3] = p.desaturate
        matrix.setToSaturation(1f - p.desaturate)
        val v = matrix.values
        val red = gain * (1f - 0.38f * cool) * (1f + 0.12f * warm)
        val green = gain * (1f - 0.10f * warm)
        val blue = gain * (1f + 0.10f * cool) * (1f - 0.10f * warm)
        for (i in 0..2) {
            v[i] *= red
            v[5 + i] *= green
            v[10 + i] *= blue
        }
        return ColorFilter.colorMatrix(matrix).also { filter = it }
    }
}
