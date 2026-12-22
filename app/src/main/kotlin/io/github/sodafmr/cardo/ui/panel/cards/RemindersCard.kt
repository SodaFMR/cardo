package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.ReminderItem
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.Space

/** Reminders as a to-do list: an open circle, the task, and when (with a repeat glyph for repeating ones). */
@Composable
fun RemindersCard(card: Card.Reminders, modifier: Modifier = Modifier) {
    val formats = rememberPanelFormats()
    PanelCard(modifier) {
        CardHeader(CardoIcons.Notifications, stringResource(R.string.card_reminders))
        CardList(card.items, max = 5, emptyText = stringResource(R.string.card_no_reminders)) { item ->
            ReminderRow(item, formats)
        }
    }
}

@Composable
private fun ReminderRow(item: ReminderItem, formats: PanelFormats) {
    Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 1.dp).size(22.dp).border(2.dp, PanelPalette.Secondary, CircleShape))
        Spacer(Modifier.width(Space.M))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.task, style = PanelType.TitleSmall, color = PanelPalette.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.at?.let(formats::dayTime) ?: item.list ?: stringResource(R.string.card_reminder_no_time), style = PanelType.Caption, color = PanelPalette.Secondary, maxLines = 1)
                if (item.repeat.days.isNotEmpty()) {
                    Spacer(Modifier.width(Space.S))
                    Icon(CardoIcons.Repeat, contentDescription = stringResource(R.string.card_repeats), tint = PanelPalette.Secondary, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}
