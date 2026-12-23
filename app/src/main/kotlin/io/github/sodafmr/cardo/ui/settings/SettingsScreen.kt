package io.github.sodafmr.cardo.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.actions.SearchEngine
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPage
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.TemperatureUnit
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.settings.LockGroup
import io.github.sodafmr.cardo.settings.LockRule
import io.github.sodafmr.cardo.settings.SensitivityPref
import io.github.sodafmr.cardo.settings.VoiceFeedback
import io.github.sodafmr.cardo.settings.wantsGoogleVoice
import io.github.sodafmr.cardo.ui.components.ActionTile
import io.github.sodafmr.cardo.ui.components.CardoScreen
import io.github.sodafmr.cardo.ui.components.ModeBadge
import io.github.sodafmr.cardo.ui.components.ScreenMargin
import io.github.sodafmr.cardo.ui.components.SectionHeader
import io.github.sodafmr.cardo.ui.components.SectionNote
import io.github.sodafmr.cardo.ui.components.TileGroup
import io.github.sodafmr.cardo.ui.components.TileGroupScope
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.onboarding.ChoiceTile
import io.github.sodafmr.cardo.ui.onboarding.ModeChoices
import io.github.sodafmr.cardo.ui.onboarding.languageName
import io.github.sodafmr.cardo.ui.panel.cards.InLanguage
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Space
import io.github.sodafmr.cardo.voice.Speaker
import java.util.Locale

/** A writable calendar on the phone: [id] is the calendar's database id, [label] its display name. */
data class CalendarOption(val id: Long, val label: String)

/** An installed app that plays music: [id] is its package, [label] its name. */
data class AppOption(val id: String, val label: String)

/** The pages of Settings: the first screen lists them and each one is a screen of its own. */
enum class SettingsPage {
    LANGUAGE, WAKE, MY_VOICE, SPEECH, MODE, PLACES, SERVICES, MESSAGES, LOCK, DATA;

    companion object {
        /** The page a spoken request or a button of the assistant asks for. */
        fun of(page: CardoPage): SettingsPage = when (page) {
            CardoPage.LANGUAGE -> LANGUAGE
            CardoPage.OWNER_VOICE -> MY_VOICE
            CardoPage.WAKE_PHRASE -> WAKE
            CardoPage.MODE -> MODE
        }

        /** The page with this name, ignoring case; null for anything else, such as a name from outside the app. */
        fun named(name: String?): SettingsPage? = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: CardoPage.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let(::of)
    }
}

/** The other screens Settings leads to, opened through [SettingsCallbacks.open]. */
object SettingsRoutes {
    const val ABOUT = "about"
    const val LICENSES = "licenses"
    const val PRIVACY = "privacy"
    const val VOICE_STEP = "voice"
    const val YOUR_AI = "your_ai"
}

/**
 * Everything Settings shows.
 *
 * @param modes what this app can offer; with only [NetMode.OFFLINE] it has no internet permission.
 * @param mode what the user chose to let out of the phone, null while undecided.
 * @param voiceAvailable there is a voice engine to learn the owner's voice; without it the page is not offered.
 * @param voiceEnrolled a voiceprint is stored.
 * @param calendars writable calendars to add events to.
 * @param musicApps installed apps that play music.
 * @param permissions live grant state; this screen reads `NOTIFICATION_ACCESS` and `CALENDAR`.
 */
@Immutable
data class SettingsUiState(
    val prefs: CardoPrefs,
    val modes: Set<NetMode> = setOf(NetMode.OFFLINE, NetMode.ONLINE_ANSWERS),
    val mode: NetMode? = null,
    val voiceAvailable: Boolean = false,
    val voiceEnrolled: Boolean = false,
    val calendars: List<CalendarOption> = emptyList(),
    val musicApps: List<AppOption> = emptyList(),
    val messageApps: List<AppOption> = emptyList(),
    /** The app that the voice button of a car opens, null while the phone has not been told. */
    val carButton: AppOption? = null,
    val permissions: Map<CardoPermission, Boolean> = emptyMap(),
)

/** What Settings asks of its host. */
interface SettingsCallbacks {
    /** A change as a function of the current settings, so two quick changes never overwrite each other. */
    fun update(transform: (CardoPrefs) -> CardoPrefs)

    fun chooseMode(mode: NetMode)

    /** Who speaks from now on. The host lets the user hear it, saying [sample]. */
    fun chooseSpeaker(speaker: Speaker, sample: String)

    /** Request a permission or open its system screen. */
    fun grant(permission: CardoPermission)

    /** Lets the user choose the app that the voice button of a car opens. */
    fun chooseCarButton()

    /** The user confirmed deleting the voiceprint. */
    fun deleteVoice()

    /** The user confirmed "Clear Cardo's data". */
    fun clearData()

    /** Open another screen by one of the [SettingsRoutes]. */
    fun open(route: String)
}

internal object SettingsTags {
    const val SCROLLER = "settings_scroller"
    const val LISTENING_MODE = "settings_listening_mode"
    const val SENSITIVITY = "settings_sensitivity"
    const val BARE_WAKE = "settings_bare_wake"
    const val CAR_BUTTON = "settings_car_button"
    const val ONLY_MY_VOICE = "settings_only_my_voice"
    const val VOICE_STEP = "settings_voice_step"
    const val VOICE_DELETE = "settings_voice_delete"
    const val VOICE = "settings_voice"
    const val GOOGLE_VOICE = "settings_google_voice"
    const val SPEECH_RATE = "settings_speech_rate"
    const val FEEDBACK = "settings_feedback"
    const val EARCONS = "settings_earcons"
    const val HAPTICS = "settings_haptics"
    const val SEND_WITHOUT_CONFIRMING = "settings_send_without_confirming"
    const val SEARCH_ENGINE = "settings_search_engine"
    const val MUSIC_APP = "settings_music_app"
    const val CALENDAR = "settings_calendar"
    const val TEMPERATURE = "settings_temperature"
    const val HOME_CITY = "settings_home_city"
    const val HOME_ADDRESS = "settings_home_address"
    const val WORK_ADDRESS = "settings_work_address"
    const val HISTORY = "settings_history"
    const val LOW_BATTERY = "settings_low_battery"
    const val CLEAR_DATA = "settings_clear_data"
    const val PRIVACY = "settings_privacy"
    const val ABOUT = "settings_about"
    const val LICENSES = "settings_licenses"
    fun page(page: SettingsPage) = "settings_page_${page.name.lowercase()}"
    fun language(lang: Lang) = "settings_language_${lang.name.lowercase()}"
}

/** Speaking speed: 0.5× to 1.5× in steps of 0.1. */
private const val RATE_MIN = 0.5f
private const val RATE_MAX = 1.5f
private const val RATE_STEPS = 9

/** From this width on, the list of pages stays beside the page. */
internal val SettingsTwoPaneWidth = 840.dp
private val ListPaneWidth = 360.dp

/**
 * Everything Cardo can be told. The first screen lists the pages in four groups, each with what is chosen now, and
 * every page is short enough to read at once. Stateless: [state] says what is chosen and every change goes to
 * [callbacks]. Host it inside [io.github.sodafmr.cardo.ui.theme.CardoTheme]; it follows light and dark, and each pane
 * scrolls as a whole, so nothing clips at 200 % text.
 *
 * A narrow window shows the list ([page] null) or one page. A wide one (a tablet, an open foldable) shows the list
 * and the page side by side, starting with the first page.
 *
 * Within a page, a choice of up to three short options (sensitivity, spoken answers, lock rules) is a segmented
 * control; longer or growing lists (voices, calendars, apps) open a dialog of radio rows.
 *
 * @param page the page that is open, or null for the list.
 * @param onOpenPage opens a page from the list.
 * @param onBack leaves the page, or Settings from the list.
 */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    callbacks: SettingsCallbacks,
    page: SettingsPage?,
    onOpenPage: (SettingsPage) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth >= SettingsTwoPaneWidth) {
            val shown = page ?: pagesFor(state).first()
            CardoScreen(stringResource(R.string.settings_title), onBack, maxContentWidth = ListPaneWidth + PaneWidth + Space.Section) {
                Row(Modifier.fillMaxSize().padding(horizontal = ScreenMargin), horizontalArrangement = Arrangement.spacedBy(Space.Section)) {
                    Pane(Modifier.fillMaxHeight().weight(0.4f), tag = SettingsTags.SCROLLER) { PageList(state, callbacks, shown, onOpenPage) }
                    Pane(Modifier.fillMaxHeight().weight(0.6f)) {
                        Text(
                            stringResource(shown.title),
                            style = CardoType.Subtitle,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(start = Space.L, top = Space.S).semantics { heading() },
                        )
                        PageContent(shown, state, callbacks)
                    }
                }
            }
        } else if (page == null) {
            CardoScreen(stringResource(R.string.settings_title), onBack) {
                Pane(Modifier.fillMaxSize().padding(horizontal = ScreenMargin), tag = SettingsTags.SCROLLER) { PageList(state, callbacks, null, onOpenPage) }
            }
        } else {
            CardoScreen(stringResource(page.title), onBack) {
                Pane(Modifier.fillMaxSize().padding(horizontal = ScreenMargin), tag = SettingsTags.SCROLLER) { PageContent(page, state, callbacks) }
            }
        }
    }
}

private val PaneWidth = 560.dp

@Composable
private fun Pane(modifier: Modifier, tag: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier).verticalScroll(rememberScrollState()).padding(bottom = Space.Page),
        content = content,
    )
}

/** The pages this phone offers: "My voice" needs a voice engine. */
private fun pagesFor(state: SettingsUiState): List<SettingsPage> = SettingsPage.entries.filter { it != SettingsPage.MY_VOICE || state.voiceAvailable }

// --- the list of pages ------------------------------------------------------------------------------

@Composable
private fun PageList(state: SettingsUiState, callbacks: SettingsCallbacks, selected: SettingsPage?, onOpenPage: (SettingsPage) -> Unit) {
    val prefs = state.prefs
    val wakePhrase = stringResource(if (prefs.bareWakeWord) R.string.wake_word_bare else R.string.wake_phrase)
    val pages = pagesFor(state)
    @Composable
    fun summary(page: SettingsPage): String = when (page) {
        SettingsPage.LANGUAGE -> stringResource(if (prefs.lang == Lang.ES) R.string.language_es else R.string.language_en)
        SettingsPage.WAKE -> stringResource(R.string.quoted, wakePhrase)
        SettingsPage.MY_VOICE -> stringResource(if (state.voiceEnrolled) R.string.settings_voice_known else R.string.settings_not_set)
        SettingsPage.SPEECH -> stringResource(prefs.speaker.labelRes)
        SettingsPage.MODE -> stringResource(
            when {
                state.modes.size <= 1 -> R.string.badge_no_internet
                state.mode == NetMode.ONLINE_ANSWERS -> R.string.mode_online
                state.mode == NetMode.YOUR_AI -> R.string.mode_your_ai
                else -> R.string.mode_offline
            },
        )
        SettingsPage.PLACES -> prefs.homeCity ?: stringResource(R.string.settings_places_body)
        SettingsPage.SERVICES -> stringResource(R.string.settings_services_body)
        SettingsPage.MESSAGES -> stringResource(R.string.settings_messages_body)
        SettingsPage.LOCK -> stringResource(R.string.settings_lock_summary)
        SettingsPage.DATA -> stringResource(R.string.settings_data_body)
    }

    @Composable
    fun Group(title: Int, group: List<SettingsPage>, extra: (TileGroupScope.() -> Unit)? = null) {
        val shown = group.filter { it in pages }
        if (shown.isEmpty() && extra == null) return
        SectionHeader(stringResource(title))
        TileGroup {
            shown.forEach { page ->
                tile { shape ->
                    PageTile(page.icon, stringResource(page.title), summary(page), page == selected, shape, Modifier.testTag(SettingsTags.page(page))) { onOpenPage(page) }
                }
            }
            extra?.invoke(this)
        }
    }

    Group(R.string.settings_group_talking, listOf(SettingsPage.LANGUAGE, SettingsPage.WAKE, SettingsPage.MY_VOICE, SettingsPage.SPEECH))
    Group(R.string.settings_group_answers, listOf(SettingsPage.MODE, SettingsPage.PLACES, SettingsPage.SERVICES))
    Group(R.string.settings_group_phone, listOf(SettingsPage.MESSAGES, SettingsPage.LOCK, SettingsPage.DATA)) {
        tile { shape ->
            ActionTile(
                CardoIcons.VerifiedUser, stringResource(R.string.settings_privacy_title), stringResource(R.string.settings_privacy_body), shape,
                { callbacks.open(SettingsRoutes.PRIVACY) }, Modifier.testTag(SettingsTags.PRIVACY),
            )
        }
    }
    SectionHeader(stringResource(R.string.settings_about_title))
    TileGroup {
        tile { shape ->
            ActionTile(
                CardoIcons.Info, stringResource(R.string.settings_about_cardo), stringResource(R.string.settings_about_cardo_body), shape,
                { callbacks.open(SettingsRoutes.ABOUT) }, Modifier.testTag(SettingsTags.ABOUT),
            )
        }
        tile { shape ->
            ActionTile(
                CardoIcons.Description, stringResource(R.string.settings_licenses), stringResource(R.string.settings_licenses_body), shape,
                { callbacks.open(SettingsRoutes.LICENSES) }, Modifier.testTag(SettingsTags.LICENSES),
            )
        }
    }
}

/** A row of the list. Beside an open page the row of that page is in thistle, so the two panes read as one. */
@Composable
private fun PageTile(icon: ImageVector, title: String, body: String, selected: Boolean, shape: Shape, modifier: Modifier, onClick: () -> Unit) {
    ActionTile(
        icon, title, body, shape, onClick, modifier,
        trailing = if (selected) null else CardoIcons.ChevronForward,
        selected = selected,
    )
}

private val SettingsPage.title: Int
    get() = when (this) {
        SettingsPage.LANGUAGE -> R.string.settings_language_title
        SettingsPage.WAKE -> R.string.settings_wake_title
        SettingsPage.MY_VOICE -> R.string.settings_my_voice_title
        SettingsPage.SPEECH -> R.string.settings_speech_title
        SettingsPage.MODE -> R.string.settings_mode_title
        SettingsPage.PLACES -> R.string.settings_places_title
        SettingsPage.SERVICES -> R.string.settings_services_title
        SettingsPage.MESSAGES -> R.string.settings_messages_title
        SettingsPage.LOCK -> R.string.settings_lock_title
        SettingsPage.DATA -> R.string.settings_data_title
    }

private val SettingsPage.icon: ImageVector
    get() = when (this) {
        SettingsPage.LANGUAGE -> CardoIcons.Language
        SettingsPage.WAKE -> CardoIcons.Hearing
        SettingsPage.MY_VOICE -> CardoIcons.Fingerprint
        SettingsPage.SPEECH -> CardoIcons.RecordVoiceOver
        SettingsPage.MODE -> CardoIcons.Public
        SettingsPage.PLACES -> CardoIcons.Place
        SettingsPage.SERVICES -> CardoIcons.Tune
        SettingsPage.MESSAGES -> CardoIcons.ChatBubble
        SettingsPage.LOCK -> CardoIcons.Lock
        SettingsPage.DATA -> CardoIcons.History
    }

// --- pages -------------------------------------------------------------------------------------------

@Composable
private fun PageContent(page: SettingsPage, state: SettingsUiState, callbacks: SettingsCallbacks) {
    Spacer(Modifier.height(Space.S))
    when (page) {
        SettingsPage.LANGUAGE -> LanguagePage(state.prefs, callbacks)
        SettingsPage.WAKE -> WakePage(state, callbacks)
        SettingsPage.MY_VOICE -> MyVoicePage(state, callbacks)
        SettingsPage.SPEECH -> SpeechPage(state, callbacks)
        SettingsPage.MODE -> ModePage(state, callbacks)
        SettingsPage.PLACES -> PlacesPage(state, callbacks)
        SettingsPage.SERVICES -> ServicesPage(state, callbacks)
        SettingsPage.MESSAGES -> MessagesPage(state, callbacks)
        SettingsPage.LOCK -> LockPage(state.prefs, callbacks)
        SettingsPage.DATA -> DataPage(state.prefs, callbacks)
    }
}

@Composable
private fun PageNote(text: String) {
    Text(
        text,
        style = CardoType.Small.copy(lineBreak = LineBreak.Paragraph),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.L, vertical = Space.L),
    )
}

/**
 * The two languages, each in its own language. Choosing the other one asks first, in that language, because the wake
 * phrase, the voice and the voice step change with it.
 */
@Composable
private fun LanguagePage(prefs: CardoPrefs, callbacks: SettingsCallbacks) {
    var asking by rememberSaveable { mutableStateOf<Lang?>(null) }
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(Space.M)) {
        for ((lang, name) in listOf(Lang.EN to R.string.language_en, Lang.ES to R.string.language_es)) {
            ChoiceTile(
                languageName(stringResource(name), lang.name.lowercase(Locale.ROOT)),
                selected = prefs.lang == lang,
                onClick = { if (prefs.lang != lang) asking = lang },
                modifier = Modifier.testTag(SettingsTags.language(lang)),
            )
        }
    }
    PageNote(stringResource(R.string.settings_language_note))
    asking?.let { lang ->
        InLanguage(lang) {
            ConfirmDialog(
                stringResource(R.string.settings_language_dialog_title),
                stringResource(R.string.settings_language_dialog_body),
                stringResource(R.string.settings_language_dialog_confirm),
                onConfirm = {
                    callbacks.update { it.copy(lang = lang) }
                    asking = null
                },
                onDismiss = { asking = null },
                destructive = false,
            )
        }
    }
}

@Composable
private fun WakePage(state: SettingsUiState, callbacks: SettingsCallbacks) {
    val prefs = state.prefs
    var choosing by rememberSaveable { mutableStateOf(false) }
    Text(
        stringResource(R.string.quoted, stringResource(R.string.wake_phrase)),
        style = CardoType.Subtitle,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(start = Space.XS, end = Space.XS, bottom = Space.XL),
    )
    TileGroup {
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_bare_wake), stringResource(R.string.settings_bare_wake_body), prefs.bareWakeWord,
                { on -> callbacks.update { it.copy(bareWakeWord = on) } }, shape, Modifier.testTag(SettingsTags.BARE_WAKE),
            )
        }
        tile { shape ->
            ValueTile(stringResource(R.string.settings_listening_mode), stringResource(prefs.listeningMode.labelRes), shape, { choosing = true }, Modifier.testTag(SettingsTags.LISTENING_MODE))
        }
        tile { shape ->
            SegmentedTile(
                stringResource(R.string.settings_sensitivity), stringResource(R.string.settings_sensitivity_body),
                SensitivityPref.entries.map { it to stringResource(it.labelRes) }, prefs.sensitivity,
                { value -> callbacks.update { it.copy(sensitivity = value) } }, shape, Modifier.testTag(SettingsTags.SENSITIVITY),
            )
        }
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_low_battery), stringResource(R.string.settings_low_battery_body), prefs.lowBatteryPause,
                { on -> callbacks.update { it.copy(lowBatteryPause = on) } }, shape, Modifier.testTag(SettingsTags.LOW_BATTERY),
            )
        }
    }
    Spacer(Modifier.height(Space.L))
    SectionNote(stringResource(R.string.settings_car_button_note, stringResource(R.string.wake_phrase)))
    TileGroup {
        tile { shape ->
            ValueTile(
                stringResource(R.string.settings_car_button),
                state.carButton?.let { stringResource(R.string.settings_car_button_opens, it.label) } ?: stringResource(R.string.settings_car_button_none),
                shape, callbacks::chooseCarButton, Modifier.testTag(SettingsTags.CAR_BUTTON),
            )
        }
        tile { shape ->
            AccessTile(
                stringResource(R.string.permission_car), stringResource(R.string.permission_car_why), state.permissions[CardoPermission.CAR] == true,
                { callbacks.grant(CardoPermission.CAR) }, shape, Modifier.testTag("settings_car_audio"),
            )
        }
    }
    if (choosing) {
        OptionDialog(
            stringResource(R.string.settings_listening_mode),
            ListeningMode.entries.map { DialogOption(it, stringResource(it.labelRes), if (it == ListeningMode.OFF) stringResource(R.string.settings_mode_off_body) else null) },
            prefs.listeningMode,
            { value ->
                callbacks.update { it.copy(listeningMode = value) }
                choosing = false
            },
            { choosing = false },
        )
    }
}

/** The owner's voice: whether Cardo answers only to it, teaching or repeating the voice step, and deleting it. */
@Composable
private fun MyVoicePage(state: SettingsUiState, callbacks: SettingsCallbacks) {
    var deleting by rememberSaveable { mutableStateOf(false) }
    val enrolled = state.voiceEnrolled
    TileGroup {
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_only_my_voice),
                stringResource(if (enrolled) R.string.settings_only_my_voice_body else R.string.settings_only_my_voice_needs),
                state.prefs.onlyMyVoice && enrolled,
                { on -> callbacks.update { it.copy(onlyMyVoice = on) } },
                shape, Modifier.testTag(SettingsTags.ONLY_MY_VOICE), enabled = enrolled,
            )
        }
    }
    Spacer(Modifier.height(Space.L))
    TileGroup {
        tile { shape ->
            ActionTile(
                CardoIcons.Mic,
                stringResource(if (enrolled) R.string.settings_voice_repeat else R.string.settings_voice_teach),
                stringResource(if (enrolled) R.string.settings_voice_repeat_body else R.string.settings_voice_teach_body),
                shape, { callbacks.open(SettingsRoutes.VOICE_STEP) }, Modifier.testTag(SettingsTags.VOICE_STEP),
            )
        }
        if (enrolled) {
            tile { shape ->
                ActionTile(
                    CardoIcons.DeleteForever, stringResource(R.string.settings_voice_delete), stringResource(R.string.settings_voice_delete_body), shape,
                    { deleting = true }, Modifier.testTag(SettingsTags.VOICE_DELETE), destructive = true, trailing = null,
                )
            }
        }
    }
    PageNote(stringResource(R.string.settings_voice_note))
    if (deleting) {
        ConfirmDialog(
            stringResource(R.string.settings_voice_delete_dialog_title),
            stringResource(R.string.settings_voice_delete_dialog_body, stringResource(R.string.wake_phrase)),
            stringResource(R.string.settings_voice_delete_dialog_confirm),
            onConfirm = {
                callbacks.deleteVoice()
                deleting = false
            },
            onDismiss = { deleting = false },
        )
    }
}

@Composable
private fun SpeechPage(state: SettingsUiState, callbacks: SettingsCallbacks) {
    val prefs = state.prefs
    val locale = LocalConfiguration.current.locales[0]
    TileGroup {
        tile { shape ->
            val sample = stringResource(R.string.settings_voice_sample)
            SegmentedTile(
                stringResource(R.string.settings_voice), stringResource(R.string.settings_voice_body),
                Speaker.entries.map { it to stringResource(it.labelRes) }, prefs.speaker, { callbacks.chooseSpeaker(it, sample) }, shape, Modifier.testTag(SettingsTags.VOICE),
            )
        }
        if (prefs.lang == Lang.ES) {
            tile { shape ->
                val sample = stringResource(R.string.settings_voice_sample)
                SwitchTile(
                    stringResource(R.string.settings_google_voice), stringResource(R.string.settings_google_voice_body), prefs.wantsGoogleVoice(state.modes),
                    { on ->
                        callbacks.update { it.copy(googleVoice = on) }
                        callbacks.chooseSpeaker(prefs.speaker, sample)
                    },
                    shape, Modifier.testTag(SettingsTags.GOOGLE_VOICE),
                )
            }
        }
        tile { shape ->
            SliderTile(
                title = stringResource(R.string.settings_speech_rate),
                valueLabel = stringResource(R.string.settings_speech_rate_value, String.format(locale, "%.1f", prefs.speechRate)),
                value = prefs.speechRate.coerceIn(RATE_MIN, RATE_MAX),
                range = RATE_MIN..RATE_MAX,
                steps = RATE_STEPS,
                startLabel = stringResource(R.string.settings_speech_slower),
                endLabel = stringResource(R.string.settings_speech_faster),
                onChangeFinished = { value -> callbacks.update { it.copy(speechRate = value) } },
                shape = shape,
                tag = SettingsTags.SPEECH_RATE,
            )
        }
        tile { shape ->
            SegmentedTile(
                stringResource(R.string.settings_feedback), stringResource(R.string.settings_feedback_body),
                VoiceFeedback.entries.map { it to stringResource(it.labelRes) }, prefs.voiceFeedback,
                { value -> callbacks.update { it.copy(voiceFeedback = value) } }, shape, Modifier.testTag(SettingsTags.FEEDBACK),
            )
        }
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_earcons), stringResource(R.string.settings_earcons_body), prefs.earcons,
                { on -> callbacks.update { it.copy(earcons = on) } }, shape, Modifier.testTag(SettingsTags.EARCONS),
            )
        }
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_haptics), stringResource(R.string.settings_haptics_body), prefs.haptics,
                { on -> callbacks.update { it.copy(haptics = on) } }, shape, Modifier.testTag(SettingsTags.HAPTICS),
            )
        }
    }
}

/**
 * What may leave the phone. An app that can go online offers its modes; the chosen one says what it sends and to
 * whom, and a row leads to the full list. The app without internet permission says so and has nothing to choose.
 */
@Composable
private fun ModePage(state: SettingsUiState, callbacks: SettingsCallbacks) {
    if (state.modes.size <= 1) {
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.L), verticalArrangement = Arrangement.spacedBy(Space.L)) {
            ModeBadge(state.modes, state.mode)
            Text(stringResource(R.string.onboarding_offline_body), style = CardoType.Body, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        ModeChoices(state.modes, state.mode ?: NetMode.OFFLINE, callbacks::chooseMode)
    }
    Spacer(Modifier.height(Space.XXL))
    TileGroup {
        if (NetMode.YOUR_AI in state.modes) {
            tile { shape ->
                ActionTile(
                    CardoIcons.Psychology, stringResource(R.string.settings_mode_your_ai), stringResource(R.string.settings_mode_your_ai_body), shape,
                    { callbacks.open(SettingsRoutes.YOUR_AI) },
                )
            }
        }
        tile { shape ->
            ActionTile(
                CardoIcons.VerifiedUser, stringResource(R.string.badge_open), null, shape,
                { callbacks.open(SettingsRoutes.PRIVACY) }, Modifier.testTag(SettingsTags.PRIVACY),
            )
        }
    }
}

/** The language of Cardo says nothing about the country, so this asks the phone. */
private fun unitOfThisPhone() = TemperatureUnit.of(Locale.getDefault().country)

/**
 * What the weather is told in, for the edition that can look it up, and the three places Cardo remembers. The row of a
 * place opens a field to type it, change it or remove it.
 */
@Composable
private fun PlacesPage(state: SettingsUiState, callbacks: SettingsCallbacks) {
    val prefs = state.prefs
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    class Place(val tag: String, val title: Int, val why: Int, val value: String?, val save: (CardoPrefs, String?) -> CardoPrefs)
    val places = listOf(
        Place(SettingsTags.HOME_CITY, R.string.settings_home_city, R.string.settings_home_city_body, prefs.homeCity) { p, v -> p.copy(homeCity = v) },
        Place(SettingsTags.HOME_ADDRESS, R.string.settings_home_address, R.string.settings_home_address_body, prefs.homeAddress) { p, v -> p.copy(homeAddress = v) },
        Place(SettingsTags.WORK_ADDRESS, R.string.settings_work_address, R.string.settings_work_address_body, prefs.workAddress) { p, v -> p.copy(workAddress = v) },
    )
    TileGroup {
        if (NetMode.ONLINE_ANSWERS in state.modes) {
            tile { shape ->
                SegmentedTile(
                    stringResource(R.string.settings_temperature), stringResource(R.string.settings_temperature_body),
                    TemperatureUnit.entries.map { it to it.label }, prefs.temperatureUnit ?: unitOfThisPhone(),
                    { value -> callbacks.update { it.copy(temperatureUnit = value) } }, shape, Modifier.testTag(SettingsTags.TEMPERATURE),
                )
            }
        }
        places.forEach { place ->
            tile { shape ->
                ValueTile(stringResource(place.title), place.value ?: stringResource(place.why), shape, { editing = place.tag }, Modifier.testTag(place.tag), quiet = place.value == null)
            }
        }
    }
    PageNote(stringResource(R.string.settings_places_note))
    places.firstOrNull { it.tag == editing }?.let { place ->
        TextSheet(
            stringResource(place.title), place.value,
            onSave = { value -> callbacks.update { place.save(it, value) } },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun ServicesPage(state: SettingsUiState, callbacks: SettingsCallbacks) {
    val prefs = state.prefs
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    val calendarAllowed = state.permissions[CardoPermission.CALENDAR] == true
    TileGroup {
        tile { shape ->
            ValueTile(stringResource(R.string.settings_search_engine), prefs.searchEngine.label, shape, { dialog = SettingsTags.SEARCH_ENGINE }, Modifier.testTag(SettingsTags.SEARCH_ENGINE))
        }
        tile { shape ->
            ValueTile(
                stringResource(R.string.settings_music_app),
                state.musicApps.firstOrNull { it.id == prefs.musicApp }?.label ?: stringResource(R.string.settings_music_app_ask),
                shape, { dialog = SettingsTags.MUSIC_APP }, Modifier.testTag(SettingsTags.MUSIC_APP),
            )
        }
        tile { shape ->
            when {
                !calendarAllowed -> AccessTile(
                    stringResource(R.string.settings_calendar_access), stringResource(R.string.settings_calendar_access_body),
                    granted = false, onAllow = { callbacks.grant(CardoPermission.CALENDAR) }, shape = shape, modifier = Modifier.testTag("settings_calendar_access"),
                )
                state.calendars.isEmpty() -> ValueTile(
                    stringResource(R.string.settings_calendar_target), stringResource(R.string.settings_calendar_none), shape,
                    onClick = {}, modifier = Modifier.testTag(SettingsTags.CALENDAR), enabled = false,
                )
                else -> ValueTile(
                    stringResource(R.string.settings_calendar_target),
                    state.calendars.firstOrNull { it.id == prefs.calendarId }?.label ?: stringResource(R.string.settings_calendar_choose),
                    shape, { dialog = SettingsTags.CALENDAR }, Modifier.testTag(SettingsTags.CALENDAR),
                )
            }
        }
    }
    val close = { dialog = null }
    when (dialog) {
        SettingsTags.SEARCH_ENGINE -> OptionDialog(
            stringResource(R.string.settings_search_engine), SearchEngine.entries.map { DialogOption(it, it.label) }, prefs.searchEngine,
            { value ->
                callbacks.update { it.copy(searchEngine = value) }
                close()
            },
            close,
        )
        SettingsTags.MUSIC_APP -> OptionDialog(
            stringResource(R.string.settings_music_app),
            listOf(DialogOption<String?>(null, stringResource(R.string.settings_music_app_ask))) + state.musicApps.map { DialogOption<String?>(it.id, it.label) },
            prefs.musicApp.takeIf { chosen -> state.musicApps.any { it.id == chosen } },
            { value ->
                callbacks.update { it.copy(musicApp = value) }
                close()
            },
            close,
        )
        SettingsTags.CALENDAR -> OptionDialog(
            stringResource(R.string.settings_calendar_target), state.calendars.map { DialogOption<Long?>(it.id, it.label) }, prefs.calendarId,
            { value ->
                callbacks.update { it.copy(calendarId = value) }
                close()
            },
            close,
        )
    }
}

/** The two scales carry the names of people, so they are the same in every language. */
private val TemperatureUnit.label: String
    get() = when (this) {
        TemperatureUnit.CELSIUS -> "Celsius"
        TemperatureUnit.FAHRENHEIT -> "Fahrenheit"
    }

/** The search engines by the names their makers use. They are names, so they are the same in every language. */
private val SearchEngine.label: String
    get() = when (this) {
        SearchEngine.DUCKDUCKGO -> "DuckDuckGo"
        SearchEngine.STARTPAGE -> "Startpage"
        SearchEngine.BRAVE -> "Brave Search"
        SearchEngine.BING -> "Bing"
        SearchEngine.GOOGLE -> "Google"
    }

@Composable
private fun MessagesPage(state: SettingsUiState, callbacks: SettingsCallbacks) {
    val prefs = state.prefs
    val access = state.permissions[CardoPermission.NOTIFICATION_ACCESS] == true
    TileGroup {
        tile { shape ->
            AccessTile(
                stringResource(R.string.settings_notification_access), stringResource(R.string.settings_notification_access_body), access,
                { callbacks.grant(CardoPermission.NOTIFICATION_ACCESS) }, shape, Modifier.testTag("settings_notification_access"),
            )
        }
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_send_without_confirming), stringResource(R.string.settings_send_without_confirming_body), prefs.sendWithoutConfirming,
                { on -> callbacks.update { it.copy(sendWithoutConfirming = on) } }, shape, Modifier.testTag(SettingsTags.SEND_WITHOUT_CONFIRMING),
            )
        }
    }
    if (!access || state.messageApps.isEmpty()) return
    Spacer(Modifier.height(Space.L))
    SectionNote(stringResource(R.string.settings_message_apps))
    TileGroup {
        state.messageApps.forEach { app ->
            tile { shape ->
                SwitchTile(
                    app.label, null, app.id in prefs.messageApps,
                    { on -> callbacks.update { it.copy(messageApps = if (on) it.messageApps + app.id else it.messageApps - app.id) } },
                    shape, Modifier.testTag("settings_message_app_${app.id}"),
                )
            }
        }
    }
}

@Composable
private fun LockPage(prefs: CardoPrefs, callbacks: SettingsCallbacks) {
    SectionNote(stringResource(R.string.settings_lock_body))
    TileGroup {
        LockGroup.entries.forEach { group ->
            tile { shape ->
                SegmentedTile(
                    stringResource(group.labelRes), null, LockRule.entries.map { it to stringResource(it.labelRes) },
                    prefs.lockRules[group] ?: LockRule.UNLOCK,
                    { value -> callbacks.update { it.copy(lockRules = it.lockRules + (group to value)) } },
                    shape, Modifier.testTag("settings_lock_${group.name.lowercase()}"),
                )
            }
        }
    }
}

@Composable
private fun DataPage(prefs: CardoPrefs, callbacks: SettingsCallbacks) {
    var clearing by rememberSaveable { mutableStateOf(false) }
    TileGroup {
        tile { shape ->
            SwitchTile(
                stringResource(R.string.settings_history), stringResource(R.string.settings_history_body), prefs.historyEnabled,
                { on -> callbacks.update { it.copy(historyEnabled = on) } }, shape, Modifier.testTag(SettingsTags.HISTORY),
            )
        }
    }
    Spacer(Modifier.height(Space.L))
    TileGroup {
        tile { shape ->
            ActionTile(
                CardoIcons.DeleteForever, stringResource(R.string.settings_clear_data), stringResource(R.string.settings_clear_data_body), shape,
                { clearing = true }, Modifier.testTag(SettingsTags.CLEAR_DATA), destructive = true, trailing = null,
            )
        }
    }
    if (clearing) {
        ConfirmDialog(
            stringResource(R.string.settings_clear_dialog_title), stringResource(R.string.settings_clear_dialog_body), stringResource(R.string.settings_clear_dialog_confirm),
            onConfirm = {
                callbacks.clearData()
                clearing = false
            },
            onDismiss = { clearing = false },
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

private val SensitivityPref.labelRes: Int
    get() = when (this) {
        SensitivityPref.LOW -> R.string.settings_sensitivity_low
        SensitivityPref.NORMAL -> R.string.settings_sensitivity_normal
        SensitivityPref.HIGH -> R.string.settings_sensitivity_high
    }

private val Speaker.labelRes: Int
    get() = if (this == Speaker.WOMAN) R.string.settings_voice_woman else R.string.settings_voice_man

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
        LockGroup.CALENDAR -> R.string.settings_lock_calendar
        LockGroup.REMINDERS_NOTES -> R.string.settings_lock_reminders_notes
    }
