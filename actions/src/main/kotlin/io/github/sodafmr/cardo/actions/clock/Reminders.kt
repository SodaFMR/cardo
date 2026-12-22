package io.github.sodafmr.cardo.actions.clock

import android.content.Context
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.actions.store.CardoDatabase
import io.github.sodafmr.cardo.actions.store.Label
import io.github.sodafmr.cardo.brain.match.Words
import io.github.sodafmr.cardo.brain.match.Targets
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.CancelReminder
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.CreateReminder
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.ListReminders
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.ReminderItem
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

class Reminders internal constructor(private val env: ActionEnv, private val core: ClockCore) {
    internal suspend fun create(command: CreateReminder): ActionResult {
        // By place or in the car: it would need the phone's location, which Cardo does not ask for.
        if (command.trigger != null) fail(FailReason.NOT_SUPPORTED)
        val task = command.task?.ifBlank { null } ?: stop(ActionResult.NeedsSlot("task"))
        val days = command.repeat.days
        val at = command.at ?: if (days.isEmpty()) null else stop(ActionResult.NeedsSlot("datetime"))
        val wall = at?.let { first(it, command.repeat) }
        if (wall != null) env.require(CardoPermission.EXACT_ALARMS, CardoPermission.NOTIFICATIONS_POST)
        val entry = core.add(Entry(0, Kind.REMINDER, wall = wall, days = days), task, command.list)
        return Done(Outcome.ReminderCreated(entry.id, task, wall, command.repeat, command.list))
    }

    /** [at], or the first of its repetitions still to come. */
    private fun first(at: LocalDateTime, repeat: Recurrence): LocalDateTime {
        if (repeat.days.isEmpty()) return at.takeIf { it > env.now.minusMinutes(1) } ?: fail(FailReason.INVALID_VALUE)
        return generateSequence(at) { it.plusDays(1) }.first { it.dayOfWeek in repeat.days && it > env.now }
    }

    internal suspend fun list(command: ListReminders): ActionResult {
        val range = command.range
        val items = items().map { it.second }.filter { range == null || it.isIn(range) }
        return Done(Outcome.RemindersListed(command.list?.let { inList(it, items) } ?: items))
    }

    internal suspend fun cancel(command: CancelReminder, chosen: Choice?, confirmed: Boolean): ActionResult {
        val all = items().map { it.second }
        val target = Targets.reminders(command, all)
        val found = chosen?.id?.toLongOrNull()?.let { id -> all.filter { it.id == id } } ?: target.found
        if (found.isEmpty()) fail(FailReason.NOT_FOUND)
        if (chosen == null && !confirmed && !target.sure) {
            if (found.size > 1 && !command.all) stop(ActionResult.NeedsChoice("task", found.take(Alarms.MAX_CHOICES).map { Choice("${it.id}", it.task, it.at?.toLocalTime()?.toString()) }))
            stop(ActionResult.NeedsConfirmation(command, Outcome.RemindersListed(found), found.singleOrNull()?.let { Choice("${it.id}", it.task, null) }))
        }
        if (command.done) complete(core, found.map { it.id }) else core.remove(found.map { it.id })
        return Done(Outcome.ReminderCancelled(found.first().task, command.done, found.size))
    }

    /** For the reminders screen: every open one, the next first and the ones without a time last. Only after the first unlock. */
    fun observe(context: Context): Flow<List<ReminderItem>> =
        combine(core.entries, CardoDatabase.get(context).labels().observe()) { entries, labels ->
            val words = labels.associateBy { it.id }
            sorted(entries.filter { it.kind == Kind.REMINDER }.mapNotNull { entry -> words[entry.id]?.let { entry to item(entry, it) } }).map { it.second }
        }

    suspend fun complete(id: Long) = complete(core, listOf(id))

    suspend fun delete(id: Long) = core.remove(listOf(id))

    private suspend fun items(): List<Pair<Entry, ReminderItem>> {
        val words = CardoDatabase.get(env.context).labels().all().associateBy { it.id }
        return sorted(core.of(Kind.REMINDER).mapNotNull { entry -> words[entry.id]?.let { entry to item(entry, it) } })
    }

    private fun sorted(items: List<Pair<Entry, ReminderItem>>) = items.sortedWith(compareBy(nullsLast()) { it.second.at })

    private fun item(entry: Entry, label: Label) = ReminderItem(entry.id, label.text, entry.wall, Recurrence(entry.days), label.list)

    private fun inList(name: String, items: List<ReminderItem>) = items.filter { it.list != null }.let { listed -> Words.find(name, listed) { it.list.orEmpty() } }

    private fun ReminderItem.isIn(range: DateRange): Boolean {
        val day = at?.toLocalDate() ?: return false
        if (repeat.days.isEmpty()) return day in range.start..range.endInclusive
        return generateSequence(maxOf(day, range.start)) { it.plusDays(1) }.take(7).any { it <= range.endInclusive && it.dayOfWeek in repeat.days }
    }

    internal companion object {
        /** One that repeats goes on to its next day; any other is finished. Also from the button of its notification. */
        suspend fun complete(core: ClockCore, ids: List<Long>) {
            val now = core.local(core.now().epoch)
            core.done(
                ids.mapNotNull { core[it] }.associate { entry ->
                    val wall = entry.wall
                    // The one that was due has already moved on by itself. Done before its time, today's is skipped.
                    val early = wall != null && wall.toLocalDate() == now.toLocalDate() && wall > now
                    entry.id to entry.nextRepeat(if (early) wall else now)
                },
            )
        }
    }
}
