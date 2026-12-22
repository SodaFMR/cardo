package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoType

/** A single fact (battery, date, a conversion): its title, and the value large. */
@Composable
fun InfoCard(card: Card.Info, modifier: Modifier = Modifier) {
    PanelCard(modifier) {
        CardHeader(CardoIcons.Info, card.title)
        BasicText(
            card.value,
            style = PanelType.Big.copy(color = PanelPalette.Text),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = CardoType.Subtitle.fontSize, maxFontSize = PanelType.Big.fontSize),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
