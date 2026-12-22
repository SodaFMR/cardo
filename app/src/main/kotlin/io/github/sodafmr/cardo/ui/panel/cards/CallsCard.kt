package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.CallEntry
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.ui.icons.CardoIcons

/** Recent calls: who (or the number), when, and missed calls in rose with a missed-call glyph. */
@Composable
fun CallsCard(card: Card.Calls, modifier: Modifier = Modifier) {
    val formats = rememberPanelFormats()
    PanelCard(modifier) {
        CardHeader(CardoIcons.Call, stringResource(R.string.card_calls))
        CardList(card.entries, max = 5, emptyText = stringResource(R.string.card_no_calls)) { entry ->
            CallRow(entry, formats)
        }
    }
}

@Composable
private fun CallRow(entry: CallEntry, formats: PanelFormats) {
    val missed = entry.missed
    Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        if (missed) {
            Icon(CardoIcons.CallMissed, contentDescription = null, tint = PanelPalette.Missed, modifier = Modifier.size(24.dp))
        } else {
            Icon(CardoIcons.Call, contentDescription = null, tint = PanelPalette.Secondary, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                entry.name ?: unbreakable(entry.digits),
                style = PanelType.TitleSmall,
                color = if (missed) PanelPalette.Missed else PanelPalette.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                formats.joined(if (missed) stringResource(R.string.card_missed) else null, entry.name?.let { unbreakable(entry.digits) }),
                style = PanelType.Caption,
                color = PanelPalette.Secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(formats.timeOrDay(entry.at), style = PanelType.Caption, color = PanelPalette.Secondary, maxLines = 1)
    }
}
