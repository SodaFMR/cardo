package io.github.sodafmr.cardo.actions.clock

import android.text.format.DateUtils
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.Words
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.stop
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
        Done(Outcome.TimersListed(matching(command.label, command.duration).map { it.second }.sortedBy { it.remaining }))

    suspend fun control(command: ControlTimer, chosen: Choice?): ActionResult {
        val amount = command.duration
        val changesTime = command.action == TimerAction.ADD || command.action == TimerAction.SET
        if (changesTime && amount == null) stop(ActionResult.NeedsSlot("duration"))
        val fitting = matching(command.label, amount.takeIf { !changesTime }).let { all ->
            when (command.action) {
                TimerAction.PAUSE -> all.filter { it.first.left == null && it.first.id !in core.ringing.value }
                TimerAction.RESUME -> all.filter { it.first.left != null }
                else -> all
            }
        }
        val matches = chosen?.id?.toLongOrNull()?.let { id -> fitting.filter { it.first.id == id } } ?: fitting
        val ringing = matches.filter { it.first.id in core.ringing.value }
        val targets = when {
            matches.isEmpty() -> fail(FailReason.NOT_FOUND)
            command.all || matches.size == 1 -> matches
            ringing.size == 1 -> ringing
            else -> stop(ActionResult.NeedsChoice("label", matches.take(Alarms.MAX_CHOICES).map { (entry, item) -> Choice("${entry.id}", item.label ?: clock(item.total), clock(item.remaining)) }))
        }
        val result = targets.mapNotNull { (entry, item) ->
            val after = when (command.action) {
                TimerAction.CANCEL -> return@mapNotNull item.also { core.remove(entry.id) }
                TimerAction.PAUSE -> pause(core, entry.id)
                TimerAction.RESUME -> resume(core, entry.id)
                TimerAction.ADD -> lasting(entry, (item.remaining + amount!!).toMillis())
                TimerAction.SET -> lasting(entry, amount!!.toMillis())
            }
            after?.let { item(it, item.label) }
        }
        return Done(Outcome.TimerChanged(command.action, result))
    }

    /** With [left] to go from now, still paused if it was. One that is ringing starts again. */
    private suspend fun lasting(entry: Entry, left: Long): Entry? {
        if (left !in 1..LONGEST.toMillis()) fail(FailReason.INVALID_VALUE)
        if (entry.id in core.ringing.value) return core.snooze(listOf(entry.id), timerBy = Duration.ofMillis(left)).firstOrNull()
        return core.change(entry.id) { it.copy(total = maxOf(it.total, left), left = if (it.left != null) left else null, moment = if (it.left != null) null else core.now() + left) }
    }

    private suspend fun matching(label: String?, length: Duration?): List<Pair<Entry, TimerItem>> {
        val all = core.of(Kind.TIMER).map { it to item(it, core.label(it.id)?.text) }.filter { length == null || it.second.total == length }
        return label?.let { name -> Words.find(name, all) { it.second.label.orEmpty() } } ?: all
    }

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
