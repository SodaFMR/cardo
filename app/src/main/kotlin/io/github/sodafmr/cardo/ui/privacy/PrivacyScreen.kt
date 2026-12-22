package io.github.sodafmr.cardo.ui.privacy

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.ui.components.ActionTile
import io.github.sodafmr.cardo.ui.components.CardShape
import io.github.sodafmr.cardo.ui.components.CardoScreen
import io.github.sodafmr.cardo.ui.components.ModeBadge
import io.github.sodafmr.cardo.ui.components.ScreenMargin
import io.github.sodafmr.cardo.ui.components.SectionHeader
import io.github.sodafmr.cardo.ui.components.SectionNote
import io.github.sodafmr.cardo.ui.components.TileGroup
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Space

internal object PrivacyTags {
    const val LOCAL = "privacy_local"
    const val NO_INTERNET = "privacy_no_internet"
    const val UNDECIDED = "privacy_undecided"
    const val CHANGE_MODE = "privacy_change_mode"
    fun mode(mode: NetMode) = "privacy_mode_${mode.name.lowercase()}"
    fun permission(permission: CardoPermission) = "privacy_permission_${permission.name.lowercase()}"
}

/**
 * What stays on the phone, what each mode sends and to whom, and every permission Cardo can ask for, why, and
 * whether it is granted right now. The mode in use is marked, and a tile leads to where it is changed. An app that
 * offers only [NetMode.OFFLINE] has no internet permission and says that instead of listing modes. Tapping a
 * permission that is not granted calls [onGrant] (the host requests it or opens the right system screen).
 *
 * Stateless: [permissionStatus] is the live state (a missing entry counts as not granted); update it when the user
 * comes back from the system screen.
 *
 * @param modes what this app can offer.
 * @param mode what the user chose to let out of the phone, null while undecided.
 */
@Composable
fun PrivacyScreen(
    modes: Set<NetMode>,
    mode: NetMode?,
    permissionStatus: Map<CardoPermission, Boolean>,
    onGrant: (CardoPermission) -> Unit,
    onChangeMode: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CardoScreen(stringResource(R.string.privacy_title), onBack, modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = ScreenMargin, end = ScreenMargin, top = Space.XS, bottom = Space.Page),
        ) {
            ModeBadge(modes, mode, Modifier.padding(start = Space.XS))
            SectionHeader(stringResource(R.string.privacy_local_title), icon = CardoIcons.Smartphone)
            Column(
                Modifier.fillMaxWidth().cardoTile(CardShape).testTag(PrivacyTags.LOCAL).padding(Space.XL),
                verticalArrangement = Arrangement.spacedBy(Space.L),
            ) {
                Fact(CardoIcons.Mic, stringResource(R.string.privacy_local_voice))
                Fact(CardoIcons.Fingerprint, stringResource(R.string.privacy_local_voiceprint))
                Fact(CardoIcons.History, stringResource(R.string.privacy_local_history))
            }
            SectionHeader(stringResource(R.string.privacy_sends_title), icon = CardoIcons.Public)
            if (modes.size <= 1) {
                Column(Modifier.fillMaxWidth().cardoTile(CardShape).testTag(PrivacyTags.NO_INTERNET).padding(Space.XL)) {
                    Fact(CardoIcons.WifiOff, stringResource(R.string.privacy_sends_none_app))
                }
            } else {
                if (mode == null) SectionNote(stringResource(R.string.privacy_sends_undecided), Modifier.testTag(PrivacyTags.UNDECIDED))
                Sends(modes, mode, onChangeMode)
            }
            SectionHeader(stringResource(R.string.privacy_permissions_title), icon = CardoIcons.Security)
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

/** One tile per mode this app offers, each with what it sends and to whom, and the way to change the mode. */
@Composable
private fun Sends(modes: Set<NetMode>, mode: NetMode?, onChangeMode: () -> Unit) {
    TileGroup {
        if (NetMode.OFFLINE in modes) {
            tile { shape ->
                ModeTile(NetMode.OFFLINE, stringResource(R.string.mode_offline), mode == NetMode.OFFLINE, shape) {
                    Sent(null, stringResource(R.string.mode_offline_body))
                    Sent(null, stringResource(R.string.privacy_offline_search))
                }
            }
        }
        if (NetMode.ONLINE_ANSWERS in modes) {
            tile { shape ->
                ModeTile(NetMode.ONLINE_ANSWERS, stringResource(R.string.mode_online), mode == NetMode.ONLINE_ANSWERS, shape) {
                    Sent(stringResource(R.string.privacy_online_weather_title), stringResource(R.string.privacy_online_weather))
                    Sent(stringResource(R.string.privacy_online_facts_title), stringResource(R.string.privacy_online_facts))
                    Sent(stringResource(R.string.privacy_online_rates_title), stringResource(R.string.privacy_online_rates))
                    Sent(null, stringResource(R.string.privacy_online_address))
                    Sent(null, stringResource(R.string.privacy_online_never))
                }
            }
        }
        if (NetMode.YOUR_AI in modes) {
            tile { shape ->
                ModeTile(NetMode.YOUR_AI, stringResource(R.string.mode_your_ai), mode == NetMode.YOUR_AI, shape) {
                    Sent(null, stringResource(R.string.privacy_your_ai))
                }
            }
        }
        tile { shape ->
            ActionTile(CardoIcons.Tune, stringResource(R.string.privacy_change_mode), null, shape, onChangeMode, Modifier.testTag(PrivacyTags.CHANGE_MODE))
        }
    }
}

/** A mode: its name, a mark when it is the one in use, and what it sends. */
@Composable
private fun ModeTile(mode: NetMode, name: String, chosen: Boolean, shape: Shape, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().cardoTile(shape).testTag(PrivacyTags.mode(mode)).padding(Space.XL),
        verticalArrangement = Arrangement.spacedBy(Space.M),
    ) {
        Row(Modifier.semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = CardoType.Subtitle, color = colors.onSurface, modifier = Modifier.weight(1f))
            if (chosen) {
                Spacer(Modifier.width(Space.S))
                Pill(stringResource(R.string.privacy_sends_chosen), CardoIcons.Check, colors.primaryContainer, colors.onPrimaryContainer)
            }
        }
        content()
    }
}

/** One thing a mode sends: what it is about in violet, when it has a name, and the sentence that says who gets what. */
@Composable
private fun Sent(title: String?, text: String) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        if (title != null) Text(title, style = CardoType.Label, color = colors.primary)
        Text(text, style = CardoType.Body, color = if (title != null) colors.onSurface else colors.onSurfaceVariant)
    }
}

@Composable
private fun Fact(icon: ImageVector, text: String) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(Space.L))
        Text(text, style = CardoType.Body, color = colors.onSurface, modifier = Modifier.weight(1f))
    }
}

/** A small label with a glyph: "Chosen", "Granted". The words carry the state; the colour only helps. */
@Composable
private fun Pill(text: String, icon: ImageVector?, fill: Color, content: Color) {
    Row(
        Modifier.clip(CircleShape).background(fill).padding(start = if (icon != null) Space.S else Space.M, end = Space.M, top = Space.XS, bottom = Space.XS),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(Space.XS))
        }
        Text(text, style = CardoType.Caption, color = content)
    }
}

/** One permission: glyph, name, why, and its state. A permission that is not granted is a button. */
@Composable
private fun PermissionTile(
    permission: CardoPermission,
    granted: Boolean,
    onGrant: (CardoPermission) -> Unit,
    shape: Shape,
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
            .padding(start = Space.L, end = Space.M, top = Space.L, bottom = Space.L),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(if (granted) colors.primaryContainer else colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                info.icon,
                contentDescription = null,
                tint = if (granted) colors.onPrimaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(Space.L))
        Column(Modifier.weight(1f)) {
            Text(stringResource(info.title), style = CardoType.BodyStrong, color = colors.onSurface)
            Spacer(Modifier.height(Space.Hair))
            Text(stringResource(info.why), style = CardoType.Small, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(Space.S))
            if (granted) {
                Pill(stringResource(R.string.privacy_granted), CardoIcons.Check, colors.primaryContainer, colors.onPrimaryContainer)
            } else {
                Pill(stringResource(R.string.privacy_not_granted), null, colors.surfaceVariant, colors.onSurfaceVariant)
            }
        }
        if (!granted) {
            Spacer(Modifier.width(Space.S))
            Icon(
                CardoIcons.ChevronForward,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = Space.S).size(24.dp),
            )
        }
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
        CardoPermission.CAR -> PermissionInfo(CardoIcons.DirectionsCar, R.string.permission_car, R.string.permission_car_why)
        CardoPermission.ONLINE -> PermissionInfo(CardoIcons.Public, R.string.permission_online, R.string.permission_online_why)
    }
