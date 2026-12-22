package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoType

/** A calculation, calculator-style: the expression small and the result large, both right-aligned. */
@Composable
fun CalcCard(card: Card.Calc, modifier: Modifier = Modifier) {
    PanelCard(modifier) {
        CardHeader(CardoIcons.Calculate, stringResource(if (card.rateDate != null) R.string.card_currency else R.string.card_calculator))
        Text(
            card.expression,
            style = PanelType.Title.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal, textAlign = TextAlign.End),
            color = PanelPalette.Secondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        // Long results shrink to fit one line instead of wrapping mid-number.
        BasicText(
            "= " + card.result,
            style = PanelType.Big.copy(color = PanelPalette.Text, textAlign = TextAlign.End),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = CardoType.Subtitle.fontSize, maxFontSize = PanelType.Big.fontSize),
            modifier = Modifier.fillMaxWidth(),
        )
        card.rateDate?.let { SourceCredit(stringResource(R.string.credit_rates, rememberPanelFormats().dayInSentence(it)), ECB_RATES) }
    }
}

private const val ECB_RATES = "https://www.ecb.europa.eu/stats/policy_and_exchange_rates/euro_reference_exchange_rates/html/index.en.html"
