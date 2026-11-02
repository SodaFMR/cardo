package io.github.sodafmr.cardo.ui.panel

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.CardoTextStyles
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion

/**
 * What Cardo says (20 sp, a softer lilac-tinted white), or a status line in Lilac when there is nothing to say yet
 * ("Listening…", "Thinking…"). New text rises 8 dp and fades in; reduced motion only crossfades. It is a polite live
 * region, so TalkBack reads replies as they arrive.
 */
@Composable
fun ResponseText(text: String, modifier: Modifier = Modifier, status: Boolean = false) {
    val reduced = LocalReducedMotion.current
    val rise = with(LocalDensity.current) { 8.dp.roundToPx() }
    AnimatedContent(
        targetState = text to status,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        transitionSpec = {
            val enter = if (reduced) {
                fadeIn(spring(stiffness = Spring.StiffnessMediumLow))
            } else {
                fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                    slideInVertically(spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntOffset.VisibilityThreshold)) { rise }
            }
            enter togetherWith fadeOut(spring(stiffness = Spring.StiffnessMedium))
        },
        label = "response",
    ) { (shown, isStatus) ->
        Text(
            shown,
            style = CardoTextStyles.Reply,
            color = if (isStatus) PanelPalette.Hint else PanelPalette.Reply,
        )
    }
}
