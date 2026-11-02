package io.github.sodafmr.cardo.ui.flower

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import io.github.sodafmr.cardo.ui.theme.CardoColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private const val TAU = (2.0 * PI).toFloat()
private const val DEG = (PI / 180.0).toFloat()
private val HairColor = CardoColors.PetalWhite
private val AcheneColor = Color(0xFFD9C9F5)

/**
 * The success flourish: thistle-down seeds lifting off the crown. Each seed is a pappus (a fan of [FlowerGeometry.SEED_HAIRS]
 * fine hairs that spreads as it leaves) over a tiny achene, floating up with a sideways sway and fading out.
 *
 * Drawn in the flower's unit space (y down, receptacle at the origin). [hairWidth] and [dotRadius] are in units, so the
 * hairs stay hairline-thin at any size. Allocation-free: only value-class [Offset]s and primitives.
 */
internal fun DrawScope.drawThistleSeeds(g: FlowerGeometry, progress: Float, hairWidth: Float, dotRadius: Float) {
    if (progress <= 0f || progress >= 1f) return
    for (k in 0 until g.seedCount) {
        val delay = g.seedDelay[k]
        val q = ((progress - delay) / (1f - delay)).coerceIn(0f, 1f)
        if (q <= 0f) continue
        val lift = 1f - (1f - q) * (1f - q)
        val swing = sin(TAU * 1.3f * q + g.seedPhase[k])
        val x = g.seedX[k] + g.seedDrift[k] * q + 0.04f * swing * q
        val y = -(g.seedY[k] + g.seedRise[k] * lift)
        val fadeIn = (q / 0.12f).coerceAtMost(1f)
        val alpha = fadeIn * fadeIn * (1f - q).pow(1.3f)
        val spread = 0.5f + 0.5f * (q * 3f).coerceAtMost(1f)
        val tilt = 14f * swing

        for (h in 0 until FlowerGeometry.SEED_HAIRS) {
            val a = (g.seedHairAngle[k * FlowerGeometry.SEED_HAIRS + h] * spread + tilt) * DEG
            val len = g.seedHairLength[k * FlowerGeometry.SEED_HAIRS + h]
            drawLine(
                color = HairColor,
                start = Offset(x, y),
                end = Offset(x + len * sin(a), y - len * cos(a)),
                strokeWidth = hairWidth,
                cap = StrokeCap.Round,
                alpha = alpha * 0.8f,
            )
        }
        val ta = tilt * DEG
        val stalk = 0.016f * g.seedSize[k]
        val ax = x - stalk * sin(ta)
        val ay = y + stalk * cos(ta)
        drawLine(AcheneColor, Offset(x, y), Offset(ax, ay), strokeWidth = hairWidth, cap = StrokeCap.Round, alpha = alpha)
        drawCircle(AcheneColor, radius = dotRadius * g.seedSize[k], center = Offset(ax, ay), alpha = alpha)
    }
}
