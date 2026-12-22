package io.github.sodafmr.cardo.brain.schema

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

/** What an executor did, language-free; Brain turns it into words. */
sealed interface Outcome {
    /** [premium] = the number costs more than a normal call. */
    data class CallStarted(val name: String?, val digits: String, val label: NumberLabel?, val premium: Boolean = false) : Outcome

    /** Newest first. */
    data class CallHistoryListed(val entries: List<CallEntry>) : Outcome

    /** [name] null = an unknown caller. */
    data class CallControlled(val action: CallAction, val name: String?) : Outcome

    /** [appLabel] names an app that is ANY, and [parts] is how many text messages it takes. */
    data class MessageSent(val recipientName: String?, val app: MessagingApp, val appLabel: String? = null, val parts: Int = 1) : Outcome

    data class MessagesRead(val messages: List<IncomingMessage>) : Outcome

    /** [silent] = the phone's alarm volume is at zero, so nobody would hear it. */
    data class AlarmSet(val alarm: AlarmItem, val silent: Boolean = false) : Outcome

    data class NextAlarmIs(val at: LocalDateTime?) : Outcome

    data class AlarmsListed(val alarms: List<AlarmItem>) : Outcome

    /** [alarms] as they are after the change (for DELETE, as they were). */
    data class AlarmChanged(val action: AlarmAction, val alarms: List<AlarmItem>) : Outcome

    data class TimerSet(val timer: TimerItem) : Outcome

    data class TimersListed(val timers: List<TimerItem>) : Outcome

    /** [timers] as they are after the change (for CANCEL, as they were). */
    data class TimerChanged(val action: TimerAction, val timers: List<TimerItem>) : Outcome

    data class StopwatchStarted(val at: Instant) : Outcome

    data class StopwatchStopped(val elapsed: Duration) : Outcome

    data class ReminderCreated(val id: Long, val task: String, val at: LocalDateTime?, val repeat: Recurrence, val list: String? = null, val trigger: ReminderTrigger? = null) : Outcome

    data class RemindersListed(val reminders: List<ReminderItem>) : Outcome

    data class ReminderCancelled(val task: String, val done: Boolean = false, val count: Int = 1) : Outcome

    /** What the last command deleted is back. */
    data object Restored : Outcome

    data class NoteCreated(val id: Long, val text: String) : Outcome

    data object NoteDeleted : Outcome

    data class EventCreated(val id: Long, val title: String, val start: LocalDateTime, val end: LocalDateTime, val calendarName: String) : Outcome

    data class EventsListed(val range: DateRange, val events: List<EventItem>) : Outcome

    /** [event] as it is after the change (for DELETE, as it was). */
    data class EventChanged(val action: EventAction, val event: EventItem) : Outcome

    /** [values] as stored in the contact; a birthday is ISO (`1990-05-12`, or `--05-12` without the year). */
    data class ContactIs(val name: String, val field: ContactField, val values: List<String>) : Outcome

    data class AppOpened(val label: String) : Outcome

    data class DeviceChanged(val setting: DeviceSetting, val on: Boolean? = null, val percent: Int? = null, val ringer: RingerMode? = null) : Outcome

    /** [switched] is the new state when Cardo could change it itself and no panel was needed. */
    data class PanelOpened(val setting: SettingPanel, val switched: Boolean? = null) : Outcome

    data class Battery(val percent: Int, val charging: Boolean) : Outcome

    data class MediaDone(val action: MediaAction) : Outcome

    data class NowPlayingIs(val title: String, val artist: String?, val appLabel: String) : Outcome

    data class TimeIs(val time: ZonedDateTime, val place: String?) : Outcome

    data class DateIs(val date: LocalDate) : Outcome

    /** [days] is negative for a past date. */
    data class DaysUntil(val date: LocalDate, val days: Long) : Outcome

    data class Computed(val expression: String, val result: Double) : Outcome

    data class Converted(val value: Double, val from: String, val result: Double, val to: String) : Outcome

    /** [from] and [to] are ISO 4217 codes; [asOf] is the date of the rate. */
    data class MoneyConverted(val value: Double, val from: String, val result: Double, val to: String, val asOf: LocalDate) : Outcome

    /** [days] are the days asked for, in order, never empty. The `now` values are null when today is not one of them. */
    data class WeatherIs(val place: String, val nowC: Int?, val feelsC: Int?, val nowSky: Sky?, val days: List<DayForecast>, val aspect: WeatherAspect) : Outcome

    /**
     * One of [text], [date], [amount] is set. [text] is the summary, or the name for CAPITAL, AUTHOR, CREATOR and
     * LEADER. [unit] is a `Units` id, null for people and years.
     */
    data class FactIs(val title: String, val aspect: FactAspect, val text: String?, val date: LocalDate?, val amount: Double?, val unit: String?, val url: String) : Outcome

    /** [value] is 1 for heads and 2 for tails with COIN. */
    data class RandomPicked(val kind: RandomKind, val value: Int) : Outcome

    data class HandedOff(val appLabel: String, val query: String?, val reason: HandoffReason? = null) : Outcome

    /** Something was opened on screen (notes, camera, a settings page...). */
    data object Screen : Outcome
}

data class CallEntry(val name: String?, val digits: String, val at: LocalDateTime, val missed: Boolean, val outgoing: Boolean = false)

/**
 * [text] null = a verification code, which Cardo never shows or speaks; the executor drops it before building this.
 * [matched] false = the sender could not be tied to a contact, so the name is only what the sender chose.
 */
data class IncomingMessage(
    val key: String,
    val app: MessagingApp,
    val appLabel: String,
    val sender: UntrustedText,
    val text: UntrustedText?,
    val at: LocalDateTime,
    val canReply: Boolean,
    val matched: Boolean = true,
)

/** [date] is null for a repeating alarm. */
data class AlarmItem(val id: Long, val time: LocalTime, val date: LocalDate?, val repeat: Recurrence, val label: String?, val enabled: Boolean)

/** [endsAt] null = paused. */
data class TimerItem(val id: Long, val total: Duration, val remaining: Duration, val endsAt: Instant?, val label: String?)

data class ReminderItem(val id: Long, val task: String, val at: LocalDateTime?, val repeat: Recurrence, val list: String? = null, val trigger: ReminderTrigger? = null)

data class EventItem(val id: Long, val title: String, val start: LocalDateTime, val end: LocalDateTime, val allDay: Boolean, val location: String?)

data class DayForecast(val date: LocalDate, val sky: Sky, val minC: Int, val maxC: Int, val rainPercent: Int?, val windKmh: Int, val sunrise: LocalTime, val sunset: LocalTime)

sealed interface ActionResult {
    data class Done(val outcome: Outcome) : ActionResult

    /** Which contact / number / app. */
    data class NeedsChoice(val slot: String, val options: List<Choice>) : ActionResult

    /** Read back before acting. [chosen] is the one that was read back, so that the "yes" is about that one. */
    data class NeedsConfirmation(val command: Command, val preview: Outcome?, val chosen: Choice? = null) : ActionResult

    /**
     * Only the executor knows this value is missing, such as the home city for the weather. The dialog asks, and runs
     * the command again with the value filled in and `chosen = Choice(id = slot, label = answer)`, so the executor
     * can tell an answer to its question (and store it) from a value the user gave unasked.
     */
    data class NeedsSlot(val slot: String) : ActionResult

    data class NeedsPermission(val permission: CardoPermission) : ActionResult

    data class NeedsUnlock(val command: Command) : ActionResult

    /** [suggestion] is the closest match (e.g. a contact name), when there is one. */
    data class Failed(val reason: FailReason, val detail: String? = null, val suggestion: String? = null) : ActionResult
}

/**
 * `Choice.id` must fully identify what was resolved: for a phone-number choice it is the ContactsContract data
 * row id (which implies the contact); for a contact choice the contact id; for an app the package name; for an
 * alarm, timer, reminder, note or event its id. Executors re-resolve everything from the latest `chosen` alone.
 *
 * [label] is a proper name (contact/app/reminder text, language-neutral); language-dependent words come from
 * [numberLabel], which Brain localizes.
 *
 * Contact rows carry their kind (`contact:12`, `phone:34`, `email:56`), and an event its start (`78@1766394000000`), which
 * tells apart the days of one that repeats.
 */
data class Choice(val id: String, val label: String, val detail: String?, val numberLabel: NumberLabel? = null)

/** ONLINE is Cardo's own consent to look things up on the internet, asked by voice or button; the rest are system permissions. */
enum class CardoPermission {
    MICROPHONE, CONTACTS, CALL_PHONE, CALL_LOG, ANSWER_CALLS, SMS, CALENDAR, NOTIFICATIONS_POST, NOTIFICATION_ACCESS, DND_ACCESS, WRITE_SETTINGS,
    EXACT_ALARMS, FULL_SCREEN_ALARMS, CAR, ONLINE,
}

/** NOT_FOUND = no such alarm, timer, reminder, event or note, or nothing playing. */
enum class FailReason { NOT_FOUND_CONTACT, NOT_FOUND_APP, NOT_FOUND, NO_HANDLER_APP, NO_NUMBER, NOTHING_TO_READ, NOTHING_TO_REPLY, NOT_SUPPORTED, INVALID_VALUE, ERROR }

/**
 * Executors own `NeedsConfirmation` (they hold the resolved readback: recipient name, number) for CallNumber, CallLast,
 * SendMessage, ReplyMessage and ControlEvent. An emergency number is never placed: it opens the dialer with the
 * number filled in ([Outcome.HandedOff]). The lock-screen policy is applied by a wrapper executor in `:app`; an executor
 * returns `NeedsUnlock` only when it finds out on the way that it has to open another app or ask for the online consent.
 * With `NeedsConfirmation` and a [Outcome.HandedOff] as preview it asks before opening the browser for somebody who keeps
 * Cardo offline. Values the dialog can see are missing (e.g. an event without a time) are asked before
 * `Run`, never confirmed by executors; [ActionResult.NeedsSlot] is for the ones only the executor knows about.
 *
 * "Undo that" arrives as the matching command with the id of what was just created as `chosen` and `confirmed = true`:
 * ControlAlarm(DELETE), ControlTimer(CANCEL), CancelReminder, ControlEvent(DELETE) or Cancel (a note).
 */
interface ActionExecutor {
    suspend fun execute(command: Command, chosen: Choice? = null, confirmed: Boolean = false): ActionResult
}
