package io.github.sodafmr.cardo.actions.calendar

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import io.github.sodafmr.cardo.actions.ActionsTest
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.ControlEvent
import io.github.sodafmr.cardo.brain.schema.CreateEvent
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.EventAction
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.QueryCalendar
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric

class CalendarTest : ActionsTest() {
    private val today = LocalDate.of(2026, 12, 22)
    private lateinit var phone: FakeCalendar

    @Before
    fun calendar() {
        phone = Robolectric.buildContentProvider(FakeCalendar::class.java).create(CalendarContract.AUTHORITY).get()
    }

    private fun millis(at: LocalDateTime) = at.atZone(clock.zone).toInstant().toEpochMilli()

    private fun event(id: Long, title: String, at: LocalDateTime, minutes: Long = 60, repeats: Boolean = false, mine: Boolean = true, declined: Boolean = false) {
        phone.instances += mapOf(
            Instances.EVENT_ID to id, Instances.TITLE to title, Instances.BEGIN to millis(at), Instances.END to millis(at.plusMinutes(minutes)), Instances.ALL_DAY to 0,
            Instances.RRULE to if (repeats) "FREQ=WEEKLY" else null, Instances.CALENDAR_ACCESS_LEVEL to Calendars.CAL_ACCESS_OWNER, Instances.IS_ORGANIZER to if (mine) 1 else 0,
            Instances.GUESTS_CAN_MODIFY to 0, Instances.SELF_ATTENDEE_STATUS to if (declined) Attendees.ATTENDEE_STATUS_DECLINED else 0,
        )
    }

    private fun holiday(id: Long, title: String, day: LocalDate) {
        val start = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        phone.instances += mapOf(Instances.EVENT_ID to id, Instances.TITLE to title, Instances.BEGIN to start, Instances.END to start + Duration.ofDays(1).toMillis(), Instances.ALL_DAY to 1, Instances.CALENDAR_ACCESS_LEVEL to Calendars.CAL_ACCESS_OWNER)
    }

    private fun titles(command: QueryCalendar) = done<Outcome.EventsListed>(command).events.map { it.title }

    @Test
    fun `creates in the chosen calendar, or in the main one`() {
        val command = CreateEvent("Dentist", LocalDateTime.of(2026, 12, 23, 17, 0), Duration.ofMinutes(30), allDay = false, location = "Calle Sol 3")
        val made = done<Outcome.EventCreated>(command)
        assertEquals(Outcome.EventCreated(100, "Dentist", LocalDateTime.of(2026, 12, 23, 17, 0), LocalDateTime.of(2026, 12, 23, 17, 30), "Personal"), made)
        val (uri, values) = phone.changes.single()
        assertEquals("insert ${Events.CONTENT_URI}", uri)
        assertEquals(listOf<Any>(2L, "Dentist", "Calle Sol 3", millis(LocalDateTime.of(2026, 12, 23, 17, 0)), millis(LocalDateTime.of(2026, 12, 23, 17, 30)), "Europe/Madrid"), listOf(Events.CALENDAR_ID, Events.TITLE, Events.EVENT_LOCATION, Events.DTSTART, Events.DTEND, Events.EVENT_TIMEZONE).map { values!![it] })
        settings.calendarId = 3
        assertEquals("Work", done<Outcome.EventCreated>(command).calendarName)
        settings.calendarId = 1 // Read only, so the main one again.
        assertEquals("Personal", done<Outcome.EventCreated>(command).calendarName)
    }

    @Test
    fun `an all-day event is midnight to midnight in UTC`() {
        done<Outcome.EventCreated>(CreateEvent("Holiday", LocalDateTime.of(2026, 12, 24, 0, 0), null, allDay = true, location = null))
        val values = phone.changes.single().second!!
        val start = LocalDate.of(2026, 12, 24).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        assertEquals(listOf<Any>(start, start + 86_400_000, 1, "UTC"), listOf(Events.DTSTART, Events.DTEND, Events.ALL_DAY, Events.EVENT_TIMEZONE).map { values[it] })
    }

    @Test
    fun `needs the calendar`() {
        granted -= CardoPermission.CALENDAR
        assertNeeds(CardoPermission.CALENDAR, QueryCalendar(null, nextOnly = false))
        assertNeeds(CardoPermission.CALENDAR, ControlEvent(EventAction.DELETE, "x", null, null, null, null))
        assertEquals(emptyList<CalendarInfo>(), actions.calendar.calendars())
    }

    @Test
    fun `lists the day without what was declined`() {
        event(1, "Standup", today.atTime(9, 0))
        event(2, "Lunch with Ana", today.atTime(14, 0))
        event(3, "Party", today.atTime(22, 0), declined = true)
        event(4, "Gym", today.plusDays(1).atTime(18, 0))
        holiday(5, "Lottery day", today)
        holiday(6, "Tomorrow's holiday", today.plusDays(1))
        assertEquals(listOf("Lottery day", "Standup", "Lunch with Ana"), titles(QueryCalendar(null, nextOnly = false)))
        assertEquals("not the holiday and not the one that is over", listOf("Lunch with Ana"), titles(QueryCalendar(null, nextOnly = true)))
        assertEquals(listOf("Gym"), titles(QueryCalendar(null, nextOnly = false, title = "the gym")))
        assertEquals("two said without the half of the day", listOf("Lunch with Ana"), titles(QueryCalendar(DateRange(today, today), nextOnly = false, time = LocalTime.of(2, 0))))
    }

    @Test
    fun `moves an event after a yes, and exactly that one`() {
        event(7, "Dentist", today.plusDays(1).atTime(17, 0), minutes = 30)
        val command = ControlEvent(EventAction.MOVE, "dentist", null, null, today.plusDays(2), LocalTime.of(18, 0))
        val question = run(command) as ActionResult.NeedsConfirmation
        assertEquals(LocalDateTime.of(2026, 12, 24, 18, 0), (question.preview as Outcome.EventChanged).event.start)
        assertEquals(emptyList<Pair<String, ContentValues?>>(), phone.changes)

        // Another one with that title appears before the "yes".
        event(8, "Dentist", today.atTime(16, 0))
        done<Outcome.EventChanged>(question.command, confirmed = true)
        val (uri, values) = phone.changes.single()
        assertEquals("update ${ContentUris.withAppendedId(Events.CONTENT_URI, 7)}", uri)
        assertEquals(millis(LocalDateTime.of(2026, 12, 24, 18, 30)), values!!.getAsLong(Events.DTEND))
    }

    @Test
    fun `of an event that repeats only that day changes`() {
        event(9, "Yoga", today.plusDays(1).atTime(19, 0), repeats = true)
        event(9, "Yoga", today.plusDays(8).atTime(19, 0), repeats = true)
        done<Outcome.EventChanged>(ControlEvent(EventAction.DELETE, "yoga", null, null, null, null), confirmed = true)
        done<Outcome.EventChanged>(ControlEvent(EventAction.MOVE, "yoga", null, null, null, LocalTime.of(20, 0)), confirmed = true)
        val (deleted, moved) = phone.changes
        val exception = "insert ${ContentUris.withAppendedId(Events.CONTENT_EXCEPTION_URI, 9)}"
        assertEquals(listOf(exception, exception), listOf(deleted.first, moved.first))
        assertEquals(listOf<Any>(millis(today.plusDays(1).atTime(19, 0)), Events.STATUS_CANCELED), listOf(Events.ORIGINAL_INSTANCE_TIME, Events.STATUS).map { deleted.second!![it] })
        assertEquals("P3600S", moved.second!!.getAsString(Events.DURATION))
        assertNull("the provider refuses an end here", moved.second!!.getAsLong(Events.DTEND))
    }

    @Test
    fun `an event of somebody else stays as it is`() {
        event(10, "Board meeting", today.atTime(12, 0), mine = false)
        assertFails(FailReason.NOT_SUPPORTED, ControlEvent(EventAction.DELETE, "board meeting", null, null, null, null))
        assertFails(FailReason.NOT_FOUND, ControlEvent(EventAction.DELETE, "wedding", null, null, null, null))
    }

    @Test
    fun `two that fit are a question whose answer is enough`() {
        event(11, "Call with Luis", today.atTime(12, 0))
        event(12, "Call with Marta", today.atTime(13, 0))
        val command = ControlEvent(EventAction.DELETE, "call", null, null, null, null)
        val question = run(command) as ActionResult.NeedsChoice
        val confirmation = run(command, chosen = question.options[1]) as ActionResult.NeedsConfirmation
        assertEquals("Call with Marta", (confirmation.preview as Outcome.EventChanged).event.title)
        done<Outcome.EventChanged>(confirmation.command, chosen = question.options[1], confirmed = true)
        assertEquals("delete ${ContentUris.withAppendedId(Events.CONTENT_URI, 12)}", phone.changes.single().first)
    }
}

/** The calendar of a phone, with the few columns that matter, and a list of what was changed in it. */
class FakeCalendar : ContentProvider() {
    val instances = mutableListOf<Map<String, Any?>>()
    val changes = mutableListOf<Pair<String, ContentValues?>>()

    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?): Cursor {
        val rows = when (uri.pathSegments.first()) {
            "calendars" -> listOf("Birthdays" to Calendars.CAL_ACCESS_READ, "Personal" to Calendars.CAL_ACCESS_OWNER, "Work" to Calendars.CAL_ACCESS_CONTRIBUTOR).mapIndexed { i, (name, access) ->
                mapOf(Calendars._ID to i + 1L, Calendars.CALENDAR_DISPLAY_NAME to name, Calendars.CALENDAR_ACCESS_LEVEL to access, Calendars.IS_PRIMARY to if (name == "Personal") 1 else 0, Calendars.VISIBLE to 1)
            }
            "instances" -> {
                val (from, to) = uri.pathSegments.takeLast(2).map(String::toLong)
                instances.filter { it[Instances.BEGIN] as Long <= to && it[Instances.END] as Long > from }
            }
            else -> instances.filter { it[Instances.EVENT_ID] == ContentUris.parseId(uri) }.map { mapOf(Events.DTSTART to it[Instances.BEGIN]) }
        }
        return MatrixCursor(projection).also { cursor -> for (row in rows) cursor.addRow(projection!!.map(row::get)) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        changes += "insert $uri" to values
        return ContentUris.withAppendedId(Events.CONTENT_URI, 100)
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?): Int {
        changes += "update $uri" to values
        return 1
    }

    override fun delete(uri: Uri, selection: String?, args: Array<String>?): Int {
        changes += "delete $uri" to null
        return 1
    }

    override fun getType(uri: Uri): String? = null
}
