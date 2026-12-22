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
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

/**
 * What a change to alarms, timers or reminders points at. Only when it is [sure] may the change run without a question:
 * there is one, and it is exactly what was said.
 */
class Target<T>(val found: List<T>, exact: Boolean) {
    val sure: Boolean = exact && found.size == 1
}

/** A time said without the half of the day is read as a morning one; this is the other reading. */
fun LocalTime.otherHalf(): LocalTime? = if (hour < 12) plusHours(12) else null

object Targets {
    fun alarms(command: ControlAlarm, all: List<AlarmItem>): Target<AlarmItem> {
        // One that is off already is not the one to switch off.
        val useful = when (command.action) {
            AlarmAction.OFF -> all.filter { it.enabled }.ifEmpty { all }
            AlarmAction.ON -> all.filter { !it.enabled }.ifEmpty { all }
            else -> all
        }
        return Search(useful)
            .days(command.date, command.until, { it.repeat }) { it.date }
            .words(command.label) { it.label }
            .time(command.time, command.about) { it.time }
            .target()
    }

    /** [all] are the ones the action can be done to. */
    fun timers(command: ControlTimer, all: List<TimerItem>): Target<TimerItem> {
        val length = command.duration.takeIf { command.action != TimerAction.ADD && command.action != TimerAction.SET }
        return Search(all.filter { length == null || it.total == length }).words(command.label) { it.label }.target()
    }

    fun reminders(command: CancelReminder, all: List<ReminderItem>): Target<ReminderItem> =
        Search(if (command.list == null) all else all.filter { it.list != null })
            .words(command.list) { it.list }
            .days(command.date, command.until, { it.repeat }) { it.at?.toLocalDate() }
            .words(command.query) { it.task }
            .time(command.time, command.about) { it.at?.toLocalTime() }
            .target()

    private class Search<T>(private var left: List<T>) {
        private var exact = true

        fun words(said: String?, text: (T) -> String?) =
            apply {
                if (said == null) return@apply
                left = Words.find(said, left) { text(it).orEmpty() }
                exact = exact && left.all { Words.same(said, text(it).orEmpty()) }
            }

        /** One day of something that repeats is not all of it, so that is never exact. */
        fun days(date: LocalDate?, until: LocalDate?, repeat: (T) -> Recurrence, day: (T) -> LocalDate?) =
            apply {
                if (date == null) return@apply
                val last = until ?: date
                left = left.filter { item ->
                    val days = repeat(item).days
                    val first = day(item)
                    if (days.isEmpty()) first != null && first in date..last
                    else generateSequence(maxOf(first ?: date, date)) { it.plusDays(1) }.take(7).any { it <= last && it.dayOfWeek in days }
                }
                exact = exact && left.all { repeat(it).days.isEmpty() }
            }

        fun time(time: LocalTime?, about: Boolean, of: (T) -> LocalTime?) =
            apply {
                if (time == null) return@apply
                val same = left.filter { item -> of(item)?.let { if (about) near(it, time) else it == time } == true }
                if (same.isEmpty() && !about) {
                    exact = false
                    left = left.filter { of(it) != null && of(it) == time.otherHalf() }
                } else {
                    left = same
                }
            }

        fun target() = Target(left, exact)
    }

    /** "In the morning" is around nine, and an alarm at six is still a morning one. */
    private fun near(time: LocalTime, middle: LocalTime): Boolean {
        val apart = abs(time.toSecondOfDay() - middle.toSecondOfDay())
        return minOf(apart, DAY - apart) <= PART
    }

    private const val DAY = 24 * 3600
    private const val PART = 4 * 3600
}
