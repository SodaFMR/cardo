package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.EventItem
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import androidx.compose.foundation.shape.CircleShape

/** Events shown before "+N more". */
internal const val EVENTS_SHOWN = 5

/**
 * A day's (or a few days') agenda: start and end times in a column, a violet accent rule, then the title and place.
 * Spanning several days, rows are grouped under day headings. Shows [EVENTS_SHOWN], then "+N more".
 */
@Composable
fun EventsCard(card: Card.Events, modifier: Modifier = Modifier) {
    val formats = rememberPanelFormats()
    val multiDay = card.range.endInclusive.isAfter(card.range.start)
    val title = if (multiDay) {
        stringResource(R.string.time_range, formats.day(card.range.start), formats.day(card.range.endInclusive))
    } else {
        formats.day(card.range.start)
    }
    // The time column grows with the font so "11:00 AM" stays on one line, up to a point.
    val timeWidth = 76.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
    PanelCard(modifier) {
        CardHeader(CardoIcons.Event, title)
        if (card.items.isEmpty()) {
            EmptyLabel(stringResource(R.string.card_no_events))
            return@PanelCard
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            var lastDay = if (multiDay) null else card.range.start
            card.items.take(EVENTS_SHOWN).forEach { event ->
                val day = event.start.toLocalDate()
                if (day != lastDay) {
                    Text(
                        formats.day(day),
                        style = PanelType.Caption,
                        color = PanelPalette.Accent,
                        modifier = Modifier.padding(top = if (lastDay == null) 0.dp else 4.dp).semantics { heading() },
                    )
                    lastDay = day
                }
                EventRow(event, formats, timeWidth)
            }
        }
        if (card.items.size > EVENTS_SHOWN) MoreLabel(card.items.size - EVENTS_SHOWN)
    }
}

@Composable
private fun EventRow(event: EventItem, formats: PanelFormats, timeWidth: androidx.compose.ui.unit.Dp) {
    Row(Modifier.height(IntrinsicSize.Min).semantics(mergeDescendants = true) {}) {
        Column(Modifier.width(timeWidth), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (event.allDay) {
                Text(stringResource(R.string.card_all_day), style = PanelType.Label, color = PanelPalette.Text)
            } else {
                Text(formats.time(event.start.toLocalTime()), style = PanelType.Label, color = PanelPalette.Text, maxLines = 2)
                Text(formats.time(event.end.toLocalTime()), style = PanelType.Caption, color = PanelPalette.Secondary, maxLines = 2)
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier
                .width(3.dp)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(if (event.allDay) PanelPalette.Accent.copy(alpha = 0.5f) else PanelPalette.Accent),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(event.title, style = PanelType.TitleSmall, color = PanelPalette.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            event.location?.let {
                Text(it, style = PanelType.Caption, color = PanelPalette.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
