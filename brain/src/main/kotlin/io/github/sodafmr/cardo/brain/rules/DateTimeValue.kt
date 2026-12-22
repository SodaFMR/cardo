package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.schema.Recurrence
import java.time.LocalDate
import java.time.LocalTime

/**
 * Result of [DateTimeParser.parse]. [date] and [time] are null when the phrase did not state them
 * (a date alone leaves [time] null; a recurrence leaves [date] null). [repeat] has no days for a
 * one-off. [relative] is true for "in 20 minutes" style phrases, where both [date] and [time] are
 * filled from the clock. [inferred] is true when the user did not fully state [time]: a part of the day got its
 * default hour ("tomorrow afternoon") or an hour without am/pm was given the likely reading ("tomorrow at 5").
 * [partOfDay] is the first of those cases. [assumedDate] is true when only a time was said ("at 5") and [date] is the
 * next day it comes round.
 */
data class DateTimeValue(
    val date: LocalDate?,
    val time: LocalTime?,
    val repeat: Recurrence,
    val relative: Boolean,
    val inferred: Boolean = false,
    val partOfDay: Boolean = false,
    val assumedDate: Boolean = false,
)

/**
 * Where the phrase will be used. It only matters for an ambiguous 12-hour time (1-12, no am/pm, no
 * day-part) on a date other than today or with a recurrence, where "now" cannot choose between am and pm:
 *  - [ALARM]: am, except 12 which is noon ("tomorrow at 3" -> 03:00).
 *  - [REMINDER], [EVENT], [QUERY]: 7-11 am, 12 noon, 1-6 pm ("tomorrow at 3" -> 15:00).
 *
 * Times with no date, or dated today, always take the next future occurrence, in every context.
 */
enum class TimeContext { ALARM, REMINDER, EVENT, QUERY }
