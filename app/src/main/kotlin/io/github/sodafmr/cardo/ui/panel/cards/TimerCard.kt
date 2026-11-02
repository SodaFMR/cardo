package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.LocalDateTime
import java.util.Locale

/**
 * A live countdown: big tabular mm:ss beside a ring of the time left, the total and the end time below.
 *
 * The countdown starts when the card enters composition (the timer was just set), measured with [LocalPanelClock].
 * It ticks on whole seconds of the remaining time, so the display never skips or lingers.
 */
@Composable
fun TimerCard(card: Card.Timer, modifier: Modifier = Modifier) {
    val clock = LocalPanelClock.current
    val formats = rememberPanelFormats()
    val start = remember(card) { clock.instant() }
    var now by remember(card) { mutableStateOf(start) }
    LaunchedEffect(card, clock) {
        while (true) {
            now = clock.instant()
            val left = card.duration.minus(Duration.between(start, now))
            if (left.isNegative || left.isZero) break
            val toNextSecond = left.toMillis() % 1000
            delay(if (toNextSecond == 0L) 1000 else toNextSecond)
        }
    }
    val elapsed = Duration.between(start, now)
    val left = card.duration.minus(elapsed).let { if (it.isNegative) Duration.ZERO else it }
    // Show whole seconds rounded up: 9:59.4 left reads 10:00 until it really is 9:59.
    val secondsLeft = (left.toMillis() + 999) / 1000
    val total = card.duration.seconds.coerceAtLeast(1)
    val fraction = (left.toMillis() / (total * 1000f)).coerceIn(0f, 1f)
    val reduced = LocalReducedMotion.current
    val ring by animateFloatAsState(fraction, if (reduced) snap() else tween(1000, easing = LinearEasing), label = "timer ring")
    val endsAt = LocalDateTime.ofInstant(start, clock.zone).plus(card.duration)
    val display = clockText(secondsLeft)

    val description = stringResource(R.string.card_timer_description, formats.duration(Duration.ofSeconds(secondsLeft)))
    PanelCard(modifier) {
        CardHeader(CardoIcons.Timer, card.label ?: stringResource(R.string.card_timer))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    display,
                    style = PanelType.Huge,
                    color = PanelPalette.Text,
                    maxLines = 1,
                    modifier = Modifier.semantics { contentDescription = description },
                )
                Text(
                    if (secondsLeft == 0L) {
                        stringResource(R.string.card_timer_done)
                    } else {
                        formats.joined(
                            stringResource(R.string.card_timer_of, formats.duration(card.duration)),
                            stringResource(R.string.card_timer_ends, formats.time(endsAt.toLocalTime())),
                        )
                    },
                    style = PanelType.BodySmall,
                    color = PanelPalette.Secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(16.dp))
            TimerRing(ring, Modifier.size(84.dp))
        }
    }
}

/** "9:58", "08:55" (always two-digit minutes under an hour so the width holds), or "1:02:03". */
internal fun clockText(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s) else "%02d:%02d".format(Locale.ROOT, m, s)
}

private val RingBrush = Brush.sweepGradient(
    listOf(CardoColors.Lilac, CardoColors.ThistleViolet, CardoColors.BloomMagenta, CardoColors.Lilac),
)

@Composable
private fun TimerRing(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 7.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(PanelPalette.ControlFill, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            rotate(-90f) {
                drawArc(RingBrush, 0f, 360f * fraction, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Icon(CardoIcons.Timer, contentDescription = null, tint = PanelPalette.Accent, modifier = Modifier.size(26.dp))
    }
}
