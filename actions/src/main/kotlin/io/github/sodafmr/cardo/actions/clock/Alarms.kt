package io.github.sodafmr.cardo.actions.clock

import android.app.AlarmManager
import android.content.Intent
import android.media.AudioManager
import android.provider.AlarmClock
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.Words
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.open
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.AlarmAction
import io.github.sodafmr.cardo.brain.schema.AlarmItem
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.ControlAlarm
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.SetAlarm
import java.time.LocalDateTime
import java.time.LocalTime

/** A time said without the half of the day is read as a morning one; this is the other reading. */
internal fun LocalTime.otherHalf(): LocalTime? = if (hour < 12) plusHours(12) else null

internal class Alarms(private val env: ActionEnv, private val core: ClockCore) {
    suspend fun set(command: SetAlarm): ActionResult {
        val time = command.time ?: stop(ActionResult.NeedsSlot("datetime"))
        env.require(CardoPermission.EXACT_ALARMS, CardoPermission.NOTIFICATIONS_POST)
        val days = command.repeat.days
        val date = command.date
        val wall = when {
            days.isNotEmpty() -> next(time, days)
            date != null -> date.atTime(time).takeIf { it > env.now } ?: fail(FailReason.INVALID_VALUE)
            else -> next(time, emptySet())
        }
        // Asked for twice, it still rings once.
        val same = items().firstOrNull { it.second.time == time && it.first.days == days && it.second.label == command.label && (days.isNotEmpty() || !it.first.enabled || it.first.wall == wall) }
        val entry = same?.first?.let { core.change(it.id) { old -> old.copy(wall = wall, enabled = true) } }
            ?: core.add(Entry(0, Kind.ALARM, wall = wall, days = days), command.label)
        val silent = env.context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) == 0
        return Done(Outcome.AlarmSet(item(entry, command.label), silent))
    }

    suspend fun show(): ActionResult = Done(Outcome.AlarmsListed(items().sortedBy { core.next(it.first) ?: Long.MAX_VALUE }.map { it.second }))

    /** The next one of the phone: Cardo's, or one from another clock app when that comes first. */
    fun next(): ActionResult {
        val own = core.of(Kind.ALARM).mapNotNull(core::next).minOrNull()
        val system = env.context.getSystemService(AlarmManager::class.java).nextAlarmClock?.takeIf { it.showIntent?.creatorPackage != env.context.packageName }?.triggerTime
        return Done(Outcome.NextAlarmIs(listOfNotNull(own, system).minOrNull()?.let(core::local)))
    }

    suspend fun control(command: ControlAlarm, chosen: Choice?): ActionResult =
        when (command.action) {
            AlarmAction.STOP -> changed(command, core.stop(ringing()))
            AlarmAction.SNOOZE -> changed(command, core.snooze(ringing()))
            else -> edit(command, chosen)
        }

    private fun ringing(): List<Long> = core.ringing.value.ifEmpty { fail(FailReason.NOT_FOUND) }

    private suspend fun edit(command: ControlAlarm, chosen: Choice?): ActionResult {
        val items = items()
        val byId = chosen?.id?.toLongOrNull()?.let { id -> items.filter { it.first.id == id } }
        val said = command.time != null || command.date != null || command.label != null
        val time = command.time
        val rest = items.filter { (entry, item) -> command.date == null || ringsOn(entry, command) }
            .let { left -> command.label?.let { label -> Words.find(label, left) { it.second.label.orEmpty() } } ?: left }
        var shifted = false
        val matches = byId ?: when {
            time == null -> rest
            else -> rest.filter { it.second.time == time }.ifEmpty { rest.filter { it.second.time == time.otherHalf() }.also { shifted = it.isNotEmpty() } }
        }
        if (matches.isEmpty()) {
            // It may be in the phone's own clock app, from before Cardo had alarms.
            if (command.action == AlarmAction.OFF || command.action == AlarmAction.DELETE) dismissElsewhere(command)?.let { return it }
            fail(FailReason.NOT_FOUND)
        }
        val targets = when {
            command.all || matches.size == 1 -> matches
            said || byId != null -> stop(ActionResult.NeedsChoice("label", matches.take(MAX_CHOICES).map { (entry, item) -> Choice("${entry.id}", item.label ?: "${item.time}", "${item.time}") }))
            else -> listOf(which(matches, command.action))
        }
        val result = when (command.action) {
            AlarmAction.DELETE -> targets.map { (entry, item) -> item.also { core.remove(entry.id) } }
            AlarmAction.OFF -> targets.mapNotNull { (entry, item) -> core.change(entry.id) { it.copy(enabled = false, moment = null) }?.let { item(it, item.label) } }
            AlarmAction.ON -> {
                env.require(CardoPermission.EXACT_ALARMS, CardoPermission.NOTIFICATIONS_POST)
                targets.mapNotNull { (entry, item) -> core.change(entry.id) { it.copy(enabled = true, wall = comingUp(it)) }?.let { item(it, item.label) } }
            }
            AlarmAction.MOVE -> {
                val asked = command.newTime ?: stop(ActionResult.NeedsSlot("new_datetime"))
                val new = if (shifted) asked.otherHalf() ?: asked else asked
                env.require(CardoPermission.EXACT_ALARMS, CardoPermission.NOTIFICATIONS_POST)
                targets.mapNotNull { (entry, item) -> core.change(entry.id) { it.copy(enabled = true, moment = null, wall = moved(it, new)) }?.let { item(it, item.label) } }
            }
            AlarmAction.STOP, AlarmAction.SNOOZE -> emptyList()
        }
        return Done(Outcome.AlarmChanged(command.action, result))
    }

    /** With nothing to tell them apart: the next one to ring, or the one switched off last when it has to be switched on. */
    private fun which(among: List<Pair<Entry, AlarmItem>>, action: AlarmAction): Pair<Entry, AlarmItem> {
        val useful = among.filter { it.first.enabled != (action == AlarmAction.ON) }.ifEmpty { among }
        return if (action == AlarmAction.ON) useful.last() else useful.minBy { core.next(it.first) ?: Long.MAX_VALUE }
    }

    private fun ringsOn(entry: Entry, command: ControlAlarm) = if (entry.days.isEmpty()) entry.wall?.toLocalDate() == command.date else command.date!!.dayOfWeek in entry.days

    private fun comingUp(entry: Entry): LocalDateTime? = entry.wall?.let { wall -> if (entry.days.isEmpty() && wall > env.now) wall else next(wall.toLocalTime(), entry.days) }

    private fun moved(entry: Entry, time: LocalTime): LocalDateTime {
        val sameDay = entry.wall?.toLocalDate()?.atTime(time)
        return if (entry.days.isEmpty() && sameDay != null && sameDay > env.now) sameDay else next(time, entry.days)
    }

    /** The first time [time] comes up, on one of [days] when there are any. */
    internal fun next(time: LocalTime, days: Set<java.time.DayOfWeek>): LocalDateTime =
        (0L..7L).map { env.today.plusDays(it).atTime(time) }.first { it > env.now && (days.isEmpty() || it.dayOfWeek in days) }

    private fun dismissElsewhere(command: ControlAlarm): ActionResult? {
        val dismiss = Intent(AlarmClock.ACTION_DISMISS_ALARM)
        val time = command.time
        val label = command.label
        when {
            time != null -> dismiss.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_TIME).putExtra(AlarmClock.EXTRA_HOUR, time.hour).putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
            label != null -> dismiss.putExtra(AlarmClock.EXTRA_ALARM_SEARCH_MODE, AlarmClock.ALARM_SEARCH_MODE_LABEL).putExtra(AlarmClock.EXTRA_MESSAGE, label)
            else -> return null
        }
        return env.open(dismiss)?.let { Done(Outcome.HandedOff(it, null)) }
    }

    private suspend fun changed(command: ControlAlarm, entries: List<Entry>) = Done(Outcome.AlarmChanged(command.action, entries.filter { it.kind == Kind.ALARM }.map { item(it, null) }))

    private suspend fun items(): List<Pair<Entry, AlarmItem>> = core.of(Kind.ALARM).map { it to item(it, core.label(it.id)?.text) }

    companion object {
        const val MAX_CHOICES = 5

        internal fun item(entry: Entry, label: String?): AlarmItem {
            val wall = entry.wall ?: LocalDateTime.MIN
            return AlarmItem(entry.id, wall.toLocalTime(), wall.toLocalDate().takeIf { entry.days.isEmpty() }, Recurrence(entry.days), label, entry.enabled)
        }
    }
}
