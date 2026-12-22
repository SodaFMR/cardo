package io.github.sodafmr.cardo.brain

import io.github.sodafmr.cardo.brain.schema.AlarmItem
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.TimerItem
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random

/** Outcomes as the executors build them, with the fields a test does not care about filled in. */
internal fun timerSet(duration: Duration, label: String?) = Outcome.TimerSet(TimerItem(1, duration, duration, Instant.EPOCH + duration, label))

internal fun alarmSet(time: LocalTime, date: LocalDate?, repeat: Recurrence, label: String?) = Outcome.AlarmSet(AlarmItem(1, time, date, repeat, label, enabled = true))

/** Always the first wording that was not used just before, so that a test can name it. */
internal val firstWording: Random =
    object : Random() {
        override fun nextBits(bitCount: Int) = 0
    }
