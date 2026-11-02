package io.github.sodafmr.cardo.ui.flower

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** A fixed frame of the flower for screenshots and tests: [state] at [progress] (0..1) through its timeline, at [level]. */
data class FlowerFrame(val state: FlowerState, val progress: Float, val level: Float)

/**
 * Cardo's face: a procedural thistle that grows out of the bottom edge of its bounds.
 *
 * **Placement.** The flower is drawn bottom-centre: at rest the receptacle (the base of the spiky bulb) sits a short
 * stem's length above the bottom edge of the bounds, and the crown fans upward from there. While `rise` is below 1 the
 * whole flower is translated down, and at 0 it is entirely below the bottom edge. Drawing is clipped at the bottom
 * edge only, so the bud literally emerges from it, while the soft glow and drifting seeds may spill past the other
 * edges instead of ending on a hard line (the flower itself always fits). The size follows the bounds: the flower
 * scales to fit the height (and width) with headroom for the loudest filaments.
 * - Assistant panel: give it a full-width box aligned to the bottom of the screen (about 200–240 dp tall); it grows
 *   out of the bezel.
 * - Home hero / onboarding: give it a square box; the resting bloom sits fully visible on the box's bottom edge.
 *
 * @param state what the assistant is doing; changes animate (or crossfade under reduced motion) from the current look.
 * @param level live level 0..1, read every frame: the microphone while listening, speech output while speaking.
 * @param frameOverride draws a fixed [FlowerFrame] instead of animating (screenshots, previews).
 */
@Composable
fun CardoFlower(
    state: FlowerState,
    level: () -> Float,
    modifier: Modifier = Modifier,
    frameOverride: FlowerFrame? = null,
) {
    val geometry = remember { FlowerGeometry() }
    val reducedMotion = LocalReducedMotion.current
    val painter = remember(geometry) { FlowerPainter(geometry) }
    val pose: FlowerPose = if (frameOverride != null) {
        remember(frameOverride, reducedMotion) { StaticFlowerPose(frameOverride, reducedMotion) }
    } else {
        val animator = remember(geometry, reducedMotion) { FlowerAnimator(reducedMotion, geometry) }
        val currentLevel by rememberUpdatedState(level)
        LaunchedEffect(animator) { animator.runFrames { currentLevel() } }
        LaunchedEffect(animator, state) { animator.animateTo(state) }
        animator
    }
    Spacer(modifier.drawBehind { with(painter) { drawFlower(pose) } })
}

private const val TAU = (2.0 * PI).toFloat()
private const val DEG = (PI / 180.0).toFloat()

/**
 * Draws a [FlowerPose]. Every Path, Brush, Paint and ColorFilter is built once here; the per-frame path is a single
 * reused [Path] that is reset and refilled for each filament. Shapes and gradients live in unit space (see
 * [FlowerGeometry]), so they never depend on size; only the dp-based widths are recomputed when the size or density
 * changes. Placement and orientation are canvas transforms, so nothing is allocated while drawing.
 */
internal class FlowerPainter(private val g: FlowerGeometry) {

    // --- unit-space shapes (y down, receptacle at the origin) -----------------------------------------

    private val stemPath = Path().apply {
        moveTo(-0.03f, -0.04f)
        lineTo(0.03f, -0.04f)
        lineTo(0.042f, 0.6f)
        lineTo(-0.042f, 0.6f)
        close()
    }
    private val bodyPath = Path().apply {
        val r = FlowerGeometry.BULB_RADIUS * 0.97f
        addOval(Rect(-r, -FlowerGeometry.BULB_TOP + 0.01f, r, -FlowerGeometry.BULB_BOTTOM))
    }

    /** Canonical lanceolate bract: base (0, 0), tip (0, -1), about one unit wide at its widest. */
    private val bractPath = Path().apply {
        moveTo(0f, 0.03f)
        cubicTo(-0.44f, 0.02f, -0.56f, -0.22f, -0.43f, -0.45f)
        cubicTo(-0.31f, -0.66f, -0.1f, -0.86f, 0f, -1f)
        cubicTo(0.1f, -0.86f, 0.31f, -0.66f, 0.43f, -0.45f)
        cubicTo(0.56f, -0.22f, 0.44f, 0.02f, 0f, 0.03f)
        close()
    }

    /** Crescent along the upper-left edge of the bract: the rim light. */
    private val bractRimPath = Path().apply {
        moveTo(-0.5f, -0.16f)
        cubicTo(-0.5f, -0.34f, -0.4f, -0.52f, -0.3f, -0.64f)
        cubicTo(-0.18f, -0.8f, -0.08f, -0.92f, 0f, -1f)
        cubicTo(-0.13f, -0.84f, -0.26f, -0.68f, -0.34f, -0.52f)
        cubicTo(-0.41f, -0.4f, -0.43f, -0.28f, -0.5f, -0.16f)
        close()
    }

    /** The keel down the middle of the bract. */
    private val bractMidribPath = Path().apply {
        moveTo(-0.04f, -0.1f)
        lineTo(0f, -0.96f)
        lineTo(0.04f, -0.1f)
        close()
    }

    /** A fine spine leaving the bract tip and curving out to the right (mirrored for the left); length 0.5. */
    private val spinePath = Path().apply {
        moveTo(-0.07f, -0.92f)
        quadraticTo(-0.03f, -1.28f, 0.26f, -1.5f)
        quadraticTo(0.05f, -1.26f, 0.07f, -0.92f)
        close()
    }

    /** Rebuilt for every filament, every frame: rewind() keeps its storage. */
    private val filamentPath = Path()

    // --- brushes (unit space) ------------------------------------------------------------------------

    private val stemBrush = Brush.horizontalGradient(
        0f to Color(0xFF26332C), 0.35f to Color(0xFF6E8778), 0.6f to Color(0xFF4B6153), 1f to Color(0xFF1C2620),
        startX = -0.045f, endX = 0.045f,
    )
    private val bodyBrush = Brush.radialGradient(
        0f to Color(0xFF6F8A7A), 0.55f to Color(0xFF3E5246), 1f to Color(0xFF1C2620),
        center = Offset(-0.07f, -0.25f), radius = 0.3f,
    )
    private val bractBrush = Brush.verticalGradient(
        0f to Color(0xFF2F4037), 0.38f to Color(0xFF6A8475), 0.75f to CardoColors.BractSage, 1f to Color(0xFFC8D8CE),
        startY = 0f, endY = -1f,
    )
    private val sheenBrush = Brush.radialGradient(
        0f to Color.White.copy(alpha = 0.22f), 1f to Color.Transparent,
        center = Offset(-0.08f, -0.25f), radius = 0.17f,
    )

    /** Crown gradients from the hidden root to the luminous tip, along the canonical filament (y 0 → -1). */
    private val crownBrushes = arrayOf(
        crownGradient(Color(0xFF341A6B), Color(0xFF6A3FC4), Color(0xFF9A55D6), CardoColors.Lilac, CardoColors.PetalWhite),
        crownGradient(Color(0xFF3B1D73), CardoColors.ThistleViolet, CardoColors.BloomMagenta, Color(0xFFDB86E0), Color(0xFFF3E6FA)),
        crownGradient(Color(0xFF4A1F70), Color(0xFF9446C9), Color(0xFFD052C6), Color(0xFFEE98DF), Color(0xFFFCEBF8)),
    )

    private val glowWarm = Brush.radialGradient(
        0f to CardoColors.BloomMagenta.copy(alpha = 0.75f),
        0.2f to Color(0xFFA24BCD).copy(alpha = 0.55f),
        0.45f to CardoColors.ThistleViolet.copy(alpha = 0.26f),
        0.72f to CardoColors.ThistleViolet.copy(alpha = 0.08f),
        1f to Color.Transparent,
        center = GLOW_CENTER, radius = GLOW_RADIUS,
    )
    private val glowCool = Brush.radialGradient(
        0f to Color(0xFF8F8BFF).copy(alpha = 0.5f),
        0.3f to Color(0xFF7466E6).copy(alpha = 0.3f),
        0.6f to CardoColors.ThistleViolet.copy(alpha = 0.1f),
        1f to Color.Transparent,
        center = GLOW_CENTER, radius = GLOW_RADIUS,
    )
    private val heartBrush = Brush.radialGradient(
        0f to Color(0xFFF2B8F0).copy(alpha = 0.5f),
        0.4f to CardoColors.BloomMagenta.copy(alpha = 0.25f),
        1f to Color.Transparent,
        center = HEART_CENTER, radius = HEART_RADIUS,
    )

    /** Dark violet at the roots of the crown, so the filaments rise out of a dense tuft. */
    private val collarBrush = Brush.radialGradient(
        0f to Color(0xFF241040), 0.6f to Color(0xFF2E1554).copy(alpha = 0.75f), 1f to Color.Transparent,
        center = COLLAR_CENTER, radius = COLLAR_RADIUS,
    )

    /** The lit crown washing the top of the bulb in magenta. */
    private val crownLightBrush = Brush.radialGradient(
        0f to CardoColors.BloomMagenta.copy(alpha = 0.7f), 0.5f to CardoColors.ThistleViolet.copy(alpha = 0.28f), 1f to Color.Transparent,
        center = COLLAR_CENTER, radius = 0.24f,
    )

    private val layerPaint = Paint()

    /** Saturation 1.00, 0.99 … 0.70, so the error fade never builds a ColorFilter while drawing. */
    private val saturationFilters = Array(31) { step ->
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1f - step / 100f) })
    }

    // --- size-dependent ------------------------------------------------------------------------------

    private var preparedSize = Size.Zero
    private var preparedDensity = 0f
    private var unit = 1f
    private val filamentHalfWidth = FloatArray(g.filamentCount)
    private var tipRadius = 0f
    private var hairWidth = 0f
    private var seedDotRadius = 0f
    private var layerBounds = Rect.Zero

    private fun DrawScope.prepare() {
        if (size == preparedSize && density == preparedDensity) return
        preparedSize = size
        preparedDensity = density
        unit = min(size.height / FIT_HEIGHT, size.width / FIT_WIDTH).coerceAtLeast(1f)
        for (i in 0 until g.filamentCount) filamentHalfWidth[i] = g.filamentWidthDp[i] * density / unit / 2f
        tipRadius = 0.75f * density / unit
        hairWidth = 0.7f * density / unit
        seedDotRadius = 1.4f * density / unit
        layerBounds = Rect(-size.width, -size.height, size.width * 2f, size.height)
    }

    fun DrawScope.drawFlower(p: FlowerPose) {
        prepare()
        if (p.alpha <= 0f || (p.rise <= 0f && p.seedsProgress <= 0f)) return
        val baseY = size.height - STEM_VISIBLE * unit + (1f - p.rise) * HIDE_DEPTH * unit
        val grow = 0.8f + 0.2f * p.bractOpen
        val layered = p.alpha < 1f || p.desaturate > 0.004f
        if (layered) {
            layerPaint.alpha = p.alpha
            layerPaint.colorFilter = if (p.desaturate > 0.004f) {
                saturationFilters[(p.desaturate * 100f).roundToInt().coerceIn(0, 30)]
            } else {
                null
            }
            drawContext.canvas.saveLayer(layerBounds, layerPaint)
        }
        // Only the bottom edge clips: the bud rises out of it.
        clipRect(-size.width, -size.height, size.width * 2f, size.height) {
            withTransform({
                translate(size.width / 2f, baseY)
                rotate(p.sway * 0.4f, Offset.Zero)
                scale(unit, unit, Offset.Zero)
            }) {
                drawGlow(p)
                withTransform({ scale(grow, grow, Offset.Zero) }) {
                    drawStemAndBody(p)
                    drawCrown(p)
                    drawBracts(p)
                }
                drawThistleSeeds(g, p.seedsProgress, hairWidth, seedDotRadius)
            }
        }
        if (layered) drawContext.canvas.restore()
    }

    private fun DrawScope.drawGlow(p: FlowerPose) {
        val k = p.glow.coerceIn(0f, 1.5f)
        if (k <= 0.01f) return
        val spread = 0.84f + 0.14f * min(k, 1.2f) + 0.06f * p.amplitude
        withTransform({ scale(spread, spread, GLOW_CENTER) }) {
            drawCircle(glowWarm, GLOW_RADIUS, GLOW_CENTER, alpha = (k * (1f - 0.7f * p.wave)).coerceAtMost(1f))
            if (p.wave > 0.01f) drawCircle(glowCool, GLOW_RADIUS, GLOW_CENTER, alpha = (k * p.wave).coerceAtMost(1f))
        }
        drawCircle(heartBrush, HEART_RADIUS, HEART_CENTER, alpha = (0.55f * k + 0.3f * p.brighten).coerceAtMost(1f))
    }

    private fun DrawScope.drawCrown(p: FlowerPose) {
        val amp = p.amplitude
        val t = p.time
        val bloom = p.bloomProgress
        val sway = p.sway
        val droop = p.droop
        val speak = p.speak
        val wave = p.wave
        val hueShift = p.hueShift
        val brighten = p.brighten
        val idle = if (p.reducedMotion) 0f else 1f
        val speakTint = if (p.reducedMotion) speak * 0.7f else 0f
        for (i in 0 until g.filamentCount) {
            val b = g.bloomAt(i, bloom)
            if (b <= 0.002f) continue
            val phase = g.filamentPhase[i]
            val depth = g.filamentDepth[i]
            val angle0 = g.filamentAngle[i]
            val side = if (angle0 >= 0f) 1f else -1f
            val outward = abs(angle0) / FlowerGeometry.CROWN_SPLAY

            // Listening: every filament has its own waveform; speaking: the crown pulses together.
            val noise = 0.5f + 0.5f * (0.62f * sin(TAU * 2.1f * t + phase) + 0.38f * sin(TAU * 3.7f * t + 1.7f * phase))
            val shape = noise + (0.92f - noise) * speak
            val breathe = idle * 0.018f * sin(TAU * 0.4f * t + phase)
            val len = g.filamentLength[i] * b * (1f + 0.35f * amp * shape + breathe) * (1f - 0.1f * droop)
            val angle = angle0 * (0.3f + 0.7f * b.coerceAtMost(1f)) +
                // The flower pivots by 0.4 of the sway; filaments add up to 0.6 more, so no tip exceeds ±3°.
                sway * (0.3f + 0.3f * depth) +
                idle * amp * 3f * (noise - 0.5f) +
                side * droop * 18f * outward * outward
            // Wilting: the outer filaments arch out and down; the centre stays upright, so the crown sags without parting.
            val bend = (g.filamentBend[i] + side * droop * 0.2f * outward) * len

            val hw = filamentHalfWidth[i]
            val tipHw = hw * 0.24f
            filamentPath.rewind()
            filamentPath.moveTo(-hw, 0f)
            // A faint S: the lower third leans against the bend, the upper part carries it.
            val counter = -0.18f * bend * sin(phase)
            filamentPath.cubicTo(counter - hw * 0.9f, -0.36f, bend * 0.4f - hw * 0.6f, -0.72f, bend - tipHw, -1f)
            filamentPath.quadraticTo(bend, -1f - 2f * tipHw / len, bend + tipHw, -1f)
            filamentPath.cubicTo(bend * 0.4f + hw * 0.6f, -0.72f, counter + hw * 0.9f, -0.36f, hw, 0f)
            filamentPath.close()

            val bx = g.filamentBaseX[i]
            val by = -g.filamentBaseY[i]
            val shade = 0.55f + 0.45f * depth
            val waveHit = if (wave <= 0.01f) {
                0f
            } else if (p.reducedMotion) {
                wave * 0.6f
            } else {
                val d = ((g.filamentAzimuth[i] - hueShift) % 1f + 1f) % 1f
                val dist = min(d, 1f - d) / 0.17f
                wave * (0.2f + 0.8f * exp(-dist * dist))
            }
            withTransform({
                translate(bx, by)
                rotate(angle, Offset.Zero)
                scale(1f, len, Offset.Zero)
            }) {
                drawPath(filamentPath, crownBrushes[g.filamentVariant[i]], alpha = shade)
                if (waveHit > 0.01f) {
                    drawPath(filamentPath, WaveColor, alpha = waveHit * 0.85f, blendMode = BlendMode.Hue)
                }
                // Reduced motion cannot pulse while speaking, so the crown warms to rose instead.
                if (speakTint > 0.01f) {
                    drawPath(filamentPath, SpeakColor, alpha = speakTint, blendMode = BlendMode.Hue)
                }
                if (brighten > 0.01f) {
                    drawPath(filamentPath, CardoColors.PetalWhite, alpha = brighten * 0.28f, blendMode = BlendMode.Screen)
                }
            }

            // Luminous tip: a bright bead and a faint additive halo.
            val rad = angle * DEG
            val c = cos(rad)
            val s = sin(rad)
            val tip = Offset(bx + bend * c + len * s, by + bend * s - len * c)
            val tipColor = Color(g.filamentTipColor[i])
            val r = tipRadius * (0.75f + 0.4f * depth)
            val lit = shade * b.coerceAtMost(1f)
            val halo = lit * (0.03f + 0.09f * amp + 0.18f * brighten)
            if (halo > 0.02f) drawCircle(tipColor, r * (3f + amp + brighten), tip, alpha = halo, blendMode = BlendMode.Plus)
            drawCircle(tipColor, r, tip, alpha = lit * 0.55f)
        }
    }

    /** The stem, the bulb's body and the dark tuft the crown rises from; the crown is drawn over these. */
    private fun DrawScope.drawStemAndBody(p: FlowerPose) {
        val squeeze = squeeze(p)
        drawPath(stemPath, stemBrush)
        withTransform({ scale(squeeze, 1f, Offset.Zero) }) { drawPath(bodyPath, bodyBrush) }
        withTransform({ scale(squeeze, 0.42f, COLLAR_CENTER) }) { drawCircle(collarBrush, COLLAR_RADIUS, COLLAR_CENTER) }
    }

    private fun squeeze(p: FlowerPose) = 0.74f + 0.26f * p.bractOpen

    /** The involucre's bracts over the roots of the crown, then the sheen and the crown's light on the bulb. */
    private fun DrawScope.drawBracts(p: FlowerPose) {
        val open = p.bractOpen
        val squeeze = squeeze(p)
        val rows = g.bractRows - 1f
        for (j in 0 until g.bractCount) {
            val top = g.bractRow[j] / rows
            val x = g.bractX[j] * squeeze
            val y = -g.bractY[j]
            // Spines read on the silhouette; on the front face they fade back into the bulb.
            val profile = (abs(g.bractX[j]) / FlowerGeometry.BULB_RADIUS).coerceAtMost(1f)
            val spineAlpha = (0.5f + 0.4f * open) * (1f - 0.4f * top) * (0.35f + 0.65f * profile)
            // A closed bud's top bracts fold in over the crown.
            val angle = g.bractAngle[j] * (0.4f + 0.6f * open) - (1f - open) * top * 18f * if (x >= 0f) 1f else -1f
            withTransform({
                translate(x, y)
                rotate(angle, Offset.Zero)
                scale(g.bractWidth[j], g.bractHeight[j], Offset.Zero)
            }) {
                drawPath(bractPath, bractBrush)
                drawPath(bractMidribPath, MidribColor, alpha = 0.25f)
                drawPath(bractRimPath, RimColor, alpha = g.bractRim[j] * 0.75f)
                drawPath(bractPath, ShadeColor, alpha = g.bractShade[j])
                val spine = g.bractSpine[j]
                val k = abs(spine) / 0.5f
                withTransform({ scale(if (spine >= 0f) k else -k, k, SPINE_ROOT) }) {
                    drawPath(spinePath, SpineColor, alpha = spineAlpha)
                }
            }
        }
        withTransform({ scale(squeeze, 1f, Offset.Zero) }) {
            drawCircle(sheenBrush, 0.17f, Offset(-0.08f, -0.25f), blendMode = BlendMode.Screen)
        }
        val crownLight = (0.5f * p.glow + 0.4f * p.amplitude).coerceIn(0f, 1f) * p.bloomProgress.coerceIn(0f, 1f)
        if (crownLight > 0.01f) {
            withTransform({ scale(squeeze * 1.1f, 0.62f, COLLAR_CENTER) }) {
                drawCircle(crownLightBrush, 0.24f, COLLAR_CENTER, alpha = crownLight, blendMode = BlendMode.Screen)
            }
        }
    }

    private companion object {
        /** Unit heights the bounds must hold: visible stem + loudest crown + headroom. */
        const val FIT_HEIGHT = 1.24f
        const val FIT_WIDTH = 1.15f

        /** Stem showing between the bottom edge and the receptacle at rest, in units. */
        const val STEM_VISIBLE = 0.06f

        /** How far below the edge the flower starts at rise 0: past the crown tips and most of the glow. */
        const val HIDE_DEPTH = 1.45f

        val GLOW_CENTER = Offset(0f, -0.6f)
        const val GLOW_RADIUS = 0.62f
        val HEART_CENTER = Offset(0f, -0.46f)
        const val HEART_RADIUS = 0.22f
        val SPINE_ROOT = Offset(0f, -1f)
        val COLLAR_CENTER = Offset(0f, -FlowerGeometry.CROWN_Y)
        const val COLLAR_RADIUS = 0.16f

        val WaveColor = Color(0xFF6F7DFF)
        val SpeakColor = Color(0xFFFF5CB8)
        val MidribColor = Color(0xFFCADBD0)
        val RimColor = Color(0xFFEFF6F1)
        val ShadeColor = Color(0xFF16201B)
        val SpineColor = Color(0xFFE4E8CF)

        fun crownGradient(root: Color, low: Color, mid: Color, high: Color, tip: Color) = Brush.verticalGradient(
            0f to root, 0.2f to low, 0.55f to mid, 0.84f to high, 1f to tip,
            startY = 0f, endY = -1f,
        )
    }
}
