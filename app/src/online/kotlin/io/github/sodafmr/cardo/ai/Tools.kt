package io.github.sodafmr.cardo.ai

import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.ComposeEmail
import io.github.sodafmr.cardo.brain.schema.CreateEvent
import io.github.sodafmr.cardo.brain.schema.CreateNote
import io.github.sodafmr.cardo.brain.schema.CreateReminder
import io.github.sodafmr.cardo.brain.schema.Directions
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.Recipient
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.SendMessage
import io.github.sodafmr.cardo.brain.schema.SetAlarm
import io.github.sodafmr.cardo.brain.schema.SetTimer
import io.github.sodafmr.cardo.brain.schema.TravelMode
import io.github.sodafmr.cardo.net.ai.AiTool
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Something the AI proposed that Cardo understood. Nothing of it has happened. */
internal sealed interface Proposal {
    /** One line of the list card. */
    data class Step(val command: Command) : Proposal

    /** It goes to somebody or opens another app, so it has a card of its own. */
    data class Alone(val command: Command) : Proposal

    /** A new creation called [title], and [what] it should be. */
    data class Build(val title: String, val what: String) : Proposal

    /** [what] should be different in the creation of this conversation. */
    data class Change(val what: String) : Proposal

    /** A text to keep as a file, where the user says. */
    data class Document(val title: String, val text: String) : Proposal
}

/** The closed list of what the AI can propose. There is no other: a name that is not here means nothing. */
internal enum class Tool(val definition: AiTool, val read: Arguments.() -> Proposal) {
    CREATE_NOTE(
        tool("create_note", "Saves a note on the phone.", """{"text":{"type":"string","description":"The whole text of the note."}}""", "text"),
        { Proposal.Step(CreateNote(text("text", 4_000))) },
    ),
    CREATE_REMINDER(
        tool(
            "create_reminder", "A reminder. Without a time it is an item on a list.",
            """{"task":{"type":"string"},"at":{"type":"string","description":"Local date and time, like 2026-03-31T18:30."},"repeat_days":$DAYS,"list":{"type":"string","description":"The name of a list, such as shopping."}}""", "task",
        ),
        {
            val at = optional("at") { future(time(it)) }
            Proposal.Step(CreateReminder(text("task", 200), at, days().also { if (it.days.isNotEmpty() && at == null) bad() }, optionalText("list", 60)))
        },
    ),
    SET_ALARM(
        tool(
            "set_alarm", "An alarm that wakes the user.",
            """{"time":{"type":"string","description":"Local time, like 07:30."},"date":{"type":"string","description":"Like 2026-03-31. Leave it out for the next time it is that hour."},"repeat_days":$DAYS,"label":{"type":"string"}}""", "time",
        ),
        {
            val time = clock(string("time"))
            val date = optional("date") { day(it) }
            val repeat = days()
            if (date != null) if (repeat.days.isNotEmpty()) bad() else future(date.atTime(time))
            Proposal.Step(SetAlarm(time, date, repeat, optionalText("label", 60)))
        },
    ),
    SET_TIMER(
        tool("set_timer", "A countdown that starts when the user accepts.", """{"seconds":{"type":"integer","minimum":1,"maximum":86400},"label":{"type":"string"}}""", "seconds"),
        { Proposal.Step(SetTimer(Duration.ofSeconds(whole("seconds", 1..86_400).toLong()), optionalText("label", 60))) },
    ),
    CREATE_EVENT(
        tool(
            "create_event", "An event in the user's calendar.",
            """{"title":{"type":"string"},"start":{"type":"string","description":"Local date and time, like 2026-03-31T18:30."},"minutes":{"type":"integer","minimum":1,"maximum":10080},"all_day":{"type":"boolean"},"location":{"type":"string"}}""", "title", "start",
        ),
        {
            val allDay = optionalFlag("all_day") ?: false
            val start = string("start").let { if (allDay && 'T' !in it) day(it).atStartOfDay() else time(it) }
            if (allDay) future(start.toLocalDate().atTime(LocalTime.MAX)) else future(start)
            Proposal.Step(CreateEvent(text("title", 120), start, optionalWhole("minutes", 1..10_080)?.let { Duration.ofMinutes(it.toLong()) }, allDay, optionalText("location", 200)))
        },
    ),
    DRAFT_MESSAGE(
        tool(
            "draft_message", "Prepares a text or chat message. The user checks it and sends it.",
            """{"recipient":{"type":"string","description":"The person exactly as the user named them, such as Ana or my mother."},"body":{"type":"string"}}""", "recipient", "body",
        ),
        { Proposal.Alone(SendMessage(Recipient.Contact(name("recipient")), text("body", 1_000), MessagingApp.ANY, drafted = true)) },
    ),
    DRAFT_EMAIL(
        tool(
            "draft_email", "Opens the user's mail app with an email written. The user sends it there.",
            """{"recipient":{"type":"string","description":"The person exactly as the user named them. Leave it out when nobody was named."},"subject":{"type":"string"},"body":{"type":"string"}}""", "subject", "body",
        ),
        { Proposal.Alone(ComposeEmail(optional("recipient") { name("recipient") }, text("subject", 200), text("body", 8_000))) },
    ),
    DIRECTIONS(
        tool(
            "directions", "Opens the maps app with the way to a place.",
            """{"destination":{"type":"string"},"mode":{"type":"string","enum":["driving","walking","cycling","transit"]}}""", "destination",
        ),
        {
            val mode = optional("mode") { said -> TravelMode.entries.firstOrNull { it.name.lowercase() == said } ?: bad() }
            Proposal.Alone(Directions(text("destination", 200), mode ?: TravelMode.DRIVING))
        },
    ),
    BUILD_APP(
        tool(
            "build_app", "Builds a small app that works inside Cardo without internet, such as a calculator, a tracker or a quiz. It takes a minute or two and the user is told when it is ready.",
            """{"title":{"type":"string","description":"A short name."},"what":{"type":"string","description":"Everything the app has to do, with what the user said and what you decided."}}""", "title", "what",
        ),
        { Proposal.Build(text("title", 60), text("what", 4_000)) },
    ),
    CHANGE_APP(
        tool("change_app", "Changes the small app of this conversation.", """{"what":{"type":"string","description":"What has to be different."}}""", "what"),
        { Proposal.Change(text("what", 4_000)) },
    ),
    WRITE_DOCUMENT(
        tool(
            "write_document", "Writes a longer text, such as a plan, a letter or a list, that the user keeps as a file.",
            """{"title":{"type":"string","description":"A short name for the file."},"text":{"type":"string","description":"The whole document as plain text or Markdown."}}""", "title", "text",
        ),
        { Proposal.Document(text("title", 60), text("text", 60_000)) },
    ),
    ;

    companion object {
        /** What still can be proposed once somebody else's words are in the conversation: only what stays on the phone. */
        val ON_THE_PHONE = listOf(CREATE_NOTE, CREATE_REMINDER, SET_ALARM, SET_TIMER)
        val STEPS = ON_THE_PHONE + CREATE_EVENT

        /** They leave the phone through another app, so they are never offered together with a web search. */
        val TOWARDS_OTHERS = listOf(DRAFT_MESSAGE, DRAFT_EMAIL, DIRECTIONS)

        /** More steps than this on one card are not a request of a person. */
        const val MOST_STEPS = 8

        /**
         * What was proposed, checked. One that was not [offered], that breaks a rule or that comes twice is dropped, and
         * nothing else tells of it. [now] is the phone's own time.
         */
        fun read(name: String, json: String, offered: Collection<Tool>, now: LocalDateTime): Proposal? {
            val tool = offered.firstOrNull { it.definition.name == name } ?: return null
            return try {
                Arguments(arguments(json) ?: return null, now).run { tool.read(this).also { nothingElse() } }
            } catch (_: JSONException) {
                null
            } catch (_: Unfit) {
                null
            }
        }
    }
}

/** What the AI wrote for a tool; null when it is not JSON, or so deep inside itself that it cannot be read. */
internal fun arguments(json: String): JSONObject? = try {
    JSONObject(json)
} catch (_: JSONException) {
    null
} catch (_: StackOverflowError) {
    null
}

private const val DAYS = """{"type":"array","items":{"type":"string","enum":["mon","tue","wed","thu","fri","sat","sun"]},"description":"The days it repeats."}"""

private fun tool(name: String, description: String, properties: String, vararg required: String) =
    AiTool(name, description, """{"type":"object","properties":$properties,"required":[${required.joinToString(",") { "\"$it\"" }}],"additionalProperties":false}""")

/** A proposal that breaks a rule. */
internal class Unfit : RuntimeException(null, null, false, false)

/** The arguments of one proposal. Each value is taken once and with its type, and a value that nobody asked for spoils all of it. */
internal class Arguments(private val json: JSONObject, private val now: LocalDateTime) {
    private val taken = mutableSetOf<String>()

    fun bad(): Nothing = throw Unfit()

    private fun value(name: String): Any? {
        taken += name
        return if (json.isNull(name)) null else json.get(name)
    }

    fun string(name: String): String = value(name) as? String ?: bad()

    fun <T> optional(name: String, read: (String) -> T): T? = value(name)?.let { read(it as? String ?: bad()) }

    /** Words to show and to keep: without characters that cannot be seen, and not longer than [most]. */
    fun text(name: String, most: Int): String = clean(string(name), most) ?: bad()

    /** A name or a label, on one line. */
    fun optionalText(name: String, most: Int): String? = optional(name) { it }?.let { if (it.isBlank()) null else clean(it, most) ?: bad() }

    /** A person as the user said them. Never a number or an address, which only the phone knows. */
    fun name(field: String): String = text(field, 80).also { if ('@' in it || it.count(Char::isDigit) > 2) bad() }

    fun whole(name: String, range: IntRange): Int = optionalWhole(name, range) ?: bad()

    fun optionalWhole(name: String, range: IntRange): Int? = value(name)?.let { (it as? Int)?.takeIf { n -> n in range } ?: bad() }

    fun optionalFlag(name: String): Boolean? = value(name)?.let { it as? Boolean ?: bad() }

    fun days(): Recurrence {
        val list = value("repeat_days") ?: return Recurrence(emptySet())
        if (list !is JSONArray || list.length() > 7) bad()
        return Recurrence((0 until list.length()).map { i -> DayOfWeek.entries.firstOrNull { it.name.take(3).lowercase() == list.get(i) } ?: bad() }.toSet())
    }

    fun time(text: String): LocalDateTime = parsed { LocalDateTime.parse(text) }.truncatedTo(ChronoUnit.MINUTES)

    fun clock(text: String): LocalTime = parsed { LocalTime.parse(text) }.truncatedTo(ChronoUnit.MINUTES)

    fun day(text: String): LocalDate = parsed { LocalDate.parse(text) }

    /** From this minute to two years from now. */
    fun future(at: LocalDateTime): LocalDateTime = at.also { if (it < now.truncatedTo(ChronoUnit.MINUTES) || it > now.plusYears(2)) bad() }

    fun nothingElse() {
        if (json.keys().asSequence().any { it !in taken }) bad()
    }

    private fun <T> parsed(parse: () -> T): T = try {
        parse()
    } catch (_: DateTimeException) {
        bad()
    }

    private fun clean(text: String, most: Int): String? =
        text.replace(INVISIBLE, "").let { if (most <= ONE_LINE) it.replace(SPACES, " ") else it }.trim().takeIf { it.isNotEmpty() && it.length <= most }

    private companion object {
        /** Values up to this length are titles and names. */
        const val ONE_LINE = 200
        val SPACES = Regex("\\s+")
        val INVISIBLE = Regex("[\\p{Cc}\\p{Cf}\\p{Co}\\p{Cs}\\p{Cn}&&[^\\n\\t\\u200D]]")
    }
}
