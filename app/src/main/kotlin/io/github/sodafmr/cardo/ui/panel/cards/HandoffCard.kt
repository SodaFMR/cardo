package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.Space
import io.github.sodafmr.cardo.ui.theme.Corners

/** Handing over to another app: a compact chip, "Opening Weather…" with the query under it. */
@Composable
fun HandoffCard(card: Card.Handoff, modifier: Modifier = Modifier) {
    PanelCard(modifier, contentPadding = PaddingValues(horizontal = Space.L, vertical = Space.M)) {
        Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            Monogram(card.appLabel, 44.dp, shape = RoundedCornerShape(Corners.Small))
            Spacer(Modifier.width(Space.M))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.card_opening, card.appLabel),
                    style = PanelType.TitleSmall,
                    color = PanelPalette.Text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                card.query?.let {
                    Text(it, style = PanelType.Caption, color = PanelPalette.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(12.dp))
            Icon(CardoIcons.OpenInNew, contentDescription = null, tint = PanelPalette.Accent, modifier = Modifier.size(22.dp))
        }
    }
}
