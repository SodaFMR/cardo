package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.Lang
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test

/**
 * Parity between this runtime and the Python training side, on the artifacts the training produces in `models/nlu/`
 * (found through the `cardo.models.nlu.dir` system property set in `brain/build.gradle.kts`, else
 * `../models/nlu`). Each test skips itself (`assumeTrue`) while its files are absent; P7 makes them present,
 * which makes the tests mandatory there. The golden formats are not fixed by P3 yet; this test reads:
 *
 *  - `tokenizer-golden.tsv` (with `vocab.tsv`): one case per line, `normalized<TAB>space-separated ids`.
 *    The ids are the full 48 padded ids, or only the ids up to and including `</s>` (the rest must then be pads).
 *  - `model-golden.jsonl` (with `model.onnx`, `vocab.tsv`, `labels.json`): one JSON object per line,
 *    `{"text": "...", "intent": "call.contact", "confidence": 0.93}`; the text is interpreted exactly as given.
 *    Top-1 intent must be equal and the confidence within 1e-3. This also exercises [OrtIntentModel].
 */
class GoldenParityTest {
    private val dir = File(System.getProperty("cardo.models.nlu.dir") ?: "../models/nlu")

    private fun existing(name: String): File? = File(dir, name).takeIf { it.isFile }

    @Test
    fun `tokenizer ids match the golden file`() {
        val golden = existing("tokenizer-golden.tsv")
        val vocab = existing("vocab.tsv")
        assumeTrue(golden != null && vocab != null, "models/nlu/{tokenizer-golden.tsv,vocab.tsv} not present")
        val tokenizer = UnigramTokenizer.fromTsv(vocab!!.readText())

        val cases = golden!!.readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertTrue(cases.isNotEmpty(), "tokenizer-golden.tsv has no cases")
        for ((n, line) in cases.withIndex()) {
            val tab = line.lastIndexOf('\t')
            assertTrue(tab >= 0, "line ${n + 1}: expected 'normalized<TAB>ids'")
            val text = line.substring(0, tab)
            val expected = line.substring(tab + 1).trim().split(' ').filter { it.isNotEmpty() }.map { it.toLong() }
            val padded = expected + List(NLU_MAX_TOKENS - expected.size) { 0L }
            assertEquals(padded, tokenizer.encode(text).ids.toList(), "line ${n + 1}: '$text'")
        }
    }

    @Test
    fun `model top-1 intent and confidence match the golden file`() {
        val golden = existing("model-golden.jsonl")
        val files = listOf("model.onnx", "vocab.tsv", "labels.json").map { existing(it) }
        assumeTrue(golden != null && files.all { it != null }, "models/nlu/{model-golden.jsonl,model.onnx,vocab.tsv,labels.json} not present")
        val (onnx, vocab, labelsFile) = files.map { it!! }

        val clock = Clock.fixed(Instant.parse("2026-11-04T09:15:00Z"), ZoneId.of("Europe/Madrid"))
        OrtIntentModel(onnx.readBytes()).use { model ->
            val understanding = ModelUnderstanding(
                model,
                UnigramTokenizer.fromTsv(vocab.readText()),
                NluLabels.fromJson(labelsFile.readText()),
                CommandBuilder(clock),
            )
            val cases = golden!!.readLines().filter { it.isNotBlank() }
            assertTrue(cases.isNotEmpty(), "model-golden.jsonl has no cases")
            for ((n, line) in cases.withIndex()) {
                val case = Json.parseToJsonElement(line).jsonObject
                val text = case.getValue("text").jsonPrimitive.content
                val r = understanding.interpret(text, Lang.EN)
                assertEquals(case.getValue("intent").jsonPrimitive.content, r.intent, "line ${n + 1}: '$text'")
                val confidence = case.getValue("confidence").jsonPrimitive.content.toFloat()
                assertTrue(abs(confidence - r.confidence) <= 1e-3f, "line ${n + 1}: '$text' confidence ${r.confidence} vs $confidence")
            }
        }
    }
}
