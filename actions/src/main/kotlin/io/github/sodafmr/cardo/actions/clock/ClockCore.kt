package io.github.sodafmr.cardo.actions.clock

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.os.UserManager
import io.github.sodafmr.cardo.actions.AppScreens
import io.github.sodafmr.cardo.actions.store.CardoDatabase
import io.github.sodafmr.cardo.actions.store.Label
import io.github.sodafmr.cardo.brain.Lang
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The one scheduler for alarms, timers, reminders, the stopwatch and the end of Do Not Disturb. Every change is written
 * down before it is handed to Android, so that [restore] can put everything back after a restart, an update or a change of
 * the phone's time.
 */
class ClockCore internal constructor(context: Context, private val clock: Clock = PhoneClock) {
    private val context = context.applicationContext
    private val store = EntryStore(this.context)
    private val alarms = this.context.getSystemService(AlarmManager::class.java)
    private val notices = ClockNotices(this.context, clock)
    private val awake = this.context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "cardo:ringing").apply { setReferenceCounted(false) }
    private val lock = Mutex()
    private val ringingNow = MutableStateFlow<List<Long>>(emptyList())

    /** Everything there is, without words. */
    val entries: StateFlow<List<Entry>> get() = store.entries

    /** The alarms and timers that are sounding, the latest last. */
    val ringing: StateFlow<List<Long>> = ringingNow.asStateFlow()

    /** The language of what is shown outside a conversation. The app sets it when the user changes it. */
    var language: Lang
        get() = store.language?.let { name -> Lang.entries.firstOrNull { it.name == name } } ?: Lang.EN
        set(value) {
            if (value != language) store.language = value.name
        }

    private val zone: ZoneId get() = clock.zone

    internal fun now() = Moment.now(clock, context.contentResolver)

    internal fun local(at: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), zone)

    internal operator fun get(id: Long): Entry? = store[id]

    internal fun of(kind: Kind) = store.of(kind)

    /** When [entry] will sound or show next; null when it will not. */
    internal fun next(entry: Entry): Long? = clock.millis().let { now -> entry.due(zone).filter { it > now }.minOrNull() }

    /** The user's own words for an entry. Before the first unlock nobody can read them. */
    internal suspend fun label(id: Long): Label? = if (canReadWords) CardoDatabase.get(context).labels().get(id) else null

    private val canReadWords get() = context.getSystemService(UserManager::class.java).isUserUnlocked

    internal suspend fun add(entry: Entry, label: String? = null, list: String? = null): Entry =
        whole {
            val new = entry.copy(id = store.newId())
            if (label != null) CardoDatabase.get(context).labels().put(Label(new.id, label, list))
            put(new)
            new
        }

    /** Changes an entry that may have changed or gone in the meantime. */
    internal suspend fun change(id: Long, by: (Entry) -> Entry): Entry? = whole { store[id]?.let(by)?.also { put(it) } }

    /** This time is done: the notification goes, and each one comes back at its next time, or is finished when it has none. */
    internal suspend fun done(next: Map<Long, LocalDateTime?>) =
        whole {
            keep(next.keys)
            for ((id, wall) in next) {
                notices.cancel(id)
                if (wall == null) drop(id) else store[id]?.let { put(it.copy(wall = wall, moment = null)) }
            }
        }

    /** Something the user did not set by hand, so there is nothing to undo. */
    internal suspend fun remove(id: Long) = whole { drop(id) }

    internal suspend fun remove(ids: Collection<Long>) =
        whole {
            keep(ids)
            ids.forEach { drop(it) }
        }

    /** The entries of the last deletion with their words, for "undo that". Only in memory. */
    private var removed: List<Pair<Entry, Label?>> = emptyList()

    private suspend fun keep(ids: Collection<Long>) {
        removed = ids.mapNotNull { store[it] }.filter { it.id !in ringing.value }.map { it to label(it.id) }
    }

    /** Puts back what [remove] or [done] took last. False when there is nothing. */
    internal suspend fun putBack(): Boolean =
        whole {
            val back = removed
            removed = emptyList()
            for ((entry, label) in back) {
                if (label != null) CardoDatabase.get(context).labels().put(label)
                put(entry)
                if (entry.due(zone).any { it <= now().epoch }) dueNow(entry.id)
            }
            back.isNotEmpty()
        }

    /** Something is due. Called by Android at the time that was asked for, or by [restore] later than that. */
    internal suspend fun due(id: Long) = whole { dueNow(id) }

    /**
     * Puts everything back: Android forgets it when the phone restarts or the app is updated or stopped by force.
     * What should have happened in the meantime happens now, or is reported when it is too late to be of use.
     * With [clockChanged] the phone's time or zone is another one.
     */
    suspend fun restore(clockChanged: Boolean = false) =
        whole {
            val now = now()
            for (saved in entries.value) {
                var entry = saved.moment?.let { saved.copy(moment = it.corrected(now)) } ?: saved
                if (clockChanged && entry.enabled) {
                    // Not one that rang a moment ago, when the network only put the clock right by a second.
                    entry.nextRepeat(local(now.epoch + JUST_RANG.toMillis()))?.let { entry = entry.copy(wall = it) }
                }
                val overdue = entry.id !in ringing.value && entry.due(zone).any { it <= now.epoch }
                if (overdue) {
                    store.save(entry)
                    dueNow(entry.id)
                } else {
                    put(entry)
                }
            }
        }

    /** After the first unlock, the reminders that came while their words could not be read. */
    internal suspend fun showWaitingReminders() {
        val since = local(clock.millis() - WAITING.toMillis())
        of(Kind.REMINDER).filter { !it.enabled && it.moment == null && it.wall != null && it.wall > since }.forEach { notices.reminder(it.id, label(it.id), language) }
    }

    /** Silences [ids] and returns what they were. An alarm that does not repeat has done its job and goes. */
    internal suspend fun stop(ids: List<Long>): List<Entry> =
        whole {
            ids.mapNotNull { store[it] }.onEach { entry ->
                silence(entry.id)
                if (entry.kind == Kind.TIMER || (entry.kind == Kind.ALARM && !entry.enabled)) drop(entry.id) else put(entry.copy(moment = null))
            }
        }

    /** Silences [ids] and rings again later. */
    internal suspend fun snooze(ids: List<Long>, alarmBy: Duration = SNOOZE, timerBy: Duration = ONE_MORE): List<Entry> =
        whole {
            ids.mapNotNull { store[it] }.map { entry ->
                silence(entry.id)
                notices.cancel(entry.id)
                val by = if (entry.kind == Kind.TIMER) timerBy else alarmBy
                entry.copy(moment = now() + by.toMillis(), left = null).also { put(it) }
            }
        }

    /** Nobody stopped them in [RING_LIMIT]. */
    internal suspend fun giveUp(ids: List<Long>) =
        withContext(NonCancellable) { stop(ids).forEach { notices.missed(it, local(it.moment?.epoch ?: clock.millis()), language) } }

    /**
     * One change at a time, and finished once it has begun: the ringing service and screen close, and cancel their work,
     * as soon as the sound stops.
     */
    private suspend fun <T> whole(change: suspend () -> T): T = withContext(NonCancellable) { lock.withLock { change() } }

    private suspend fun dueNow(id: Long) {
        val entry = store[id] ?: return
        val now = now()
        val since = entry.due(zone).filter { it <= now.epoch }.minOrNull() ?: return put(entry) // It was changed meanwhile.
        val inTime = now.epoch - since <= LATE.toMillis()
        val wallDue = entry.enabled && entry.wall != null && entry.wall.atZone(zone).toInstant().toEpochMilli() <= now.epoch
        val next = if (wallDue) entry.nextRepeat(local(now.epoch)) else null
        val after = if (wallDue) entry.copy(wall = next ?: entry.wall, enabled = next != null) else entry
        when (entry.kind) {
            Kind.ALARM, Kind.TIMER ->
                if (inTime) {
                    put(after.copy(moment = now))
                    ring(id)
                } else {
                    if (entry.kind == Kind.ALARM && after.enabled) put(after.copy(moment = null)) else drop(id)
                    notices.missed(entry, local(since), language)
                }
            // Late is better than never for a reminder.
            Kind.REMINDER -> {
                put(after.copy(moment = null))
                notices.reminder(id, label(id), language)
            }
            Kind.DND_END -> {
                drop(id)
                endDoNotDisturb()
            }
            Kind.STOPWATCH -> Unit
        }
    }

    private suspend fun put(entry: Entry) {
        store.save(entry)
        val operation = operation(entry.id)
        val next = next(entry)
        when {
            next == null -> alarms.cancel(operation)
            // Only on Android 12, where the user can take this permission away. Late, and not never.
            !alarms.canScheduleExactAlarms() -> alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, operation)
            entry.kind == Kind.ALARM || entry.kind == Kind.TIMER -> alarms.setAlarmClock(AlarmManager.AlarmClockInfo(next, AppScreens.open(context, AppScreens.SHOW_ALARMS)), operation)
            else -> alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, operation)
        }
        val running = entry.kind == Kind.STOPWATCH || (entry.kind == Kind.TIMER && (next != null || entry.left != null))
        if (running) notices.running(entry, label(entry.id)?.text, language)
    }

    private suspend fun drop(id: Long) {
        silence(id)
        alarms.cancel(operation(id))
        notices.cancel(id)
        store.delete(id)
        if (canReadWords) CardoDatabase.get(context).labels().delete(id)
    }

    private fun operation(id: Long): PendingIntent = PendingIntent.getBroadcast(context, 0, ClockReceiver.intent(context, ClockReceiver.DUE, id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private suspend fun ring(id: Long) {
        // Between this and the service the phone could go back to sleep.
        awake.acquire(RING_LIMIT.toMillis() + 5_000)
        notices.cancel(id)
        ringingNow.value = ringingNow.value - id + id
        try {
            context.startForegroundService(Intent(context, RingingService::class.java))
        } catch (_: IllegalStateException) {
            // Android refused to start it. The notification makes the sound itself.
            notices.ringAloud(id, label(id)?.text, language)
        }
    }

    private fun silence(id: Long) {
        ringingNow.value -= id
        if (ringingNow.value.isEmpty() && awake.isHeld) awake.release()
    }

    private fun endDoNotDisturb() {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.isNotificationPolicyAccessGranted) manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
    }

    companion object {
        /** How long after its time an alarm still rings, for example when the phone was restarting. */
        internal val LATE: Duration = Duration.ofMinutes(10)
        internal val RING_LIMIT: Duration = Duration.ofMinutes(10)
        internal val SNOOZE: Duration = Duration.ofMinutes(10)
        internal val ONE_MORE: Duration = Duration.ofMinutes(1)
        private val JUST_RANG: Duration = Duration.ofMinutes(2)
        private val WAITING: Duration = Duration.ofHours(24)

        @Volatile private var instance: ClockCore? = null

        /** The app, its receivers and the ringing service share one. It can be used before the first unlock. */
        fun get(context: Context): ClockCore = instance ?: synchronized(this) { instance ?: ClockCore(context).also { instance = it } }

        internal fun replace(core: ClockCore?) {
            instance = core
        }
    }
}
