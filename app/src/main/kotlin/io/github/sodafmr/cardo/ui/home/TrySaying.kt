package io.github.sodafmr.cardo.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space
import kotlinx.coroutines.delay

/** How long each example stays up before the next one fades in. */
internal const val TRY_SAYING_INTERVAL_MS = 3_500L

/**
 * "Try saying…": one example command at a time from `R.array.try_saying`, in quotes, in the current language. It is
 * written so that reading it aloud works: with the wake phrase in front while Cardo listens for it, and with "Tap the
 * bloom and say" over it while it does not.
 *
 * - Every [TRY_SAYING_INTERVAL_MS] the next example crossfades in (lifting a few dp on a spring). The timer only runs
 *   while the carousel is on screen and the app is resumed, so it neither ticks in the background nor skips examples
 *   nobody saw. It runs on the composition's clock, so tests drive it with the compose test clock.
 * - Under reduced motion it stays still; tapping always shows the next example (the only way to page under reduced
 *   motion, and a shortcut otherwise).
 * - It is as tall as the longest example, so the page below never jumps when the text changes length.
 *
 * @param wakePhrase what wakes Cardo right now, null while it is not listening.
 */
@Composable
internal fun TrySaying(wakePhrase: String?, modifier: Modifier = Modifier) {
    val afterWake = stringResource(R.string.home_try_after_wake)
    val examples = stringArrayResource(R.array.try_saying).map { if (wakePhrase == null) it else afterWake.format(wakePhrase, it.inSentence()) }
    val reduced = LocalReducedMotion.current
    var index by rememberSaveable { mutableIntStateOf(0) }
    var onScreen by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (!reduced && onScreen && examples.size > 1) {
        LaunchedEffect(lifecycle, examples.size) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(TRY_SAYING_INTERVAL_MS)
                    index = (index + 1) % examples.size
                }
            }
        }
    }

    val colors = MaterialTheme.colorScheme
    val quote = stringResource(R.string.quoted)
    val phraseStyle = CardoType.Title.copy(lineBreak = LineBreak.Heading)
    Column(
        modifier
            .fillMaxWidth()
            .testTag(HomeTags.TRY_SAYING)
            .onVisibilityChanged(minFractionVisible = 0.5f) { onScreen = it }
            .clickable(
                interactionSource = null,
                indication = null,
                onClickLabel = stringResource(R.string.home_try_next),
                role = Role.Button,
                onClick = { index = (index + 1) % examples.size },
            )
            .padding(horizontal = Space.S, vertical = Space.S),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(if (wakePhrase == null) R.string.home_try_tapping else R.string.home_try_saying),
            style = CardoType.Small,
            color = colors.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(Space.XS))
        Box(Modifier.fillMaxWidth().heightIn(min = 32.dp), contentAlignment = Alignment.Center) {
            // Invisible sizers: the box takes the height of the longest example.
            examples.forEach { example ->
                PhraseText(quote.format(example), phraseStyle, Modifier.alpha(0f).clearAndSetSemantics {})
            }
            AnimatedContent(
                targetState = index.coerceIn(0, examples.lastIndex),
                transitionSpec = { exampleTransition(reduced) },
                contentAlignment = Alignment.Center,
                label = "example",
            ) { i ->
                PhraseText(quote.format(examples[i]), phraseStyle, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun PhraseText(text: String, style: TextStyle, modifier: Modifier) {
    Text(text, style = style, color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center, modifier = modifier)
}

/** The example as it reads after a comma: "¿Qué tengo mañana?" becomes "¿qué tengo mañana?". */
private fun String.inSentence(): String {
    val first = indexOfFirst(Char::isLetter)
    return if (first < 0) this else substring(0, first) + this[first].lowercaseChar() + substring(first + 1)
}

/** A crossfade; with motion the new example also lifts in from a few dp below while the old one drifts up. */
private fun exampleTransition(reduced: Boolean): ContentTransform {
    if (reduced) return fadeIn(tween(CROSSFADE_MS)) togetherWith fadeOut(tween(CROSSFADE_MS))
    return (fadeIn(FadeInSpring) + slideInVertically(LiftSpring) { it / 4 }) togetherWith
        (fadeOut(FadeOutSpring) + slideOutVertically(LiftSpring) { -it / 6 })
}

private const val CROSSFADE_MS = 300
private val FadeInSpring = spring<Float>(stiffness = Spring.StiffnessVeryLow)
private val FadeOutSpring = spring<Float>(stiffness = Spring.StiffnessLow)
private val LiftSpring = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessVeryLow, visibilityThreshold = IntOffset.VisibilityThreshold)
