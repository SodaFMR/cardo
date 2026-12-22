package io.github.sodafmr.cardo.actions.calendar

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.rows
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.actions.text
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.match.Words
import io.github.sodafmr.cardo.brain.match.otherHalf
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.ControlEvent
import io.github.sodafmr.cardo.brain.schema.CreateEvent
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.EventAction
import io.github.sodafmr.cardo.brain.schema.EventItem
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.QueryCalendar
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A calendar the user could pick in the settings. */
data class CalendarInfo(val id: Long, val name: String, val account: String, val writable: Boolean, val main: Boolean, val visible: Boolean)

/** One occurrence. [begin] is the exact start in the provider, which identifies it among the ones of a repeating event. */
private class Occurrence(val item: EventItem, val begin: Long, val end: Long, val repeats: Boolean, val editable: Boolean) {
    val choiceId get() = "${item.id}@$begin"
}

class CalendarActions internal constructor(private val env: ActionEnv) {
    private val resolver: ContentResolver get() = env.context.contentResolver
    private val zone: ZoneId get() = env.clock.zone

    /** For the settings; empty without permission. */
    fun calendars(): List<CalendarInfo> =
        if (!env.permissions.has(CardoPermission.CALENDAR)) {
            emptyList()
        } else {
            resolver.rows(Calendars.CONTENT_URI, arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.CALENDAR_ACCESS_LEVEL, Calendars.IS_PRIMARY, Calendars.VISIBLE)) {
                CalendarInfo(it.getLong(0), it.text(1).orEmpty(), it.text(2).orEmpty(), it.getInt(3) >= Calendars.CAL_ACCESS_CONTRIBUTOR, it.getInt(4) != 0, it.getInt(5) != 0)
            }
        }

    internal fun create(command: CreateEvent): ActionResult {
        val title = command.title?.ifBlank { null } ?: stop(ActionResult.NeedsSlot("event_title"))
        val start = command.start ?: stop(ActionResult.NeedsSlot("datetime"))
        env.require(CardoPermission.CALENDAR)
        val writable = calendars().filter { it.writable }
        val calendar = writable.firstOrNull { it.id == env.settings.calendarId } ?: writable.filter { it.visible }.let { shown -> shown.firstOrNull { it.main } ?: shown.firstOrNull() } ?: fail(FailReason.NOT_SUPPORTED)
        val end = if (command.allDay) start.toLocalDate().plusDays(maxOf(1, command.duration?.toDays() ?: 1)).atStartOfDay() else start + (command.duration ?: DEFAULT_LENGTH)
        val values = times(if (command.allDay) start.toLocalDate().atStartOfDay() else start, end, command.allDay).apply {
            put(Events.CALENDAR_ID, calendar.id)
            put(Events.TITLE, title)
            command.location?.let { put(Events.EVENT_LOCATION, it) }
        }
        val id = resolver.insert(Events.CONTENT_URI, values)?.let(ContentUris::parseId) ?: fail(FailReason.ERROR)
        return Done(Outcome.EventCreated(id, title, start, end, calendar.name))
    }

    internal fun query(command: QueryCalendar): ActionResult {
        env.require(CardoPermission.CALENDAR)
        val searching = command.nextOnly || command.title != null
        val range = command.range ?: DateRange(env.today, if (searching) env.today.plusDays(AHEAD) else env.today)
        val now = env.now
        var found = occurrences(range)
        if (command.nextOnly) found = found.filter { it.item.start > now }.let { ahead -> ahead.filter { !it.item.allDay }.ifEmpty { ahead } }
        command.title?.let { title -> found = Words.find(title, found.filter { it.item.end > now || command.range != null }) { it.item.title } }
        command.time?.let { time -> found = at(time, found).first }
        if (command.nextOnly) found = found.take(1)
        return Done(Outcome.EventsListed(range, found.map { it.item }))
    }

    internal fun control(command: ControlEvent, chosen: Choice?, confirmed: Boolean): ActionResult {
        env.require(CardoPermission.CALENDAR)
        val byId = chosen?.let(::byChoice)
        var shifted = false
        val target = byId ?: run {
            val range = command.date?.let { DateRange(it, it) } ?: DateRange(env.today, env.today.plusDays(AHEAD))
            var found = occurrences(range).filter { command.date != null || it.item.end > env.now }
            command.title?.let { title -> found = Words.find(title, found) { it.item.title } }
            command.time?.let { time -> at(time, found).let { (events, other) -> found = events; shifted = other } }
            // Of an event that repeats, the next one.
            val events = found.distinctBy { it.item.id }
            when {
                events.isEmpty() -> fail(FailReason.NOT_FOUND)
                events.size == 1 || (command.title == null && command.date == null && command.time == null) -> events.first()
                else -> stop(ActionResult.NeedsChoice("event_title", events.take(MAX_CHOICES).map { Choice(it.choiceId, it.item.title, said(it.item.start)) }))
            }
        }
        if (!target.editable) fail(FailReason.NOT_SUPPORTED)

        val old = target.item
        val newTime = if (shifted) command.newTime?.otherHalf() ?: command.newTime else command.newTime
        val new = if (command.action == EventAction.DELETE) old else moved(old, command.newDate, newTime, command.shift)
        if (!confirmed) {
            // Exactly this one, so that "my next event" is still the same after the "yes".
            val exact = command.copy(title = old.title, date = old.start.toLocalDate(), time = old.start.toLocalTime().takeIf { !old.allDay }, newTime = newTime)
            return ActionResult.NeedsConfirmation(exact, Outcome.EventChanged(command.action, new))
        }
        val done = when (command.action) {
            EventAction.DELETE -> delete(target)
            EventAction.MOVE -> move(target, new)
        }
        return if (done) Done(Outcome.EventChanged(command.action, new)) else ActionResult.Failed(FailReason.ERROR)
    }

    private fun moved(old: EventItem, date: LocalDate?, time: LocalTime?, shift: Duration?): EventItem {
        if (shift != null) return old.copy(start = old.start + shift, end = old.end + shift).also { if (it.start <= env.now) fail(FailReason.INVALID_VALUE) }
        if (date == null && time == null) stop(ActionResult.NeedsSlot("new_datetime"))
        val day = date ?: old.start.toLocalDate()
        if (old.allDay && time == null) return old.copy(start = day.atStartOfDay(), end = day.atStartOfDay() + Duration.between(old.start, old.end))
        val start = day.atTime(time ?: old.start.toLocalTime())
        if (start <= env.now) fail(FailReason.INVALID_VALUE)
        return old.copy(start = start, end = start + if (old.allDay) DEFAULT_LENGTH else Duration.between(old.start, old.end), allDay = false)
    }

    /** Of an event that repeats, only this occurrence changes. */
    private fun move(target: Occurrence, new: EventItem): Boolean {
        val values = times(new.start, new.end, new.allDay)
        if (!target.repeats) return resolver.update(event(target), values, null, null) > 0
        // The provider takes the length of an exception and works out its end.
        val seconds = (values.getAsLong(Events.DTEND) - values.getAsLong(Events.DTSTART)) / 1000
        values.remove(Events.DTEND)
        values.put(Events.DURATION, "P${seconds}S")
        values.put(Events.ORIGINAL_INSTANCE_TIME, target.begin)
        return resolver.insert(exception(target), values) != null
    }

    private fun delete(target: Occurrence): Boolean {
        if (!target.repeats) return resolver.delete(event(target), null, null) > 0
        val values = ContentValues().apply {
            put(Events.ORIGINAL_INSTANCE_TIME, target.begin)
            put(Events.STATUS, Events.STATUS_CANCELED)
        }
        return resolver.insert(exception(target), values) != null
    }

    private fun event(target: Occurrence): Uri = ContentUris.withAppendedId(Events.CONTENT_URI, target.item.id)

    private fun exception(target: Occurrence): Uri = ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, target.item.id)

    /** All-day events are stored from midnight to midnight in UTC. */
    private fun times(start: LocalDateTime, end: LocalDateTime, allDay: Boolean) = ContentValues().apply {
        val at: ZoneId = if (allDay) ZoneOffset.UTC else zone
        put(Events.DTSTART, start.atZone(at).toInstant().toEpochMilli())
        put(Events.DTEND, end.atZone(at).toInstant().toEpochMilli())
        put(Events.ALL_DAY, if (allDay) 1 else 0)
        put(Events.EVENT_TIMEZONE, if (allDay) "UTC" else zone.id)
    }

    /** The events at [time]: that start then, or are going on. When there is none, those of twelve hours later, and true. */
    private fun at(time: LocalTime, among: List<Occurrence>): Pair<List<Occurrence>, Boolean> {
        fun on(t: LocalTime) = among.filter { !it.item.allDay && it.item.start.toLocalTime() == t }.ifEmpty {
            among.filter { !it.item.allDay && it.item.start < it.item.start.toLocalDate().atTime(t) && it.item.start.toLocalDate().atTime(t) < it.item.end }
        }
        val stated = on(time)
        if (stated.isNotEmpty()) return stated to false
        return on(time.otherHalf() ?: return stated to false).let { it to it.isNotEmpty() }
    }

    private fun byChoice(chosen: Choice): Occurrence? {
        val id = chosen.id.substringBefore('@').toLongOrNull() ?: return null
        val begin = chosen.id.substringAfter('@', "").toLongOrNull()
            ?: resolver.rows(ContentUris.withAppendedId(Events.CONTENT_URI, id), arrayOf(Events.DTSTART)) { it.getLong(0) }.firstOrNull()
            ?: return null
        return instances(begin, begin + 1).firstOrNull { it.item.id == id && it.begin == begin }
    }

    private fun occurrences(range: DateRange): List<Occurrence> {
        val from = range.start.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = range.endInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        // All-day events are in UTC, so near midnight Android also gives those of the day before or after.
        return instances(from, to).filter { it.item.start.toLocalDate() <= range.endInclusive && (it.item.end > range.start.atStartOfDay() || it.item.start.toLocalDate() == range.start) }
    }

    private fun instances(from: Long, to: Long): List<Occurrence> {
        val uri = Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from) }.also { ContentUris.appendId(it, to) }.build()
        val columns = arrayOf(
            Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.EVENT_LOCATION, Instances.RRULE, Instances.RDATE,
            Instances.CALENDAR_ACCESS_LEVEL, Instances.IS_ORGANIZER, Instances.GUESTS_CAN_MODIFY, Instances.SELF_ATTENDEE_STATUS, Instances.STATUS,
        )
        return resolver.rows(uri, columns, "${Instances.VISIBLE} = 1", order = "${Instances.BEGIN} ASC") {
            val declined = it.getInt(11) == Attendees.ATTENDEE_STATUS_DECLINED || (!it.isNull(12) && it.getInt(12) == Instances.STATUS_CANCELED)
            if (declined) return@rows null
            val allDay = it.getInt(4) != 0
            val at: ZoneId = if (allDay) ZoneOffset.UTC else zone
            fun local(millis: Long) = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), at)
            // Null means that the calendar does not say, as in one kept on the phone.
            val mine = it.isNull(9) || it.getInt(9) != 0 || it.getInt(10) != 0
            Occurrence(
                EventItem(it.getLong(0), it.text(1).orEmpty(), local(it.getLong(2)), local(it.getLong(3)), allDay, it.text(5)),
                begin = it.getLong(2),
                end = it.getLong(3),
                repeats = it.text(6) != null || it.text(7) != null,
                editable = it.getInt(8) >= Calendars.CAL_ACCESS_CONTRIBUTOR && mine,
            )
        }.filterNotNull().sortedBy { it.item.start }
    }

    private fun said(at: LocalDateTime): String = DateTimeFormatter.ofPattern(if (env.lang() == Lang.ES) "EEEE d 'de' MMMM H:mm" else "EEEE, MMMM d h:mm a", if (env.lang() == Lang.ES) Locale.forLanguageTag("es") else Locale.ENGLISH).format(at)

    private companion object {
        val DEFAULT_LENGTH: Duration = Duration.ofHours(1)

        /** How many days ahead to look for an event nobody gave a date for. */
        const val AHEAD = 90L
        const val MAX_CHOICES = 5
    }
}
