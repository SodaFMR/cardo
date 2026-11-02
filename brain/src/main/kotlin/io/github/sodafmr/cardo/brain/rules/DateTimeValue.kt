package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.schema.Recurrence
import java.time.LocalDate
import java.time.LocalTime

/**
 * Result of [DateTimeParser.parse]. [date] and [time] are null when the phrase did not state them
 * (a date alone leaves [time] null; a recurrence leaves [date] null). [repeat] has no days for a
 * one-off. [relative] is true for "in 20 minutes" style phrases, where both [date] and [time] are
 * filled from the clock.
 */
data class DateTimeValue(
    val date: LocalDate?,
    val time: LocalTime?,
    val repeat: Recurrence,
    val relative: Boolean,
)

/**
 * Where the phrase will be used. Every rule in [DateTimeParser] is context independent (a time
 * without a date always gets its next future date), so the context does not change the result; it
 * exists so callers state their intent and the rules can diverge later without an API change.
 */
enum class TimeContext { ALARM, REMINDER, EVENT, QUERY }
