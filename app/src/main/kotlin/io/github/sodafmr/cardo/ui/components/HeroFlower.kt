package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import io.github.sodafmr.cardo.ui.flower.CardoFlower
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState

/**
 * The flower as an app-screen hero (onboarding, home), in a square box with the bloom in its middle.
 *
 * @param frame a fixed frame instead of the live animation (screenshots, illustrations).
 * @param flowerModifier applied to the flower alone, e.g. to dim it.
 */
@Composable
internal fun HeroFlower(
    state: FlowerState,
    level: () -> Float,
    frame: FlowerFrame?,
    size: Dp,
    modifier: Modifier = Modifier,
    flowerModifier: Modifier = Modifier,
) {
    Box(modifier.size(size)) {
        CardoFlower(state = state, level = level, modifier = flowerModifier.fillMaxSize(), frameOverride = frame)
    }
}

/** True on the light app theme. */
internal val isLightTheme: Boolean
    @Composable get() = MaterialTheme.colorScheme.background.luminance() > 0.5f

/** The fill of dialogs and sheets: white in the light theme, a raised graphite in the dark one. */
internal fun cardoDialogColor(scheme: ColorScheme): Color =
    if (scheme.background.luminance() > 0.5f) scheme.surfaceContainerLowest else scheme.surfaceContainerHigh
