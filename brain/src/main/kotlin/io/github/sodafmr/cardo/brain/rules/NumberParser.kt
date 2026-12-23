package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.text.Fold
import io.github.sodafmr.cardo.brain.text.TextNormalizer
import java.math.BigDecimal

/**
 * Bilingual (EN/ES) number parsing. The WHOLE input must be a number expression, otherwise the
 * result is null; nothing here throws.
 *
 * Input is run through [TextNormalizer] first and number words are matched accent-insensitively
 * ("veintitrés" equals "veintitres"). Accepted forms: digits ("42", "1,500", "1,5"), words
 * ("twenty five", "mil novecientos noventa y nueve", "diez y ocho"), mixes ("2 mil", "twenty 5", "2.5 million"),
 * negatives ("minus/negative", "menos/negativo"), word decimals ("three point one four",
 * "tres coma cinco"), the fractions "half/medio/media" and "quarter/cuarto" (alone or after an
 * integer: "two and a half", "dos y medio"), and ordinals "first..tenth" / "primero..décimo"
 * (plus "1st", "2º").
 *
 * Separators follow the language: EN `.` and ES `,` are the decimal mark; the other character is a
 * thousands separator only when every group after it has exactly three digits and the number does
 * not start with 0 ("1,500" is 1500 in EN and 1.5 in ES; "1.500" is the reverse; "1,5" is 1.5 in
 * both).
 */
object NumberParser {
    /** Cardinals, fractions and decimals first; ordinals are the fallback ("cuarto" is 0.25, not 4). */
    fun parse(text: String, lang: Lang): Double? {
        val tokens = RuleText.tokens(text)
        return (cardinal(tokens, lang) ?: ordinal(tokens, lang))?.toDouble()
    }

    /** An [Int] only for integral values (ordinals included); "2.5" is null and "cuarto" is 4. */
    fun parseInt(text: String, lang: Lang): Int? {
        val tokens = RuleText.tokens(text)
        val cardinal = cardinal(tokens, lang)
        val value = if (cardinal != null && isIntegral(cardinal)) cardinal else ordinal(tokens, lang)
        return try {
            value?.intValueExact()
        } catch (_: ArithmeticException) {
            null
        }
    }

    /** Cardinal value of already tokenized text (see [RuleText.tokens]); no ordinals. */
    internal fun cardinal(tokens: List<String>, lang: Lang): BigDecimal? {
        if (tokens.isEmpty()) return null
        var body = tokens
        var negative = false
        val first = tokens[0]
        if (first in negativeWords(lang)) {
            negative = true
            body = tokens.drop(1)
        } else if (first.length > 1 && (first[0] == '-' || first[0] == '+') && first[1].isDigit()) {
            negative = first[0] == '-'
            body = listOf(first.substring(1)) + tokens.drop(1)
        }
        if (body.isEmpty()) return null
        val value = unsigned(body, lang) ?: return null
        return if (negative) value.negate() else value
    }

    /** Words that are a fraction of a unit ("half", "medio", ...). */
    internal fun fractionWords(lang: Lang): Set<String> = halfWords(lang) + quarterWords(lang)

    /**
     * The fraction added by a trailing "and a half" / "y medio" style tail, when [tokens] is exactly
     * such a tail (used by durations: "dos horas y cuarto").
     */
    internal fun exactTail(tokens: List<String>, lang: Lang): BigDecimal? =
        tailPatterns(lang).firstOrNull { it.first == tokens }?.second

    internal fun tailPatterns(lang: Lang): List<Pair<List<String>, BigDecimal>> = when (lang) {
        Lang.EN -> listOf(
            listOf("and", "a", "half") to HALF,
            listOf("and", "half") to HALF,
            listOf("and", "a", "quarter") to QUARTER,
            listOf("and", "quarter") to QUARTER,
        )
        Lang.ES -> listOf(
            listOf("y", "medio") to HALF,
            listOf("y", "media") to HALF,
            listOf("y", "cuarto") to QUARTER,
            listOf("y", "un", "cuarto") to QUARTER,
        )
    }

    private val HALF = BigDecimal("0.5")
    private val QUARTER = BigDecimal("0.25")

    private fun halfWords(lang: Lang) = if (lang == Lang.EN) setOf("half") else setOf("medio", "media")
    private fun quarterWords(lang: Lang) = if (lang == Lang.EN) setOf("quarter") else setOf("cuarto")
    private fun negativeWords(lang: Lang) = if (lang == Lang.EN) setOf("minus", "negative") else setOf("menos", "negativo")
    private fun pointWords(lang: Lang) = if (lang == Lang.EN) setOf("point") else setOf("coma", "punto")
    private fun articles(lang: Lang) = if (lang == Lang.EN) setOf("a", "an") else setOf("un")
    private fun joiners(lang: Lang) = if (lang == Lang.EN) setOf("and") else setOf("y")

    private fun isIntegral(v: BigDecimal) = v.signum() == 0 || v.stripTrailingZeros().scale() <= 0

    private fun unsigned(tokens: List<String>, lang: Lang): BigDecimal? {
        wholeFraction(tokens, lang)?.let { return it }

        for ((pattern, fraction) in tailPatterns(lang)) {
            if (tokens.size > pattern.size && tokens.takeLast(pattern.size) == pattern) {
                val whole = integer(tokens.dropLast(pattern.size), lang) ?: return null
                return if (isIntegral(whole)) whole + fraction else null
            }
        }

        val pointAt = tokens.indexOfFirst { it in pointWords(lang) }
        if (pointAt >= 0) return decimalWords(tokens, pointAt, lang)

        return integer(tokens, lang)
    }

    /** "half", "a half", "medio", "un cuarto"... */
    private fun wholeFraction(tokens: List<String>, lang: Lang): BigDecimal? {
        val word = when {
            tokens.size == 1 -> tokens[0]
            tokens.size == 2 && tokens[0] in articles(lang) -> tokens[1]
            else -> return null
        }
        return when (word) {
            in halfWords(lang) -> HALF
            in quarterWords(lang) -> QUARTER
            else -> null
        }
    }

    /** "three point one four", "tres coma cinco", "point five"; the digits after the point are read one token each. */
    private fun decimalWords(tokens: List<String>, pointAt: Int, lang: Lang): BigDecimal? {
        val whole = if (pointAt == 0) BigDecimal.ZERO else integer(tokens.subList(0, pointAt), lang) ?: return null
        if (whole.scale() > 0) return null // a literal that already has a fraction ("2.0 point 5") is malformed
        val table = NumberWords.table(lang)
        val digits = StringBuilder()
        val fractionTokens = tokens.subList(pointAt + 1, tokens.size)
        if (fractionTokens.isEmpty()) return null
        for (t in fractionTokens) {
            if (t.all { it in '0'..'9' }) {
                digits.append(t)
                continue
            }
            val word = table[t] ?: return null
            if (word.kind == WordKind.HUNDREDS || word.kind == WordKind.HUNDRED_MULT || word.kind == WordKind.SCALE) return null
            digits.append(word.value)
        }
        return whole + BigDecimal(digits.toString()).movePointLeft(digits.length)
    }

    /**
     * Left-to-right accumulator: [current] is the chunk below 1000 being built, [total] the finished
     * thousands/millions. Every step is validated against what is already in [current], so
     * "five five", "twenty thirty" or "ciento cien" fail instead of being summed.
     */
    private fun integer(tokens: List<String>, lang: Lang): BigDecimal? {
        val table = NumberWords.table(lang)
        val joiners = joiners(lang)
        var total = BigDecimal.ZERO
        var current = BigDecimal.ZERO
        var lastScale = BigDecimal.valueOf(Long.MAX_VALUE)
        var onlyScaleNext = false // a decimal literal or a literal >= 1000 may only be followed by a scale word
        var sawNumber = false
        var afterMillion = false // the previous token was "millón/millones" (allows a trailing ES "de")

        fun unitFits(): Boolean {
            val r = current.remainder(HUNDRED)
            return r.signum() == 0 || (r >= TWENTY && r.remainder(TEN).signum() == 0)
        }

        var i = 0

        // "diez y ocho" is the other spelling of "dieciocho", from sixteen to nineteen.
        fun endsTeen(unit: BigDecimal) = lang == Lang.ES && i >= 2 && tokens[i - 1] == "y" && tokens[i - 2] == "diez" && unit >= SIX
        while (i < tokens.size) {
            val t = tokens[i]
            val isLast = i == tokens.size - 1
            if (t in joiners) {
                if (i == 0 || isLast || tokens[i - 1] in joiners) return null
                i++
                continue
            }
            if (lang == Lang.ES && t == "de" && isLast && afterMillion) break

            var millionNow = false
            if (lang == Lang.EN && (t == "a" || t == "an")) {
                val next = if (isLast) null else table[tokens[i + 1]]
                if (i != 0 || next == null || (next.kind != WordKind.HUNDRED_MULT && next.kind != WordKind.SCALE)) return null
                current = BigDecimal.ONE
                sawNumber = true
                i++
                afterMillion = false
                continue
            }

            val literal = if (t[0].isDigit()) (parseLiteral(t, lang) ?: return null) else null
            val word = if (literal == null) (table[t] ?: return null) else null
            if (onlyScaleNext && word?.kind != WordKind.SCALE) return null

            if (literal != null) {
                if (!isIntegral(literal)) {
                    if (sawNumber) return null
                    current = literal
                    onlyScaleNext = true
                } else when {
                    literal.signum() == 0 -> return if (tokens.size == 1) BigDecimal.ZERO else null
                    literal < TEN -> if (unitFits() || endsTeen(literal)) current += literal else return null
                    literal < HUNDRED -> if (current.remainder(HUNDRED).signum() == 0) current += literal else return null
                    literal < THOUSAND -> if (current.signum() == 0) current = literal else return null
                    else -> {
                        if (current.signum() != 0 || total.signum() != 0) return null
                        current = literal
                        onlyScaleNext = true
                    }
                }
            } else if (word != null) {
                val v = BigDecimal.valueOf(word.value)
                when (word.kind) {
                    WordKind.UNIT -> when {
                        word.value == 0L -> return if (tokens.size == 1) BigDecimal.ZERO else null
                        unitFits() || endsTeen(v) -> current += v
                        else -> return null
                    }
                    WordKind.TEEN, WordKind.TENS ->
                        if (current.remainder(HUNDRED).signum() == 0) current += v else return null
                    WordKind.HUNDREDS -> if (current.signum() == 0) current = v else return null
                    WordKind.HUNDRED_MULT ->
                        if (current >= BigDecimal.ONE && current <= NINE && isIntegral(current)) current *= HUNDRED else return null
                    WordKind.SCALE -> {
                        if (current.signum() == 0) {
                            if (lang == Lang.ES && word.value == 1000L && lastScale > v) {
                                current = BigDecimal.ONE // bare "mil"
                            } else if (total.signum() > 0 && total < v && lastScale == THOUSAND) {
                                total *= v // "mil millones": the thousands so far become the multiplicand
                                lastScale = v
                                sawNumber = true
                                afterMillion = word.value >= 1_000_000L
                                i++
                                continue
                            } else {
                                return null
                            }
                        }
                        if (v >= lastScale) return null
                        total += current * v
                        lastScale = v
                        current = BigDecimal.ZERO
                        onlyScaleNext = false
                        millionNow = word.value >= 1_000_000L
                    }
                }
            }
            sawNumber = true
            afterMillion = millionNow
            i++
        }
        return if (sawNumber) total + current else null
    }

    private val SIX = BigDecimal(6)
    private val TEN = BigDecimal(10)
    private val NINE = BigDecimal(9)
    private val TWENTY = BigDecimal(20)
    private val HUNDRED = BigDecimal(100)
    private val THOUSAND = BigDecimal(1000)

    /**
     * A digit literal under the language's separator rules (see the class KDoc). Digits only, so
     * signs are handled by the caller.
     */
    internal fun parseLiteral(t: String, lang: Lang): BigDecimal? {
        if (t.all { it in '0'..'9' }) return BigDecimal(t)
        if (t.any { it !in '0'..'9' && it != '.' && it != ',' }) return null
        val thousands = if (lang == Lang.ES) '.' else ','
        val decimal = if (lang == Lang.ES) ',' else '.'
        val groups = Regex("[1-9]\\d{0,2}(\\Q$thousands\\E\\d{3})+")
        val hasThousands = thousands in t
        val hasDecimal = decimal in t
        return when {
            hasThousands && hasDecimal -> {
                val at = t.indexOf(decimal)
                val whole = t.substring(0, at)
                val fraction = t.substring(at + 1)
                if (groups.matches(whole) && fraction.isNotEmpty() && fraction.all { it in '0'..'9' }) {
                    BigDecimal(whole.replace(thousands.toString(), "") + "." + fraction)
                } else {
                    null
                }
            }
            hasThousands -> when {
                groups.matches(t) -> BigDecimal(t.replace(thousands.toString(), ""))
                Regex("\\d+\\Q$thousands\\E\\d+").matches(t) -> BigDecimal(t.replace(thousands, '.')) // "1.5" in ES, "1,5" in EN
                else -> null
            }
            hasDecimal -> if (Regex("\\d+\\Q$decimal\\E\\d+").matches(t)) BigDecimal(t.replace(decimal, '.')) else null
            else -> null
        }
    }

    private val digitOrdinal = mapOf(Lang.EN to Regex("(\\d+)(?:st|nd|rd|th)"), Lang.ES to Regex("(\\d+)(?:o|a|er)"))

    private fun ordinal(tokens: List<String>, lang: Lang): BigDecimal? {
        if (tokens.size != 1) return null
        val t = tokens[0]
        NumberWords.ordinals(lang)[t]?.let { return BigDecimal(it) }
        val digits = digitOrdinal.getValue(lang).matchEntire(t)?.groupValues?.get(1) ?: return null
        return if (digits.length <= 9) BigDecimal(digits) else null
    }
}

internal enum class WordKind { UNIT, TEEN, TENS, HUNDREDS, HUNDRED_MULT, SCALE }

internal data class NumWord(val kind: WordKind, val value: Long)

/** Accent-folded number-word tables (keys are [Fold.key] forms). */
internal object NumberWords {
    private val en: Map<String, NumWord> = buildMap {
        listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
            .forEachIndexed { n, w -> put(w, NumWord(WordKind.UNIT, n.toLong())) }
        listOf("ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
            .forEachIndexed { n, w -> put(w, NumWord(WordKind.TEEN, 10L + n)) }
        listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
            .forEachIndexed { n, w -> put(w, NumWord(WordKind.TENS, 20L + 10 * n)) }
        put("hundred", NumWord(WordKind.HUNDRED_MULT, 100))
        put("thousand", NumWord(WordKind.SCALE, 1_000))
        put("million", NumWord(WordKind.SCALE, 1_000_000))
        put("billion", NumWord(WordKind.SCALE, 1_000_000_000))
    }

    private val es: Map<String, NumWord> = buildMap {
        listOf("cero", "uno", "dos", "tres", "cuatro", "cinco", "seis", "siete", "ocho", "nueve")
            .forEachIndexed { n, w -> put(w, NumWord(WordKind.UNIT, n.toLong())) }
        put("un", NumWord(WordKind.UNIT, 1))
        put("una", NumWord(WordKind.UNIT, 1))
        listOf("diez", "once", "doce", "trece", "catorce", "quince", "dieciseis", "diecisiete", "dieciocho", "diecinueve")
            .forEachIndexed { n, w -> put(w, NumWord(WordKind.TEEN, 10L + n)) }
        put("veinte", NumWord(WordKind.TENS, 20))
        listOf("veintiuno", "veintidos", "veintitres", "veinticuatro", "veinticinco", "veintiseis", "veintisiete", "veintiocho", "veintinueve")
            .forEachIndexed { n, w -> put(w, NumWord(WordKind.TENS, 21L + n)) }
        put("veintiun", NumWord(WordKind.TENS, 21))
        put("veintiuna", NumWord(WordKind.TENS, 21))
        listOf("treinta", "cuarenta", "cincuenta", "sesenta", "setenta", "ochenta", "noventa")
            .forEachIndexed { n, w -> put(w, NumWord(WordKind.TENS, 30L + 10 * n)) }
        put("cien", NumWord(WordKind.HUNDREDS, 100))
        put("ciento", NumWord(WordKind.HUNDREDS, 100))
        listOf("doscientos", "trescientos", "cuatrocientos", "quinientos", "seiscientos", "setecientos", "ochocientos", "novecientos")
            .forEachIndexed { n, w ->
                put(w, NumWord(WordKind.HUNDREDS, 200L + 100 * n))
                put(w.removeSuffix("os") + "as", NumWord(WordKind.HUNDREDS, 200L + 100 * n))
            }
        put("mil", NumWord(WordKind.SCALE, 1_000))
        put("millon", NumWord(WordKind.SCALE, 1_000_000))
        put("millones", NumWord(WordKind.SCALE, 1_000_000))
    }

    private val enOrdinals = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth")
        .withIndex().associate { (n, w) -> w to n + 1 }

    private val esOrdinals: Map<String, Int> = buildMap {
        listOf("primero", "segundo", "tercero", "cuarto", "quinto", "sexto", "septimo", "octavo", "noveno", "decimo")
            .forEachIndexed { n, w ->
                put(w, n + 1)
                put(w.removeSuffix("o") + "a", n + 1)
            }
        put("primer", 1)
        put("tercer", 3)
    }

    fun table(lang: Lang): Map<String, NumWord> = if (lang == Lang.EN) en else es
    fun ordinals(lang: Lang): Map<String, Int> = if (lang == Lang.EN) enOrdinals else esOrdinals
}

/** Shared tokenizer for the rule parsers. */
internal object RuleText {
    private val signedLiteral = Regex("[+-]?\\d[\\d.,:]*")

    /**
     * [TextNormalizer.normalize], split on spaces; a token that is a (signed) numeric literal is
     * kept as is, anything else is split on `-` ("twenty-five") and accent/apostrophe folded
     * with [Fold.key].
     */
    fun tokens(text: String): List<String> {
        val normalized = TextNormalizer.normalize(text)
        if (normalized.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for (raw in normalized.split(' ')) {
            if (signedLiteral.matches(raw)) {
                out.add(raw)
            } else {
                for (part in raw.split('-')) {
                    val key = Fold.key(part)
                    if (key.isNotEmpty()) out.add(key)
                }
            }
        }
        return out
    }
}
