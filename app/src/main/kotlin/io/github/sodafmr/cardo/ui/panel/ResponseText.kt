package io.github.sodafmr.cardo.ui.panel

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.CardoTextStyles
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion

/**
 * What Cardo says (18 sp, a softer lilac-tinted white), or a status line in Lilac when there is nothing to say yet
 * ("Listening…", "Thinking…"). A new reply rises 8 dp and its words come in one after another, as they are spoken;
 * reduced motion only crossfades. It is a polite live region, so TalkBack reads replies as they arrive.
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
        if (isStatus || reduced) {
            Text(shown, style = CardoTextStyles.Reply, color = if (isStatus) PanelPalette.Hint else PanelPalette.Reply)
        } else {
            WordByWord(shown, PanelPalette.Reply)
        }
    }
}

/** How many words are on their way in at once: the front of the reveal is soft, not a hard edge. */
private const val REVEAL_FRONT = 3f

/** A reply longer than this many words is revealed faster, so it is all there within a second and a half. */
private const val MAX_PACED_WORDS = 40

/**
 * [text] laid out whole from the first frame, so nothing moves while it is revealed, with its words fading in from
 * the first to the last. The whole text is there for a screen reader at once.
 */
@Composable
private fun WordByWord(text: String, color: Color) {
    val words = remember(text) { WORD.findAll(text).map { it.range }.toList() }
    val shown = remember(text) { Animatable(0f) }
    LaunchedEffect(text) {
        // A steady pace along the text; the fade of each word is what makes it soft.
        shown.animateTo(words.size + REVEAL_FRONT, tween((minOf(words.size, MAX_PACED_WORDS) * WORD_STAGGER_MS).toInt() + 120, easing = LinearEasing))
    }
    val revealed = shown.value
    Text(
        buildAnnotatedString {
            append(text)
            words.forEachIndexed { i, range ->
                val alpha = ((revealed - i) / REVEAL_FRONT).coerceIn(0f, 1f)
                if (alpha < 1f) addStyle(SpanStyle(color = color.copy(alpha = color.alpha * alpha)), range.first, range.last + 1)
            }
        },
        style = CardoTextStyles.Reply,
        color = color,
    )
}

private val WORD = Regex("\\S+")
