package io.github.sodafmr.cardo.actions.clock

import io.github.sodafmr.cardo.actions.ActionsTest
import io.github.sodafmr.cardo.actions.AppScreens
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.Cancel
import io.github.sodafmr.cardo.brain.schema.CancelReminder
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.CreateNote
import io.github.sodafmr.cardo.brain.schema.CreateReminder
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.ListReminders
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.ReminderTrigger
import io.github.sodafmr.cardo.brain.schema.Restore
import io.github.sodafmr.cardo.brain.schema.ShowNotes
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemindersTest : ActionsTest() {
    private val once = Recurrence(emptySet())
    private val today = LocalDate.of(2026, 12, 22)

    private fun remind(task: String, at: LocalDateTime? = null, repeat: Recurrence = once, list: String? = null) = done<Outcome.ReminderCreated>(CreateReminder(task, at, repeat, list))

    private fun listed(command: ListReminders = ListReminders(null)) = done<Outcome.RemindersListed>(command).reminders.map { it.task }

    @Test
    fun `without a time it is kept without one, and needs no access`() {
        granted -= CardoPermission.EXACT_ALARMS
        granted -= CardoPermission.NOTIFICATIONS_POST
        assertNull(remind("buy a plant").at)
        assertNeeds(CardoPermission.EXACT_ALARMS, CreateReminder("call", LocalDateTime.of(2026, 12, 22, 18, 0), once))
        assertEquals(listOf("buy a plant"), listed())
    }

    @Test
    fun `one that repeats starts on the first of its days`() {
        assertEquals(LocalDateTime.of(2026, 12, 24, 9, 0), remind("bins", LocalDateTime.of(2026, 12, 22, 9, 0), Recurrence(setOf(DayOfWeek.THURSDAY))).at)
        assertFails(FailReason.INVALID_VALUE, CreateReminder("too late", LocalDateTime.of(2026, 12, 21, 9, 0), once))
    }

    @Test
    fun `by place it says that it cannot yet`() {
        assertFails(FailReason.NOT_SUPPORTED, CreateReminder("water the plants", null, once, trigger = ReminderTrigger.ARRIVE_HOME))
    }

    @Test
    fun `lists by day and by name`() {
        remind("milk", list = "shopping list")
        remind("bread", list = "shopping list")
        remind("dentist", LocalDateTime.of(2026, 12, 23, 9, 0))
        remind("pills", LocalDateTime.of(2026, 12, 22, 21, 0), Recurrence(DayOfWeek.entries.toSet()))
        assertEquals(listOf("pills", "dentist", "milk", "bread"), listed())
        assertEquals(listOf("milk", "bread"), listed(ListReminders(null, "shopping")))
        assertEquals("one that repeats is there every day", listOf("pills", "dentist"), listed(ListReminders(DateRange(today.plusDays(1), today.plusDays(1)))))
        assertEquals(listOf("pills", "dentist", "milk", "bread"), runBlocking { actions.reminders.observe(context).first() }.map { it.task })
    }

    @Test
    fun `finds it by its words and marks it done`() {
        remind("buy milk and eggs", list = "shopping")
        remind("milk", list = "breakfast")
        remind("call the bank", LocalDateTime.of(2026, 12, 22, 17, 0))
        assertEquals("milk", done<Outcome.ReminderCancelled>(CancelReminder("the milk", done = true)).task)
        assertEquals("buy milk and eggs", agreed<Outcome.ReminderCancelled>(CancelReminder("eggs", list = "shopping", done = true)).task)
        assertFails(FailReason.NOT_FOUND, CancelReminder("rent"))
        // "The one at five": there is none in the morning.
        assertEquals("call the bank", agreed<Outcome.ReminderCancelled>(CancelReminder(null, time = LocalTime.of(5, 0))).task)
        assertEquals(emptyList<String>(), listed())
        done<Outcome.Restored>(Restore)
        assertEquals(listOf("call the bank"), listed())
    }

    @Test
    fun `asks which one, and done today still comes back tomorrow`() {
        remind("pills in the morning", LocalDateTime.of(2026, 12, 22, 21, 0), Recurrence(DayOfWeek.entries.toSet()))
        remind("pills for the dog")
        val question = run(CancelReminder("pills", done = true)) as ActionResult.NeedsChoice
        assertEquals("task" to 2, question.slot to question.options.size)
        done<Outcome.ReminderCancelled>(CancelReminder("pills", done = true), chosen = question.options.single { it.label == "pills in the morning" })
        assertEquals(LocalDateTime.of(2026, 12, 23, 21, 0), done<Outcome.RemindersListed>(ListReminders(null)).reminders.first().at)
    }

    @Test
    fun `notes are saved, found, changed and undone`() = runBlocking {
        val id = done<Outcome.NoteCreated>(CreateNote("The wifi password is on the fridge")).id
        val other = done<Outcome.NoteCreated>(CreateNote("Gift ideas")).id
        assertEquals(listOf("The wifi password is on the fridge"), actions.notes.about("wifi").map { it.text })
        done<Outcome.Screen>(ShowNotes("fridge"))
        assertEquals(AppScreens.SHOW_NOTES to "fridge", started.single().let { it.action to it.getStringExtra(AppScreens.EXTRA_QUERY) })
        assertFails(FailReason.NOT_FOUND, ShowNotes("passport"))
        actions.notes.update(id, "It is on the door")
        done<Outcome.NoteDeleted>(Cancel, chosen = Choice("$other", "", null), confirmed = true)
        assertEquals(listOf("It is on the door"), actions.notes.observe().first().map { it.text })
    }
}
