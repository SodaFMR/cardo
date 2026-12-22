package io.github.sodafmr.cardo.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space

/** From this width on, a window that is wider than tall shows the hero beside the text. */
internal val SideBySideWidth = 560.dp

/**
 * A hero (the bloom) and what is said about it. An upright window stacks them in the middle. A window wider than it
 * is tall (a phone on its side, an open foldable, a tablet) puts the hero at the start and the text beside it, so
 * neither is squeezed. The text scrolls when it does not fit, and the hero gives way at large text sizes.
 *
 * @param hero gets the side of the square it may fill.
 */
@Composable
internal fun HeroLayout(
    modifier: Modifier = Modifier,
    hero: @Composable (side: Dp) -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val largeText = LocalDensity.current.fontScale >= 1.5f
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth > maxHeight && maxWidth >= SideBySideWidth) {
            val side = min(maxHeight, maxWidth * 0.42f).coerceAtMost(HeroMax)
            Row(Modifier.fillMaxSize().padding(horizontal = Space.XXL), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(0.42f).fillMaxHeight(), contentAlignment = Alignment.Center) { hero(side) }
                Column(
                    Modifier.weight(0.58f).verticalScroll(rememberScrollState()).padding(start = Space.XXL, top = Space.L, bottom = Space.L),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Column(Modifier.widthIn(max = TextMax), horizontalAlignment = Alignment.CenterHorizontally, content = content)
                }
            }
        } else {
            val room = if (largeText) 0.30f else 0.46f
            val side = min(maxWidth * 0.86f, maxHeight * room).coerceAtMost(HeroMax).coerceAtLeast(HeroMin)
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(start = Space.XXL, end = Space.XXL, top = Space.S, bottom = Space.XXL),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                hero(side)
                Spacer(Modifier.height(Space.L))
                Column(Modifier.widthIn(max = TextMax), horizontalAlignment = Alignment.CenterHorizontally, content = content)
            }
        }
    }
}

private val HeroMax = 340.dp
private val HeroMin = 140.dp
private val TextMax = 440.dp

/** The opening of a flow: its lines rise into place one after another, [order] by [order], once. */
@Composable
internal fun Modifier.rise(order: Int): Modifier {
    if (LocalReducedMotion.current) return this
    val risen = remember { Animatable(0f) }
    LaunchedEffect(Unit) { risen.animateTo(1f, tween(RISE_IN_MS, delayMillis = order * RISE_STAGGER_MS, easing = FrontEasing)) }
    return graphicsLayer {
        alpha = risen.value
        translationY = (1f - risen.value) * RiseDistance.toPx()
    }
}

private const val RISE_IN_MS = 900
private const val RISE_STAGGER_MS = 100
private val RiseDistance = 22.dp
