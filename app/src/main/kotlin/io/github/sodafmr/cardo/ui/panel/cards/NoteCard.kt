package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.ui.panel.PanelIcons

/** A note just saved: the text itself, up to eight lines. */
@Composable
fun NoteCard(card: Card.Note, modifier: Modifier = Modifier) {
    PanelCard(modifier) {
        CardHeader(PanelIcons.StickyNote2, stringResource(R.string.card_note), trailing = stringResource(R.string.card_note_saved))
        Text(card.text, style = PanelType.Body, color = PanelPalette.Text, maxLines = 8, overflow = TextOverflow.Ellipsis)
    }
}
