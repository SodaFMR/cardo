package io.github.sodafmr.cardo.actions.clock

import android.os.Looper
import io.github.sodafmr.cardo.actions.ActionsTest
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.TimerAction
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.robolectric.Shadows.shadowOf

class ClockDeskTest : ActionsTest() {
    private val desk get() = actions.clock

    private fun <T> wait(work: suspend () -> T): T =
        runBlocking {
            val result = async(Dispatchers.IO) { work() }
            while (!result.isCompleted) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(1)
            }
            result.await()
        }

    private fun board() = wait { desk.observe().first() }

    @Test
    fun `alarms come by time of day with their next ring and a clean name`() {
        assertNull(wait { desk.saveAlarm(null, LocalTime.of(22, 0), emptySet(), "  Night\nshift  ") })
        assertNull(wait { desk.saveAlarm(null, LocalTime.of(7, 30), setOf(DayOfWeek.MONDAY), null) })
        val alarms = board().alarms
        assertEquals(listOf("07:30", "22:00"), alarms.map { "${it.item.time}" })
        assertEquals(listOf(null, "Night shift"), alarms.map { it.item.label })
        assertEquals(listOf(LocalDateTime.of(2026, 12, 28, 7, 30), LocalDateTime.of(2026, 12, 22, 22, 0)), alarms.map { it.next })
        assertEquals(ClockDesk.MAX_LABEL, wait { desk.saveAlarm(null, LocalTime.of(5, 0), emptySet(), "x".repeat(500)) }.let { board().alarms.first().item.label!!.length })
    }

    @Test
    fun `an alarm is edited, switched off and on, and deleted`() {
        wait { desk.saveAlarm(null, LocalTime.of(7, 0), emptySet(), "Gym") }
        val id = board().alarms.single().item.id
        wait { desk.switchAlarm(id, false) }
        assertEquals(false to null, board().alarms.single().let { it.item.enabled to it.next })

        wait { desk.saveAlarm(id, LocalTime.of(8, 15), setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), "") }
        val edited = board().alarms.single()
        assertEquals(id, edited.item.id)
        assertEquals(LocalTime.of(8, 15), edited.item.time)
        assertEquals(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), edited.item.repeat.days)
        assertEquals(true, edited.item.enabled)
        assertNull(edited.item.label)
        assertEquals(LocalDateTime.of(2026, 12, 26, 8, 15), edited.next)

        wait { desk.switchAlarm(id, false) }
        wait { desk.switchAlarm(id, true) }
        assertEquals(LocalDateTime.of(2026, 12, 26, 8, 15), board().alarms.single().next)
        wait { desk.deleteAlarm(id) }
        assertEquals(emptyList<AlarmRow>(), board().alarms)
    }

    @Test
    fun `a timer is paused, resumed, given a minute and cancelled`() {
        assertNull(wait { desk.startTimer(Duration.ofMinutes(5), "Tea") })
        wait { desk.startTimer(Duration.ofMinutes(20), null) }
        val (tea, other) = board().timers
        assertEquals("Tea" to Duration.ofMinutes(5), tea.label to tea.remaining)

        clock.advance(Duration.ofMinutes(1))
        wait { desk.changeTimer(tea.id, TimerAction.PAUSE) }
        clock.advance(Duration.ofMinutes(10))
        val paused = board().timers.first()
        assertEquals(Duration.ofMinutes(4) to null, paused.remaining to paused.endsAt)

        wait { desk.changeTimer(tea.id, TimerAction.RESUME) }
        wait { desk.changeTimer(tea.id, TimerAction.ADD) }
        val running = board().timers.first()
        assertEquals(Duration.ofMinutes(5), running.remaining)
        assertEquals(clock.instant().plus(Duration.ofMinutes(5)), running.endsAt)

        wait { desk.changeTimer(tea.id, TimerAction.CANCEL) }
        assertEquals(listOf(other.id), board().timers.map { it.id })
    }

    @Test
    fun `a change says which permission it lacks and sets nothing`() {
        granted -= CardoPermission.NOTIFICATIONS_POST
        assertEquals(CardoPermission.NOTIFICATIONS_POST, wait { desk.saveAlarm(null, LocalTime.of(7, 0), emptySet(), null) })
        assertEquals(CardoPermission.NOTIFICATIONS_POST, wait { desk.startTimer(Duration.ofMinutes(1), null) })
        granted += CardoPermission.NOTIFICATIONS_POST
        granted -= CardoPermission.EXACT_ALARMS
        assertEquals(CardoPermission.EXACT_ALARMS, wait { desk.saveAlarm(null, LocalTime.of(7, 0), emptySet(), null) })
        assertEquals(ClockBoard(), board())
    }

    @Test
    fun `a change to one that is gone does nothing`() {
        assertNull(wait { desk.switchAlarm(99, true) })
        assertNull(wait { desk.deleteAlarm(99) })
        assertNull(wait { desk.saveAlarm(99, LocalTime.NOON, emptySet(), "x") })
        assertNull(wait { desk.changeTimer(99, TimerAction.PAUSE) })
        assertNull(wait { desk.startTimer(Duration.ofDays(30), null) })
        assertEquals(ClockBoard(), board())
    }
}
