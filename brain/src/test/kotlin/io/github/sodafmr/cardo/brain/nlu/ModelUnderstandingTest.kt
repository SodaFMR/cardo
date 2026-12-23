package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CallContact
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.IntentCatalog
import io.github.sodafmr.cardo.brain.schema.OutOfScope
import io.github.sodafmr.cardo.brain.schema.SetAlarm
import io.github.sodafmr.cardo.brain.schema.Weather
import io.github.sodafmr.cardo.brain.schema.WeatherAspect
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.exp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModelUnderstandingTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 11, 4, 10, 15).atZone(zone).toInstant(), zone)
    private val tokenizer = UnigramTokenizer.fromTsv(
        ModelUnderstandingTest::class.java.getResource("/nlu/tiny-vocab.tsv")!!.readText(),
    )
    private val tags: List<String> = listOf("O") + IntentCatalog.slotTypes.flatMap { listOf("B-$it", "I-$it") }
    private val labels = NluLabels(IntentCatalog.ids, tags)

    private fun tag(name: String) = tags.indexOf(name).also { check(it >= 0) { name } }

    /** Crafted logits: intent logits by intent id, slot tags by token index. */
    private fun output(
        intents: Map<String, Float>,
        slotTags: Map<Int, String> = emptyMap(),
    ): ModelOutput = ModelOutput(
        FloatArray(IntentCatalog.ids.size) { intents[IntentCatalog.ids[it]] ?: 0f },
        Array(NLU_MAX_TOKENS) { t ->
            FloatArray(tags.size).also { row -> row[slotTags[t]?.let(::tag) ?: 0] = 6f }
        },
    )

    private fun model(block: (LongArray, LongArray) -> ModelOutput) = object : IntentModel {
        override fun run(inputIds: LongArray, attentionMask: LongArray) = block(inputIds, attentionMask)
    }

    private fun understanding(model: IntentModel) =
        ModelUnderstanding(model, tokenizer, labels, CommandBuilder(clock))

    private fun softmax(logits: List<Float>): List<Double> {
        val m = logits.max()
        val e = logits.map { exp((it - m).toDouble()) }
        return e.map { it / e.sum() }
    }

    @Test
    fun `llama a mama is call contact with a contact span`() {
        // tokens: <s> ▁llama ▁a ▁ma má </s>
        val seen = mutableListOf<Pair<List<Long>, List<Long>>>()
        val model = model { ids, mask ->
            seen += ids.toList() to mask.toList()
            output(
                intents = mapOf("call.contact" to 4f, "call.number" to 2f, "message.send" to 1f, "web.search" to 0.5f),
                slotTags = mapOf(3 to "B-contact", 4 to "I-contact"),
            )
        }
        val r = understanding(model).interpret("Llama a mamá", Lang.EN)

        assertEquals(listOf(1L, 8L, 9L, 10L, 11L, 2L), seen.single().first.take(6))
        assertEquals("call.contact", r.intent)
        val expected = softmax(IntentCatalog.ids.map { mapOf("call.contact" to 4f, "call.number" to 2f, "message.send" to 1f, "web.search" to 0.5f)[it] ?: 0f })
        assertEquals(expected[IntentCatalog.ids.indexOf("call.contact")].toFloat(), r.confidence, 1e-6f)
        assertEquals(listOf("call.contact", "call.number", "message.send"), r.alternatives.map { it.first })
        assertEquals(r.confidence, r.alternatives[0].second, 0f)
        assertEquals(expected[IntentCatalog.ids.indexOf("call.number")].toFloat(), r.alternatives[1].second, 1e-6f)
        assertTrue(r.alternatives.zipWithNext().all { (a, b) -> a.second >= b.second })
        assertEquals(listOf(SlotSpan("contact", "mamá", 8, 12)), r.slots)
        val command = r.command as CallContact
        assertEquals("mamá", command.contact)
    }

    @Test
    fun `the command is built in the chosen language`() {
        // "de la mañana" only means anything to the Spanish date rules.
        val model = model { _, _ -> output(mapOf("alarm.set" to 8f), slotTags = (1..20).associateWith { if (it == 1) "B-datetime" else "I-datetime" }) }
        assertEquals(java.time.LocalTime.of(7, 0), (understanding(model).interpret("a las 7 de la mañana", Lang.ES).command as SetAlarm).time)
        assertNull((understanding(model).interpret("a las 7 de la mañana", Lang.EN).command as SetAlarm).time)
    }

    @Test
    fun `an I tag without a B tag starts a span`() {
        val model = model { _, _ ->
            output(mapOf("call.contact" to 5f), slotTags = mapOf(3 to "I-contact", 4 to "I-contact"))
        }
        val r = understanding(model).interpret("llama a mamá", Lang.ES)
        assertEquals(listOf(SlotSpan("contact", "mamá", 8, 12)), r.slots)
    }

    @Test
    fun `B always starts a new span and an I of another type starts one too`() {
        // tokens: <s> ▁hola ▁llama ▁a ▁ma má </s>
        val model = model { _, _ ->
            output(
                mapOf("message.send" to 5f),
                slotTags = mapOf(1 to "B-app_name", 2 to "B-app_name", 4 to "I-contact", 5 to "I-label"),
            )
        }
        val r = understanding(model).interpret("hola llama a mamá", Lang.ES)
        assertEquals(
            listOf(
                SlotSpan("app_name", "hola", 0, 4),
                SlotSpan("app_name", "llama", 5, 10),
                SlotSpan("contact", "ma", 13, 15),
                SlotSpan("label", "má", 15, 17),
            ),
            r.slots,
        )
    }

    @Test
    fun `an O tag closes the span and the word marker alone neither breaks nor extends it`() {
        // "ñ ñ ma" tokens: <s> ▁ unk ▁ unk ▁ma </s>: indices 1..5
        val model = model { _, _ ->
            output(
                mapOf("call.contact" to 5f),
                slotTags = mapOf(2 to "B-contact", 3 to "O", 4 to "I-contact", 5 to "O"),
            )
        }
        val r = understanding(model).interpret("ñ ñ ma", Lang.ES)
        // the lone "▁" at index 3 carries "O" but is ignored, so the span runs over the second ñ
        assertEquals(listOf(SlotSpan("contact", "ñ ñ", 0, 3)), r.slots)
    }

    @Test
    fun `empty and blank input are out of scope without calling the model`() {
        val model = model { _, _ -> error("must not run") }
        for (text in listOf("", "   ", "!!!", "…")) {
            val r = understanding(model).interpret(text, Lang.EN)
            assertEquals("out_of_scope", r.intent)
            assertEquals(0f, r.confidence)
            assertEquals(OutOfScope(""), r.command)
            assertTrue(r.alternatives.size >= 2)
        }
    }

    @Test
    fun `a model that throws is out of scope`() {
        val model = model { _, _ -> throw IllegalStateException("boom") }
        val r = understanding(model).interpret("llama a mamá", Lang.ES)
        assertEquals("out_of_scope", r.intent)
        assertEquals(0f, r.confidence)
        assertEquals(OutOfScope("llama a mamá"), r.command)
        assertTrue(r.slots.isEmpty())
    }

    @Test
    fun `a model that throws reports the exception to the onError hook`() {
        val boom = IllegalStateException("boom")
        val errors = mutableListOf<Exception>()
        val u = ModelUnderstanding(model { _, _ -> throw boom }, tokenizer, labels, CommandBuilder(clock), onError = { errors += it })
        assertEquals("out_of_scope", u.interpret("llama a mamá", Lang.ES).intent)
        assertEquals(listOf<Exception>(boom), errors)
        // A model that works reports nothing.
        val ok = ModelUnderstanding(model { _, _ -> output(mapOf("call.contact" to 8f)) }, tokenizer, labels, CommandBuilder(clock), onError = { errors += it })
        ok.interpret("llama a mamá", Lang.ES)
        assertEquals(1, errors.size)
        // A hook that throws does not break the never-throws promise.
        val brokenHook = ModelUnderstanding(model { _, _ -> throw boom }, tokenizer, labels, CommandBuilder(clock), onError = { throw it })
        assertEquals("out_of_scope", brokenHook.interpret("llama a mamá", Lang.ES).intent)
    }

    @Test
    fun `logits that do not match the labels are out of scope`() {
        val good = output(mapOf("call.contact" to 5f))
        val bad = listOf(
            good.copy(intentLogits = FloatArray(50)),
            good.copy(slotLogits = Array(10) { FloatArray(tags.size) }),
            good.copy(slotLogits = Array(NLU_MAX_TOKENS) { FloatArray(3) }),
            good.copy(intentLogits = good.intentLogits.copyOf().also { it[0] = Float.NaN }),
            good.copy(slotLogits = Array(NLU_MAX_TOKENS) { t -> good.slotLogits[t].copyOf().also { if (t == 3) it[5] = Float.NaN } }),
            good.copy(slotLogits = Array(NLU_MAX_TOKENS) { t -> good.slotLogits[t].copyOf().also { if (t == 0) it[0] = Float.NaN } }),
        )
        for (o in bad) {
            val r = understanding(model { _, _ -> o }).interpret("llama a mamá", Lang.EN)
            assertEquals("out_of_scope", r.intent)
            assertEquals(0f, r.confidence)
        }
    }

    @Test
    fun `an intent the builder cannot complete still reports its intent with a null command`() {
        // device.ringer without a ringer mode builds no command
        val model = model { _, _ -> output(mapOf("device.ringer" to 5f)) }
        val r = understanding(model).interpret("llama a mamá", Lang.EN)
        assertEquals("device.ringer", r.intent)
        assertNull(r.command)
    }

    @Test
    fun `labels are validated`() {
        val ok = labelsJson(IntentCatalog.ids, tags)
        val parsed = NluLabels.fromJson(ok)
        assertEquals(IntentCatalog.ids, parsed.intents)
        assertEquals(tags, parsed.slots)

        fun fails(json: String, vararg words: String) {
            val e = assertThrows(IllegalArgumentException::class.java) { NluLabels.fromJson(json) }
            for (w in words) assertTrue(e.message!!.contains(w), "'$w' not in '${e.message}'")
        }
        fails(labelsJson(IntentCatalog.ids.drop(1), tags), "intents")
        fails(labelsJson(IntentCatalog.ids + "bogus", tags), "intents")
        fails(labelsJson(IntentCatalog.ids, tags + "B-bogus_type"), "bogus_type")
        fails(labelsJson(IntentCatalog.ids, listOf("B-contact") + tags), "slots[0]")
        fails(labelsJson(IntentCatalog.ids, tags.dropLast(1)), "I-language")
        fails("""{"intents": []}""", "slots")
        fails("not json")
    }

    private fun labelsJson(intents: List<String>, slots: List<String>): String {
        fun arr(xs: List<String>) = xs.joinToString(",", "[", "]") { "\"$it\"" }
        return """{"intents":${arr(intents)},"slots":${arr(slots)}}"""
    }

    @Test
    fun `what the trained model gets wrong is put right`() {
        TrainedModel.open().use { model ->
            val understanding = TrainedModel.understanding(model, clock)
            val tomorrow = LocalDate.now(clock).plusDays(1)
            val weather = understanding.interpret("que tiempo hara manana en Madrid", Lang.ES)
            assertEquals(Weather("madrid", DateRange(tomorrow, tomorrow), WeatherAspect.GENERAL), weather.command)
            assertEquals(weather.command, understanding.interpret("cuál es la previsión en Madrid mañana", Lang.ES).command)
            for (text in listOf("recuérdame comprar pan mañana", "recuérdame comprar pan para mañana")) {
                assertEquals(mapOf("task" to "comprar pan", "datetime" to "mañana"), understanding.interpret(text, Lang.ES).slots.associate { it.type to it.text }, text)
            }
            val message = understanding.interpret("manda un mensaje a Ana diciendo que manana llego a la reunion", Lang.ES)
            assertEquals("Manana llego a la reunion", message.slots.single { it.type == "message_body" }.said)
            assertEquals("Comprar pan", understanding.interpret("recuérdame comprar pan mañana", Lang.ES).slots.single { it.type == "task" }.said)
            assertEquals("leche", understanding.interpret("añade leche a la lista de la compra", Lang.ES).slots.single { it.type == "task" }.said)
        }
    }

    @Test
    fun `softmax confidence is stable for large logits`() {
        val model = model { _, _ -> output(mapOf("call.contact" to 1000f, "call.number" to 999f)) }
        val r = understanding(model).interpret("llama a mamá", Lang.EN)
        assertTrue(abs(r.confidence - 0.731f) < 1e-3f, "confidence ${r.confidence}")
    }
}
