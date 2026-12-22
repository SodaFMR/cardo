package io.github.sodafmr.cardo.actions.clock

import android.app.AlarmManager
import android.content.Intent
import android.media.AudioManager
import android.provider.AlarmClock
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.open
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.brain.match.Targets
import io.github.sodafmr.cardo.brain.match.otherHalf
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

    suspend fun control(command: ControlAlarm, chosen: Choice?, confirmed: Boolean): ActionResult =
        when (command.action) {
            AlarmAction.STOP -> changed(command, core.stop(ringing()))
            AlarmAction.SNOOZE -> changed(command, core.snooze(ringing()))
            else -> edit(command, chosen, confirmed)
        }

    private fun ringing(): List<Long> = core.ringing.value.ifEmpty { fail(FailReason.NOT_FOUND) }

    private suspend fun edit(command: ControlAlarm, chosen: Choice?, confirmed: Boolean): ActionResult {
        val items = items()
        val target = Targets.alarms(command, items.map { it.second })
        val found = chosen?.id?.toLongOrNull()?.let { id -> items.map { it.second }.filter { it.id == id } } ?: target.found
        if (found.isEmpty()) {
            // It may be in the phone's own clock app, from before Cardo had alarms.
            if (command.action == AlarmAction.OFF || command.action == AlarmAction.DELETE) dismissElsewhere(command)?.let { return it }
            fail(FailReason.NOT_FOUND)
        }
        if (command.action == AlarmAction.MOVE && command.newTime == null && command.shift == null) stop(ActionResult.NeedsSlot("new_datetime"))
        val entries = items.associate { it.second.id to it.first }
        if (chosen == null && !confirmed && !target.sure) {
            if (found.size > 1 && !command.all) stop(ActionResult.NeedsChoice("label", found.take(MAX_CHOICES).map { Choice("${it.id}", it.label ?: "${it.time}", "${it.time}") }))
            // Switching several on loses nothing.
            if (found.size == 1 || command.action != AlarmAction.ON) {
                val one = found.singleOrNull()
                val preview = if (command.action == AlarmAction.MOVE) found.map { item(moved(entries.getValue(it.id), it, command), it.label) } else found
                // The yes is about the times that were read out, so the half of the day is settled here.
                val asked = if (one == null) command else command.copy(time = one.time, newTime = command.newTime?.let { preview.single().time })
                stop(ActionResult.NeedsConfirmation(asked, Outcome.AlarmChanged(command.action, preview), one?.let { Choice("${it.id}", it.label.orEmpty(), null) }))
            }
        }
        if (command.action == AlarmAction.DELETE) {
            core.remove(found.map { it.id })
            return Done(Outcome.AlarmChanged(command.action, found))
        }
        if (command.action != AlarmAction.OFF) env.require(CardoPermission.EXACT_ALARMS, CardoPermission.NOTIFICATIONS_POST)
        val changed = found.mapNotNull { alarm ->
            core.change(alarm.id) { entry ->
                when (command.action) {
                    AlarmAction.OFF -> entry.copy(enabled = false, moment = null)
                    AlarmAction.ON -> entry.copy(enabled = true, wall = comingUp(entry))
                    else -> moved(entry, alarm, command)
                }
            }?.let { item(it, alarm.label) }
        }
        return Done(Outcome.AlarmChanged(command.action, changed))
    }

    private fun comingUp(entry: Entry): LocalDateTime? = entry.wall?.let { wall -> if (entry.days.isEmpty() && wall > env.now) wall else next(wall.toLocalTime(), entry.days) }

    /** [entry] at its new time, on the same day when that is still to come. */
    private fun moved(entry: Entry, alarm: AlarmItem, command: ControlAlarm): Entry {
        val shift = command.shift
        val wanted = when {
            shift != null -> (entry.wall ?: LocalDateTime.of(env.today, alarm.time)).plus(shift)
            // "My 7 o'clock alarm to 8" is about the evening when the alarm is the one at 19:00.
            else -> command.newTime!!.let { new -> if (!command.about && command.time?.otherHalf() == alarm.time) new.otherHalf() ?: new else new }.let { (entry.wall?.toLocalDate() ?: env.today).atTime(it) }
        }
        return entry.copy(enabled = true, moment = null, wall = if (entry.days.isEmpty() && wanted > env.now) wanted else next(wanted.toLocalTime(), entry.days))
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
