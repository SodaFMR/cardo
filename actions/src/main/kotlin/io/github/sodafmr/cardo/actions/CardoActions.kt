package io.github.sodafmr.cardo.actions

import android.util.Log
import io.github.sodafmr.cardo.actions.apps.Apps
import io.github.sodafmr.cardo.actions.calendar.CalendarActions
import io.github.sodafmr.cardo.actions.clock.Alarms
import io.github.sodafmr.cardo.actions.clock.ClockCore
import io.github.sodafmr.cardo.actions.clock.ClockDesk
import io.github.sodafmr.cardo.actions.clock.Reminders
import io.github.sodafmr.cardo.actions.clock.Stopwatch
import io.github.sodafmr.cardo.actions.clock.Timers
import io.github.sodafmr.cardo.actions.device.Device
import io.github.sodafmr.cardo.actions.info.LocalAnswers
import io.github.sodafmr.cardo.actions.maps.Maps
import io.github.sodafmr.cardo.actions.media.Media
import io.github.sodafmr.cardo.actions.messages.Messages
import io.github.sodafmr.cardo.actions.messages.Messengers
import io.github.sodafmr.cardo.actions.messages.SmsSender
import io.github.sodafmr.cardo.actions.online.OnlineAnswers
import io.github.sodafmr.cardo.actions.people.AndroidContacts
import io.github.sodafmr.cardo.actions.people.Callee
import io.github.sodafmr.cardo.actions.people.Calls
import io.github.sodafmr.cardo.actions.people.ContactSource
import io.github.sodafmr.cardo.actions.people.People
import io.github.sodafmr.cardo.actions.store.Notes
import io.github.sodafmr.cardo.actions.web.Web
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.brain.schema.CardoPermission.*
import io.github.sodafmr.cardo.net.NetChoices
import io.github.sodafmr.cardo.net.OnlineServices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Everything Cardo can do on the phone. One for the whole app. */
class CardoActions internal constructor(private val env: ActionEnv, online: OnlineServices, choices: NetChoices, contacts: ContactSource) : ActionExecutor {
    constructor(env: ActionEnv, online: OnlineServices, choices: NetChoices) : this(env, online, choices, AndroidContacts.get(env.context))

    private val core = ClockCore.get(env.context)
    private val people = People(env, contacts)
    private val messengers = Messengers(env)
    private val calls = Calls(env, people, messengers)
    private val messages = Messages(env, people, calls, messengers, SmsSender(env.context))
    private val alarms = Alarms(env, core)
    private val timers = Timers(env, core)
    private val stopwatch = Stopwatch(core)
    private val apps = Apps(env)
    private val device = Device(env, core)
    private val media = Media(env, apps)
    private val answers = LocalAnswers(env)
    private val maps = Maps(env, people)
    private val web = Web(env)
    private val onlineAnswers = OnlineAnswers(env, online, choices, people, web)

    /** For the app's own screens. */
    val reminders = Reminders(env, core)
    val clock = ClockDesk(env, core, alarms, timers)
    val notes = Notes(env)
    val calendar = CalendarActions(env)

    /** Reads the names of the apps while the user is still speaking, so that opening one does not wait for them. */
    suspend fun warmUp() {
        withContext(Dispatchers.IO) { apps.installed() }
    }

    override suspend fun execute(command: Command, chosen: Choice?, confirmed: Boolean): ActionResult =
        withContext(Dispatchers.IO) {
            // What rings later speaks the language of the settings.
            core.language = env.lang()
            run(command, chosen, confirmed)
        }

    /** Whose number [digits] is, for the rules of the lock screen. */
    suspend fun callee(digits: String): Callee = withContext(Dispatchers.IO) { calls.callee(digits) }

    /** Every command is here, and the compiler complains about one that is not. The permissions are the ones it can lose on the way. */
    private suspend fun run(command: Command, chosen: Choice?, confirmed: Boolean): ActionResult =
        when (command) {
            is CallContact -> attempt(command, CONTACTS, CALL_PHONE) { calls.contact(command, chosen, confirmed) }
            is CallNumber -> attempt(command, CALL_PHONE, CONTACTS) { calls.number(command, confirmed) }
            is CallLast -> attempt(command, CALL_LOG, CALL_PHONE) { calls.last(command, confirmed) }
            is CallHistory -> attempt(command, CALL_LOG, CONTACTS) { calls.history(command, chosen) }
            is ControlCall -> attempt(command, ANSWER_CALLS) { calls.control(command) }
            is SendMessage -> attempt(command, CONTACTS, SMS) { messages.send(command, chosen, confirmed) }
            is ReadMessages -> attempt(command, NOTIFICATION_ACCESS) { messages.read(command) }
            is ReplyMessage -> attempt(command, NOTIFICATION_ACCESS) { messages.reply(command, chosen, confirmed) }
            is ComposeEmail -> attempt(command, CONTACTS) { messages.email(command, chosen) }

            is SetAlarm -> attempt(command, EXACT_ALARMS) { alarms.set(command) }
            ShowAlarms -> attempt(command) { alarms.show() }
            NextAlarm -> attempt(command) { alarms.next() }
            is ControlAlarm -> attempt(command, EXACT_ALARMS) { alarms.control(command, chosen, confirmed) }
            is SetTimer -> attempt(command, EXACT_ALARMS) { timers.set(command) }
            is ShowTimers -> attempt(command) { timers.show(command) }
            is ControlTimer -> attempt(command, EXACT_ALARMS) { timers.control(command, chosen, confirmed) }
            StartStopwatch -> attempt(command) { stopwatch.start() }
            StopStopwatch -> attempt(command) { stopwatch.stop() }
            is CreateReminder -> attempt(command, EXACT_ALARMS) { reminders.create(command) }
            is ListReminders -> attempt(command) { reminders.list(command) }
            is CancelReminder -> attempt(command) { reminders.cancel(command, chosen, confirmed) }
            is CreateNote -> attempt(command) { notes.create(command) }
            is ShowNotes -> attempt(command) { notes.show(command) }

            is CreateEvent -> attempt(command, CALENDAR) { calendar.create(command) }
            is QueryCalendar -> attempt(command, CALENDAR) { calendar.query(command) }
            is ControlEvent -> attempt(command, CALENDAR) { calendar.control(command, chosen, confirmed) }
            is ShowContact -> attempt(command, CONTACTS) { people.show(command, chosen) }

            is OpenApp -> attempt(command) { apps.open(command, chosen) }
            is OpenCamera -> attempt(command) { apps.camera(command) }
            is Flashlight -> attempt(command) { device.flashlight(command) }
            is Volume -> attempt(command, DND_ACCESS) { device.volume(command) }
            is Ringer -> attempt(command, DND_ACCESS) { device.ringer(command) }
            is DoNotDisturb -> attempt(command, DND_ACCESS) { device.doNotDisturb(command) }
            is Brightness -> attempt(command, WRITE_SETTINGS) { device.brightness(command) }
            is OpenPanel -> attempt(command) { device.panel(command) }
            BatteryLevel -> attempt(command) { device.battery() }

            is ControlMedia -> attempt(command, NOTIFICATION_ACCESS) { media.control(command) }
            is PlayMedia -> attempt(command, NOTIFICATION_ACCESS) { media.play(command, chosen) }
            NowPlaying -> attempt(command, NOTIFICATION_ACCESS) { media.nowPlaying() }

            is TellTime -> attempt(command) { answers.time(command) }
            is TellDate -> attempt(command) { answers.date(command) }
            is Calculate -> attempt(command) { answers.calculate(command) }
            is ConvertUnits -> attempt(command) { if (onlineAnswers.isMoney(command)) onlineAnswers.money(command, confirmed) else answers.convert(command) }
            is PickRandom -> attempt(command) { answers.random(command) }

            is WebSearch -> attempt(command) { web.search(command) }
            is Translate -> attempt(command) { web.translate(command) }
            is AskFact -> attempt(command) { onlineAnswers.fact(command, confirmed) }
            is Weather -> attempt(command) { onlineAnswers.weather(command, chosen, confirmed) }
            is MapsSearch -> attempt(command) { maps.search(command) }
            is Directions -> attempt(command, CONTACTS) { maps.directions(command) }

            is OpenCardoSettings -> attempt(command) { settings(command) }
            Restore -> attempt(command) { if (core.putBack()) ActionResult.Done(Outcome.Restored) else ActionResult.Failed(FailReason.NOT_FOUND) }
            // "Undo that" after a note. Any other "cancel" is for the conversation.
            Cancel -> attempt(command) { notes.undo(chosen) }

            // Not yet: Cardo says so in the user's language.
            Briefing, is Parking -> ActionResult.Failed(FailReason.NOT_SUPPORTED)

            // The conversation answers these by itself and never sends them here.
            Help, Yes, No, Repeat, Greeting, Thanks, Identity, Joke, is OutOfScope -> ActionResult.Failed(FailReason.NOT_SUPPORTED)
        }

    /**
     * Runs [action] and turns whatever happens into an answer. Any access can be taken away between the check and the use:
     * then the answer is to ask for the first of [permissions] that is missing now.
     */
    private suspend fun attempt(command: Command, vararg permissions: CardoPermission, action: suspend () -> ActionResult): ActionResult =
        try {
            action()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Stop) {
            e.result
        } catch (e: SecurityException) {
            permissions.firstOrNull { !env.permissions.has(it) }?.let { ActionResult.NeedsPermission(it) } ?: fault(command, e)
        } catch (e: RuntimeException) {
            fault(command, e)
        }

    /** Without the message of [e], which can hold the user's words. */
    private fun fault(command: Command, e: RuntimeException): ActionResult {
        Log.w("Cardo", "${command.intent}: ${e.javaClass.simpleName} at ${e.stackTrace.firstOrNull { it.className.startsWith("io.github.sodafmr") }}")
        return ActionResult.Failed(FailReason.ERROR)
    }

    private fun settings(command: OpenCardoSettings): ActionResult {
        val screen = AppScreens.intent(env.context, AppScreens.SHOW_SETTINGS)
        command.page?.let { screen.putExtra(AppScreens.EXTRA_PAGE, it.name) }
        return if (env.launcher.start(screen)) ActionResult.Done(Outcome.Screen) else ActionResult.Failed(FailReason.ERROR)
    }
}
