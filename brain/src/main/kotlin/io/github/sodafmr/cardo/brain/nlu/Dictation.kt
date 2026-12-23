package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.text.TextNormalizer

/**
 * What the user dictates: a message, a note, a reminder. The model reads a limited number of pieces and labels them one by
 * one, so a long text can come cut or in parts. These are taken whole, from where they begin to the end of the sentence.
 */
internal object Dictation {
    private val TEXT = mapOf("message.send" to "message_body", "message.reply" to "message_body", "email.compose" to "message_body", "note.create" to "note_text", "reminder.create" to "task")

    /** What can come after the text and is not part of it. */
    private val AFTER = mapOf("message_body" to setOf("messaging_app", "contact", "email_subject"), "note_text" to emptySet(), "task" to setOf("datetime", "recurrence", "trigger", "list_name"))

    /** Only these said after the text are for Cardo. */
    private val COURTESY = Regex("(?: (?:please|thanks|thank you|cardo|por favor|porfa|porfi|gracias|vale|ok|okay))+")

    /** [slots] with the dictated one whole. [read] is how far into [normalized] the model got. */
    fun whole(intent: String, slots: List<SlotSpan>, normalized: String, read: Int): List<SlotSpan> {
        val type = TEXT[intent] ?: return slots
        val pieces = slots.filter { it.type == type }.sortedBy { it.start }
        val start = pieces.firstOrNull()?.start ?: return slots
        val rest = slots.filter { it.type != type }
        fun toTheEnd(from: Int) = read < normalized.length || normalized.substring(from).let { it.isNotBlank() && !COURTESY.matches(it) }
        if (type == "task") return withItsDay(task(pieces, rest, normalized, ::toTheEnd), rest) + rest
        // "Text mom I'm late on WhatsApp": the last thing said is the app, unless there was one before the text.
        val end = pieces.last().end
        val last = rest.filter { it.start >= end }.maxByOrNull { it.end }
            ?.takeIf { it.type in AFTER.getValue(type) && !toTheEnd(it.end) && rest.none { other -> other.type == it.type && other.start < start } }
        val until = if (last == null && toTheEnd(end)) normalized.length else end
        return listOf(SlotSpan(type, normalized.substring(start, until).trim(), start, until)) + rest.filter { it.end <= start || it == last }
    }

    /** "Comprar pan mañana": the model can take the day for the end of what to remember. "La cena de mañana" does end there. */
    private fun withItsDay(task: SlotSpan, rest: List<SlotSpan>): List<SlotSpan> {
        val day = if (rest.any { it.type == "datetime" } || task.end - task.start != task.text.length) null else LAST_DAY.find(task.text)?.groups?.get(1)
        if (day == null) return listOf(task)
        val what = task.text.substring(0, day.range.first).trimEnd()
        return listOf(SlotSpan("task", what, task.start, task.start + what.length), SlotSpan("datetime", day.value, task.start + day.range.first, task.end))
    }

    private const val WEEKDAYS = "lunes|martes|mi[eé]rcoles|jueves|viernes|s[aá]bado|domingo"
    private val LAST_DAY = Regex(
        "(?<=[^ ])(?<! (?:de|del|para|por|la|el|of|for|the|by|until|hasta)) " +
            "((?:pasado )?ma[ñn]ana|hoy|esta (?:ma[ñn]ana|tarde|noche)|(?:este|el) (?:$WEEKDAYS)|tomorrow|today|tonight|on (?:mon|tues|wednes|thurs|fri|satur|sun)day)$",
    )

    /** The day and time can come before, after or in the middle of what to remember. */
    private fun task(pieces: List<SlotSpan>, rest: List<SlotSpan>, normalized: String, toTheEnd: (Int) -> Boolean): SlotSpan {
        val start = pieces.first().start
        val others = rest.filter { it.type in AFTER.getValue("task") && it.start >= start }.sortedBy { it.start }
        val last = pieces.last().end
        val until = if (others.none { it.start >= last } && toTheEnd(last)) normalized.length else last
        var text = ""
        var at = start
        for (other in others.filter { it.start < until }) {
            text += normalized.substring(at, other.start)
            at = other.end
        }
        text += normalized.substring(minOf(at, until), until)
        return SlotSpan("task", text.trim().replace(SPACES, " ").replace(LINK, ""), start, until)
    }

    /**
     * [part] of a normalized text as it was in [said], with its capitals and punctuation, or [part] itself when it is not
     * there in one piece. The full stop at the end goes, because the recogniser puts one after everything.
     */
    fun asSaid(said: String, part: String): String {
        val words = said.split(SPACES).filter { it.isNotEmpty() }
        for (from in words.indices) {
            for (to in from + 1..words.size) {
                val piece = words.subList(from, to).joinToString(" ")
                val normal = TextNormalizer.normalize(piece)
                if (normal == part) return tidy(piece)
                if (normal.isNotEmpty() && !part.startsWith(normal)) break
            }
        }
        return part
    }

    /** What is left of [said] after its wake phrase, when [rest] is that in its normalized form. */
    fun after(said: String, rest: String): String {
        val words = said.split(SPACES).filter { it.isNotEmpty() }
        return words.indices.map { words.drop(it).joinToString(" ") }.firstOrNull { TextNormalizer.normalize(it) == rest } ?: rest
    }

    private fun tidy(text: String): String {
        val bare = text.trim().trim(',', ';', ':', '"', '“', '”', '«', '»', ' ')
        return if (bare.endsWith('.') && bare.dropLast(1).none { it in ".!?…" }) bare.dropLast(1) else bare
    }

    /** What joined it to the day: "comprar pan para" mañana. */
    private val LINK = Regex(" (?:para|de|a|en|el|la|the)$")
    private val SPACES = Regex("\\s+")
}
