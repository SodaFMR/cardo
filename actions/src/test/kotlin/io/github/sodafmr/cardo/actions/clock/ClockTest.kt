package io.github.sodafmr.cardo.actions.clock

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.UserManager
import android.provider.Settings
import io.github.sodafmr.cardo.actions.ActionsTest
import io.github.sodafmr.cardo.actions.store.CardoDatabase
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.AlarmAction
import io.github.sodafmr.cardo.brain.schema.CancelReminder
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.ControlAlarm
import io.github.sodafmr.cardo.brain.schema.ControlTimer
import io.github.sodafmr.cardo.brain.schema.CreateReminder
import io.github.sodafmr.cardo.brain.schema.SetAlarm
import io.github.sodafmr.cardo.brain.schema.SetTimer
import io.github.sodafmr.cardo.brain.schema.TimerAction
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.NextAlarm
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.Restore
import io.github.sodafmr.cardo.brain.schema.ShowAlarms
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

private val ONCE = Recurrence(emptySet())
private val DAILY = Recurrence(DayOfWeek.entries.toSet())

class ClockTest : ActionsTest() {
    private val system get() = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val notifications get() = shadowOf(context.getSystemService(NotificationManager::class.java))

    /** The times Android was asked for, in the phone's zone. */
    private val asked get() = system.scheduledAlarms.map { LocalDateTime.ofInstant(Instant.ofEpochMilli(it.triggerAtMs), clock.zone) }.sorted()

    private fun title(id: Long) = notifications.getNotification("clock", id.toInt())?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()

    private fun hear(action: String, id: Long? = null) = runBlocking { ClockReceiver.handle(context, id?.let { ClockReceiver.intent(context, action, it) } ?: Intent(action)) }

    /** The app starts again from what is saved, as after a restart. */
    private fun restart(clockChanged: Boolean = false) {
        shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.map { it.operation }.forEach { context.getSystemService(AlarmManager::class.java).cancel(it!!) }
        core = ClockCore(context, clock)
        ClockCore.replace(core)
        runBlocking { core.restore(clockChanged) }
    }

    private fun alarm(hour: Int, minute: Int = 0, repeat: Recurrence = ONCE, label: String? = null, date: LocalDate? = null) = done<Outcome.AlarmSet>(SetAlarm(LocalTime.of(hour, minute), date, repeat, label)).alarm

    private fun change(action: AlarmAction, time: LocalTime? = null, label: String? = null, newTime: LocalTime? = null, all: Boolean = false, date: LocalDate? = null) = ControlAlarm(action, time, date, label, newTime, all)

    // ---- alarms ----------------------------------------------------------------------------------------------------

    @Test
    fun `an alarm goes to the next time the clock says that`() {
        assertEquals(LocalDate.of(2026, 12, 23), alarm(7).date)
        assertEquals(LocalDate.of(2026, 12, 22), alarm(22).date)
        assertEquals(LocalDate.of(2027, 1, 14), alarm(6, date = LocalDate.of(2027, 1, 14)).date)
        assertEquals(listOf("2026-12-22T22:00", "2026-12-23T07:00", "2027-01-14T06:00"), asked.map { "$it" })
        assertTrue("it is an alarm clock for Android too", system.scheduledAlarms.all { it.alarmClockInfo != null })
        assertFails(FailReason.INVALID_VALUE, SetAlarm(LocalTime.of(9, 0), LocalDate.of(2026, 12, 22), ONCE, null))
    }

    @Test
    fun `the same alarm twice rings once`() {
        assertEquals(alarm(7).id, alarm(7).id)
        assertEquals(1, asked.size)
    }

    @Test
    fun `needs exact alarms and notifications`() {
        granted -= CardoPermission.EXACT_ALARMS
        assertNeeds(CardoPermission.EXACT_ALARMS, SetAlarm(LocalTime.of(7, 0), null, ONCE, null))
        granted += CardoPermission.EXACT_ALARMS
        granted -= CardoPermission.NOTIFICATIONS_POST
        assertNeeds(CardoPermission.NOTIFICATIONS_POST, SetTimer(Duration.ofMinutes(5), null))
        assertEquals(emptyList<LocalDateTime>(), asked)
    }

    @Test
    fun `rings, stops and is gone`() {
        val id = alarm(10, 30).id
        clock.advance(Duration.ofMinutes(30))
        hear(ClockReceiver.DUE, id)
        assertEquals(listOf(id), core.ringing.value)
        assertEquals(RingingService::class.java.name, shadowOf(context).nextStartedService.component!!.className)

        assertEquals(AlarmAction.STOP, done<Outcome.AlarmChanged>(change(AlarmAction.STOP)).action)
        assertEquals(emptyList<Long>() to emptyList<Entry>(), core.ringing.value to core.entries.value)
        assertFails(FailReason.NOT_FOUND, change(AlarmAction.STOP))
    }

    @Test
    fun `a daily alarm already waits for tomorrow while it rings`() {
        val id = alarm(10, 30, DAILY).id
        clock.advance(Duration.ofMinutes(30))
        hear(ClockReceiver.DUE, id)
        assertEquals(listOf("2026-12-23T10:30"), asked.map { "$it" })
        hear(ClockReceiver.STOP, id)
        assertEquals(listOf("2026-12-23T10:30"), asked.map { "$it" })
    }

    @Test
    fun `snooze rings again in ten minutes, also after a restart`() {
        val id = alarm(10, 30).id
        clock.advance(Duration.ofMinutes(30))
        hear(ClockReceiver.DUE, id)
        done<Outcome.AlarmChanged>(change(AlarmAction.SNOOZE))
        assertEquals(emptyList<Long>(), core.ringing.value)
        assertEquals(listOf("2026-12-22T10:40"), asked.map { "$it" })
        restart()
        assertEquals(listOf("2026-12-22T10:40"), asked.map { "$it" })
    }

    @Test
    fun `nobody stops it, so it says later that it rang`() = runBlocking {
        val id = alarm(10, 30).id
        clock.advance(Duration.ofMinutes(30))
        core.due(id)
        core.giveUp(core.ringing.value)
        assertEquals(emptyList<Long>(), core.ringing.value)
        assertTrue(title(id)!!.startsWith("Missed alarm at"))
    }

    @Test
    fun `it finishes what it began, although the one who asked goes when the sound stops`() = runBlocking {
        val id = alarm(10, 30, label = "gym").id
        clock.advance(Duration.ofMinutes(30))
        core.due(id)
        launch { core.ringing.collectLatest { ids -> if (ids.isEmpty()) this@launch.cancel() else core.giveUp(ids) } }.join()
        assertTrue(title(id)!!.startsWith("Missed alarm at"))
        assertEquals(emptyList<Entry>(), core.entries.value)
    }

    @Test
    fun `finds the alarm by time, half of the day or name`() {
        alarm(7, label = "gym")
        alarm(19)
        alarm(8)
        assertEquals("gym", done<Outcome.AlarmChanged>(change(AlarmAction.OFF, time = LocalTime.of(7, 0))).alarms.single().label)
        assertEquals(false, done<Outcome.AlarmsListed>(ShowAlarms).alarms.single { it.label == "gym" }.enabled)
        assertEquals(LocalTime.of(7, 0), done<Outcome.AlarmChanged>(change(AlarmAction.DELETE, label = "the gym")).alarms.single().time)
        // There is none at seven now, so it asks about the one in the evening, and "to eight" is in the evening too.
        assertEquals(LocalTime.of(20, 0), agreed<Outcome.AlarmChanged>(change(AlarmAction.MOVE, time = LocalTime.of(7, 0), newTime = LocalTime.of(8, 0))).alarms.single().time)
        assertEquals(listOf("2026-12-22T20:00", "2026-12-23T08:00"), asked.map { "$it" })
        assertFails(FailReason.NOT_FOUND, change(AlarmAction.DELETE, time = LocalTime.of(5, 0)))
        assertEquals(2, agreed<Outcome.AlarmChanged>(change(AlarmAction.DELETE, all = true)).alarms.size)
        assertEquals(emptyList<LocalDateTime>(), asked)
        done<Outcome.Restored>(Restore)
        assertEquals(listOf("2026-12-22T20:00", "2026-12-23T08:00"), asked.map { "$it" })
        assertFails(FailReason.NOT_FOUND, Restore)
    }

    @Test
    fun `only the alarm that was said is changed without asking`() {
        alarm(7, label = "gym", repeat = Recurrence(DayOfWeek.entries.toSet()))
        alarm(21, label = "take the pills")
        val nearly = listOf(
            change(AlarmAction.DELETE, label = "pills"), change(AlarmAction.DELETE, time = LocalTime.of(9, 0)), change(AlarmAction.DELETE, time = LocalTime.of(7, 0), date = LocalDate.of(2026, 12, 24)),
            change(AlarmAction.OFF, all = true), change(AlarmAction.MOVE, label = "pills", newTime = LocalTime.of(22, 0)),
        )
        for (command in nearly) assertTrue("$command", run(command) is ActionResult.NeedsConfirmation)
        assertEquals(2, done<Outcome.AlarmsListed>(ShowAlarms).alarms.count { it.enabled })
        // A yes is for the alarm that was read out, not for the best match at that moment.
        val question = run(change(AlarmAction.DELETE, label = "pills")) as ActionResult.NeedsConfirmation
        alarm(22, label = "pills")
        assertEquals("take the pills", done<Outcome.AlarmChanged>(question.command, question.chosen, confirmed = true).alarms.single().label)
        // An hour later is the same alarm at another time.
        assertEquals(LocalTime.of(8, 0), done<Outcome.AlarmChanged>(change(AlarmAction.MOVE, label = "gym").copy(shift = Duration.ofHours(1))).alarms.single().time)
    }

    @Test
    fun `two alarms at the same time are a question`() {
        alarm(7, label = "gym")
        alarm(7, label = "pills")
        val question = run(change(AlarmAction.DELETE, time = LocalTime.of(7, 0))) as ActionResult.NeedsChoice
        assertEquals(listOf("gym", "pills"), question.options.map { it.label })
        assertEquals("pills", done<Outcome.AlarmChanged>(change(AlarmAction.DELETE, time = LocalTime.of(7, 0)), chosen = question.options[1]).alarms.single().label)
    }

    @Test
    fun `an alarm of the phone's clock app can be switched off too`() {
        install("com.clock", "Clock", accepts("android.intent.action.DISMISS_ALARM"))
        assertEquals("Clock", done<Outcome.HandedOff>(change(AlarmAction.OFF, time = LocalTime.of(6, 45))).appLabel)
        assertEquals(6 to 45, started.single().let { it.getIntExtra("android.intent.extra.alarm.HOUR", -1) to it.getIntExtra("android.intent.extra.alarm.MINUTES", -1) })
    }

    @Test
    fun `the next alarm is not a timer`() {
        assertNull(done<Outcome.NextAlarmIs>(NextAlarm).at)
        done<Outcome.TimerSet>(SetTimer(Duration.ofMinutes(5), null))
        alarm(7)
        assertEquals(LocalDateTime.of(2026, 12, 23, 7, 0), done<Outcome.NextAlarmIs>(NextAlarm).at)
    }

    // ---- restarts and changes of time ------------------------------------------------------------------------------

    @Test
    fun `everything comes back after a restart, before the first unlock`() {
        val id = alarm(22, label = "pills").id
        done<Outcome.TimerSet>(SetTimer(Duration.ofMinutes(20), "pasta"))
        CardoDatabase.close()
        shadowOf(context.getSystemService(UserManager::class.java)).setUserUnlocked(false)
        restart()
        assertEquals(listOf("2026-12-22T10:20", "2026-12-22T22:00"), asked.map { "$it" })
        clock.advance(Duration.ofHours(12))
        hear(ClockReceiver.DUE, id)
        assertEquals("it rings without its name", listOf(id), core.ringing.value)
    }

    @Test
    fun `what was missed while the phone was off`() {
        val late = alarm(10, 5).id
        val missed = alarm(10, 30).id
        val daily = alarm(9, 0, DAILY).id
        clock.advance(Duration.ofMinutes(12)) // 10:12
        restart()
        assertEquals("seven minutes late is still an alarm", listOf(late), core.ringing.value)
        clock.advance(Duration.ofHours(24))
        restart()
        assertTrue(title(missed)!!.startsWith("Missed alarm at"))
        assertNull(core[missed])
        assertEquals(LocalDateTime.of(2026, 12, 24, 9, 0), core[daily]!!.wall)
    }

    @Test
    fun `in another time zone the alarm rings at the hour of that place and the timer when it was due`() {
        alarm(22)
        done<Outcome.TimerSet>(SetTimer(Duration.ofMinutes(30), null))
        clock.zoneId = ZoneId.of("America/New_York") // It is four in the morning there.
        hear(Intent.ACTION_TIMEZONE_CHANGED)
        assertEquals(listOf("2026-12-22T04:30", "2026-12-22T22:00"), asked.map { "$it" })
    }

    @Test
    fun `changing the phone's time does not change how long a timer lasts`() {
        done<Outcome.TimerSet>(SetTimer(Duration.ofMinutes(30), null))
        clock.now += Duration.ofHours(3) // The uptime of the phone does not move.
        hear(Intent.ACTION_TIME_CHANGED)
        assertEquals(listOf("2026-12-22T13:30"), asked.map { "$it" })
        assertEquals(Duration.ofMinutes(30), timers().single().remaining)
    }

    @Test
    fun `a daily alarm rings today when the time goes back before it`() {
        alarm(9, 0, DAILY)
        assertEquals(listOf("2026-12-23T09:00"), asked.map { "$it" })
        clock.now -= Duration.ofHours(2)
        hear(Intent.ACTION_TIME_CHANGED)
        assertEquals(listOf("2026-12-22T09:00"), asked.map { "$it" })
    }

    @Test
    fun `without exact alarms it is asked for anyway`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        try {
            alarm(22)
            assertEquals(listOf("2026-12-22T22:00"), asked.map { "$it" })
            assertNull(system.scheduledAlarms.single().alarmClockInfo)
        } finally {
            ShadowAlarmManager.setCanScheduleExactAlarms(true)
        }
    }

    // ---- timers ----------------------------------------------------------------------------------------------------

    private fun timers() = done<Outcome.TimersListed>(io.github.sodafmr.cardo.brain.schema.ShowTimers()).timers

    private fun timer(action: TimerAction, label: String? = null, minutes: Long? = null, all: Boolean = false) = ControlTimer(action, label, minutes?.let(Duration::ofMinutes), all)

    @Test
    fun `several timers with a name`() {
        done<Outcome.TimerSet>(SetTimer(Duration.ofMinutes(10), "pasta"))
        done<Outcome.TimerSet>(SetTimer(Duration.ofMinutes(25), "pizza"))
        clock.advance(Duration.ofMinutes(4))
        assertEquals(listOf("pasta" to 6L, "pizza" to 21L), timers().map { it.label to it.remaining.toMinutes() })

        assertEquals(listOf("pasta", "pizza"), (run(timer(TimerAction.PAUSE)) as ActionResult.NeedsChoice).options.map { it.label })
        val paused = done<Outcome.TimerChanged>(timer(TimerAction.PAUSE, "pasta")).timers.single()
        assertEquals(Duration.ofMinutes(6) to null, paused.remaining to paused.endsAt)
        clock.advance(Duration.ofMinutes(10))
        assertEquals(6L, timers().single { it.label == "pasta" }.remaining.toMinutes())

        // Only one is paused, so there is nothing to ask.
        assertEquals(clock.instant() + Duration.ofMinutes(6), done<Outcome.TimerChanged>(timer(TimerAction.RESUME)).timers.single().endsAt)
        assertEquals(11L, done<Outcome.TimerChanged>(timer(TimerAction.ADD, "pasta", 5)).timers.single().remaining.toMinutes())
        assertEquals(3L, done<Outcome.TimerChanged>(timer(TimerAction.SET, "pizza", 3)).timers.single().remaining.toMinutes())
        assertEquals(1L, done<Outcome.TimerChanged>(ControlTimer(TimerAction.ADD, "pizza", Duration.ofMinutes(-2), false)).timers.single().remaining.toMinutes())
        assertEquals(2, agreed<Outcome.TimerChanged>(timer(TimerAction.CANCEL, all = true)).timers.size)
        assertEquals(emptyList<LocalDateTime>(), asked)
    }

    @Test
    fun `finds the timer by how long it was set for`() {
        done<Outcome.TimerSet>(SetTimer(Duration.ofMinutes(10), null))
        done<Outcome.TimerSet>(SetTimer(Duration.ofMinutes(25), null))
        assertEquals(Duration.ofMinutes(25), done<Outcome.TimerChanged>(timer(TimerAction.CANCEL, minutes = 25)).timers.single().total)
        assertFails(FailReason.NOT_FOUND, timer(TimerAction.CANCEL, minutes = 90))
        assertFails(FailReason.INVALID_VALUE, SetTimer(Duration.ZERO, null))
    }

    @Test
    fun `a ringing timer can go on`() {
        done<Outcome.TimerSet>(SetTimer(Duration.ofMinutes(10), null))
        clock.advance(Duration.ofMinutes(10))
        val id = core.entries.value.single().id
        hear(ClockReceiver.DUE, id)
        assertEquals(listOf(id), core.ringing.value)
        assertEquals(2L, done<Outcome.TimerChanged>(timer(TimerAction.ADD, minutes = 2)).timers.single().remaining.toMinutes())
        assertEquals(emptyList<Long>() to listOf("2026-12-22T10:12"), core.ringing.value to asked.map { "$it" })
    }

    @Test
    fun `the notification buttons pause and resume`() {
        done<Outcome.TimerSet>(SetTimer(Duration.ofMinutes(10), "pasta"))
        val id = core.entries.value.single().id
        assertEquals("pasta", title(id))
        assertEquals("Timer", notifications.getNotification("clock", id.toInt()).publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        // On a locked phone these need the unlock.
        assertEquals(listOf(true, true), notifications.getNotification("clock", id.toInt()).actions.map { it.isAuthenticationRequired })
        hear(ClockReceiver.PAUSE, id)
        assertEquals(emptyList<LocalDateTime>(), asked)
        assertEquals(listOf(true, true), notifications.getNotification("clock", id.toInt()).actions.map { it.isAuthenticationRequired })
        hear(ClockReceiver.RESUME, id)
        assertEquals(1, asked.size)
        hear(ClockReceiver.STOP, id)
        assertEquals(emptyList<Entry>(), core.entries.value)
    }

    @Test
    fun `the stopwatch counts the time that passes`() {
        val start = done<Outcome.StopwatchStarted>(io.github.sodafmr.cardo.brain.schema.StartStopwatch).at
        clock.advance(Duration.ofSeconds(90))
        assertEquals("starting it twice does not lose the time", start, done<Outcome.StopwatchStarted>(io.github.sodafmr.cardo.brain.schema.StartStopwatch).at)
        assertEquals(Duration.ofSeconds(90), done<Outcome.StopwatchStopped>(io.github.sodafmr.cardo.brain.schema.StopStopwatch).elapsed)
        assertFails(FailReason.NOT_FOUND, io.github.sodafmr.cardo.brain.schema.StopStopwatch)
    }

    // ---- reminders in the clock ------------------------------------------------------------------------------------

    @Test
    fun `a reminder shows its words, and hides them on a locked screen`() {
        lang = Lang.ES
        val id = done<Outcome.ReminderCreated>(CreateReminder("comprar pan", LocalDateTime.of(2026, 12, 22, 18, 0), ONCE)).id
        clock.advance(Duration.ofHours(8))
        hear(ClockReceiver.DUE, id)
        assertEquals("comprar pan", title(id))
        assertEquals(listOf(true, true), notifications.getNotification("clock", id.toInt()).actions.map { it.isAuthenticationRequired })
        assertEquals("Recordatorio", notifications.getNotification("clock", id.toInt()).publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        hear(ClockReceiver.SNOOZE, id)
        assertEquals(listOf("2026-12-22T18:10"), asked.map { "$it" })
        hear(ClockReceiver.DONE, id)
        assertEquals(emptyList<Entry>(), core.entries.value)
    }

    @Test
    fun `a reminder that came before the first unlock says what it is after it`() {
        val id = done<Outcome.ReminderCreated>(CreateReminder("buy bread", LocalDateTime.of(2026, 12, 22, 18, 0), ONCE)).id
        val users = shadowOf(context.getSystemService(UserManager::class.java))
        users.setUserUnlocked(false)
        clock.advance(Duration.ofHours(9))
        restart()
        assertEquals("Reminder", title(id))
        users.setUserUnlocked(true)
        hear(Intent.ACTION_BOOT_COMPLETED)
        assertEquals("buy bread", title(id))
    }

    @Test
    fun `nothing with words is in the storage that opens before the first unlock`() {
        alarm(7, label = "divorce lawyer")
        done<Outcome.ReminderCreated>(CreateReminder("buy the ring", LocalDateTime.of(2026, 12, 22, 18, 0), ONCE, list = "secrets"))
        val saved = context.createDeviceProtectedStorageContext().getSharedPreferences("clock", 0).all.toString()
        for (word in listOf("lawyer", "ring\"", "secrets")) assertFalse(saved, word in saved)
    }

    @Test
    fun `undo deletes exactly what was created`() {
        alarm(7)
        val id = alarm(8).id
        done<Outcome.AlarmChanged>(change(AlarmAction.DELETE), chosen = io.github.sodafmr.cardo.brain.schema.Choice("$id", "", null), confirmed = true)
        assertEquals(LocalTime.of(7, 0), done<Outcome.AlarmsListed>(ShowAlarms).alarms.single().time)
        val reminder = done<Outcome.ReminderCreated>(CreateReminder("x", null, ONCE)).id
        done<Outcome.ReminderCancelled>(CancelReminder(null), chosen = io.github.sodafmr.cardo.brain.schema.Choice("$reminder", "", null), confirmed = true)
    }

    @Test
    fun `says when the alarm volume is at zero`() {
        shadowOf(context.getSystemService(android.media.AudioManager::class.java)).setStreamVolume(0)
        assertTrue(done<Outcome.AlarmSet>(SetAlarm(LocalTime.of(7, 0), null, ONCE, null)).silent)
    }

    @Test
    fun `the count of restarts of the phone tells an old uptime from a new one`() {
        done<Outcome.TimerSet>(SetTimer(Duration.ofMinutes(30), null))
        Settings.Global.putInt(context.contentResolver, Settings.Global.BOOT_COUNT, 5)
        clock.now += Duration.ofMinutes(10) // Ten minutes switched off: the uptime starts again.
        restart()
        assertEquals(Duration.ofMinutes(20), timers().single().remaining)
    }
}
