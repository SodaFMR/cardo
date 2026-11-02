package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.flower.CardoFlower
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.theme.CardoColors

/**
 * The flower as an app-screen hero (onboarding, home), in a square box: its resting bloom sits on the box's bottom
 * edge. The flower is drawn for a dark backdrop; on Petal White a soft lilac halo behind the crown gives its glow
 * somewhere to land, so it reads as lit rather than smudged. There is no bezel for the stem to grow out of, so it
 * dissolves into the page instead of ending on a cut.
 *
 * @param frame a fixed frame instead of the live animation (screenshots).
 * @param flowerModifier applied to the flower alone (not the halo or the stem fade), e.g. to dim it.
 * @param haloStrength 0..1 scale on the halo, read while drawing.
 */
@Composable
internal fun HeroFlower(
    state: FlowerState,
    level: () -> Float,
    frame: FlowerFrame?,
    size: Dp,
    modifier: Modifier = Modifier,
    flowerModifier: Modifier = Modifier,
    haloStrength: () -> Float = FullHalo,
) {
    val light = isLightTheme
    val background = MaterialTheme.colorScheme.background
    Box(
        modifier
            .size(size)
            .drawWithCache {
                val center = Offset(this.size.width / 2f, this.size.height * 0.42f)
                val radius = this.size.width * 0.5f
                val halo = Brush.radialGradient(
                    0f to CardoColors.Lilac.copy(alpha = if (light) 0.42f else 0.16f),
                    0.55f to CardoColors.Lilac.copy(alpha = if (light) 0.16f else 0.05f),
                    1f to CardoColors.Lilac.copy(alpha = 0f),
                    center = center,
                    radius = radius,
                )
                val fadeTop = this.size.height - StemFade.toPx()
                val stemFade = Brush.verticalGradient(listOf(background.copy(alpha = 0f), background), startY = fadeTop, endY = this.size.height)
                onDrawWithContent {
                    drawCircle(halo, radius, center, alpha = haloStrength())
                    drawContent()
                    drawRect(stemFade, topLeft = Offset(0f, fadeTop))
                }
            },
    ) {
        CardoFlower(state = state, level = level, modifier = flowerModifier.fillMaxSize(), frameOverride = frame)
    }
}

private val FullHalo: () -> Float = { 1f }

/** How much of the stem fades into the page under the hero flower. */
private val StemFade = 16.dp

/** True on the light app theme (Petal White background). */
internal val isLightTheme: Boolean
    @Composable get() = MaterialTheme.colorScheme.background.luminance() > 0.5f

/** App-screen card fill: white on Petal White (light), a lifted night violet (dark). */
internal fun cardoCardColor(scheme: ColorScheme): Color =
    if (scheme.background.luminance() > 0.5f) scheme.surfaceContainerLowest else scheme.surfaceContainer

/** Dialog fill: white on Petal White (light, so violet buttons keep their contrast), a raised night violet (dark). */
internal fun cardoDialogColor(scheme: ColorScheme): Color =
    if (scheme.background.luminance() > 0.5f) scheme.surfaceContainerLowest else scheme.surfaceContainerHigh
