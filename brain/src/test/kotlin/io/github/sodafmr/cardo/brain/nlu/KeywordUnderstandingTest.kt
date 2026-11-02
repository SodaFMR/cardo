package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CallContact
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
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KeywordUnderstandingTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 11, 4, 10, 15).atZone(zone).toInstant(), zone)
    private val understanding = KeywordUnderstanding(CommandBuilder(clock))

    /** One `lang<TAB>text<TAB>intent<TAB>slots` row; slots is `type=value|type=value` or `-`. */
    private data class Case(val lang: Lang, val text: String, val intent: String, val slots: List<String>)

    private val cases: List<Case> by lazy {
        val stream = checkNotNull(javaClass.getResourceAsStream("/nlu/keyword-cases.tsv")) { "keyword-cases.tsv missing" }
        stream.bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line ->
                val parts = line.split('\t')
                require(parts.size == 4) { "row needs 4 tab-separated columns: $line" }
                val slots = if (parts[3] == "-") emptyList() else parts[3].split('|').sorted()
                Case(Lang.valueOf(parts[0].uppercase()), parts[1], parts[2], slots)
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
                if (case.intent == "out_of_scope") {
                    if (result.confidence >= 0.5f) add("confidence ${result.confidence}")
                } else {
                    if (result.confidence < 0.85f) add("confidence ${result.confidence}")
                    if (result.lang != case.lang) add("lang ${result.lang}")
                    if (result.command?.intent != case.intent) add("command ${result.command}")
                }
            }
            if (problems.isEmpty()) null else "${case.lang} '${case.text}' -> ${problems.joinToString(", ")} (expected ${case.intent} ${case.slots})"
        }
        assertTrue(failures.isEmpty(), "${failures.size} of ${cases.size} cases fail:\n" + failures.joinToString("\n"))
    }

    // ---- strings later tasks rely on -------------------------------------------------------------

    private fun sure(text: String, hint: Lang = Lang.EN) = understanding.interpret(text, hint).also {
        assertTrue(it.confidence >= 0.85f, "'$text' confidence ${it.confidence} (${it.intent})")
    }

    @Test
    fun stringsLaterTasksRelyOn() {
        sure("pon un temporizador de diez minutos", Lang.EN).let {
            assertEquals(SetTimer(Duration.ofMinutes(10), null), it.command)
            assertEquals(Lang.ES, it.lang)
        }
        sure("set a timer for 5 minutes", Lang.ES).let {
            assertEquals(SetTimer(Duration.ofMinutes(5), null), it.command)
            assertEquals(Lang.EN, it.lang)
        }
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
        assertEquals(Lang.EN, result.lang)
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
    fun tieGoesToTheLanguageHint() {
        assertEquals(Lang.EN, understanding.interpret("ok", Lang.EN).lang)
        assertEquals(Lang.ES, understanding.interpret("ok", Lang.ES).lang)
        assertEquals(Lang.ES, understanding.interpret("ricardo dice hola", Lang.ES).lang)
        // a full match in one language beats any keyword-only match in the other
        assertEquals(Lang.ES, understanding.interpret("llama a ana", Lang.EN).lang)
        assertEquals(Lang.EN, understanding.interpret("call ana", Lang.ES).lang)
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
            "recuérdame " + "a las ".repeat(80), "remind me " + "at the ".repeat(3000), "llama a " + "x".repeat(20000), "😀", "+", "%", "set a timer for", "llama a", "İstanbul",
        )
        for (text in odd) for (lang in Lang.entries) {
            val result = understanding.interpret(text, lang)
            assertTrue(result.alternatives.size >= 2)
        }
    }
}
