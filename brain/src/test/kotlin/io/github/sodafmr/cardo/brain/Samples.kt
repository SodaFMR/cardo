package io.github.sodafmr.cardo.brain

import io.github.sodafmr.cardo.brain.schema.AlarmItem
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.TimerItem
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

/** Outcomes as the executors build them, with the fields a test does not care about filled in. */
internal fun timerSet(duration: Duration, label: String?) = Outcome.TimerSet(TimerItem(1, duration, duration, Instant.EPOCH + duration, label))

internal fun alarmSet(time: LocalTime, date: LocalDate?, repeat: Recurrence, label: String?) = Outcome.AlarmSet(AlarmItem(1, time, date, repeat, label, enabled = true))
