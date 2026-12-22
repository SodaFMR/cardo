package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.Space

/**
 * "Which one?": numbered rows the user can tap (or say the number of). Each row shows the label and, for phone numbers,
 * the localized number label and the number.
 */
@Composable
fun ChoicesCard(card: Card.Choices, onPick: (Choice) -> Unit, modifier: Modifier = Modifier) {
    val formats = rememberPanelFormats()
    PanelCard(modifier, contentPadding = PaddingValues(top = Space.XL, bottom = Space.S)) {
        CardHeader(CardoIcons.Person, stringResource(R.string.card_choose), Modifier.padding(horizontal = Space.XL))
        Column {
            card.options.forEachIndexed { i, choice ->
                if (i > 0) Hairline(Modifier.padding(start = Space.XL + NumberSize + Space.M, end = Space.XL))
                ChoiceRow(i + 1, choice, formats) { onPick(choice) }
            }
        }
    }
}

@Composable
private fun ChoiceRow(number: Int, choice: Choice, formats: PanelFormats, onClick: () -> Unit) {
    // With a number label the detail is a phone number, which must not break.
    val detail = formats.joined(choice.numberLabel?.let { formats.numberLabel(it) }, choice.detail?.let { if (choice.numberLabel != null) unbreakable(it) else it })
    // Spoken as one list, with commas.
    val spoken = listOfNotNull(choice.label, choice.numberLabel?.let { formats.numberLabel(it) }, choice.detail).joinToString(", ")
    val description = stringResource(R.string.card_option_description, number, spoken)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onClick(); true }
            }
            .padding(horizontal = Space.XL, vertical = Space.M),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.sizeIn(minWidth = NumberSize, minHeight = NumberSize).clip(CircleShape).background(PanelPalette.AccentContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(number.toString(), style = PanelType.Label, color = PanelPalette.Accent)
        }
        Spacer(Modifier.width(Space.M))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(choice.label, style = PanelType.TitleSmall, color = PanelPalette.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) {
                Text(detail, style = PanelType.Caption, color = PanelPalette.Secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The round number in front of a choice. */
private val NumberSize = 32.dp
