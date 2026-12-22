package io.github.sodafmr.cardo.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.ui.components.HeroFlower
import io.github.sodafmr.cardo.ui.components.HeroLayout
import io.github.sodafmr.cardo.ui.components.NoInternetBadge
import io.github.sodafmr.cardo.ui.components.TileGroup
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Space

/**
 * The first screen ever: the bloom and the two languages, each written in its own language, so there is nothing to
 * read in a language the user did not choose. English is chosen until they tap the other.
 */
@Composable
internal fun LanguageStep(lang: Lang, flowerFrame: ((FlowerState) -> FlowerFrame)?, onChoose: (Lang) -> Unit) {
    HeroLayout(hero = { side -> HeroFlower(FlowerState.Appear, level = { 0f }, flowerFrame?.invoke(FlowerState.Appear), side) }) {
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(Space.M)) {
            LanguageChoice(Lang.EN, R.string.language_en, "en", lang, onChoose)
            LanguageChoice(Lang.ES, R.string.language_es, "es", lang, onChoose)
        }
    }
}

@Composable
private fun LanguageChoice(option: Lang, name: Int, tag: String, chosen: Lang, onChoose: (Lang) -> Unit) {
    ChoiceTile(languageName(stringResource(name), tag), option == chosen, { onChoose(option) }, Modifier.testTag(OnboardingTags.language(tag)))
}

/** A language's own name, marked with its language so a screen reader pronounces it properly. */
internal fun languageName(name: String, tag: String): AnnotatedString =
    buildAnnotatedString { withStyle(SpanStyle(localeList = LocaleList(tag))) { append(name) } }

@Composable
internal fun WelcomeStep(flowerFrame: ((FlowerState) -> FlowerFrame)?) {
    HeroLayout(hero = { side -> HeroFlower(FlowerState.Appear, level = { 0f }, flowerFrame?.invoke(FlowerState.Appear), side) }) {
        StepTitle(stringResource(R.string.onboarding_welcome_title), CardoType.Headline)
        Spacer(Modifier.height(Space.M))
        StepBody(stringResource(R.string.onboarding_welcome_body))
        Spacer(Modifier.height(Space.XXL))
        Text(
            stringResource(R.string.onboarding_welcome_note),
            style = CardoType.Small,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** What Cardo does, as six things to say. The last row is an online answer only when this app can give one. */
@Composable
internal fun AbilitiesStep(online: Boolean) {
    StepPage {
        Spacer(Modifier.height(Space.L))
        StepTitle(stringResource(R.string.onboarding_abilities_title))
        Spacer(Modifier.height(Space.XXL))
        TileGroup {
            tile { Ability(CardoIcons.Call, R.string.ability_calls, R.string.ability_calls_example, it) }
            tile { Ability(CardoIcons.Alarm, R.string.ability_clock, R.string.ability_clock_example, it) }
            tile { Ability(CardoIcons.NotificationsActive, R.string.ability_reminders, R.string.ability_reminders_example, it) }
            tile { Ability(CardoIcons.CalendarMonth, R.string.ability_calendar, R.string.ability_calendar_example, it) }
            tile { Ability(CardoIcons.Smartphone, R.string.ability_phone, R.string.ability_phone_example, it) }
            if (online) {
                tile { Ability(CardoIcons.Public, R.string.ability_answers, R.string.ability_answers_example, it) }
            } else {
                tile { Ability(CardoIcons.Calculate, R.string.ability_sums, R.string.ability_sums_example, it) }
            }
        }
    }
}

@Composable
private fun Ability(icon: ImageVector, title: Int, example: Int, shape: Shape) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .cardoTile(shape)
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 72.dp)
            .padding(horizontal = Space.L, vertical = Space.M),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(Space.L))
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = CardoType.BodyStrong, color = colors.onSurface)
            Spacer(Modifier.height(Space.Hair))
            Text(stringResource(R.string.quoted, stringResource(example)), style = CardoType.Small, color = colors.onSurfaceVariant)
        }
    }
}

/**
 * What may leave the phone. An app that can go online offers its modes as exclusive choices, and the chosen one says
 * what it sends and to whom. The app without internet permission has nothing to choose and says why.
 */
@Composable
internal fun ModeStep(modes: Set<NetMode>, chosen: NetMode?, onChoose: (NetMode) -> Unit) {
    StepPage {
        if (modes.size <= 1) {
            Medallion(CardoIcons.CloudOff)
            Spacer(Modifier.height(Space.XXL))
            StepTitle(stringResource(R.string.onboarding_offline_title))
            Spacer(Modifier.height(Space.M))
            StepBody(stringResource(R.string.onboarding_offline_body))
            Spacer(Modifier.height(Space.XXL))
            NoInternetBadge()
        } else {
            Spacer(Modifier.height(Space.L))
            StepTitle(stringResource(R.string.onboarding_mode_title))
            Spacer(Modifier.height(Space.M))
            StepBody(stringResource(R.string.onboarding_mode_body))
            Spacer(Modifier.height(Space.XXL))
            ModeChoices(modes, chosen, onChoose)
        }
    }
}

/** The modes this app offers, in the order from nothing to most, as a radio group. */
@Composable
internal fun ModeChoices(modes: Set<NetMode>, chosen: NetMode?, onChoose: (NetMode) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(Space.M)) {
        NetMode.entries.filter { it in modes }.forEach { mode ->
            val text = mode.text
            ChoiceTile(
                AnnotatedString(stringResource(text.title)),
                selected = mode == chosen,
                onClick = { onChoose(mode) },
                modifier = Modifier.testTag(OnboardingTags.mode(mode)),
                body = stringResource(text.body),
                detail = stringResource(text.detail),
                icon = text.icon,
            )
        }
    }
}

internal class ModeText(val icon: ImageVector, val title: Int, val body: Int, val detail: Int)

internal val NetMode.text: ModeText
    get() = when (this) {
        NetMode.OFFLINE -> ModeText(CardoIcons.CloudOff, R.string.mode_offline, R.string.mode_offline_body, R.string.mode_offline_detail)
        NetMode.ONLINE_ANSWERS -> ModeText(CardoIcons.Public, R.string.mode_online, R.string.mode_online_body, R.string.mode_online_detail)
        NetMode.YOUR_AI -> ModeText(CardoIcons.Psychology, R.string.mode_your_ai, R.string.mode_your_ai_body, R.string.mode_your_ai_detail)
    }

@Composable
internal fun MicrophoneStep(granted: Boolean, asked: Boolean, onAllow: () -> Unit) {
    StepPage {
        Medallion(CardoIcons.Mic)
        Spacer(Modifier.height(Space.XXL))
        StepTitle(stringResource(R.string.onboarding_mic_title))
        Spacer(Modifier.height(Space.M))
        StepBody(stringResource(R.string.onboarding_mic_body))
        Spacer(Modifier.height(Space.Section))
        SetupCard(
            leading = { IconTile(CardoIcons.Mic) },
            title = stringResource(R.string.onboarding_mic_card),
            status = stringResource(
                when {
                    granted -> R.string.onboarding_mic_allowed
                    asked -> R.string.onboarding_mic_denied
                    else -> R.string.onboarding_mic_needed
                },
            ),
            done = granted,
            action = stringResource(R.string.onboarding_mic_allow),
            onAction = onAllow,
        )
    }
}

@Composable
internal fun AssistantStep(selected: Boolean, onOpen: () -> Unit) {
    StepPage {
        Medallion(CardoIcons.Assistant)
        Spacer(Modifier.height(Space.XXL))
        StepTitle(stringResource(R.string.onboarding_assistant_title))
        Spacer(Modifier.height(Space.M))
        StepBody(stringResource(R.string.onboarding_assistant_body))
        Spacer(Modifier.height(Space.Section))
        val path = stringResource(R.string.onboarding_assistant_path)
        SetupCard(
            header = {
                Text(
                    path,
                    style = CardoType.Label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { contentDescription = spokenPath(path) },
                )
            },
            leading = { AppIconTile() },
            title = stringResource(R.string.app_name),
            status = stringResource(if (selected) R.string.onboarding_assistant_selected else R.string.onboarding_assistant_choose),
            done = selected,
            action = stringResource(R.string.onboarding_assistant_open),
            onAction = onOpen,
        )
    }
}

/** The wake phrase, and the battery setting Android needs before Cardo can hear it with the screen off. */
@Composable
internal fun WakeStep(wakePhrase: String, unrestricted: Boolean, manufacturer: String, onOpen: () -> Unit) {
    StepPage {
        Medallion(CardoIcons.Hearing)
        Spacer(Modifier.height(Space.XXL))
        StepTitle(stringResource(R.string.onboarding_wake_title))
        Spacer(Modifier.height(Space.M))
        StepBody(stringResource(R.string.onboarding_wake_body, wakePhrase))
        Spacer(Modifier.height(Space.Section))
        SetupCard(
            leading = { IconTile(CardoIcons.BatteryChargingFull) },
            title = stringResource(R.string.onboarding_battery_card),
            status = stringResource(if (unrestricted) R.string.onboarding_battery_unrestricted else R.string.onboarding_battery_restricted),
            done = unrestricted,
            action = stringResource(R.string.onboarding_battery_open),
            onAction = onOpen,
        )
        Spacer(Modifier.height(Space.L))
        OemBatteryGuide(manufacturer)
    }
}

/** The optional permissions, one row each: what it is for and a button to allow it, or a check once it is. */
@Composable
internal fun PermissionsStep(granted: Map<CardoPermission, Boolean>, onGrant: (CardoPermission) -> Unit) {
    StepPage {
        Spacer(Modifier.height(Space.L))
        StepTitle(stringResource(R.string.onboarding_permissions_title))
        Spacer(Modifier.height(Space.M))
        StepBody(stringResource(R.string.onboarding_permissions_body))
        Spacer(Modifier.height(Space.XXL))
        TileGroup {
            SetupPermissions.forEach { permission ->
                tile { shape -> PermissionRow(permission, granted[permission] == true, shape) { onGrant(permission) } }
            }
        }
    }
}

@Composable
private fun PermissionRow(permission: CardoPermission, granted: Boolean, shape: Shape, onGrant: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val text = permission.setupText
    val title = stringResource(text.title)
    // With large text the button goes under the words, which then have the whole row to themselves.
    val stacked = LocalDensity.current.fontScale >= 1.5f
    val state: @Composable () -> Unit = {
        if (granted) {
            val allowed = stringResource(R.string.onboarding_permission_allowed)
            Box(Modifier.size(48.dp).semantics { contentDescription = allowed }, contentAlignment = Alignment.Center) {
                Icon(CardoIcons.CheckCircle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(24.dp))
            }
        } else {
            val description = stringResource(R.string.onboarding_permission_allow_description, title)
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onGrant)
                    .semantics { contentDescription = description }
                    .padding(vertical = Space.XS),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(R.string.onboarding_permission_allow),
                    style = CardoType.Label,
                    color = colors.onPrimaryContainer,
                    modifier = Modifier.clip(CircleShape).background(colors.primaryContainer).padding(horizontal = Space.L, vertical = Space.S),
                )
            }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .cardoTile(shape)
            .testTag("onboarding_permission_${permission.name.lowercase()}")
            .heightIn(min = 72.dp)
            .padding(start = Space.L, end = Space.M, top = Space.M, bottom = Space.M),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!stacked) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(text.icon, contentDescription = null, tint = colors.onPrimaryContainer, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(Space.L))
        }
        Column(Modifier.weight(1f)) {
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(title, style = CardoType.BodyStrong, color = colors.onSurface)
                Spacer(Modifier.height(Space.Hair))
                Text(stringResource(text.why), style = CardoType.Small, color = colors.onSurfaceVariant)
            }
            if (stacked) state()
        }
        if (!stacked) {
            Spacer(Modifier.width(Space.S))
            state()
        }
    }
}

private class PermissionText(val icon: ImageVector, val title: Int, val why: Int)

private val CardoPermission.setupText: PermissionText
    get() = when (this) {
        CardoPermission.CONTACTS -> PermissionText(CardoIcons.Contacts, R.string.permission_contacts, R.string.permission_contacts_why)
        CardoPermission.CALL_PHONE -> PermissionText(CardoIcons.Call, R.string.permission_call_phone, R.string.permission_call_phone_why)
        CardoPermission.CALENDAR -> PermissionText(CardoIcons.CalendarMonth, R.string.permission_calendar, R.string.permission_calendar_why)
        else -> PermissionText(CardoIcons.Notifications, R.string.permission_notifications, R.string.permission_notifications_why)
    }

/** Setup is over: the bloom, and the first thing to say. Without the microphone it says how to reach Cardo instead. */
@Composable
internal fun DoneStep(wakePhrase: String, micGranted: Boolean, flowerFrame: ((FlowerState) -> FlowerFrame)?) {
    HeroLayout(hero = { side -> HeroFlower(FlowerState.Success, level = { 0f }, flowerFrame?.invoke(FlowerState.Success), side) }) {
        StepTitle(stringResource(R.string.onboarding_done_title), CardoType.Headline)
        Spacer(Modifier.height(Space.M))
        // Without the microphone the first request is typed, so it has no wake phrase.
        StepBody(stringResource(if (micGranted) R.string.onboarding_done_body else R.string.onboarding_done_no_mic))
        Spacer(Modifier.height(Space.M))
        Text(
            stringResource(R.string.quoted, if (micGranted) stringResource(R.string.onboarding_done_example, wakePhrase) else stringResource(R.string.onboarding_done_typed)),
            style = CardoType.Subtitle.copy(lineBreak = LineBreak.Heading),
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
