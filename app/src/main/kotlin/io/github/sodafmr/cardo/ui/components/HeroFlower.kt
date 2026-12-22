package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import io.github.sodafmr.cardo.ui.flower.CardoFlower
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.theme.CardoColors

/**
 * The flower as an app-screen hero (onboarding, home), in a square box with the bloom in its middle. The bloom is lit
 * for a dark backdrop; on Petal White a soft lilac halo behind it gives its glow somewhere to land, so it reads as lit
 * rather than smudged.
 *
 * @param frame a fixed frame instead of the live animation (screenshots, illustrations).
 * @param flowerModifier applied to the flower alone (not the halo), e.g. to dim it.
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
    Box(
        modifier
            .size(size)
            .drawWithCache {
                val radius = this.size.minDimension * 0.5f
                val halo = Brush.radialGradient(
                    0f to CardoColors.Lilac.copy(alpha = if (light) 0.42f else 0.16f),
                    0.55f to CardoColors.Lilac.copy(alpha = if (light) 0.16f else 0.05f),
                    1f to CardoColors.Lilac.copy(alpha = 0f),
                    center = this.size.center,
                    radius = radius,
                )
                onDrawBehind { drawCircle(halo, radius, this.size.center, alpha = haloStrength()) }
            },
    ) {
        CardoFlower(state = state, level = level, modifier = flowerModifier.fillMaxSize(), frameOverride = frame)
    }
}

private val FullHalo: () -> Float = { 1f }

/** True on the light app theme (Petal White background). */
internal val isLightTheme: Boolean
    @Composable get() = MaterialTheme.colorScheme.background.luminance() > 0.5f

/** App-screen card fill: white on Petal White (light), a lifted night violet (dark). */
internal fun cardoCardColor(scheme: ColorScheme): Color =
    if (scheme.background.luminance() > 0.5f) scheme.surfaceContainerLowest else scheme.surfaceContainer

/** Dialog fill: white on Petal White (light, so violet buttons keep their contrast), a raised night violet (dark). */
internal fun cardoDialogColor(scheme: ColorScheme): Color =
    if (scheme.background.luminance() > 0.5f) scheme.surfaceContainerLowest else scheme.surfaceContainerHigh
