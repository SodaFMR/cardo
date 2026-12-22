package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.Space
import java.net.URI

/** A fact from an encyclopedia article: its title, the text, and the article credited and linked below. */
@Composable
fun FactCard(card: Card.Fact, modifier: Modifier = Modifier) {
    PanelCard(modifier) {
        CardHeader(CardoIcons.Public, card.title)
        // A short answer (a name, a figure) repeats the title's size; a summary reads as body text.
        if (card.text != card.title) {
            val short = card.text.length <= SHORT_FACT
            Text(
                card.text,
                style = if (short) PanelType.Title else PanelType.Body,
                color = PanelPalette.Text,
                maxLines = if (short) 3 else 8,
                overflow = TextOverflow.Ellipsis,
            )
        }
        SourceCredit(stringResource(R.string.credit_fact), card.url)
    }
}

private const val SHORT_FACT = 48

/**
 * Where an answer comes from, as its licence asks: one small line that opens [url] in the browser. The address comes
 * from the network, so it is a link only when it is `https` on one of the hosts Cardo asks; otherwise the credit is
 * plain text.
 */
@Composable
internal fun SourceCredit(text: String, url: String?, modifier: Modifier = Modifier) {
    val handler = LocalUriHandler.current
    val link = url?.takeIf(::isSourceLink)
    Row(
        modifier
            .heightIn(min = if (link != null) 48.dp else 0.dp)
            .then(
                if (link != null) {
                    Modifier.clickable(onClickLabel = stringResource(R.string.credit_open), role = Role.Button) { runCatching { handler.openUri(link) } }
                } else {
                    Modifier
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = PanelType.Caption, color = PanelPalette.Secondary, modifier = Modifier.weight(1f, fill = false))
        if (link != null) {
            Spacer(Modifier.width(Space.S))
            Icon(CardoIcons.OpenInNew, contentDescription = null, tint = PanelPalette.Secondary, modifier = Modifier.size(16.dp))
        }
    }
}

/** True for an `https` address without user info on one of the sources' own hosts. */
internal fun isSourceLink(url: String): Boolean {
    val uri = runCatching { URI(url) }.getOrNull() ?: return false
    val host = uri.host?.lowercase() ?: return false
    return uri.scheme == "https" && uri.userInfo == null && SOURCE_HOSTS.any { host == it || host.endsWith(".$it") }
}

private val SOURCE_HOSTS = listOf("wikipedia.org", "wikidata.org", "open-meteo.com", "ecb.europa.eu", "geonames.org")
