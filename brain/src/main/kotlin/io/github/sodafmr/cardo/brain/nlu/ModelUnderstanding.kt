package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.text.Fold
import io.github.sodafmr.cardo.brain.text.SpanishAccents
import io.github.sodafmr.cardo.brain.text.TextNormalizer
import io.github.sodafmr.cardo.brain.text.Written
import kotlin.math.exp

/**
 * The production [Understanding]: the on-device NLU model behind [IntentModel].
 *
 * Pipeline: [TextNormalizer.normalize]; in Spanish [SpanishAccents.restore]; [UnigramTokenizer.encode]; [IntentModel.run]; then
 *  - intent: softmax of `intent_logits`; `confidence` is the probability of the argmax (first index on a
 *    tie) and `alternatives` the top 3 `(intent, probability)` in descending order;
 *  - slots: argmax tag per real piece (`<s>`, `</s>` and pads are skipped). `B-x` always starts a span;
 *    `I-x` continues the open span only if it has type x, else starts a new span of type x (lenient BIO);
 *    `O` closes the open span. A piece that is only `▁` (no offset) neither breaks nor extends a span.
 *    A span covers its pieces' offsets, `start` = lowest offset, `end` = highest offset + 1 (exclusive), and
 *    its text is that part of the normalized text, trimmed, with `start`/`end` following the trim. A dictated text is
 *    then taken whole ([Dictation]);
 *  - [CommandBuilder.build] turns intent and slots into the typed command.
 *
 * Never throws: an empty or blank normalized text, an exception from the model, or logits whose shapes (or
 * values: NaN or infinite anywhere) do not fit [labels] give `out_of_scope` at confidence 0.
 * An exception from the model is passed to [onError] first, so the app can log it.
 */
class ModelUnderstanding(
    private val model: IntentModel,
    private val tokenizer: UnigramTokenizer,
    private val labels: NluLabels,
    private val builder: CommandBuilder,
    private val onError: (Exception) -> Unit = {},
) : Understanding {
    /** `slots[k]` split into (isBegin, type); null for `O`. */
    private val tags: List<Tag?> = labels.slots.map { tag ->
        if (tag == "O") null else Tag(begin = tag.startsWith("B-"), type = tag.substring(2))
    }

    private class Tag(val begin: Boolean, val type: String)

    override fun interpret(text: String, lang: Lang): Interpretation {
        val normalized = TextNormalizer.normalize(text)
        if (normalized.isBlank()) return outOfScope(normalized, lang)

        // The slots are cut from the text without changes: the accents only help the model.
        val encoding = tokenizer.encode(if (lang == Lang.ES) SpanishAccents.restore(normalized) else normalized)
        val output = try {
            model.run(encoding.ids, encoding.mask)
        } catch (e: Exception) {
            report(e)
            return outOfScope(normalized, lang)
        }
        if (!fits(output)) return outOfScope(normalized, lang)

        val probabilities = softmax(output.intentLogits)
        val ranked = probabilities.indices.sortedByDescending { probabilities[it] } // stable: lower index first
        val forecast = FORECAST.matches(Fold.key(normalized))
        val intent = if (forecast) WEATHER else labels.intents[ranked[0]]
        val confidence = probabilities[ranked[0]].toFloat()
        val alternatives = ranked.take(ALTERNATIVES).map { labels.intents[it] to probabilities[it].toFloat() }

        val read = encoding.offsets.maxOf { it?.last ?: -1 } + 1
        val slots = Dictation.whole(intent, decodeSlots(encoding, output.slotLogits, normalized), normalized, read)
            .map { if (forecast && it.type == "search_query") it.copy(type = "place") else it }
            .let { all -> all.map { if (it.type in CommandBuilder.DICTATED) it.copy(said = dictated(text, it, all)) else it } }
        return Interpretation(intent, confidence, alternatives, slots, builder.build(intent, slots, lang, normalized))
    }

    /** A text of its own starts with a capital. What goes on a list is a word of the answer: "I've added milk to your list". */
    private fun dictated(text: String, slot: SlotSpan, all: List<SlotSpan>): String {
        val said = Dictation.asSaid(text, slot.text)
        return if (slot.type == "task" && all.any { it.type == "list_name" }) said else Written.capital(said)
    }

    /** Hands a swallowed model exception to [onError] (the app logs it); a hook that throws is ignored. */
    private fun report(e: Exception) {
        try {
            onError(e)
        } catch (_: Exception) {
            // a broken hook must not break the "never throws" promise
        }
    }

    private fun fits(o: ModelOutput): Boolean =
        o.intentLogits.size == labels.intents.size &&
            o.intentLogits.all { it.isFinite() } &&
            o.slotLogits.size == NLU_MAX_TOKENS &&
            o.slotLogits.all { row -> row.size == labels.slots.size && row.all { it.isFinite() } }

    private fun softmax(logits: FloatArray): DoubleArray {
        val max = logits.max()
        val exps = DoubleArray(logits.size) { exp((logits[it] - max).toDouble()) }
        val sum = exps.sum()
        return DoubleArray(exps.size) { exps[it] / sum }
    }

    private fun decodeSlots(encoding: UnigramTokenizer.Encoding, logits: Array<FloatArray>, normalized: String): List<SlotSpan> {
        val spans = ArrayList<SlotSpan>()
        var type: String? = null
        var start = 0
        var end = 0

        fun close() {
            val open = type ?: return
            type = null
            val raw = normalized.substring(start, end)
            val text = raw.trim()
            if (text.isEmpty()) return
            val from = start + (raw.length - raw.trimStart().length)
            spans += SlotSpan(open, text, from, from + text.length)
        }

        for (t in encoding.ids.indices) {
            val id = encoding.ids[t]
            if (encoding.mask[t] != 1L || id == BOS || id == EOS) continue // specials and pads
            val range = encoding.offsets[t] ?: continue // a lone "▁": neither breaks nor extends
            val row = logits[t]
            var argmax = 0
            for (k in 1 until row.size) if (row[k] > row[argmax]) argmax = k
            val tag = tags[argmax]
            when {
                tag == null -> close()
                tag.begin || type != tag.type -> {
                    close()
                    type = tag.type
                    start = range.first
                    end = range.last + 1
                }
                else -> {
                    start = minOf(start, range.first)
                    end = maxOf(end, range.last + 1)
                }
            }
        }
        close()
        return spans
    }

    private fun outOfScope(normalized: String, lang: Lang): Interpretation = Interpretation(
        intent = OUT_OF_SCOPE,
        confidence = 0f,
        alternatives = listOf(OUT_OF_SCOPE to 0f, WEB_SEARCH to 0f),
        slots = emptyList(),
        command = builder.build(OUT_OF_SCOPE, emptyList(), lang, normalized),
    )

    private companion object {
        const val ALTERNATIVES = 3
        const val BOS = 1L
        const val EOS = 2L
        const val OUT_OF_SCOPE = "out_of_scope"
        const val WEB_SEARCH = "web.search"
        const val WEATHER = "weather.query"

        /** The model hardly knows "la previsión" on its own. That of sales or of the stock market is not this one. */
        val FORECAST = Regex(
            "(?:(?:y|oye|dime|cual es|cual sera|que dice|como es|como esta) )*(?:la |el )?(?:prevision|pronostico)" +
                "(?: del tiempo| meteorologic[ao])?(?: (?:para|en|hoy|manana|pasado|el|esta|este|la|de hoy|de manana|de esta|de este)(?: .+)?)?",
        )
    }
}
