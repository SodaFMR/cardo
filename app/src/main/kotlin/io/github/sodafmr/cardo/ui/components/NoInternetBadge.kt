package io.github.sodafmr.cardo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.ui.icons.CardoIcons

/**
 * Cardo's privacy promise as a badge: "No internet permission", on a Bract Sage pill. The app really has no INTERNET
 * permission (a build check enforces it), so this is a statement of fact, not a setting. Onboarding, Home and the
 * privacy settings show the same badge. Follows the app theme (sage container in light and dark).
 *
 * @param onClick makes the badge a button (Home opens the privacy settings from it): the pill stays 36 dp tall, its
 *   touch target grows to 48 dp, and TalkBack hears [onClickLabel] as the action.
 */
@Composable
fun NoInternetBadge(modifier: Modifier = Modifier, onClickLabel: String? = null, onClick: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .then(if (onClick != null) Modifier.minimumInteractiveComponentSize() else Modifier)
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 36.dp)
            .clip(CircleShape)
            .background(colors.tertiaryContainer)
            .then(if (onClick != null) Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick) else Modifier)
            .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(CardoIcons.WifiOff, contentDescription = null, tint = colors.onTertiaryContainer, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.no_internet_badge), style = MaterialTheme.typography.labelLarge, color = colors.onTertiaryContainer)
    }
}
