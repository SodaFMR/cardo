package io.github.sodafmr.cardo.ui.privacy

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.ui.components.CardShape
import io.github.sodafmr.cardo.ui.components.CardoScreen
import io.github.sodafmr.cardo.ui.components.NoInternetBadge
import io.github.sodafmr.cardo.ui.components.ScreenMargin
import io.github.sodafmr.cardo.ui.components.SectionHeader
import io.github.sodafmr.cardo.ui.components.SectionNote
import io.github.sodafmr.cardo.ui.components.TileGroup
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.icons.CardoIcons

internal object PrivacyTags {
    const val PROMISE = "privacy_promise"
    fun permission(permission: CardoPermission) = "privacy_permission_${permission.name.lowercase()}"
}

/**
 * Cardo's privacy promise in plain words, then every permission it can ask for, why, and whether it is granted right
 * now. Tapping one that is not granted calls [onGrant] (the host requests it or opens the right system screen).
 *
 * Stateless: [permissionStatus] is the live state (a missing entry counts as not granted); update it when the user
 * comes back from the system screen.
 */
@Composable
fun PrivacyScreen(
    permissionStatus: Map<CardoPermission, Boolean>,
    onGrant: (CardoPermission) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CardoScreen(stringResource(R.string.privacy_title), onBack, modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = ScreenMargin, end = ScreenMargin, top = 4.dp, bottom = 40.dp),
        ) {
            Promise()
            SectionHeader(stringResource(R.string.privacy_permissions_title))
            SectionNote(stringResource(R.string.privacy_permissions_body))
            TileGroup {
                CardoPermission.entries.filter { it != CardoPermission.ONLINE }.forEach { permission ->
                    tile { shape ->
                        PermissionTile(permission, permissionStatus[permission] == true, onGrant, shape)
                    }
                }
            }
        }
    }
}

/** The badge, a one-line headline and three facts, each with its glyph. */
@Composable
private fun Promise() {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().cardoTile(CardShape).testTag(PrivacyTags.PROMISE).padding(20.dp),
    ) {
        NoInternetBadge()
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.privacy_promise_title),
            style = MaterialTheme.typography.headlineSmall.copy(lineBreak = LineBreak.Heading),
            color = colors.onSurface,
        )
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Fact(CardoIcons.WifiOff, stringResource(R.string.privacy_promise_internet))
            Fact(CardoIcons.Lock, stringResource(R.string.privacy_promise_local))
            Fact(CardoIcons.History, stringResource(R.string.privacy_promise_history))
        }
    }
}

@Composable
private fun Fact(icon: ImageVector, text: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(colors.tertiaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.onTertiaryContainer, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface, modifier = Modifier.weight(1f).padding(top = 6.dp))
    }
}

/** One permission: glyph, name, why, and its state. A permission that is not granted is a button. */
@Composable
private fun PermissionTile(
    permission: CardoPermission,
    granted: Boolean,
    onGrant: (CardoPermission) -> Unit,
    shape: androidx.compose.ui.graphics.Shape,
) {
    val colors = MaterialTheme.colorScheme
    val info = permission.info
    val allow = stringResource(R.string.privacy_grant_action)
    Row(
        Modifier
            .fillMaxWidth()
            .cardoTile(shape)
            .then(if (granted) Modifier else Modifier.clickable(onClickLabel = allow, role = Role.Button) { onGrant(permission) })
            .semantics(mergeDescendants = true) {}
            .testTag(PrivacyTags.permission(permission))
            .heightIn(min = 72.dp)
            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(if (granted) colors.tertiaryContainer else colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                info.icon,
                contentDescription = null,
                tint = if (granted) colors.onTertiaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(info.title), style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(stringResource(info.why), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            StatusPill(granted)
        }
        if (!granted) {
            Spacer(Modifier.width(8.dp))
            Icon(
                CardoIcons.ChevronForward,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp).size(24.dp),
            )
        }
    }
}

/** "Granted" on sage with a check, or "Not granted" on a neutral pill: the words carry the state, colour only helps. */
@Composable
private fun StatusPill(granted: Boolean) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (granted) colors.tertiaryContainer else colors.surfaceVariant)
            .padding(start = if (granted) 8.dp else 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (granted) colors.onTertiaryContainer else colors.onSurfaceVariant
        if (granted) {
            Icon(CardoIcons.Check, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            stringResource(if (granted) R.string.privacy_granted else R.string.privacy_not_granted),
            style = MaterialTheme.typography.labelMedium,
            color = tint,
        )
    }
}

private class PermissionInfo(val icon: ImageVector, val title: Int, val why: Int)

private val CardoPermission.info: PermissionInfo
    get() = when (this) {
        CardoPermission.MICROPHONE -> PermissionInfo(CardoIcons.Mic, R.string.permission_microphone, R.string.permission_microphone_why)
        CardoPermission.CONTACTS -> PermissionInfo(CardoIcons.Contacts, R.string.permission_contacts, R.string.permission_contacts_why)
        CardoPermission.CALL_PHONE -> PermissionInfo(CardoIcons.Call, R.string.permission_call_phone, R.string.permission_call_phone_why)
        CardoPermission.CALL_LOG -> PermissionInfo(CardoIcons.CallMissed, R.string.permission_call_log, R.string.permission_call_log_why)
        CardoPermission.SMS -> PermissionInfo(CardoIcons.Sms, R.string.permission_sms, R.string.permission_sms_why)
        CardoPermission.CALENDAR -> PermissionInfo(CardoIcons.CalendarMonth, R.string.permission_calendar, R.string.permission_calendar_why)
        CardoPermission.NOTIFICATIONS_POST -> PermissionInfo(CardoIcons.Notifications, R.string.permission_notifications, R.string.permission_notifications_why)
        CardoPermission.NOTIFICATION_ACCESS -> PermissionInfo(CardoIcons.ChatBubble, R.string.permission_notification_access, R.string.permission_notification_access_why)
        CardoPermission.DND_ACCESS -> PermissionInfo(CardoIcons.DoNotDisturbOn, R.string.permission_dnd, R.string.permission_dnd_why)
        CardoPermission.WRITE_SETTINGS -> PermissionInfo(CardoIcons.Settings, R.string.permission_write_settings, R.string.permission_write_settings_why)
        CardoPermission.EXACT_ALARMS -> PermissionInfo(CardoIcons.Alarm, R.string.permission_exact_alarms, R.string.permission_exact_alarms_why)
        CardoPermission.ANSWER_CALLS -> PermissionInfo(CardoIcons.PhoneInTalk, R.string.permission_answer_calls, R.string.permission_answer_calls_why)
        CardoPermission.FULL_SCREEN_ALARMS -> PermissionInfo(CardoIcons.NotificationsActive, R.string.permission_full_screen, R.string.permission_full_screen_why)
        CardoPermission.ONLINE -> PermissionInfo(CardoIcons.Public, R.string.permission_online, R.string.permission_online_why)
    }
