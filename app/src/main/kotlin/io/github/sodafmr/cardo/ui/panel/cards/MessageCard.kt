package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space
import io.github.sodafmr.cardo.ui.theme.Corners

/** Lines of the message shown before "Show more". */
internal const val MESSAGE_PREVIEW_LINES = 6

/**
 * The message about to be sent, as the recipient will see it: the app, "To Ana García" and an outgoing bubble. Long
 * bodies are clamped to [MESSAGE_PREVIEW_LINES] lines with a "Show more" affordance; Send and Cancel are the panel's
 * action buttons, pinned below the scrolling content.
 */
@Composable
fun MessageCard(card: Card.Message, modifier: Modifier = Modifier) {
    val formats = rememberPanelFormats()
    var expanded by rememberSaveable(card) { mutableStateOf(false) }
    var clamped by rememberSaveable(card) { mutableStateOf(false) }
    val reduced = LocalReducedMotion.current
    PanelCard(modifier) {
        CardHeader(CardoIcons.ChatBubble, formats.appName(card.app))
        Text(
            stringResource(R.string.card_message_to, card.recipient),
            style = PanelType.TitleSmall,
            color = PanelPalette.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Text(
                card.body,
                style = PanelType.Body,
                color = PanelPalette.OnPrimary,
                maxLines = if (expanded) Int.MAX_VALUE else MESSAGE_PREVIEW_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) clamped = it.hasVisualOverflow },
                modifier = Modifier
                    .padding(start = Space.Section)
                    .clip(BubbleShape)
                    .background(PanelPalette.PrimaryGradient)
                    .then(if (reduced) Modifier else Modifier.animateContentSize(spring(stiffness = Spring.StiffnessMediumLow, visibilityThreshold = IntSize.VisibilityThreshold)))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        if (clamped || expanded) {
            val label = stringResource(if (expanded) R.string.card_show_less else R.string.card_show_more)
            val description = stringResource(if (expanded) R.string.card_show_less_description else R.string.card_show_more_description)
            Text(
                label,
                style = PanelType.Label,
                color = PanelPalette.Accent,
                modifier = Modifier
                    .align(Alignment.End)
                    .clip(RoundedCornerShape(Corners.Small))
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics { contentDescription = description }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = Space.M, vertical = Space.M),
            )
        }
    }
}

/** An outgoing bubble: round everywhere but the corner pointing at the sender. */
private val BubbleShape = RoundedCornerShape(topStart = Corners.Small, topEnd = Corners.Small, bottomEnd = Corners.Tight / 2, bottomStart = Corners.Small)
