package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.ui.icons.CardoIcons

/** A reminder just set: the task large, and when ("Tomorrow, 9:00 AM"), with how far off it is in the header. */
@Composable
fun ReminderCard(card: Card.Reminder, modifier: Modifier = Modifier) {
    val formats = rememberPanelFormats()
    PanelCard(modifier) {
        CardHeader(CardoIcons.Notifications, stringResource(R.string.card_reminder), trailing = card.at?.let(formats::relative))
        Text(card.task, style = PanelType.Title, color = PanelPalette.Text, maxLines = 4, overflow = TextOverflow.Ellipsis)
        // A reminder without a time is saved without one, and the reply says so.
        card.at?.let { at ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(CardoIcons.Schedule, contentDescription = null, tint = PanelPalette.Secondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(formats.dayTime(at), style = PanelType.Body, color = PanelPalette.Secondary)
            }
        }
    }
}
