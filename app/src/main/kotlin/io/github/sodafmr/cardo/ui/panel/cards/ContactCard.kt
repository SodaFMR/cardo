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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card

/** Who Cardo is about to call: a monogram avatar, the name, and which number ("Mobile · +34 612 345 678"). */
@Composable
fun ContactCard(card: Card.Contact, modifier: Modifier = Modifier) {
    val formats = rememberPanelFormats()
    PanelCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) {}) {
            Monogram(card.name, 56.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(card.name, style = PanelType.Title, color = PanelPalette.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val label = card.label?.let { formats.numberLabel(it) }
                val number = card.digits?.let(::unbreakable)
                val separator = stringResource(R.string.list_separator)
                val noNumber = stringResource(R.string.card_no_number)
                Text(
                    buildAnnotatedString {
                        if (label != null) {
                            withStyle(SpanStyle(color = PanelPalette.Accent)) { append(label) }
                            if (number != null) append(separator)
                        }
                        append(number ?: if (label == null) noNumber else "")
                    },
                    style = PanelType.BodySmall,
                    color = PanelPalette.Secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
