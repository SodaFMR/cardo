package io.github.sodafmr.cardo.actions.clock

import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.Stop
import io.github.sodafmr.cardo.actions.store.CardoDatabase
import io.github.sodafmr.cardo.actions.store.Label
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.AlarmAction
import io.github.sodafmr.cardo.brain.schema.AlarmItem
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.ControlAlarm
import io.github.sodafmr.cardo.brain.schema.ControlTimer
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.SetAlarm
import io.github.sodafmr.cardo.brain.schema.SetTimer
import io.github.sodafmr.cardo.brain.schema.TimerAction
import io.github.sodafmr.cardo.brain.schema.TimerItem
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

/** One alarm as the clock screen shows it. [next] is when it rings next; null while it is switched off. */
data class AlarmRow(val item: AlarmItem, val next: LocalDateTime?)

/** What the clock screen shows. [ringing] are the ones sounding now. */
data class ClockBoard(val alarms: List<AlarmRow> = emptyList(), val timers: List<TimerItem> = emptyList(), val ringing: Set<Long> = emptySet())

/**
 * Cardo's alarms and timers for the app's own screen. They are the ones the voice sets, and every change follows the
 * same rules. A change returns the permission it lacks, or null when there is nothing to ask for.
 */
class ClockDesk internal constructor(private val env: ActionEnv, private val core: ClockCore, private val alarms: Alarms, private val timers: Timers) {
    private val labels get() = CardoDatabase.get(env.context).labels()

    /** Alarms by time of day and timers in the order they were set. Only after the first unlock. */
    fun observe(): Flow<ClockBoard> =
        combine(core.entries, labels.observe(), core.ringing) { entries, labels, ringing ->
            val words = labels.associate { it.id to it.text }
            ClockBoard(
                alarms = entries.filter { it.kind == Kind.ALARM }.map { AlarmRow(Alarms.item(it, words[it.id]), core.next(it)?.let(core::local)) }.sortedBy { it.item.time },
                timers = entries.filter { it.kind == Kind.TIMER }.map { Timers.item(core, it, words[it.id]) },
                ringing = ringing.toSet(),
            )
        }

    /** A new alarm, or with [id] another time, days and name for that one. It is switched on. */
    suspend fun saveAlarm(id: Long?, time: LocalTime, days: Set<DayOfWeek>, label: String?): CardoPermission? =
        attempt {
            val name = clean(label)
            if (id == null) {
                alarms.set(SetAlarm(time, null, Recurrence(days), name))
            } else {
                env.require(CardoPermission.EXACT_ALARMS, CardoPermission.NOTIFICATIONS_POST)
                core.change(id) { it.copy(wall = alarms.next(time, days), days = days, enabled = true, moment = null) } ?: return@attempt
                if (name != null) labels.put(Label(id, name, null)) else labels.delete(id)
            }
        }

    suspend fun switchAlarm(id: Long, on: Boolean): CardoPermission? = attempt { alarms.control(ControlAlarm(if (on) AlarmAction.ON else AlarmAction.OFF, null, null, null, null, false), one(id), confirmed = true) }

    suspend fun deleteAlarm(id: Long): CardoPermission? = attempt { alarms.control(ControlAlarm(AlarmAction.DELETE, null, null, null, null, false), one(id), confirmed = true) }

    suspend fun startTimer(length: Duration, label: String?): CardoPermission? = attempt { timers.set(SetTimer(length, clean(label))) }

    /** Pauses, resumes or cancels a timer, or with [TimerAction.ADD] gives it one more minute. */
    suspend fun changeTimer(id: Long, action: TimerAction): CardoPermission? =
        attempt { timers.control(ControlTimer(action, null, ClockCore.ONE_MORE.takeIf { action == TimerAction.ADD }, false), one(id), confirmed = true) }

    private fun one(id: Long) = Choice("$id", "", null)

    private fun clean(label: String?): String? = label?.replace(Regex("[\\s\\p{Cntrl}]+"), " ")?.trim()?.take(MAX_LABEL)?.trim()?.ifEmpty { null }

    /** What cannot be done any more, because the alarm or timer is gone, needs no answer: the screen already shows it. */
    private suspend fun attempt(change: suspend () -> Unit): CardoPermission? =
        withContext(Dispatchers.IO) {
            core.language = env.lang()
            try {
                change()
                null
            } catch (stopped: Stop) {
                (stopped.result as? ActionResult.NeedsPermission)?.permission
            } catch (_: SecurityException) {
                NEEDED.firstOrNull { !env.permissions.has(it) }
            }
        }

    companion object {
        /** The longest name of an alarm or a timer. */
        const val MAX_LABEL = 60
        private val NEEDED = listOf(CardoPermission.EXACT_ALARMS, CardoPermission.NOTIFICATIONS_POST)
    }
}
