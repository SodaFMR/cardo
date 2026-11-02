package io.github.sodafmr.cardo.ui.settings

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.settings.LanguageMode
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.settings.LockGroup
import io.github.sodafmr.cardo.settings.LockRule
import io.github.sodafmr.cardo.settings.SensitivityPref
import io.github.sodafmr.cardo.settings.VoiceFeedback
import io.github.sodafmr.cardo.ui.components.ActionTile
import io.github.sodafmr.cardo.ui.components.CardoScreen
import io.github.sodafmr.cardo.ui.components.NoInternetBadge
import io.github.sodafmr.cardo.ui.components.ScreenMargin
import io.github.sodafmr.cardo.ui.components.SectionHeader
import io.github.sodafmr.cardo.ui.components.SectionNote
import io.github.sodafmr.cardo.ui.components.TileGroup
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import java.util.Locale

/** A voice the phone's speech engine offers: [id] is what is stored in [CardoPrefs], [label] what the user reads. */
data class VoiceOption(val id: String, val label: String)

/** A writable calendar on the phone: [id] is the calendar's database id, [label] its display name. */
data class CalendarOption(val id: Long, val label: String)

/** Routes [SettingsScreen] asks its host to open through `onOpen`. */
object SettingsRoutes {
    const val ABOUT = "about"
    const val LICENSES = "licenses"
    const val PRIVACY = "privacy"
}

internal object SettingsTags {
    const val LISTENING_MODE = "settings_listening_mode"
    const val SENSITIVITY = "settings_sensitivity"
    const val TEST_WAKE = "settings_test_wake"
    const val LANGUAGE_AUTO = "settings_language_auto"
    const val SPEECH_RATE = "settings_speech_rate"
    const val FEEDBACK = "settings_feedback"
    const val READ_MESSAGES = "settings_read_messages"
    const val CALENDAR = "settings_calendar"
    const val EARCONS = "settings_earcons"
    const val HAPTICS = "settings_haptics"
    const val PRIVACY_DETAILS = "settings_privacy_details"
    const val HISTORY = "settings_history"
    const val LOW_BATTERY = "settings_low_battery"
    const val CLEAR_DATA = "settings_clear_data"
    const val ABOUT = "settings_about"
    const val LICENSES = "settings_licenses"
    const val SCROLLER = "settings_scroller"
}

private const val DIALOG_MODE = "mode"
private const val DIALOG_VOICE_EN = "voice_en"
private const val DIALOG_VOICE_ES = "voice_es"
private const val DIALOG_CALENDAR = "calendar"
private const val DIALOG_CLEAR = "clear"

/** Speaking speed: 0.5× to 1.5× in steps of 0.1. */
private const val RATE_MIN = 0.5f
private const val RATE_MAX = 1.5f
private const val RATE_STEPS = 9

/**
 * Everything Cardo can be told, in nine sections: Wake word, Language, Voice, Lock screen, Messages, Calendar, Sounds
 * and haptics, Privacy and About. Stateless: [prefs] says what is chosen and every change goes to [onUpdate] as a
 * function of the current settings (`onUpdate { it.copy(haptics = false) }`), so two quick changes never overwrite
 * each other. Host it inside [io.github.sodafmr.cardo.ui.theme.CardoTheme]; it follows light/dark and scrolls as a
 * whole, so nothing clips at 200% text.
 *
 * Choices of up to three short options (sensitivity, language, spoken answers, lock rules) are segmented controls;
 * longer or growing lists (listening mode, voices, calendars) open a dialog of radio rows.
 *
 * @param voices the speech voices on the phone per language code (`"en"`, `"es"`); a language without voices has no row.
 * @param calendars writable calendars to add events to.
 * @param permissionStatus live grant state; this screen reads `NOTIFICATION_ACCESS` and `CALENDAR`.
 * @param onTestWake opens the wake-word test.
 * @param onGrant asks the host to request or open the settings for a permission.
 * @param onClearData the user confirmed "Clear Cardo's data".
 * @param onOpen opens another screen by route: [SettingsRoutes.ABOUT], [SettingsRoutes.LICENSES], [SettingsRoutes.PRIVACY].
 */
@Composable
fun SettingsScreen(
    prefs: CardoPrefs,
    voices: Map<String, List<VoiceOption>>,
    calendars: List<CalendarOption>,
    permissionStatus: Map<CardoPermission, Boolean>,
    onUpdate: ((CardoPrefs) -> CardoPrefs) -> Unit,
    onTestWake: () -> Unit,
    onGrant: (CardoPermission) -> Unit,
    onClearData: () -> Unit,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    CardoScreen(stringResource(R.string.settings_title), onBack, modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .testTag(SettingsTags.SCROLLER)
                .verticalScroll(rememberScrollState())
                .padding(start = ScreenMargin, end = ScreenMargin, bottom = 40.dp),
        ) {
            WakeWordSection(prefs, onUpdate, onTestWake, onShowModes = { dialog = DIALOG_MODE })
            LanguageSection(prefs, onUpdate)
            VoiceSection(prefs, voices, onUpdate, onShowVoices = { dialog = if (it == "en") DIALOG_VOICE_EN else DIALOG_VOICE_ES })
            LockScreenSection(prefs, onUpdate)
            MessagesSection(prefs, permissionStatus[CardoPermission.NOTIFICATION_ACCESS] == true, onUpdate, onGrant)
            CalendarSection(prefs, calendars, permissionStatus[CardoPermission.CALENDAR] == true, onGrant, onShowCalendars = { dialog = DIALOG_CALENDAR })
            SoundsSection(prefs, onUpdate)
            PrivacySection(prefs, onUpdate, onOpen, onClear = { dialog = DIALOG_CLEAR })
            AboutSection(onOpen)
        }
    }
    SettingsDialogs(dialog, prefs, voices, calendars, onUpdate, onClearData) { dialog = null }
}

// --- sections ---------------------------------------------------------------------------------------

@Composable
private fun WakeWordSection(
    prefs: CardoPrefs,
    onUpdate: ((CardoPrefs) -> CardoPrefs) -> Unit,
    onTestWake: () -> Unit,
    onShowModes: () -> Unit,
) {
    SectionHeader(stringResource(R.string.settings_wake_title), icon = CardoIcons.Hearing)
    TileGroup {
        tile { shape ->
            ValueTile(
                stringResource(R.string.settings_listening_mode),
                stringResource(prefs.listeningMode.labelRes),
                shape,
                onShowModes,
                Modifier.testTag(SettingsTags.LISTENING_MODE),
            )
        }
        tile { shape ->
            SegmentedTile(
                stringResource(R.string.settings_sensitivity),
                stringResource(R.string.settings_sensitivity_body),
                SensitivityPref.entries.map { it to stringResource(it.labelRes) },
                prefs.sensitivity,
                { value -> onUpdate { it.copy(sensitivity = value) } },
                shape,
                Modifier.testTag(SettingsTags.SENSITIVITY),
            )
        }
        tile { shape ->
            ActionTile(
                CardoIcons.Mic,
                stringResource(R.string.settings_test_wake),
                stringResource(R.string.settings_test_wake_body),
                shape,
                onTestWake,
                Modifier.testTag(SettingsTags.TEST_WAKE),
            )
        }
    }
}

@Composable
private fun LanguageSection(prefs: CardoPrefs, onUpdate: ((CardoPrefs) -> CardoPrefs) -> Unit) {
    SectionHeader(stringResource(R.string.settings_language_title), icon = CardoIcons.Translate)
    val auto = prefs.languageMode == LanguageMode.AUTO
    TileGroup {
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_language_auto),
                stringResource(R.string.settings_language_auto_body),
                auto,
                { on -> onUpdate { it.copy(languageMode = if (on) LanguageMode.AUTO else LanguageMode.FIXED) } },
                shape,
                Modifier.testTag(SettingsTags.LANGUAGE_AUTO),
            )
        }
        tile { shape ->
            SegmentedTile(
                stringResource(R.string.settings_language_primary),
                stringResource(if (auto) R.string.settings_language_primary_auto_body else R.string.settings_language_primary_fixed_body),
                listOf(
                    Lang.EN to stringResource(R.string.settings_language_en),
                    Lang.ES to stringResource(R.string.settings_language_es),
                ),
                prefs.primaryLang,
                { value -> onUpdate { it.copy(primaryLang = value) } },
                shape,
            )
        }
    }
}

@Composable
private fun VoiceSection(
    prefs: CardoPrefs,
    voices: Map<String, List<VoiceOption>>,
    onUpdate: ((CardoPrefs) -> CardoPrefs) -> Unit,
    onShowVoices: (String) -> Unit,
) {
    SectionHeader(stringResource(R.string.settings_voice_title), icon = CardoIcons.RecordVoiceOver)
    val locale = LocalConfiguration.current.locales[0]
    TileGroup {
        for ((code, chosen, title) in listOf(
            Triple("en", prefs.voiceEn, R.string.settings_voice_en),
            Triple("es", prefs.voiceEs, R.string.settings_voice_es),
        )) {
            val available = voices[code].orEmpty()
            if (available.isEmpty()) continue
            tile { shape ->
                ValueTile(
                    stringResource(title),
                    available.firstOrNull { it.id == chosen }?.label ?: stringResource(R.string.settings_voice_default),
                    shape,
                    { onShowVoices(code) },
                    Modifier.testTag("settings_voice_$code"),
                )
            }
        }
        tile { shape ->
            SliderTile(
                title = stringResource(R.string.settings_speech_rate),
                valueLabel = stringResource(R.string.settings_speech_rate_value, rateText(prefs.speechRate, locale)),
                value = prefs.speechRate.coerceIn(RATE_MIN, RATE_MAX),
                range = RATE_MIN..RATE_MAX,
                steps = RATE_STEPS,
                startLabel = stringResource(R.string.settings_speech_slower),
                endLabel = stringResource(R.string.settings_speech_faster),
                onChangeFinished = { value -> onUpdate { it.copy(speechRate = value) } },
                shape = shape,
                tag = SettingsTags.SPEECH_RATE,
            )
        }
        tile { shape ->
            SegmentedTile(
                stringResource(R.string.settings_feedback),
                stringResource(R.string.settings_feedback_body),
                VoiceFeedback.entries.map { it to stringResource(it.labelRes) },
                prefs.voiceFeedback,
                { value -> onUpdate { it.copy(voiceFeedback = value) } },
                shape,
                Modifier.testTag(SettingsTags.FEEDBACK),
            )
        }
    }
}

private fun rateText(rate: Float, locale: Locale): String = String.format(locale, "%.1f", rate)

@Composable
private fun LockScreenSection(prefs: CardoPrefs, onUpdate: ((CardoPrefs) -> CardoPrefs) -> Unit) {
    SectionHeader(stringResource(R.string.settings_lock_title), icon = CardoIcons.Lock)
    SectionNote(stringResource(R.string.settings_lock_body))
    TileGroup {
        LockGroup.entries.forEach { group ->
            tile { shape ->
                SegmentedTile(
                    stringResource(group.labelRes),
                    null,
                    LockRule.entries.map { it to stringResource(it.labelRes) },
                    prefs.lockRules[group] ?: LockRule.UNLOCK,
                    { value -> onUpdate { it.copy(lockRules = it.lockRules + (group to value)) } },
                    shape,
                    Modifier.testTag("settings_lock_${group.name.lowercase()}"),
                )
            }
        }
    }
}

@Composable
private fun MessagesSection(
    prefs: CardoPrefs,
    accessGranted: Boolean,
    onUpdate: ((CardoPrefs) -> CardoPrefs) -> Unit,
    onGrant: (CardoPermission) -> Unit,
) {
    SectionHeader(stringResource(R.string.settings_messages_title), icon = CardoIcons.ChatBubble)
    TileGroup {
        tile { shape ->
            AccessTile(
                stringResource(R.string.settings_notification_access),
                stringResource(R.string.settings_notification_access_body),
                accessGranted,
                { onGrant(CardoPermission.NOTIFICATION_ACCESS) },
                shape,
                Modifier.testTag("settings_notification_access"),
            )
        }
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_read_messages),
                stringResource(if (accessGranted) R.string.settings_read_messages_body else R.string.settings_read_messages_needs_access),
                prefs.readMessages && accessGranted,
                { on -> onUpdate { it.copy(readMessages = on) } },
                shape,
                Modifier.testTag(SettingsTags.READ_MESSAGES),
                enabled = accessGranted,
            )
        }
    }
}

@Composable
private fun CalendarSection(
    prefs: CardoPrefs,
    calendars: List<CalendarOption>,
    accessGranted: Boolean,
    onGrant: (CardoPermission) -> Unit,
    onShowCalendars: () -> Unit,
) {
    SectionHeader(stringResource(R.string.settings_calendar_title), icon = CardoIcons.CalendarMonth)
    TileGroup {
        tile { shape ->
            when {
                !accessGranted -> AccessTile(
                    stringResource(R.string.settings_calendar_access),
                    stringResource(R.string.settings_calendar_access_body),
                    granted = false,
                    onAllow = { onGrant(CardoPermission.CALENDAR) },
                    shape = shape,
                    modifier = Modifier.testTag("settings_calendar_access"),
                )
                calendars.isEmpty() -> ValueTile(
                    stringResource(R.string.settings_calendar_target),
                    stringResource(R.string.settings_calendar_none),
                    shape,
                    onClick = {},
                    modifier = Modifier.testTag(SettingsTags.CALENDAR),
                    enabled = false,
                )
                else -> ValueTile(
                    stringResource(R.string.settings_calendar_target),
                    calendars.firstOrNull { it.id == prefs.calendarId }?.label ?: stringResource(R.string.settings_calendar_choose),
                    shape,
                    onShowCalendars,
                    Modifier.testTag(SettingsTags.CALENDAR),
                )
            }
        }
    }
}

@Composable
private fun SoundsSection(prefs: CardoPrefs, onUpdate: ((CardoPrefs) -> CardoPrefs) -> Unit) {
    SectionHeader(stringResource(R.string.settings_sounds_title), icon = CardoIcons.GraphicEq)
    TileGroup {
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_earcons),
                stringResource(R.string.settings_earcons_body),
                prefs.earcons,
                { on -> onUpdate { it.copy(earcons = on) } },
                shape,
                Modifier.testTag(SettingsTags.EARCONS),
            )
        }
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_haptics),
                stringResource(R.string.settings_haptics_body),
                prefs.haptics,
                { on -> onUpdate { it.copy(haptics = on) } },
                shape,
                Modifier.testTag(SettingsTags.HAPTICS),
            )
        }
    }
}

@Composable
private fun PrivacySection(
    prefs: CardoPrefs,
    onUpdate: ((CardoPrefs) -> CardoPrefs) -> Unit,
    onOpen: (String) -> Unit,
    onClear: () -> Unit,
) {
    SectionHeader(stringResource(R.string.settings_privacy_title), icon = CardoIcons.VerifiedUser)
    TileGroup {
        tile { shape -> PrivacyPromiseTile(shape) { onOpen(SettingsRoutes.PRIVACY) } }
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_history),
                stringResource(R.string.settings_history_body),
                prefs.historyEnabled,
                { on -> onUpdate { it.copy(historyEnabled = on) } },
                shape,
                Modifier.testTag(SettingsTags.HISTORY),
            )
        }
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_low_battery),
                stringResource(R.string.settings_low_battery_body),
                prefs.lowBatteryPause,
                { on -> onUpdate { it.copy(lowBatteryPause = on) } },
                shape,
                Modifier.testTag(SettingsTags.LOW_BATTERY),
            )
        }
        tile { shape ->
            ActionTile(
                CardoIcons.DeleteForever,
                stringResource(R.string.settings_clear_data),
                stringResource(R.string.settings_clear_data_body),
                shape,
                onClear,
                Modifier.testTag(SettingsTags.CLEAR_DATA),
                destructive = true,
                trailing = null,
            )
        }
    }
}

/** The no-internet badge with the promise under it; opens the list of everything Cardo can access. */
@Composable
private fun PrivacyPromiseTile(shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val details = stringResource(R.string.settings_privacy_details)
    Row(
        Modifier
            .fillMaxWidth()
            .cardoTile(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .testTag(SettingsTags.PRIVACY_DETAILS)
            .heightIn(min = 72.dp)
            .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            NoInternetBadge()
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.settings_privacy_promise), style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(details, style = MaterialTheme.typography.bodyMedium, color = colors.primary)
        }
        Spacer(Modifier.width(8.dp))
        Icon(CardoIcons.ChevronForward, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun AboutSection(onOpen: (String) -> Unit) {
    SectionHeader(stringResource(R.string.settings_about_title), icon = CardoIcons.Info)
    TileGroup {
        tile { shape ->
            ActionTile(
                CardoIcons.Info,
                stringResource(R.string.settings_about_cardo),
                stringResource(R.string.settings_about_cardo_body),
                shape,
                { onOpen(SettingsRoutes.ABOUT) },
                Modifier.testTag(SettingsTags.ABOUT),
            )
        }
        tile { shape ->
            ActionTile(
                CardoIcons.Description,
                stringResource(R.string.settings_licenses),
                stringResource(R.string.settings_licenses_body),
                shape,
                { onOpen(SettingsRoutes.LICENSES) },
                Modifier.testTag(SettingsTags.LICENSES),
            )
        }
    }
}

// --- dialogs ----------------------------------------------------------------------------------------

@Composable
private fun SettingsDialogs(
    dialog: String?,
    prefs: CardoPrefs,
    voices: Map<String, List<VoiceOption>>,
    calendars: List<CalendarOption>,
    onUpdate: ((CardoPrefs) -> CardoPrefs) -> Unit,
    onClearData: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (dialog) {
        DIALOG_MODE -> OptionDialog(
            stringResource(R.string.settings_listening_mode),
            ListeningMode.entries.map { DialogOption(it, stringResource(it.labelRes), it.bodyRes?.let { res -> stringResource(res) }) },
            prefs.listeningMode,
            { value -> onUpdate { it.copy(listeningMode = value) }; onDismiss() },
            onDismiss,
        )
        DIALOG_VOICE_EN, DIALOG_VOICE_ES -> {
            val english = dialog == DIALOG_VOICE_EN
            OptionDialog(
                stringResource(if (english) R.string.settings_voice_en else R.string.settings_voice_es),
                listOf(DialogOption<String?>(null, stringResource(R.string.settings_voice_default))) +
                    voices[if (english) "en" else "es"].orEmpty().map { DialogOption<String?>(it.id, it.label) },
                if (english) prefs.voiceEn else prefs.voiceEs,
                { value -> onUpdate { if (english) it.copy(voiceEn = value) else it.copy(voiceEs = value) }; onDismiss() },
                onDismiss,
            )
        }
        DIALOG_CALENDAR -> OptionDialog(
            stringResource(R.string.settings_calendar_target),
            calendars.map { DialogOption<Long?>(it.id, it.label) },
            prefs.calendarId,
            { value -> onUpdate { it.copy(calendarId = value) }; onDismiss() },
            onDismiss,
        )
        DIALOG_CLEAR -> ConfirmDialog(
            stringResource(R.string.settings_clear_dialog_title),
            stringResource(R.string.settings_clear_dialog_body),
            stringResource(R.string.settings_clear_dialog_confirm),
            onConfirm = { onClearData(); onDismiss() },
            onDismiss = onDismiss,
        )
    }
}

// --- labels -----------------------------------------------------------------------------------------

private val ListeningMode.labelRes: Int
    get() = when (this) {
        ListeningMode.ALWAYS -> R.string.settings_mode_always
        ListeningMode.SCREEN_ON_OR_CHARGING -> R.string.settings_mode_screen_on_or_charging
        ListeningMode.CHARGING_ONLY -> R.string.settings_mode_charging_only
        ListeningMode.OFF -> R.string.settings_mode_off
    }

private val ListeningMode.bodyRes: Int?
    get() = when (this) {
        ListeningMode.ALWAYS -> R.string.home_listening_always
        ListeningMode.SCREEN_ON_OR_CHARGING -> R.string.home_listening_screen_on_or_charging
        ListeningMode.CHARGING_ONLY -> R.string.home_listening_charging_only
        ListeningMode.OFF -> R.string.settings_mode_off_body
    }

private val SensitivityPref.labelRes: Int
    get() = when (this) {
        SensitivityPref.LOW -> R.string.settings_sensitivity_low
        SensitivityPref.NORMAL -> R.string.settings_sensitivity_normal
        SensitivityPref.HIGH -> R.string.settings_sensitivity_high
    }

private val VoiceFeedback.labelRes: Int
    get() = when (this) {
        VoiceFeedback.AUTOMATIC -> R.string.settings_feedback_automatic
        VoiceFeedback.ALWAYS -> R.string.settings_feedback_always
        VoiceFeedback.NEVER -> R.string.settings_feedback_never
    }

private val LockRule.labelRes: Int
    get() = when (this) {
        LockRule.ALLOW -> R.string.settings_lock_allow
        LockRule.CONFIRM -> R.string.settings_lock_confirm
        LockRule.UNLOCK -> R.string.settings_lock_unlock
    }

private val LockGroup.labelRes: Int
    get() = when (this) {
        LockGroup.CALLS -> R.string.settings_lock_calls
        LockGroup.MESSAGES -> R.string.settings_lock_messages
        LockGroup.CALENDAR -> R.string.settings_lock_calendar
        LockGroup.REMINDERS_NOTES -> R.string.settings_lock_reminders_notes
        LockGroup.APPS -> R.string.settings_lock_apps
    }
