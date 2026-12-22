package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Space

/**
 * What may leave the phone, as a pill: Home, Settings and Privacy show the same one. An app that offers only
 * [NetMode.OFFLINE] has no internet permission and says so. One that can go online names the chosen mode; until the
 * user has chosen, nothing leaves, so it reads "Offline". The glyph tells the two apart as well as the words.
 *
 * @param onClick makes the badge a raised button (Home opens what Cardo sends from it), 48 dp to the touch, and TalkBack
 *   hears [onClickLabel] as the action. Without it the badge lies flat.
 */
@Composable
fun ModeBadge(modes: Set<NetMode>, mode: NetMode?, modifier: Modifier = Modifier, onClickLabel: String? = null, onClick: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val online = modes.size > 1 && mode != null && mode != NetMode.OFFLINE
    val label = when {
        modes.size <= 1 -> R.string.badge_no_internet
        mode == NetMode.ONLINE_ANSWERS -> R.string.badge_online
        mode == NetMode.YOUR_AI -> R.string.badge_your_ai
        else -> R.string.badge_offline
    }
    val content = colors.onSurface
    Row(
        modifier
            .semantics(mergeDescendants = true) {}
            .then(if (onClick != null) Modifier.minimumInteractiveComponentSize() else Modifier)
            .then(
                if (onClick != null) Modifier.reliefButton(CircleShape, onClick, onClickLabel = onClickLabel)
                else Modifier.cardoTile(CircleShape),
            )
            .heightIn(min = 40.dp)
            .padding(start = Space.L, end = Space.L, top = Space.S, bottom = Space.S),
        horizontalArrangement = Arrangement.spacedBy(Space.S),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (online) CardoIcons.Public else CardoIcons.WifiOff, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Text(stringResource(label), style = CardoType.Label, color = content)
    }
}

/** The badge of an app without internet permission. */
@Composable
fun NoInternetBadge(modifier: Modifier = Modifier) = ModeBadge(setOf(NetMode.OFFLINE), NetMode.OFFLINE, modifier)
