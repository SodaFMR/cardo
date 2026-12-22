package io.github.sodafmr.cardo.actions.clock

import android.text.format.DateUtils
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.brain.match.Targets
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.ControlTimer
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.SetTimer
import io.github.sodafmr.cardo.brain.schema.ShowTimers
import io.github.sodafmr.cardo.brain.schema.TimerAction
import io.github.sodafmr.cardo.brain.schema.TimerItem
import java.time.Duration
import java.time.Instant

internal class Timers(private val env: ActionEnv, private val core: ClockCore) {
    suspend fun set(command: SetTimer): ActionResult {
        val length = command.duration ?: stop(ActionResult.NeedsSlot("duration"))
        if (length < Duration.ofSeconds(1) || length > LONGEST) fail(FailReason.INVALID_VALUE)
        env.require(CardoPermission.EXACT_ALARMS, CardoPermission.NOTIFICATIONS_POST)
        val entry = core.add(Entry(0, Kind.TIMER, moment = core.now() + length.toMillis(), total = length.toMillis()), command.label)
        return Done(Outcome.TimerSet(item(entry, command.label)))
    }

    suspend fun show(command: ShowTimers): ActionResult =
        Done(Outcome.TimersListed(Targets.timers(ControlTimer(TimerAction.PAUSE, command.label, command.duration, all = true), items().map { it.second }).found.sortedBy { it.remaining }))

    suspend fun control(command: ControlTimer, chosen: Choice?, confirmed: Boolean): ActionResult {
        val amount = command.duration
        if ((command.action == TimerAction.ADD || command.action == TimerAction.SET) && amount == null) stop(ActionResult.NeedsSlot("duration"))
        val items = items()
        val able = items.filter { (entry, _) ->
            when (command.action) {
                TimerAction.PAUSE -> entry.left == null && entry.id !in core.ringing.value
                TimerAction.RESUME -> entry.left != null
                else -> true
            }
        }
        val target = Targets.timers(command, able.map { it.second })
        var found = chosen?.id?.toLongOrNull()?.let { id -> able.map { it.second }.filter { it.id == id } } ?: target.found
        if (found.isEmpty()) fail(FailReason.NOT_FOUND)
        if (chosen == null && !confirmed && !target.sure) {
            val ringing = found.filter { it.id in core.ringing.value }
            when {
                // The one that is sounding has nothing left to lose.
                !command.all && ringing.size == 1 && command.label == null -> found = ringing
                found.size > 1 && !command.all -> stop(ActionResult.NeedsChoice("label", found.take(Alarms.MAX_CHOICES).map { Choice("${it.id}", it.label ?: clock(it.total), clock(it.remaining)) }))
                found.size == 1 || (command.action != TimerAction.PAUSE && command.action != TimerAction.RESUME) ->
                    stop(ActionResult.NeedsConfirmation(command, Outcome.TimerChanged(command.action, found), found.singleOrNull()?.let { Choice("${it.id}", it.label.orEmpty(), null) }))
            }
        }
        if (command.action == TimerAction.CANCEL) {
            core.remove(found.map { it.id })
            return Done(Outcome.TimerChanged(command.action, found))
        }
        val entries = items.associate { it.second.id to it.first }
        val result = found.mapNotNull { timer ->
            when (command.action) {
                TimerAction.PAUSE -> pause(core, timer.id)
                TimerAction.RESUME -> resume(core, timer.id)
                TimerAction.ADD -> lasting(entries.getValue(timer.id), (timer.remaining + amount!!).toMillis())
                else -> lasting(entries.getValue(timer.id), amount!!.toMillis())
            }?.let { item(it, timer.label) }
        }
        return Done(Outcome.TimerChanged(command.action, result))
    }

    /** With [left] to go from now, still paused if it was. One that is ringing starts again. */
    private suspend fun lasting(entry: Entry, left: Long): Entry? {
        if (left !in 1..LONGEST.toMillis()) fail(FailReason.INVALID_VALUE)
        if (entry.id in core.ringing.value) return core.snooze(listOf(entry.id), timerBy = Duration.ofMillis(left)).firstOrNull()
        return core.change(entry.id) { it.copy(total = maxOf(it.total, left), left = if (it.left != null) left else null, moment = if (it.left != null) null else core.now() + left) }
    }

    private suspend fun items(): List<Pair<Entry, TimerItem>> = core.of(Kind.TIMER).map { it to item(it, core.label(it.id)?.text) }

    private fun item(entry: Entry, label: String?): TimerItem = item(core, entry, label)

    private fun clock(length: Duration) = DateUtils.formatElapsedTime(length.seconds)

    companion object {
        private val LONGEST: Duration = Duration.ofDays(7)

        internal fun item(core: ClockCore, entry: Entry, label: String?): TimerItem {
            val ends = entry.moment?.epoch
            val left = entry.left ?: ((ends ?: 0) - core.now().epoch).coerceAtLeast(0)
            return TimerItem(entry.id, Duration.ofMillis(entry.total), Duration.ofMillis(left), ends?.takeIf { entry.left == null }?.let(Instant::ofEpochMilli), label)
        }

        /** Also from the button of its notification. */
        suspend fun pause(core: ClockCore, id: Long): Entry? =
            core.change(id) { timer -> if (timer.left != null || timer.moment == null) timer else timer.copy(left = (timer.moment.epoch - core.now().epoch).coerceAtLeast(1), moment = null) }

        suspend fun resume(core: ClockCore, id: Long): Entry? = core.change(id) { timer -> timer.left?.let { timer.copy(left = null, moment = core.now() + it) } ?: timer }
    }
}

internal class Stopwatch(private val core: ClockCore) {
    suspend fun start(): ActionResult {
        val entry = core.of(Kind.STOPWATCH).firstOrNull() ?: core.add(Entry(0, Kind.STOPWATCH, moment = core.now()))
        return Done(Outcome.StopwatchStarted(Instant.ofEpochMilli(entry.moment!!.epoch)))
    }

    suspend fun stop(): ActionResult {
        val entry = core.of(Kind.STOPWATCH).firstOrNull() ?: fail(FailReason.NOT_FOUND)
        core.remove(entry.id)
        val now = core.now()
        val start = entry.moment!!.corrected(now)
        return Done(Outcome.StopwatchStopped(Duration.ofMillis((now.epoch - start.epoch).coerceAtLeast(0))))
    }
}
