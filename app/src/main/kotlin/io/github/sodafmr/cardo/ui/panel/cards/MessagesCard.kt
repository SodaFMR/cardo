package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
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
import io.github.sodafmr.cardo.brain.schema.IncomingMessage
import io.github.sodafmr.cardo.ui.icons.CardoIcons

/** Incoming messages Cardo is reading out: sender, app and time, two lines of text each; up to four, then "+N more". */
@Composable
fun MessagesCard(card: Card.Messages, modifier: Modifier = Modifier) {
    val formats = rememberPanelFormats()
    PanelCard(modifier) {
        CardHeader(CardoIcons.ChatBubble, stringResource(R.string.card_messages))
        CardList(card.items, max = 4, emptyText = stringResource(R.string.card_no_messages)) { message ->
            MessageRow(message, formats)
        }
    }
}

@Composable
private fun MessageRow(message: IncomingMessage, formats: PanelFormats) {
    Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
        Monogram(message.sender.shown, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    message.sender.shown,
                    style = PanelType.TitleSmall,
                    color = PanelPalette.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    formats.joined(message.appLabel, formats.timeOrDay(message.at)),
                    style = PanelType.Caption,
                    color = PanelPalette.Secondary,
                    maxLines = 1,
                )
            }
            Text(message.text?.shown ?: stringResource(R.string.card_message_code), style = PanelType.BodySmall, color = PanelPalette.Reply, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
