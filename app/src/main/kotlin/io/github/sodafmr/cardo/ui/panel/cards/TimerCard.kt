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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.TimerItem
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.util.Locale
import kotlinx.coroutines.delay

/** Timers shown before "+N more". */
private const val TIMERS_SHOWN = 4

/**
 * The timers that are running or paused. One timer is a large countdown beside a ring of the time left; several are
 * rows, the one that ends first on top. A running timer counts down to the instant it ends, so the card is right for
 * a timer set a while ago too; a paused one shows what is left of it.
 */
@Composable
fun TimersCard(card: Card.Timers, modifier: Modifier = Modifier) {
    val now = rememberSecondTicks(running = card.items.any { it.endsAt != null })
    val single = card.items.singleOrNull()
    PanelCard(modifier) {
        if (single != null) {
            SingleTimer(single, now)
        } else {
            CardHeader(CardoIcons.Timer, stringResource(R.string.card_timers))
            CardList(card.items, max = TIMERS_SHOWN, emptyText = stringResource(R.string.card_no_timers)) { TimerRow(it, now) }
        }
    }
}

@Composable
private fun SingleTimer(timer: TimerItem, now: Instant) {
    val formats = rememberPanelFormats()
    val seconds = secondsLeft(timer, now)
    val description = stringResource(R.string.card_timer_description, formats.duration(Duration.ofSeconds(seconds)))
    CardHeader(CardoIcons.Timer, timer.label ?: stringResource(R.string.card_timer), trailing = formats.duration(timer.total))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.Hair)) {
            Text(
                clockText(seconds),
                style = PanelType.Huge,
                color = PanelPalette.Text,
                maxLines = 1,
                modifier = Modifier.semantics { contentDescription = description },
            )
            Text(timerStatus(timer, seconds, formats), style = PanelType.BodySmall, color = PanelPalette.Secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(Space.L))
        TimerRing(timerFraction(timer, now), 84.dp, if (timer.endsAt == null) CardoIcons.Pause else CardoIcons.Timer)
    }
}

@Composable
private fun TimerRow(timer: TimerItem, now: Instant) {
    val formats = rememberPanelFormats()
    val seconds = secondsLeft(timer, now)
    val name = timer.label ?: formats.duration(timer.total)
    val description = stringResource(R.string.card_timer_row_description, name, formats.duration(Duration.ofSeconds(seconds)))
    Row(Modifier.clearAndSetSemantics { contentDescription = description }, verticalAlignment = Alignment.CenterVertically) {
        TimerRing(timerFraction(timer, now), 40.dp, icon = null)
        Spacer(Modifier.width(Space.M))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.Hair)) {
            Text(name, style = PanelType.TitleSmall, color = PanelPalette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(timerStatus(timer, seconds, formats), style = PanelType.Caption, color = PanelPalette.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(Space.M))
        Text(clockText(seconds), style = TabularSubtitle, color = PanelPalette.Text, maxLines = 1)
    }
}

private val TabularSubtitle = CardoType.Subtitle.copy(fontFeatureSettings = "tnum")

/** "Time's up", "Paused" or "Ends at 10:25 AM". */
@Composable
internal fun timerStatus(timer: TimerItem, secondsLeft: Long, formats: PanelFormats): String {
    val endsAt = timer.endsAt
    return when {
        secondsLeft == 0L -> stringResource(R.string.card_timer_done)
        endsAt == null -> stringResource(R.string.card_timer_paused)
        else -> stringResource(R.string.card_timer_ends, formats.time(LocalDateTime.ofInstant(endsAt, LocalPanelClock.current.zone).toLocalTime()))
    }
}

private fun left(timer: TimerItem, now: Instant): Duration =
    (timer.endsAt?.let { Duration.between(now, it) } ?: timer.remaining).coerceAtLeast(Duration.ZERO)

/** Whole seconds, rounded up: 9:59.4 left reads 10:00 until it really is 9:59. */
internal fun secondsLeft(timer: TimerItem, now: Instant): Long = (left(timer, now).toMillis() + 999) / 1000

internal fun timerFraction(timer: TimerItem, now: Instant): Float =
    (left(timer, now).toMillis() / timer.total.toMillis().coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

/**
 * The time of [clock], read again on every whole second while something is [running]. Tests and goldens give a clock
 * that stands still.
 */
@Composable
internal fun rememberSecondTicks(running: Boolean, clock: Clock = LocalPanelClock.current): Instant {
    var now by remember(clock) { mutableStateOf(clock.instant()) }
    if (running) {
        LaunchedEffect(clock) {
            while (true) {
                now = clock.instant()
                delay(1000 - now.toEpochMilli() % 1000)
            }
        }
    }
    return now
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

/** The share of the time that is left, emptying smoothly between seconds. [track] is the part already spent. */
@Composable
internal fun TimerRing(fraction: Float, size: Dp, icon: ImageVector?, modifier: Modifier = Modifier, track: Color = PanelPalette.ControlFill, tint: Color = PanelPalette.Accent) {
    val reduced = LocalReducedMotion.current
    val shown by animateFloatAsState(fraction, if (reduced) snap() else tween(1000, easing = LinearEasing), label = "timer ring")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = (size / 12).toPx()
            val inset = stroke / 2f
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            rotate(-90f) {
                drawArc(RingBrush, 0f, 360f * shown, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        if (icon != null) Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.3f))
    }
}
