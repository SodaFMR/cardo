package io.github.sodafmr.cardo.brain.schema

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** One class per intent id; nullable = may be missing, the dialog asks for it when the command cannot run without it. */
sealed interface Command {
    val intent: String
}

/** [app] null = a normal phone call. */
data class CallContact(val contact: String?, val label: NumberLabel?, val speaker: Boolean, val app: MessagingApp? = null) : Command { override val intent = "call.contact" }

data class CallNumber(val digits: String?, val speaker: Boolean) : Command { override val intent = "call.number" }

/** [digits] is the number the user was asked about, so that a call that comes in before the yes does not change it. */
data class CallLast(val kind: CallLastKind, val digits: String? = null) : Command { override val intent = "call.last" }

/** [contact] keeps only that person's calls ("did Ana call me?"). */
data class CallHistory(val missedOnly: Boolean, val contact: String? = null) : Command { override val intent = "call.history" }

data class ControlCall(val action: CallAction) : Command { override val intent = "call.control" }

/** [drafted] = the user did not say these words but only saw them, so it is always read back before it goes. */
data class SendMessage(val recipient: Recipient?, val body: String?, val app: MessagingApp, val drafted: Boolean = false) : Command { override val intent = "message.send" }

data class ReadMessages(val contact: String?, val app: MessagingApp) : Command { override val intent = "message.read" }

/** [target] is the [IncomingMessage.key] to reply to; null = none was read out, so the executor asks which. */
data class ReplyMessage(val body: String?, val target: String? = null) : Command { override val intent = "message.reply" }

data class ComposeEmail(val recipient: String?, val subject: String?, val body: String?) : Command { override val intent = "email.compose" }

data class SetAlarm(val time: LocalTime?, val date: LocalDate?, val repeat: Recurrence, val label: String?) : Command { override val intent = "alarm.set" }

data object ShowAlarms : Command { override val intent = "alarm.show" }

data object NextAlarm : Command { override val intent = "alarm.next" }

/**
 * [time], [date] and [label] identify the alarm (all null = the ringing one or the only one); [newTime] is for MOVE, or
 * [shift] when only the difference was said ("half an hour later"; negative is earlier). A time said without "am" or "in
 * the evening" is read as a morning one: when no alarm matches it, try twelve hours later, and move [newTime] by the
 * same. With [until] any day from [date] to that one counts; with [about] only the part of the day of [time] was said.
 */
data class ControlAlarm(
    val action: AlarmAction,
    val time: LocalTime?,
    val date: LocalDate?,
    val label: String?,
    val newTime: LocalTime?,
    val all: Boolean,
    val until: LocalDate? = null,
    val about: Boolean = false,
    val shift: Duration? = null,
) : Command { override val intent = "alarm.control" }

data class SetTimer(val duration: Duration?, val label: String?) : Command { override val intent = "timer.set" }

/** [label] or [duration] (the length it was set for) narrow it to one timer. */
data class ShowTimers(val label: String? = null, val duration: Duration? = null) : Command { override val intent = "timer.show" }

/** [duration] is the amount for ADD (negative takes time off) and SET; otherwise it identifies the timer by the length it was set for. */
data class ControlTimer(val action: TimerAction, val label: String?, val duration: Duration?, val all: Boolean) : Command { override val intent = "timer.control" }

data object StartStopwatch : Command { override val intent = "stopwatch.start" }

data object StopStopwatch : Command { override val intent = "stopwatch.stop" }

/** [at] null = kept without a time. [list] is the list name as spoken; [trigger] fires it on a place or the car instead of a time. */
data class CreateReminder(val task: String?, val at: LocalDateTime?, val repeat: Recurrence, val list: String? = null, val trigger: ReminderTrigger? = null) : Command { override val intent = "reminder.create" }

data class ListReminders(val range: DateRange?, val list: String? = null) : Command { override val intent = "reminder.list" }

/** [done] = mark as completed instead of deleting. [until] and [about] are as in [ControlAlarm]. */
data class CancelReminder(
    val query: String?,
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    val list: String? = null,
    val done: Boolean = false,
    val all: Boolean = false,
    val until: LocalDate? = null,
    val about: Boolean = false,
) : Command { override val intent = "reminder.cancel" }

/** Puts back what the last command deleted. It has no words of its own: "undo that" only means this after a deletion. */
data object Restore : Command { override val intent = "cardo.cancel" }

data class CreateNote(val text: String?) : Command { override val intent = "note.create" }

/** [query] searches the notes; null = all of them. */
data class ShowNotes(val query: String? = null) : Command { override val intent = "note.show" }

data class CreateEvent(val title: String?, val start: LocalDateTime?, val duration: Duration?, val allDay: Boolean, val location: String?) : Command { override val intent = "calendar.create" }

data class QueryCalendar(val range: DateRange?, val nextOnly: Boolean, val title: String? = null, val time: LocalTime? = null) : Command { override val intent = "calendar.query" }

/**
 * [title], [date] and [time] identify the event; [newDate] and [newTime] are for MOVE. [title] is as spoken, so match it by
 * its words and not whole. A [time] said without the half of the day is a guess: when nothing matches, try the other.
 */
data class ControlEvent(val action: EventAction, val title: String?, val date: LocalDate?, val time: LocalTime?, val newDate: LocalDate?, val newTime: LocalTime?, val shift: Duration? = null) : Command { override val intent = "calendar.control" }

/** [field] null = the whole contact. */
data class ShowContact(val contact: String?, val field: ContactField?) : Command { override val intent = "contact.query" }

data class OpenApp(val name: String?) : Command { override val intent = "app.open" }

data class OpenCamera(val mode: CameraMode) : Command { override val intent = "camera.open" }

data class Flashlight(val state: Toggle) : Command { override val intent = "device.flashlight" }

data class Volume(val stream: VolumeStream, val action: VolumeAction, val percent: Int?) : Command { override val intent = "device.volume" }

data class Ringer(val mode: RingerMode) : Command { override val intent = "device.ringer" }

data class DoNotDisturb(val state: Toggle, val duration: Duration?) : Command { override val intent = "device.dnd" }

data class Brightness(val action: LevelAction, val percent: Int?) : Command { override val intent = "device.brightness" }

data class OpenPanel(val setting: SettingPanel, val desired: Toggle?) : Command { override val intent = "device.panel" }

data object BatteryLevel : Command { override val intent = "device.battery" }

/** [amount] is for FORWARD and BACK; null = the executor's default jump. */
data class ControlMedia(val action: MediaAction, val amount: Duration? = null) : Command { override val intent = "media.control" }

data class PlayMedia(val query: String?, val app: String?) : Command { override val intent = "media.play" }

data object NowPlaying : Command { override val intent = "media.now" }

data class TellTime(val place: String?) : Command { override val intent = "info.time" }

/** [countdown] = "how many days until [date]?". */
data class TellDate(val date: LocalDate?, val countdown: Boolean = false) : Command { override val intent = "info.date" }

data object Briefing : Command { override val intent = "info.briefing" }

/** [expression] is the normalized spoken expression text, parsed by `MathParser`. */
data class Calculate(val expression: String?) : Command { override val intent = "calc.evaluate" }

/**
 * [from] and [to] are unit phrases as spoken, resolved by `Units.resolve`, or currencies as spoken (or ISO 4217
 * codes), resolved by `Currencies.resolve`. It is about money when BOTH resolve as currencies, else about units ("pounds"
 * is in both). Local answers (time, date, calc, convert) are executed by `:actions`
 * using `:brain` parsers.
 */
data class ConvertUnits(val value: Double?, val from: String?, val to: String?) : Command { override val intent = "convert.units" }

data class WebSearch(val query: String?) : Command { override val intent = "web.search" }

/** Only [topic] goes online; [question] is the normalized sentence, for the hand-off. */
data class AskFact(val topic: String?, val aspect: FactAspect, val question: String) : Command { override val intent = "knowledge.query" }

/** [to] is the language as spoken. */
data class Translate(val text: String?, val to: String?) : Command { override val intent = "translate.text" }

/** [place] null = the home city; the executor answers [ActionResult.NeedsSlot] when there is none yet. */
data class Weather(val place: String?, val range: DateRange?, val aspect: WeatherAspect) : Command { override val intent = "weather.query" }

data class MapsSearch(val query: String?) : Command { override val intent = "maps.search" }

data class Directions(val destination: String?, val mode: TravelMode) : Command { override val intent = "maps.directions" }

data class Parking(val action: ParkingAction) : Command { override val intent = "maps.parking" }

data object Help : Command { override val intent = "cardo.help" }

/**
 * Handled by the dialog, with one exception: "undo that" right after saving a note runs it with the note's id as the
 * chosen [Choice], and the executor deletes that note ([Outcome.NoteDeleted]).
 */
data object Cancel : Command { override val intent = "cardo.cancel" }

data object Yes : Command { override val intent = "cardo.yes" }

data object No : Command { override val intent = "cardo.no" }

data object Repeat : Command { override val intent = "cardo.repeat" }

/** [page] null = the main settings screen. Nothing changes by voice; the page is only opened. */
data class OpenCardoSettings(val page: CardoPage?) : Command { override val intent = "cardo.settings" }

data object Greeting : Command { override val intent = "chitchat.greeting" }

data object Thanks : Command { override val intent = "chitchat.thanks" }

data object Identity : Command { override val intent = "chitchat.identity" }

data object Joke : Command { override val intent = "chitchat.joke" }

/** [max] is the highest number for DICE and NUMBER; null = 6 and 100. */
data class PickRandom(val kind: RandomKind, val max: Int?) : Command { override val intent = "chitchat.random" }

data class OutOfScope(val text: String) : Command { override val intent = "out_of_scope" }
