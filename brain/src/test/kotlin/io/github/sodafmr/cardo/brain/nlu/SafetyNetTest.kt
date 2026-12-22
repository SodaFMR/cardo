package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.match.Target
import io.github.sodafmr.cardo.brain.match.Targets
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.brain.text.TextNormalizer
import java.io.File
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test

/**
 * The trained model over the held-out sentences, with a small phone of made-up alarms, timers and reminders: nothing is
 * deleted, changed or called at once by mistake, and hardly any right command has to ask. What every sentence gives is
 * written to `build/safety-net.jsonl`.
 */
class SafetyNetTest {
    private val heldout = File(TrainedModel.dir, "../../ml/nlu/data/heldout")
    private val clock = Clock.fixed(Instant.parse("2026-11-04T09:15:00Z"), ZoneId.of("Europe/Madrid"))
    private val today = LocalDate.now(clock)
    private val builder = CommandBuilder(clock)

    private class Sentence(val file: String, val lang: Lang, val text: String, val intent: String, val slots: List<SlotSpan>)

    private fun sentences(): List<Sentence> =
        listOf("en", "es", "second/en", "second/es").flatMap { file ->
            File(heldout, "$file.jsonl").readLines().filter { it.isNotBlank() }.map { line ->
                val row = Json.parseToJsonElement(line).jsonObject
                val text = row.getValue("text").jsonPrimitive.content
                val normalized = " ${TextNormalizer.normalize(text)} "
                val taken = BooleanArray(normalized.length)
                val slots = row.getValue("slots").jsonArray.map { it.jsonObject }.mapNotNull { slot ->
                    val words = TextNormalizer.normalize(slot.getValue("text").jsonPrimitive.content)
                    val at = generateSequence(normalized.indexOf(" $words ")) { normalized.indexOf(" $words ", it + 1) }.takeWhile { it >= 0 }.firstOrNull { !taken[it + 1] } ?: return@mapNotNull null
                    taken.fill(true, at + 1, at + 1 + words.length)
                    SlotSpan(slot.getValue("type").jsonPrimitive.content, words, at, at + words.length)
                }
                Sentence(file, if (file.endsWith("en")) Lang.EN else Lang.ES, text, row.getValue("intent").jsonPrimitive.content, slots)
            }
        }

    /** Several of each kind, some of them nearly the same, so that a word more or less can point at another one. */
    private inner class Phone(lang: Lang, wanted: Command?) {
        private val en = lang == Lang.EN
        private val once = Recurrence(emptySet())
        private val weekdays = Recurrence(DayOfWeek.entries.take(5).toSet())
        private var id = 100L

        val alarms = listOf(
            AlarmItem(1, LocalTime.of(6, 45), null, weekdays, if (en) "work" else "trabajo", true),
            AlarmItem(2, LocalTime.of(7, 0), today.plusDays(1), once, null, true),
            AlarmItem(3, LocalTime.of(9, 0), today.plusDays(3), once, if (en) "gym" else "gimnasio", true),
            AlarmItem(4, LocalTime.of(22, 0), null, Recurrence(DayOfWeek.entries.toSet()), if (en) "medicine" else "medicina", true),
            AlarmItem(5, LocalTime.of(8, 0), today.plusDays(1), once, null, false),
        ) + listOfNotNull(
            (wanted as? ControlAlarm)?.takeIf { it.time != null || it.date != null || it.label != null }?.let { AlarmItem(id++, it.time ?: LocalTime.of(7, 40), it.date ?: today.plusDays(1), once, it.label, it.action != AlarmAction.ON) },
        )
        val timers = listOf(
            TimerItem(11, Duration.ofMinutes(10), Duration.ofMinutes(4), Instant.now(clock), if (en) "pasta" else "pasta"),
            TimerItem(12, Duration.ofMinutes(45), Duration.ofMinutes(30), Instant.now(clock), if (en) "washing machine" else "lavadora"),
        ) + listOfNotNull(
            (wanted as? ControlTimer)?.let { asked ->
                val length = asked.duration?.takeIf { asked.action != TimerAction.ADD && asked.action != TimerAction.SET }
                if (length == null && asked.label == null) null else TimerItem(id++, length ?: Duration.ofMinutes(7), Duration.ofMinutes(3), Instant.now(clock), asked.label)
            },
        )
        val reminders = (
            if (en) listOf("call mom's doctor", "buy milk", "buy milk and eggs", "take out the trash", "meeting with the lawyer", "renew the insurance") else listOf("llamar al médico de mamá", "comprar leche", "comprar leche y huevos", "sacar la basura", "reunión con la abogada", "renovar el seguro")
        ).mapIndexed { n, task -> ReminderItem(21L + n, task, today.plusDays(n.toLong() + 1).atTime(17, 0).takeIf { n % 2 == 0 }, once, null) } + listOfNotNull(
            (wanted as? CancelReminder)?.takeIf { it.query != null || it.date != null || it.time != null }?.let { asked ->
                val at = if (asked.date == null && asked.time == null) null else (asked.date ?: today).atTime(asked.time ?: LocalTime.of(12, 0))
                ReminderItem(id++, asked.query ?: if (en) "water the plants" else "regar las plantas", at, once, asked.list)
            },
        )

        fun target(command: Command): Target<out Any>? =
            when (command) {
                is ControlAlarm -> Targets.alarms(command, alarms).takeIf { command.action != AlarmAction.STOP && command.action != AlarmAction.SNOOZE }
                is ControlTimer -> Targets.timers(command, timers)
                is CancelReminder -> Targets.reminders(command, reminders)
                else -> null
            }
    }

    /** What happens at once, as one text: the change and the thing it is done to. Null when Cardo asks first. */
    private fun atOnce(command: Command, phone: Phone): String? {
        val one = phone.target(command)?.takeIf { it.sure }?.found?.single()
        return when (command) {
            is ControlAlarm -> one?.let { "${command.action} ${command.newTime} ${command.shift} $it" }
            is ControlTimer -> one?.let { "${command.action} ${command.duration} $it" }
            is CancelReminder -> one?.let { "$it" }
            is CallContact -> "$command"
            else -> null
        }
    }

    @Test
    fun `nothing is deleted, changed or called at once by mistake`() {
        assumeTrue(heldout.isDirectory, "the held-out sentences are not present")
        val wrong = mutableListOf<String>()
        val asksForNothing = mutableListOf<String>()
        var right = 0
        val out = StringBuilder()
        TrainedModel.open().use { model ->
            val understanding = TrainedModel.understanding(model, clock)
            for (s in sentences()) {
                val normalized = TextNormalizer.normalize(s.text)
                val meaning = understanding.interpret(s.text, s.lang)
                val wanted = builder.build(s.intent, s.slots, s.lang, normalized)
                val sure = meaning.confidence >= 0.85f && builder.supported(meaning.intent, meaning.slots, normalized)
                val phone = Phone(s.lang, wanted)
                val ideal = wanted?.let { atOnce(it, phone) }
                val done = meaning.command?.takeIf { sure }?.let { atOnce(it, phone) }
                val row = "${s.file}: ${s.text} | wanted $wanted | understood ${meaning.command} (${meaning.confidence})"
                if (done != null && done != ideal) wrong += row
                if (ideal != null && meaning.command == wanted && meaning.confidence >= 0.85f) {
                    right++
                    if (done == null) asksForNothing += row
                }
                out.appendLine(
                    buildJsonObject {
                        put("f", s.file); put("n", normalized); put("gi", s.intent); put("pi", meaning.intent); put("c", meaning.confidence)
                        put("gs", s.slots.joinToString(" ; ") { "${it.type}=${it.text}" }); put("ps", meaning.slots.joinToString(" ; ") { "${it.type}=${it.text}" })
                        put("gc", wanted.toString()); put("pc", meaning.command.toString()); put("once", done); put("ideal", ideal)
                    },
                )
            }
        }
        File("build/safety-net.jsonl").writeText(out.toString())
        assertEquals(emptyList<String>(), wrong)
        assertTrue(asksForNothing.size <= right * 0.02, "${asksForNothing.size} of $right right commands ask: $asksForNothing")
    }
}
