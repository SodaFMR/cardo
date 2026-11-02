package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.time.temporal.WeekFields

/**
 * The alarm as a clock face: the time in large numerals (day period small beside it), the label, when it next rings,
 * and for repeating alarms a row of day chips starting on the locale's first day of the week.
 */
@Composable
fun AlarmCard(card: Card.Alarm, modifier: Modifier = Modifier) {
    val formats = rememberPanelFormats()
    val next = nextRing(card, formats.now)
    val (face, period) = formats.clockFace(card.time)
    val days = card.repeat.days
    val schedule = when {
        days.isEmpty() -> formats.day(next.toLocalDate())
        else -> repeatSummary(card.repeat, formats.locale)
    }
    PanelCard(modifier) {
        CardHeader(CardoIcons.Alarm, card.label ?: stringResource(R.string.card_alarm), trailing = formats.relative(next))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.clearAndSetSemantics { contentDescription = formats.time(card.time) },
            ) {
                Text(face, style = PanelType.Huge, color = PanelPalette.Text, maxLines = 1, modifier = Modifier.alignByBaseline())
                if (period != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(period, style = PanelType.Title, color = PanelPalette.Secondary, maxLines = 1, modifier = Modifier.alignByBaseline())
                }
            }
            Text(schedule, style = PanelType.Body, color = PanelPalette.Secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (days.isNotEmpty()) DayChips(card.repeat, formats)
    }
}

@Composable
private fun DayChips(repeat: Recurrence, formats: PanelFormats) {
    val first = WeekFields.of(formats.locale).firstDayOfWeek
    val week = List(7) { first.plus(it.toLong()) }
    val label = stringResource(R.string.card_repeats) + ": " + week.filter { it in repeat.days }
        .joinToString(", ") { it.getDisplayName(TextStyle.FULL, formats.locale) }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.clearAndSetSemantics { contentDescription = label },
    ) {
        week.forEach { day ->
            val on = day in repeat.days
            Box(
                Modifier
                    .sizeIn(minWidth = 36.dp, minHeight = 36.dp)
                    .clip(CircleShape)
                    .then(if (on) Modifier.background(PanelPalette.PrimaryGradient) else Modifier.border(1.dp, PanelPalette.ControlBorder, CircleShape))
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    day.getDisplayName(TextStyle.NARROW, formats.locale).uppercase(formats.locale),
                    style = PanelType.Label,
                    color = if (on) PanelPalette.OnPrimary else PanelPalette.Secondary,
                    maxLines = 1,
                )
            }
        }
    }
}

/** "Every day", "Weekdays", "Weekends", or the short day names in week order ("Mon, Wed, Fri"). */
@Composable
internal fun repeatSummary(repeat: Recurrence, locale: java.util.Locale): String {
    val days = repeat.days
    val weekend = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    return when {
        days.size == 7 -> stringResource(R.string.card_every_day)
        days == DayOfWeek.entries.toSet() - weekend -> stringResource(R.string.card_weekdays)
        days == weekend -> stringResource(R.string.card_weekends)
        else -> {
            val first = WeekFields.of(locale).firstDayOfWeek
            List(7) { first.plus(it.toLong()) }.filter { it in days }
                .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale).replaceFirstChar { c -> c.titlecase(locale) } }
        }
    }
}

/** When the alarm next rings: its date if it has one, else the next matching day at or after [now]. */
internal fun nextRing(card: Card.Alarm, now: LocalDateTime): LocalDateTime {
    card.date?.let { return it.atTime(card.time) }
    for (offset in 0L..7L) {
        val at = now.toLocalDate().plusDays(offset).atTime(card.time)
        if (at.isAfter(now) && (card.repeat.days.isEmpty() || at.dayOfWeek in card.repeat.days)) return at
    }
    return now.toLocalDate().plusDays(1).atTime(card.time)
}
