package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import io.github.sodafmr.cardo.ui.icons.ink
import kotlin.math.roundToInt

/**
 * The icon in front of the word of a pill. It is as wide as its drawing and not as its square, because every glyph
 * leaves a different margin empty (a play triangle, a third of the square on its left). So the icon and the word are
 * in the middle of the pill together, and the gap between them is always the same.
 */
@Composable
internal fun LeadIcon(icon: ImageVector, tint: Color, size: Dp) {
    val ink = remember(icon) { icon.ink() }
    Icon(
        icon, contentDescription = null, tint = tint,
        modifier = Modifier
            .layout { measurable, constraints ->
                val square = measurable.measure(constraints)
                layout((ink.width * square.width).roundToInt(), square.height) { square.place((-ink.left * square.width).roundToInt(), 0) }
            }
            .size(size),
    )
}
