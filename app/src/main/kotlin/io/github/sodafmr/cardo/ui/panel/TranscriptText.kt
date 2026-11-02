package io.github.sodafmr.cardo.ui.panel

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.CardoTextStyles
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay

/** Delay between consecutive new words. */
internal const val WORD_STAGGER_MS = 35L

/** At most this many words stagger in one update; later ones join the last step, so a long typed line lands promptly. */
private const val MAX_STAGGERED_WORDS = 24

/**
 * What the user said, in large type (28 sp, Petal White).
 *
 * - As the transcript grows (streaming recognition), each new word fades in and rises 6 dp, 35 ms after the previous
 *   one. A revised word (the recognizer changing its mind) is a new word and appears the same way.
 * - Text that does not continue the previous one (a new utterance, a typed request) crossfades as a whole.
 * - Reduced motion: plain crossfades, no slide and no stagger.
 */
@Composable
fun TranscriptText(text: String, modifier: Modifier = Modifier) {
    val style = CardoTextStyles.Transcript.copy(color = PanelPalette.Transcript)
    if (LocalReducedMotion.current) {
        Crossfade(text, modifier, label = "transcript") { Text(it, style = style) }
        return
    }
    val reveal = remember { RevealHistory() }
    val step = remember(text) { reveal.advance(text) }
    AnimatedContent(
        targetState = step,
        modifier = modifier.clearAndSetSemantics { this.text = AnnotatedString(text) },
        contentKey = { it.utterance },
        transitionSpec = { fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith fadeOut(spring(stiffness = Spring.StiffnessMedium)) },
        label = "transcript",
    ) { current ->
        val measurer = rememberTextMeasurer()
        val space = with(LocalDensity.current) { remember(style, measurer) { measurer.measure(" ", style).size.width.toDp() } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(space)) {
            current.words.forEachIndexed { i, word ->
                key(i, word) {
                    val order = i - current.firstNew
                    RevealedWord(word, style, delayMs = if (order < 0) -1L else order.coerceAtMost(MAX_STAGGERED_WORDS) * WORD_STAGGER_MS)
                }
            }
        }
    }
}

@Composable
private fun RevealedWord(word: String, style: androidx.compose.ui.text.TextStyle, delayMs: Long) {
    // A word already on screen (delayMs < 0) is never re-animated, even if its key is re-created by a recomposition.
    val progress = remember { Animatable(if (delayMs < 0) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(delayMs)
            progress.animateTo(1f, WordSpring)
        }
    }
    Text(
        word,
        style = style,
        modifier = Modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * WORD_RISE.toPx()
        },
    )
}

private val WORD_RISE = 6.dp

/** Critically damped: words settle without overshooting (an overshooting alpha would flash). */
private val WordSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)

/** One state of the transcript: its words, which of them are new, and which utterance they belong to. */
internal data class RevealStep(val words: List<String>, val firstNew: Int, val utterance: Int)

/** Remembers the previous transcript to tell growth (reveal new words) from replacement (crossfade). */
internal class RevealHistory {
    private var words: List<String> = emptyList()
    private var utterance = 0

    fun advance(text: String): RevealStep {
        val next = text.split(' ', '\n').filter { it.isNotEmpty() }
        val kept = words.zip(next).takeWhile { (a, b) -> a == b }.size
        val replaced = words.isNotEmpty() && next.isNotEmpty() && kept == 0
        if (replaced) utterance++
        words = next
        // A replacement crossfades in whole; growth reveals the words after the shared prefix.
        return RevealStep(next, firstNew = if (replaced) next.size else kept, utterance = utterance)
    }
}
