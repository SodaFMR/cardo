package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CallContact
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.CreateReminder
import io.github.sodafmr.cardo.brain.schema.IntentCatalog
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.OutOfScope
import io.github.sodafmr.cardo.brain.schema.Recipient
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.ReplyMessage
import io.github.sodafmr.cardo.brain.schema.SendMessage
import io.github.sodafmr.cardo.brain.schema.SetTimer
import io.github.sodafmr.cardo.brain.text.TextNormalizer
import java.lang.management.ManagementFactory
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTimeoutPreemptively
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.function.ThrowingSupplier

private val EMPTY_FIELD = Regex("""\w+=(?:null|false|Recurrence\(days=\[]\))(?:, )?""")

class KeywordUnderstandingTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 11, 4, 10, 15).atZone(zone).toInstant(), zone)
    private val understanding = KeywordUnderstanding(CommandBuilder(clock) { "EUR" })

    /** One `lang<TAB>text<TAB>intent<TAB>slots[<TAB>command]` row; slots is `type=value|type=value` or `-`. */
    private data class Case(val lang: Lang, val text: String, val intent: String, val slots: List<String>, val command: String?)

    /** A command as the cases write it: without the fields that say nothing. */
    private fun brief(command: Command?) = command.toString().replace(EMPTY_FIELD, "").replace(", )", ")")

    private val cases: List<Case> by lazy {
        val stream = checkNotNull(javaClass.getResourceAsStream("/nlu/keyword-cases.tsv")) { "keyword-cases.tsv missing" }
        stream.bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line ->
                val parts = line.split('\t')
                require(parts.size in 4..5) { "row needs 4 or 5 tab-separated columns: $line" }
                val slots = if (parts[3] == "-") emptyList() else parts[3].split('|').sorted()
                Case(Lang.valueOf(parts[0].uppercase()), parts[1], parts[2], slots, parts.getOrNull(4))
            }
    }

    @Test
    fun casesCoverEveryIntentSixTimesPerLanguage() {
        for (intent in IntentCatalog.ids) for (lang in Lang.entries) {
            val n = cases.count { it.intent == intent && it.lang == lang }
            assertTrue(n >= 6, "$intent/$lang has only $n cases")
        }
    }

    @Test
    fun casesInterpretAsExpected() {
        val failures = cases.mapNotNull { case ->
            val result = understanding.interpret(case.text, case.lang)
            val slots = result.slots.map { "${it.type}=${it.text}" }.sorted()
            val problems = buildList {
                if (result.intent != case.intent) add("intent ${result.intent}")
                if (result.slots.isNotEmpty() || case.slots.isNotEmpty()) if (slots != case.slots) add("slots $slots")
                if (case.command != null && brief(result.command) != case.command) add("command ${brief(result.command)}")
                if (case.intent == "out_of_scope") {
                    if (result.confidence >= 0.5f) add("confidence ${result.confidence}")
                } else {
                    if (result.confidence < 0.85f) add("confidence ${result.confidence}")
                    if (result.command?.intent != case.intent) add("command ${result.command}")
                }
            }
            if (problems.isEmpty()) null else "${case.lang} '${case.text}' -> ${problems.joinToString(", ")} (expected ${case.intent} ${case.slots})"
        }
        assertTrue(failures.isEmpty(), "${failures.size} of ${cases.size} cases fail:\n" + failures.joinToString("\n"))
    }

    // ---- sentences the rest of the app is built on --------------------------------------------------

    private fun sure(text: String, lang: Lang = Lang.EN) = understanding.interpret(text, lang).also {
        assertTrue(it.confidence >= 0.85f, "'$text' confidence ${it.confidence} (${it.intent})")
    }

    @Test
    fun theBasicSentencesNeverChange() {
        assertEquals(SetTimer(Duration.ofMinutes(10), null), sure("pon un temporizador de diez minutos", Lang.ES).command)
        assertEquals(SetTimer(Duration.ofMinutes(5), null), sure("set a timer for 5 minutes").command)
        assertEquals(CallContact("ana", null, false), sure("call ana").command)
        assertEquals(CallContact("mum", null, true), sure("call mum on speaker").command)
        assertEquals(SendMessage(Recipient.Contact("mum"), "i'm late", MessagingApp.SMS), sure("text mum i'm late").command)
        assertEquals(CreateReminder("buy milk", null, Recurrence(emptySet())), sure("remind me to buy milk").command)
        sure("recuérdame mañana llamar a pedro", Lang.ES).let {
            assertEquals(CreateReminder("llamar a pedro", null, Recurrence(emptySet())), it.command)
            assertEquals(listOf("mañana"), it.slots.filter { s -> s.type == "datetime" }.map { s -> s.text })
        }
        for ((text, lang) in listOf("yes" to Lang.EN, "sí" to Lang.ES, "vale" to Lang.ES, "ok" to Lang.EN, "ok" to Lang.ES)) {
            assertEquals("cardo.yes", sure(text, lang).intent, text)
        }
        for (lang in Lang.entries) assertEquals("cardo.no", sure("no", lang).intent)
        for ((text, lang) in listOf("cancel" to Lang.EN, "never mind" to Lang.EN, "déjalo" to Lang.ES, "olvídalo" to Lang.ES, "cancela" to Lang.ES)) {
            assertEquals("cardo.cancel", sure(text, lang).intent, text)
        }
        for ((text, lang) in listOf("repeat" to Lang.EN, "say that again" to Lang.EN, "repite" to Lang.ES)) {
            assertEquals("cardo.repeat", sure(text, lang).intent, text)
        }
        assertEquals("cardo.help", sure("what can you do").intent)
        assertEquals("cardo.help", sure("qué puedes hacer", Lang.ES).intent)
        assertEquals("message.read", sure("read my messages").intent)
        assertEquals("message.read", sure("lee mis mensajes", Lang.ES).intent)
        assertEquals(ReplyMessage("ok see you"), sure("reply ok see you").command)
    }

    @Test
    fun ricardoIsOutOfScope() {
        for (lang in Lang.entries) {
            val result = understanding.interpret("ricardo dice hola", lang)
            assertEquals("out_of_scope", result.intent)
            assertTrue(result.confidence < 0.5f)
            assertEquals(OutOfScope("ricardo dice hola"), result.command)
        }
    }

    // ---- scoring ---------------------------------------------------------------------------------

    @Test
    fun keywordOnlyMatchScoresSixTenths() {
        val result = understanding.interpret("um so i want to call ana right now", Lang.EN)
        assertEquals("call.contact", result.intent)
        assertEquals(0.6f, result.confidence)
    }

    @Test
    fun outOfScopeScoresThreeTenthsWithTwoAlternatives() {
        val result = understanding.interpret("The cat sat quietly.", Lang.EN)
        assertEquals("out_of_scope", result.intent)
        assertEquals(0.3f, result.confidence)
        assertEquals(OutOfScope("the cat sat quietly"), result.command)
        assertTrue(result.alternatives.size >= 2)
        assertEquals("out_of_scope" to 0.3f, result.alternatives.first())
        assertTrue(result.slots.isEmpty())
    }

    @Test
    fun alternativesStartWithTheChosenIntentAndDescend() {
        val texts = listOf(
            "call mum on speaker", "stop", "pon música de queen", "weather", "hola", "um so i want to call ana right now",
            "play the next song", "random words here", "", "abre ajustes del wifi",
        )
        for (text in texts) for (lang in Lang.entries) {
            val result = understanding.interpret(text, lang)
            val alts = result.alternatives
            assertTrue(alts.size >= 2, "'$text' $alts")
            assertEquals(result.intent to result.confidence, alts.first(), "'$text'")
            assertEquals(alts.sortedByDescending { it.second }, alts, "'$text'")
            assertEquals(alts.map { it.first }.distinct(), alts.map { it.first }, "'$text' duplicate intents")
            if (result.intent != "out_of_scope") assertTrue(alts.any { it.first == "out_of_scope" }, "'$text' $alts")
        }
    }

    @Test
    fun anArticleIsNotAQuantity() {
        for ((text, lang) in listOf("manda un whatsapp a ana" to Lang.ES, "send a text to ana" to Lang.EN, "um send a text to ana" to Lang.EN)) {
            val result = understanding.interpret(text, lang)
            assertEquals("message.send", result.intent, text)
            assertTrue(result.alternatives.none { it.first == "convert.units" }, "$text ${result.alternatives}")
        }
    }

    @Test
    fun onlyTheChosenLanguageIsUnderstood() {
        assertEquals("out_of_scope", understanding.interpret("llama a ana", Lang.EN).intent)
        assertEquals("out_of_scope", understanding.interpret("call ana", Lang.ES).intent)
        assertEquals("out_of_scope", understanding.interpret("set a timer for five minutes", Lang.ES).intent)
    }

    @Test
    fun politeFillersAtTheEdgesAreIgnored() {
        for ((text, lang) in listOf(
            "please set a timer for 5 minutes" to Lang.EN,
            "Can you set a timer for 5 minutes, please?" to Lang.EN,
            "could you please set a timer for 5 minutes" to Lang.EN,
            "¿Puedes poner un temporizador de cinco minutos, por favor?" to Lang.ES,
            "porfa pon un temporizador de cinco minutos" to Lang.ES,
            "podrías poner un temporizador de cinco minutos porfa" to Lang.ES,
        )) {
            val result = sure(text, lang)
            assertEquals("timer.set", result.intent, text)
            assertEquals(SetTimer(Duration.ofMinutes(5), null), result.command, text)
        }
    }

    @Test
    fun slotOffsetsPointIntoTheNormalizedText() {
        for (case in cases) {
            val normalized = TextNormalizer.normalize(case.text)
            for (slot in understanding.interpret(case.text, case.lang).slots) {
                assertEquals(slot.text, normalized.substring(slot.start, slot.end), "'${case.text}' $slot")
            }
        }
    }

    @Test
    fun accentsAreOptionalInTheInput() {
        val withAccents = understanding.interpret("recuérdame mañana llamar a pedro", Lang.ES)
        val without = understanding.interpret("recuerdame manana llamar a pedro", Lang.ES)
        assertEquals("reminder.create", without.intent)
        assertEquals(withAccents.confidence, without.confidence)
        assertEquals(listOf("manana"), without.slots.filter { it.type == "datetime" }.map { it.text })
    }

    @Test
    fun neverThrowsOnOddInput() {
        val odd = listOf(
            "", " ", "?!", "\u0000", "a".repeat(500), "call " + "x ".repeat(200), "remind me " + "tomorrow ".repeat(60),
            "recuérdame " + "a las ".repeat(80), "remind me " + "at the ".repeat(3000), "llama a " + "x".repeat(20000),
            "remind me " + "two tomorrow at ".repeat(24) + "x", "😀", "+", "%", "set a timer for", "llama a", "İstanbul",
        )
        for (text in odd) for (lang in Lang.entries) {
            val result = understanding.interpret(text, lang)
            assertTrue(result.alternatives.size >= 2)
        }
    }

    // ---- Android (ICU) regex compatibility -------------------------------------------------------

    /**
     * On Android `java.util.regex` is ICU, which rejects at compile time any lookbehind without a bounded
     * maximum length (U_REGEX_LOOK_BEHIND_LIMIT). Desktop Java accepts them, so this scans every expanded rule.
     */
    @Test
    fun everyLookbehindIsBoundedForIcu() {
        val problems = Lang.entries.flatMap { lang ->
            KeywordRules.load(lang).flatMap { rule -> listOf(rule.whole.pattern(), rule.word.pattern()) }
                .flatMap { regex -> unboundedLookbehinds(regex).map { "$lang ${it.take(120)}" } }
        }.distinct()
        assertTrue(problems.isEmpty(), "unbounded lookbehinds:\n" + problems.joinToString("\n"))
    }

    @Test
    fun rulesUseNoJavaOnlyRegexConstructs() {
        val javaOnly = listOf("\\G", "\\p{java", "\\Q", "(?U", "\\h", "\\X")
        for (lang in Lang.entries) for (rule in KeywordRules.load(lang)) for (construct in javaOnly) {
            assertTrue(construct !in rule.whole.pattern(), "$lang ${rule.intent} uses $construct")
        }
    }

    @Test
    fun lookbehindScannerFindsUnboundedBodies() {
        assertEquals(listOf("a+"), unboundedLookbehinds("(?<=a+)b"))
        assertEquals(listOf("x(?:y|z*)"), unboundedLookbehinds("(?<!x(?:y|z*))q"))
        assertEquals(listOf("\\d{2,}"), unboundedLookbehinds("(?<=\\d{2,})"))
        assertEquals(listOf("(?:a|b)[a-z]+"), unboundedLookbehinds("c(?<=(?:a|b)[a-z]+)"))
        assertEquals(emptyList<String>(), unboundedLookbehinds("(?<=\\b(?:at|in) \\d{1,4} )x+ [*+](?<![\\p{L}'])a?+b{1,3}"))
        assertEquals(emptyList<String>(), unboundedLookbehinds("(?<=\\(a\\+\\*)y*"))
    }

    /** Bodies of the lookbehinds in [regex] that contain `*`, a non-possessive `+`, or `{n,}` (skipping escapes and classes). */
    private fun unboundedLookbehinds(regex: String): List<String> {
        val found = mutableListOf<String>()
        var i = 0
        while (i < regex.length) {
            when {
                regex[i] == '\\' -> i += 2
                regex[i] == '[' -> i = classEnd(regex, i)
                regex.startsWith("(?<=", i) || regex.startsWith("(?<!", i) -> {
                    val end = groupEnd(regex, i)
                    val body = regex.substring(i + 4, end)
                    if (isUnbounded(body)) found += body
                    i += 4 // nested lookbehinds are scanned too
                }
                else -> i++
            }
        }
        return found
    }

    private fun isUnbounded(body: String): Boolean {
        var i = 0
        var previous = ' '
        while (i < body.length) {
            val c = body[i]
            when {
                c == '\\' -> { previous = 'e'; i += 2; continue }
                c == '[' -> { previous = ']'; i = classEnd(body, i); continue }
                c == '*' -> return true
                c == '+' && previous !in "?*+}" -> return true
                c == '{' && Regex("""\{\d+,}""").matchesAt(body, i) -> return true
            }
            previous = c
            i++
        }
        return false
    }

    /** Index just past the character class that starts at [start]. */
    private fun classEnd(regex: String, start: Int): Int {
        var i = start + 1
        if (i < regex.length && regex[i] == '^') i++
        if (i < regex.length && regex[i] == ']') i++
        var depth = 1
        while (i < regex.length && depth > 0) {
            when (regex[i]) {
                '\\' -> i++
                '[' -> depth++
                ']' -> depth--
            }
            i++
        }
        return i
    }

    /** Index of the `)` closing the group that opens at [start]. */
    private fun groupEnd(regex: String, start: Int): Int {
        var depth = 0
        var i = start
        while (i < regex.length) {
            when (regex[i]) {
                '\\' -> i++
                '[' -> { i = classEnd(regex, i); continue }
                '(' -> depth++
                ')' -> if (--depth == 0) return i
            }
            i++
        }
        error("unbalanced group at $start in $regex")
    }

    // ---- no catastrophic backtracking ------------------------------------------------------------

    /** [head] + [unit] repeated while the whole text stays within the word and character caps, + [tail]. */
    private fun underCaps(head: String, unit: String, tail: String): String {
        var text = head
        while (true) {
            val next = text + unit
            val candidate = TextNormalizer.normalize(next + tail)
            if (candidate.split(' ').size > 48 || candidate.length > 400) break
            text = next
        }
        return TextNormalizer.normalize(text + tail)
    }

    /**
     * Inputs that pack number, date and connector words (and long free slots) into every macro-heavy rule
     * family, all within the 48-word / 400-character caps so the rules really run. Exponential backtracking
     * here once took minutes ("two tomorrow at" x 24); each input must now finish within 200 ms.
     */
    @Test
    fun adversarialInputsUnderTheCapsAreFast() {
        val en = listOf(
            underCaps("remind me ", "two tomorrow at ", "x"), underCaps("remind me ", "at the ", "x"),
            underCaps("remind me to x ", "at two ", "y"), underCaps("remind me ", "in two minutes and ", "x"),
            underCaps("remind me tomorrow to ", "x ", "at five"), underCaps("remind me ", "the day after ", "x"),
            underCaps("schedule x ", "tomorrow at 5 ", "for x"), underCaps("add x to my calendar ", "on friday at ", "y"),
            underCaps("create an event called x ", "next monday at ", "for an hour at y"),
            underCaps("what's the weather in x ", "tomorrow at ", "y"), underCaps("weather ", "next week in ", "y"),
            underCaps("show my reminders ", "this next ", "x"), underCaps("what's on my calendar ", "the 5th of ", "x"),
            underCaps("what's the date ", "next friday at ", "x"), underCaps("convert ", "twenty and ", "x to y"),
            underCaps("how many x are in ", "one hundred ", "x"), underCaps("what's ", "5 plus ", "x"),
            underCaps("", "1 plus ", "x"), underCaps("call ", "1 2 ", "x"), underCaps("text ", "a ", "b"),
            underCaps("set an alarm ", "for 7 ", "called"), underCaps("set a timer for ", "five minutes ", "for"),
            underCaps("", "x ", "near me x"), underCaps("directions to ", "x ", "by y"), underCaps("play ", "x ", "on y"),
            underCaps("", "what is ", "x"), underCaps("email ", "x about ", "y saying"), underCaps("", "on ", "x"),
        )
        val es = listOf(
            underCaps("recuérdame ", "dos mañana a las ", "x"), underCaps("recuérdame ", "a las ", "x"),
            underCaps("recuérdame x ", "a las dos ", "y"), underCaps("recuérdame ", "en dos minutos y ", "x"),
            underCaps("recuérdame mañana ", "x ", "a las cinco"), underCaps("recuérdame ", "el día de ", "x"),
            underCaps("pon una reunión ", "mañana a las 5 ", "durante x"),
            underCaps("añade x a mi calendario ", "el viernes a las ", "y"),
            underCaps("qué tiempo hace en x ", "el lunes a las ", "y"), underCaps("el tiempo ", "la semana que viene en ", "y"),
            underCaps("mis recordatorios ", "de la ", "x"), underCaps("qué tengo ", "el 5 de ", "x"),
            underCaps("qué día es ", "el próximo lunes de ", "x"), underCaps("convierte ", "veinte y ", "x a y"),
            underCaps("cuántas x hay en ", "cien mil ", "x"), underCaps("cuánto es ", "5 más ", "x"),
            underCaps("", "1 por ", "x"), underCaps("llama al ", "1 2 ", "x"), underCaps("manda un mensaje a ", "x que ", "y"),
            underCaps("pon una alarma ", "a las 7 ", "llamada"), underCaps("pon un temporizador de ", "cinco minutos ", "para"),
            underCaps("", "x ", "cerca de aquí x"), underCaps("llévame a ", "x ", "en y"), underCaps("pon ", "x ", "en y"),
            underCaps("", "qué es ", "x"), underCaps("", "en ", "x"),
        )
        val threads = ManagementFactory.getThreadMXBean()
        understanding.interpret("warm up", Lang.EN) // load and JIT the rules outside the timed calls
        for (text in en + es) {
            assertTrue(text.split(' ').size in 40..48 && text.length <= 400, "not a near-cap input: '$text'")
            for (lang in Lang.entries) {
                // Processor time, so that a busy machine does not fail the test; the wall clock only stops a runaway rule.
                val spent = assertTimeoutPreemptively(Duration.ofSeconds(20), ThrowingSupplier {
                    val before = threads.currentThreadCpuTime
                    understanding.interpret(text, lang)
                    Duration.ofNanos(threads.currentThreadCpuTime - before)
                }) { "'$text' ($lang)" }
                assertTrue(spent < Duration.ofMillis(200), "$spent for '$text' ($lang)")
            }
        }
    }
}
