package io.github.sodafmr.cardo.brain.match

import io.github.sodafmr.cardo.brain.schema.AlarmAction
import io.github.sodafmr.cardo.brain.schema.AlarmItem
import io.github.sodafmr.cardo.brain.schema.CancelReminder
import io.github.sodafmr.cardo.brain.schema.ControlAlarm
import io.github.sodafmr.cardo.brain.schema.ControlTimer
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.ReminderItem
import io.github.sodafmr.cardo.brain.schema.TimerAction
import io.github.sodafmr.cardo.brain.schema.TimerItem
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A change runs at once only when one thing is exactly what was said; [sure] is written after the ids that were found. */
class TargetsTest {
    private val tomorrow = LocalDate.of(2026, 11, 5)
    private val once = Recurrence(emptySet())
    private val alarms = listOf(
        AlarmItem(1, LocalTime.of(7, 0), tomorrow, once, null, true),
        AlarmItem(2, LocalTime.of(19, 30), tomorrow, once, "pasta", true),
        AlarmItem(3, LocalTime.of(6, 45), null, Recurrence(DayOfWeek.entries.take(5).toSet()), "work", true),
        AlarmItem(4, LocalTime.of(9, 0), tomorrow.plusDays(2), once, "gym", false),
    )

    private fun alarm(time: LocalTime? = null, date: LocalDate? = null, label: String? = null, action: AlarmAction = AlarmAction.DELETE, about: Boolean = false, until: LocalDate? = null) =
        Targets.alarms(ControlAlarm(action, time, date, label, null, false, until, about), alarms).let { it.found.map(AlarmItem::id) to it.sure }

    @Test
    fun `an alarm is sure only by its own time, day and name`() {
        assertEquals(listOf(1L) to true, alarm(LocalTime.of(7, 0)))
        assertEquals(listOf(2L) to true, alarm(label = "the pasta"))
        assertEquals(emptyList<Long>() to false, alarm(LocalTime.of(8, 0)))
        // "Seven thirty" was said, and there is only one in the evening.
        assertEquals(listOf(2L) to false, alarm(LocalTime.of(7, 30)))
        // Part of its name, one day of the ones it repeats on, and a part of the day.
        assertEquals(listOf(3L) to false, alarm(date = tomorrow, time = LocalTime.of(6, 45)))
        assertEquals(listOf(1L, 3L) to false, alarm(date = tomorrow, time = LocalTime.of(8, 0), about = true))
        assertEquals(listOf(1L, 2L, 3L, 4L) to false, alarm(date = tomorrow, until = tomorrow.plusDays(2)))
        assertEquals(listOf(1L, 2L, 3L, 4L) to false, alarm())
    }

    @Test
    fun `switching on and off looks at the ones it can change`() {
        assertEquals(listOf(4L) to true, alarm(action = AlarmAction.ON))
        assertEquals(listOf(1L, 2L, 3L) to false, alarm(action = AlarmAction.OFF))
    }

    @Test
    fun timers() {
        val timers = listOf(TimerItem(1, Duration.ofMinutes(10), Duration.ofMinutes(4), null, "pasta"), TimerItem(2, Duration.ofMinutes(5), Duration.ofMinutes(4), null, null))
        fun timer(action: TimerAction, label: String?, length: Duration?) = Targets.timers(ControlTimer(action, label, length, false), timers).let { it.found.map(TimerItem::id) to it.sure }
        assertEquals(listOf(1L) to true, timer(TimerAction.CANCEL, "pasta", null))
        assertEquals(listOf(2L) to true, timer(TimerAction.CANCEL, null, Duration.ofMinutes(5)))
        assertEquals(listOf(1L, 2L) to false, timer(TimerAction.ADD, null, Duration.ofMinutes(5)))
        assertEquals(emptyList<Long>() to false, timer(TimerAction.CANCEL, "rice", null))
    }

    @Test
    fun reminders() {
        val reminders = listOf("buy milk", "buy milk and eggs", "call mom's doctor").mapIndexed { n, task -> ReminderItem(n + 1L, task, null, once) }
        fun reminder(query: String) = Targets.reminders(CancelReminder(query), reminders).let { it.found.map(ReminderItem::id) to it.sure }
        assertEquals(listOf(1L) to true, reminder("buy milk"))
        assertEquals(listOf(2L) to false, reminder("the eggs"))
        assertEquals(listOf(3L) to false, reminder("the doctor"))
        assertEquals(listOf(1L, 2L) to false, reminder("milk"))
    }
}
