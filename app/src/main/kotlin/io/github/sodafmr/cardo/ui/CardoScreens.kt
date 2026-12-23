package io.github.sodafmr.cardo.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.actions.clock.ClockBoard
import io.github.sodafmr.cardo.actions.appLabel
import io.github.sodafmr.cardo.actions.clock.PhoneClock
import io.github.sodafmr.cardo.actions.messages.MessageStore
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.TimerAction
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.settings.AppLanguage
import io.github.sodafmr.cardo.settings.CardoPrefs
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.settings.wantsGoogleVoice
import io.github.sodafmr.cardo.system.PermissionAsker
import io.github.sodafmr.cardo.ui.about.AboutScreen
import io.github.sodafmr.cardo.ui.about.LicensesScreen
import io.github.sodafmr.cardo.ui.clock.ClockCallbacks
import io.github.sodafmr.cardo.ui.clock.ClockScreen
import io.github.sodafmr.cardo.ui.components.CROSSFADE_MS
import io.github.sodafmr.cardo.ui.home.HomeCallbacks
import io.github.sodafmr.cardo.ui.home.HomeScreen
import io.github.sodafmr.cardo.ui.home.HomeUiState
import io.github.sodafmr.cardo.ui.home.homeStatus
import io.github.sodafmr.cardo.ui.notes.NoteUi
import io.github.sodafmr.cardo.ui.notes.NotesScreen
import io.github.sodafmr.cardo.ui.onboarding.OnboardingCallbacks
import io.github.sodafmr.cardo.ui.onboarding.OnboardingScreen
import io.github.sodafmr.cardo.ui.onboarding.OnboardingUiState
import io.github.sodafmr.cardo.ui.onboarding.nextStep
import io.github.sodafmr.cardo.ui.onboarding.onboardingSteps
import io.github.sodafmr.cardo.ui.onboarding.previousStep
import io.github.sodafmr.cardo.ui.onboarding.resumeStep
import io.github.sodafmr.cardo.ui.panel.cards.InLanguage
import io.github.sodafmr.cardo.ui.panel.cards.LocalPanelClock
import io.github.sodafmr.cardo.ui.panel.cards.rememberPanelFormats
import io.github.sodafmr.cardo.ui.privacy.PrivacyScreen
import io.github.sodafmr.cardo.ui.reminders.RemindersScreen
import io.github.sodafmr.cardo.ui.settings.AppOption
import io.github.sodafmr.cardo.ui.settings.CalendarOption
import io.github.sodafmr.cardo.ui.settings.SettingsCallbacks
import io.github.sodafmr.cardo.ui.settings.SettingsPage
import io.github.sodafmr.cardo.ui.settings.SettingsRoutes
import io.github.sodafmr.cardo.ui.settings.SettingsScreen
import io.github.sodafmr.cardo.ui.settings.SettingsTwoPaneWidth
import io.github.sodafmr.cardo.ui.settings.SettingsUiState
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Motion
import io.github.sodafmr.cardo.ui.voice.VoiceStepScreen
import io.github.sodafmr.cardo.voice.Speaker
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The screens of the app by the name navigation knows them by. */
internal object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val NOTES = "notes"
    const val REMINDERS = "reminders"
    const val CLOCK = "clock"

    /** Only in the app that has creations. */
    const val CREATIONS = "creations"

    fun settings(page: SettingsPage) = "$SETTINGS/${page.name.lowercase()}"

    /** The notes, with [query] already in the search field. */
    fun notes(query: String?) = if (query.isNullOrBlank()) NOTES else "$NOTES?query=${Uri.encode(query)}"
}

/**
 * What the phone says right now about the things the screens show. The activity reads it again every time it comes
 * back to the front, because all of it changes in system screens.
 *
 * @param mode what the user decided about the internet, null while undecided.
 */
internal data class PhoneState(
    val permissions: Map<CardoPermission, Boolean> = emptyMap(),
    val isDefaultAssistant: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val mode: NetMode? = null,
    val carButton: AppOption? = null,
) {
    fun has(permission: CardoPermission) = permissions[permission] == true
}

/** What the screens ask of the activity. */
internal class Doors(
    val asker: PermissionAsker,
    /** Opens the assistant, as the phone's assistant button does. */
    val talk: () -> Unit,
    /** Opens a web address in the browser. */
    val openLink: (String) -> Unit,
    /** Asks the phone which app the voice button of a car opens. */
    val chooseCarButton: () -> Unit,
    /** Reads [PhoneState] again after something that changes it. */
    val refresh: () -> Unit,
)

/**
 * The whole app: setup until it is finished, then Home and the screens behind it. Everything is shown in the
 * language of [prefs], whatever the phone's own language is.
 *
 * @param route a screen another part of Cardo asked to open; [onRouteTaken] is called once it is showing.
 */
@Composable
internal fun CardoScreens(app: CardoApp, prefs: CardoPrefs, phone: PhoneState, doors: Doors, route: String?, onRouteTaken: () -> Unit) {
    val context = LocalContext.current
    // One place tells the system and the alarms about the language, whichever screen changed it.
    LaunchedEffect(prefs.lang) { AppLanguage.apply(context, prefs.lang) }
    val decide: (NetMode) -> Unit = { mode ->
        app.decide(mode)
        doors.refresh()
    }
    // Connecting an account chooses its mode, and disconnecting it goes back to the one before.
    app.yourAi?.let { ai ->
        val connected by ai.connected.collectAsState()
        LaunchedEffect(connected) { doors.refresh() }
    }
    CardoTheme {
        InLanguage(prefs.lang) {
            CompositionLocalProvider(LocalPanelClock provides PhoneClock) {
                Crossfade(prefs.onboardingDone, animationSpec = tween(CROSSFADE_MS), label = "setup") { done ->
                    if (done) {
                        Screens(app, prefs, phone, doors, decide, route, onRouteTaken)
                    } else {
                        Setup(app, prefs, phone, doors, decide)
                    }
                }
            }
        }
    }
}

@Composable
private fun Setup(app: CardoApp, prefs: CardoPrefs, phone: PhoneState, doors: Doors, decide: (NetMode) -> Unit) {
    val voice = app.voiceprint
    val steps = onboardingSteps(phone.has(CardoPermission.MICROPHONE), voiceAvailable = true)
    val step = resumeStep(prefs.onboardingStep, steps)
    var micAsked by rememberSaveable { mutableStateOf(false) }
    var connecting by rememberSaveable { mutableStateOf(false) }
    val state = OnboardingUiState(
        step, steps, prefs.lang, app.online.availableModes, phone.mode, phone.has(CardoPermission.MICROPHONE), micAsked,
        phone.isDefaultAssistant, phone.batteryUnrestricted, Build.MANUFACTURER, phone.permissions, prefs.bareWakeWord,
    )
    val callbacks = object : OnboardingCallbacks {
        // Each step is stored as it is reached, so closing the app half way comes back to it.
        override fun next() = nextStep(step, steps)?.let { to -> app.update { it.copy(onboardingStep = to.name) } } ?: finish()

        override fun back() {
            previousStep(step, steps)?.let { to -> app.update { it.copy(onboardingStep = to.name) } }
        }

        override fun chooseLanguage(lang: Lang) = app.update { it.copy(lang = lang) }

        // An account comes first, and connecting it chooses the mode.
        override fun chooseMode(mode: NetMode) {
            if (mode == NetMode.YOUR_AI && !app.hasAccount) connecting = true else decide(mode)
        }

        override fun requestMicrophone() {
            micAsked = true
            doors.asker.ask(CardoPermission.MICROPHONE)
        }

        override fun openAssistantSettings() = doors.asker.openAssistantSettings()

        override fun openBatterySettings() = doors.asker.openBatterySettings()

        override fun grant(permission: CardoPermission) = doors.asker.ask(permission)

        override fun finish() = app.update { it.copy(onboardingDone = true, onboardingStep = null) }
    }
    val ai = app.yourAi
    if (connecting && ai != null) ai.AccountScreen(onBack = { connecting = false }) else OnboardingScreen(state, voice, callbacks)
}

@Composable
private fun Screens(app: CardoApp, prefs: CardoPrefs, phone: PhoneState, doors: Doors, decide: (NetMode) -> Unit, route: String?, onRouteTaken: () -> Unit) {
    val nav = rememberNavController()
    LaunchedEffect(route) {
        if (route != null) {
            nav.go(route)
            onRouteTaken()
        }
    }
    val reduced = LocalReducedMotion.current
    val slide = spring(Motion.panelSpring.dampingRatio, Motion.panelSpring.stiffness, IntOffset.VisibilityThreshold)
    val fade = tween<Float>(CROSSFADE_MS)
    // A screen comes in from the end over the one before it, which moves a quarter of the way and dims. Back is the
    // same in reverse, and the back gesture drags it, so the screen underneath shows before the finger lifts.
    NavHost(
        nav,
        startDestination = Routes.HOME,
        modifier = Modifier.background(MaterialTheme.colorScheme.background),
        enterTransition = { if (reduced) fadeIn(fade) else slideIntoContainer(SlideDirection.Start, slide) },
        exitTransition = { if (reduced) fadeOut(fade) else slideOutOfContainer(SlideDirection.Start, slide) { it / 4 } + fadeOut(fade, targetAlpha = 0.4f) },
        popEnterTransition = { if (reduced) fadeIn(fade) else slideIntoContainer(SlideDirection.End, slide) { it / 4 } + fadeIn(fade, initialAlpha = 0.4f) },
        popExitTransition = { if (reduced) fadeOut(fade) else slideOutOfContainer(SlideDirection.End, slide) },
    ) {
        composable(Routes.HOME) { Home(app, prefs, phone, doors, nav) }
        composable(Routes.SETTINGS) { Settings(app, prefs, phone, doors, decide, nav, page = null) }
        composable("${Routes.SETTINGS}/{page}") { entry ->
            Settings(app, prefs, phone, doors, decide, nav, SettingsPage.named(entry.arguments?.getString("page")))
        }
        composable(SettingsRoutes.PRIVACY) {
            PrivacyScreen(app.online.availableModes, phone.mode, prefs.wantsGoogleVoice(app.online.availableModes), phone.permissions, doors.asker::ask, { nav.go(Routes.settings(SettingsPage.MODE)) }, nav::back)
        }
        composable(SettingsRoutes.ABOUT) { AboutScreen(app.versionName, doors.openLink, { nav.go(SettingsRoutes.LICENSES) }, nav::back) }
        app.yourAi?.let { ai -> composable(SettingsRoutes.YOUR_AI) { ai.AccountScreen(nav::back) } }
        composable(SettingsRoutes.LICENSES) { LicensesScreen(online = NetMode.ONLINE_ANSWERS in app.online.availableModes, onBack = nav::back) }
        composable(SettingsRoutes.VOICE_STEP) {
            VoiceStepScreen(app.voiceprint, prefs.lang, prefs.bareWakeWord, nav::back)
        }
        composable("${Routes.NOTES}?query={query}", listOf(navArgument("query") { type = NavType.StringType; nullable = true })) { entry ->
            val notes by remember { app.actions.notes.observe() }.collectAsState(emptyList())
            NotesScreen(
                notes.map { NoteUi(it.id, it.text, Instant.ofEpochMilli(it.createdAt)) },
                onCreate = { text -> app.scope.launch { app.actions.notes.create(text) } },
                onUpdate = { id, text -> app.scope.launch { app.actions.notes.update(id, text) } },
                onDelete = { id -> app.scope.launch { app.actions.notes.delete(id) } },
                onBack = nav::back,
                clock = PhoneClock,
                initialQuery = entry.arguments?.getString("query").orEmpty(),
            )
        }
        composable(Routes.REMINDERS) {
            val reminders by remember { app.actions.reminders.observe(app) }.collectAsState(emptyList())
            RemindersScreen(
                reminders,
                onComplete = { id -> app.scope.launch { app.actions.reminders.complete(id) } },
                onDelete = { id -> app.scope.launch { app.actions.reminders.delete(id) } },
                onBack = nav::back,
                clock = PhoneClock,
            )
        }
        composable(Routes.CLOCK) { Clock(app, phone, doors, nav) }
        app.creations?.let { creationScreens(it, nav::back) }
    }
}

private val CardoApp.hasAccount get() = yourAi?.connected?.value == true

/** Opens [route] once, however often it is asked for. A screen this build does not have is not opened. */
private fun NavHostController.go(route: String) {
    try {
        navigate(route) { launchSingleTop = true }
    } catch (_: IllegalArgumentException) {
        // No such screen in this build.
    }
}

/** One screen back. A second tap while the screen is already leaving does nothing. */
private fun NavHostController.back() {
    if (currentBackStackEntry?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) == true) popBackStack()
}

@Composable
private fun Home(app: CardoApp, prefs: CardoPrefs, phone: PhoneState, doors: Doors, nav: NavHostController) {
    val wake by app.listener.state.collectAsState()
    val board by remember { app.actions.clock.observe() }.collectAsState(ClockBoard())
    val reminders by remember { app.actions.reminders.observe(app) }.collectAsState(emptyList())
    val formats = rememberPanelFormats(ticking = true)
    val nextAlarm = board.alarms.mapNotNull { it.next }.minOrNull()?.let(formats::dayTime)
    // The mode the switch goes back to: the last one that was not Off.
    var lastOn by rememberSaveable { mutableStateOf(ListeningMode.ALWAYS) }
    SideEffect { if (prefs.listeningMode != ListeningMode.OFF) lastOn = prefs.listeningMode }
    val state = HomeUiState(
        status = homeStatus(prefs.listeningMode, phone.has(CardoPermission.MICROPHONE), wake),
        listeningMode = prefs.listeningMode,
        bareWakeWord = prefs.bareWakeWord,
        modes = app.online.availableModes,
        mode = phone.mode,
        isDefaultAssistant = phone.isDefaultAssistant,
        upcomingReminders = reminders.size,
        nextAlarm = nextAlarm,
        runningTimers = board.timers.count { it.endsAt != null },
        creations = app.creations != null,
    )
    val callbacks = object : HomeCallbacks {
        override fun setListening(on: Boolean) = app.update { it.copy(listeningMode = if (on) lastOn else ListeningMode.OFF) }

        override fun allowMicrophone() = doors.asker.ask(CardoPermission.MICROPHONE)

        // The bloom opens the phone's assistant. While that is another app, the way to make it Cardo comes first.
        override fun talk() = if (phone.isDefaultAssistant) doors.talk() else doors.asker.openAssistantSettings()

        override fun openClock() = nav.go(Routes.CLOCK)

        override fun openReminders() = nav.go(Routes.REMINDERS)

        override fun openNotes() = nav.go(Routes.NOTES)

        override fun openCreations() = nav.go(Routes.CREATIONS)

        override fun openSettings() = nav.go(Routes.SETTINGS)

        override fun openPrivacy() = nav.go(SettingsRoutes.PRIVACY)

        override fun fixAssistant() = doors.asker.openAssistantSettings()
    }
    HomeScreen(state, app.conversation::level, callbacks)
}

@Composable
private fun Settings(app: CardoApp, prefs: CardoPrefs, phone: PhoneState, doors: Doors, decide: (NetMode) -> Unit, nav: NavHostController, page: SettingsPage?) {
    val enrolled by app.voiceprint.enrolled.collectAsState()
    val calendar = phone.has(CardoPermission.CALENDAR)
    val calendars by produceState(emptyList<CalendarOption>(), calendar) {
        value = if (!calendar) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) { runCatching { app.actions.calendar.calendars().filter { it.writable }.map { CalendarOption(it.id, it.name) } }.getOrDefault(emptyList()) }
        }
    }
    val musicApps by produceState(emptyList<AppOption>()) {
        value = withContext(Dispatchers.IO) {
            val packages = app.packageManager
            packages.queryIntentActivities(Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH), 0)
                .map { AppOption(it.activityInfo.packageName, it.loadLabel(packages).toString()) }
                .distinctBy { it.id }
                .sortedBy { it.label.lowercase() }
        }
    }
    // The apps that have shown a message and the ones already chosen.
    val messageApps by produceState(emptyList<AppOption>(), prefs.messageApps) {
        value = withContext(Dispatchers.IO) { (MessageStore.others + prefs.messageApps).map { AppOption(it, app.appLabel(it)) }.sortedBy { it.label.lowercase() } }
    }
    val state = SettingsUiState(prefs, app.online.availableModes, phone.mode, true, enrolled, calendars = calendars, musicApps = musicApps, messageApps = messageApps, carButton = phone.carButton, permissions = phone.permissions)
    val callbacks = object : SettingsCallbacks {
        override fun update(transform: (CardoPrefs) -> CardoPrefs) = app.update(transform)

        override fun chooseMode(mode: NetMode) = if (mode == NetMode.YOUR_AI && !app.hasAccount) nav.go(SettingsRoutes.YOUR_AI) else decide(mode)

        override fun grant(permission: CardoPermission) = doors.asker.ask(permission)

        override fun chooseSpeaker(speaker: Speaker, sample: String) {
            app.update { it.copy(speaker = speaker) }
            app.scope.launch { app.engine.voice.value?.speech?.speak(sample) }
        }

        override fun chooseCarButton() = doors.chooseCarButton()

        override fun deleteVoice() {
            app.scope.launch { app.voiceprint.delete() }
        }

        override fun clearData() {
            app.scope.launch { app.clearData() }
        }

        override fun open(route: String) = nav.go(route)
    }
    // Beside the list a page is chosen in place: nothing slides in, and back leaves Settings in one step.
    val twoPanes = LocalConfiguration.current.screenWidthDp >= SettingsTwoPaneWidth.value
    var chosen by rememberSaveable { mutableStateOf(page) }
    SettingsScreen(
        state,
        callbacks,
        if (twoPanes) chosen else page,
        onOpenPage = { target -> if (twoPanes) chosen = target else nav.go(Routes.settings(target)) },
        onBack = nav::back,
    )
}

@Composable
private fun Clock(app: CardoApp, phone: PhoneState, doors: Doors, nav: NavHostController) {
    val desk = app.actions.clock
    val board by remember { desk.observe() }.collectAsState(ClockBoard())
    // The permission the last change lacked, until the phone says it is there.
    var lacked by remember { mutableStateOf<CardoPermission?>(null) }
    val missing = lacked?.takeUnless(phone::has)
    val callbacks = remember(desk) {
        object : ClockCallbacks {
            private fun change(run: suspend () -> CardoPermission?) {
                app.scope.launch { run()?.let { lacked = it } }
            }

            override fun saveAlarm(id: Long?, time: LocalTime, days: Set<DayOfWeek>, label: String?) = change { desk.saveAlarm(id, time, days, label) }

            override fun switchAlarm(id: Long, on: Boolean) = change { desk.switchAlarm(id, on) }

            override fun deleteAlarm(id: Long) = change { desk.deleteAlarm(id) }

            override fun startTimer(length: Duration, label: String?) = change { desk.startTimer(length, label) }

            override fun changeTimer(id: Long, action: TimerAction) = change { desk.changeTimer(id, action) }

            override fun grant(permission: CardoPermission) = doors.asker.ask(permission)
        }
    }
    ClockScreen(board, missing, callbacks, nav::back, clock = PhoneClock)
}
