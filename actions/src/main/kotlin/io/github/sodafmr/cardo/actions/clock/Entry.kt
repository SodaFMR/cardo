package io.github.sodafmr.cardo.actions.clock

import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The phone's time in the zone the phone is in now. `Clock.systemDefaultZone()` would keep the zone it started with. */
object PhoneClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()

    override fun withZone(zone: ZoneId): Clock = system(zone)

    override fun instant(): Instant = Instant.now()

    override fun millis(): Long = System.currentTimeMillis()
}

enum class Kind { ALARM, TIMER, REMINDER, STOPWATCH, DND_END }

/**
 * An instant that does not depend on the wall clock: [epoch] is right as long as nobody changes the phone's time, and
 * [elapsed] (the phone's uptime at that instant) puts it right again after a change, until the next restart ([boot]).
 */
data class Moment(val epoch: Long, val elapsed: Long, val boot: Int) {
    fun corrected(now: Moment): Moment = if (boot == now.boot) copy(epoch = now.epoch + (elapsed - now.elapsed)) else this

    operator fun plus(millis: Long) = copy(epoch = epoch + millis, elapsed = elapsed + millis)

    companion object {
        fun now(clock: Clock, resolver: ContentResolver) = Moment(clock.millis(), SystemClock.elapsedRealtime(), Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, 0))
    }
}

/**
 * Something that happens at a time. It has no words: names and texts are in the encrypted database, because this is kept
 * where the phone can read it after a restart, before anyone unlocks it.
 *
 * [wall] is what the clock on the wall says when an alarm or a reminder is due (the next one, with [days]); a change of
 * time zone moves the instant and not this. Null in a reminder without a time. [moment] is the instant for the rest: the
 * end of a timer or of Do Not Disturb, the start of the stopwatch, or, in an alarm or a reminder, when it rings again
 * after a snooze. An alarm or a timer that is ringing has it in the past. [left] is what remains of a paused timer.
 */
data class Entry(
    val id: Long,
    val kind: Kind,
    val wall: LocalDateTime? = null,
    val days: Set<DayOfWeek> = emptySet(),
    val enabled: Boolean = true,
    val moment: Moment? = null,
    val total: Long = 0,
    val left: Long? = null,
) {
    /** Every instant at which something has to happen. */
    fun due(zone: ZoneId): List<Long> =
        when (kind) {
            Kind.STOPWATCH -> emptyList()
            Kind.TIMER, Kind.DND_END -> listOfNotNull(moment?.epoch?.takeIf { left == null })
            Kind.ALARM, Kind.REMINDER -> listOfNotNull(moment?.epoch, wall?.takeIf { enabled }?.atZone(zone)?.toInstant()?.toEpochMilli())
        }

    /** The first time after [now] that falls on one of [days]; null for something that happens once. */
    fun nextRepeat(now: LocalDateTime): LocalDateTime? {
        val time = wall?.toLocalTime() ?: return null
        if (days.isEmpty()) return null
        return (0L..7L).map { now.toLocalDate().plusDays(it).atTime(time) }.first { it > now && it.dayOfWeek in days }
    }
}

/** The entries, in memory and in storage the phone can read before the first unlock. */
internal class EntryStore(context: Context) {
    private val saved: SharedPreferences = context.createDeviceProtectedStorageContext().getSharedPreferences("clock", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val entries: StateFlow<List<Entry>> get() = state

    operator fun get(id: Long): Entry? = state.value.firstOrNull { it.id == id }

    fun of(kind: Kind): List<Entry> = state.value.filter { it.kind == kind }

    fun newId(): Long {
        val id = saved.getLong(LAST_ID, 0) + 1
        check(saved.edit().putLong(LAST_ID, id).commit()) { "cannot save" }
        return id
    }

    /** Written to storage before it returns: an alarm that was confirmed out loud must survive a dead battery. */
    fun save(entry: Entry) {
        check(saved.edit().putString("$ENTRY${entry.id}", write(entry)).commit()) { "cannot save" }
        state.value = (state.value.filter { it.id != entry.id } + entry).sortedBy { it.id }
    }

    fun delete(id: Long) {
        check(saved.edit().remove("$ENTRY$id").commit()) { "cannot save" }
        state.value = state.value.filter { it.id != id }
    }

    /** The language of the ringing screen before the first unlock, when the settings cannot be read. */
    var language: String?
        get() = saved.getString(LANGUAGE, null)
        set(value) = saved.edit().putString(LANGUAGE, value).apply()

    private fun load(): List<Entry> = saved.all.filterKeys { it.startsWith(ENTRY) }.values.mapNotNull { read(it as? String ?: return@mapNotNull null) }.sortedBy { it.id }

    private fun write(entry: Entry): String =
        JSONObject()
            .put("id", entry.id)
            .put("kind", entry.kind.name)
            .putOpt("wall", entry.wall?.toString())
            .put("days", JSONArray(entry.days.map { it.value }))
            .put("enabled", entry.enabled)
            .putOpt("moment", entry.moment?.let { JSONArray(listOf(it.epoch, it.elapsed, it.boot)) })
            .put("total", entry.total)
            .putOpt("left", entry.left)
            .toString()

    /** Null for one that cannot be read, so that it does not take the others with it. */
    private fun read(text: String): Entry? =
        try {
            val json = JSONObject(text)
            val days = json.getJSONArray("days")
            Entry(
                id = json.getLong("id"),
                kind = Kind.valueOf(json.getString("kind")),
                wall = json.optString("wall").ifEmpty { null }?.let(LocalDateTime::parse),
                days = (0 until days.length()).map { DayOfWeek.of(days.getInt(it)) }.toSet(),
                enabled = json.getBoolean("enabled"),
                moment = json.optJSONArray("moment")?.let { Moment(it.getLong(0), it.getLong(1), it.getInt(2)) },
                total = json.getLong("total"),
                left = if (json.has("left")) json.getLong("left") else null,
            )
        } catch (_: JSONException) {
            null
        } catch (_: RuntimeException) {
            null
        }

    private companion object {
        const val ENTRY = "entry"
        const val LAST_ID = "last_id"
        const val LANGUAGE = "language"
    }
}
