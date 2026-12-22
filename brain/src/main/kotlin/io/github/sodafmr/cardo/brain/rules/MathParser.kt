package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.text.Fold
import io.github.sodafmr.cardo.brain.text.TextNormalizer
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Spoken and symbolic arithmetic, EN and ES. The WHOLE input must be an expression (apart from the
 * question fillers and trailing "equals" below); anything else, and every undefined result (NaN,
 * infinity, division by zero, square root of a negative) is null. Nothing here throws.
 *
 * Pipeline: pre-map symbols that [TextNormalizer] would drop (`× ÷ ^ √ ² ³ −`), [TextNormalizer.normalize],
 * split on operator characters, strip a leading filler ("what's", "how much is", "cuánto es", "calcula"...)
 * and a trailing "equals" / "igual a", match operator phrases (longest first), and parse each maximal
 * span of number words/digits with [NumberParser] (so "treinta y cinco" or "2,5" are one operand).
 *
 * Operators: `+ plus más`, `- minus menos`, `* x × times por multiplicado-por`, `/ ÷ divided-by
 * entre dividido-entre/por`, `^ to-the-power-of elevado-a`, postfix `squared/al cuadrado`,
 * `cubed/al cubo`, `%/percent/por ciento`, prefix `square root of/raíz cuadrada de` and
 * `cube root of/raíz cúbica de`. "por" is multiplication except in "por ciento".
 *
 * Precedence: `+ -` < `* /` < unary minus < `^` (right-associative) < postfix. "minus"/"menos" is unary
 * at the start or after an operator and binary otherwise. "X% of Y" ("el X por ciento de Y") is
 * X/100 times Y at the multiplicative level; a bare "X%" is X/100.
 *
 * Unsupported on purpose (returns null): "Y plus X%" and "Y minus X%" (is it X/100 or X percent of Y?),
 * unary plus, parentheses, and "of" anywhere but after a percent.
 *
 * The result is rounded to 15 significant digits so that `0.1 plus 0.2` is 0.3.
 */
object MathParser {
    fun evaluate(text: String, lang: Lang): Double? {
        if (text.length > MAX_INPUT) return null // keeps the recursive descent shallow
        val tokens = lex(text, lang) ?: return null
        val value = try {
            Parser(tokens).parseAll()
        } catch (_: Fail) {
            return null
        }
        if (!value.isFinite()) return null
        return BigDecimal(value).round(MathContext(15)).toDouble()
    }

    private const val MAX_INPUT = 500

    private class Fail : RuntimeException(null, null, false, false)

    private enum class Kind { PLUS, MINUS, TIMES, DIVIDE, POW, SQUARED, CUBED, PERCENT, SQRT, CBRT, OF, OF_TIMES, NUM }

    private class Tok(val kind: Kind, val value: Double = 0.0)

    // ---- lexing -------------------------------------------------------------------------------

    private fun lex(text: String, lang: Lang): List<Tok>? {
        val words = splitWords(TextNormalizer.normalize(premap(text, lang)))
        val body = stripFrames(words, lang)
        if (body.isEmpty()) return null
        val phrases = phrases(lang)
        val numberWords = NumberWords.table(lang).keys
        val extra = numberExtras(lang)
        fun numberish(w: String) = w[0].isDigit() || w in numberWords || w in extra

        val out = ArrayList<Tok>()
        var i = 0
        while (i < body.size) {
            val hit = phrases.firstOrNull { (p, _) -> i + p.size <= body.size && body.subList(i, i + p.size) == p }
            if (hit != null) {
                out.add(Tok(hit.second))
                i += hit.first.size
                continue
            }
            val w = body[i]
            if (w in fillerArticles(lang)) {
                i++
                continue
            }
            if (!numberish(w)) return null
            var j = i
            while (j < body.size && numberish(body[j]) && (j == i || phrases.none { (p, _) -> j + p.size <= body.size && body.subList(j, j + p.size) == p })) j++
            out.add(Tok(Kind.NUM, NumberParser.parse(body.subList(i, j).joinToString(" "), lang) ?: return null))
            i = j
        }
        // "of"/"de" is only meaningful straight after a percent: "15% of 80" is 15% times 80.
        for (k in out.indices) {
            if (out[k].kind == Kind.OF) {
                if (k > 0 && out[k - 1].kind == Kind.PERCENT) out[k] = Tok(Kind.OF_TIMES) else return null
            }
        }
        return out
    }

    /** Maps symbols the normalizer would turn into spaces to words/operators it keeps. */
    private fun premap(text: String, lang: Lang): String {
        val en = lang == Lang.EN
        val sb = StringBuilder(text.length + 16)
        for (ch in text) {
            when (ch) {
                '×' -> sb.append(" * ")
                '÷' -> sb.append(" / ")
                '−', '–', '—' -> sb.append(" - ")
                '^' -> sb.append(if (en) " to the power of " else " elevado a ")
                '√' -> sb.append(if (en) " square root of " else " raiz cuadrada de ")
                '²' -> sb.append(if (en) " squared " else " al cuadrado ")
                '³' -> sb.append(if (en) " cubed " else " al cubo ")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private val digitX = Regex("(?<=\\d)x(?=\\d)")

    /** Splits on spaces and around `+ * / % -`; a `-` between two letters is a hyphen ("twenty-five"). */
    private fun splitWords(normalized: String): List<String> {
        val out = ArrayList<String>()
        for (piece in digitX.replace(normalized, " x ").split(' ')) {
            if (piece.isEmpty()) continue
            val buf = StringBuilder()
            fun flush() {
                if (buf.isNotEmpty()) {
                    val s = buf.toString()
                    val folded = if (s[0].isDigit()) s else Fold.key(s)
                    if (folded.isNotEmpty()) out.add(folded)
                    buf.setLength(0)
                }
            }
            for ((k, ch) in piece.withIndex()) {
                when (ch) {
                    '+', '*', '/', '%' -> {
                        flush()
                        out.add(ch.toString())
                    }
                    '-' -> {
                        val hyphen = k > 0 && k < piece.lastIndex && piece[k - 1].isLetter() && piece[k + 1].isLetter()
                        flush()
                        if (!hyphen) out.add("-")
                    }
                    else -> buf.append(ch)
                }
            }
            flush()
        }
        return out
    }

    private fun stripFrames(words: List<String>, lang: Lang): List<String> {
        var from = 0
        var to = words.size
        leading(lang).firstOrNull { f -> f.size <= to - from && words.subList(from, from + f.size) == f }?.let { from += it.size }
        trailing(lang).firstOrNull { f -> f.size <= to - from && words.subList(to - f.size, to) == f }?.let { to -= it.size }
        return words.subList(from, to)
    }

    private fun leading(lang: Lang): List<List<String>> = when (lang) {
        Lang.EN -> listOf("what is", "whats", "how much is", "how much are", "calculate", "what does", "compute")
        Lang.ES -> listOf("cuanto es", "cuanto son", "cuanto da", "cuanto seria", "calcula", "cuanto vale")
    }.map { it.split(' ') }.sortedByDescending { it.size }

    private fun trailing(lang: Lang): List<List<String>> = when (lang) {
        Lang.EN -> listOf("equals", "is equal to", "equal to", "equal")
        Lang.ES -> listOf("igual a", "es igual a", "igual")
    }.map { it.split(' ') }.sortedByDescending { it.size }

    private fun fillerArticles(lang: Lang): Set<String> = if (lang == Lang.EN) setOf("the") else setOf("el", "la")

    /** Word tokens that continue a number besides the table words: joiners, decimal words, fractions, "a/an". */
    private fun numberExtras(lang: Lang): Set<String> = when (lang) {
        Lang.EN -> setOf("and", "point", "a", "an") + NumberParser.fractionWords(lang)
        Lang.ES -> setOf("y", "coma", "punto") + NumberParser.fractionWords(lang)
    }

    private val phraseCache = HashMap<Lang, List<Pair<List<String>, Kind>>>()

    private fun phrases(lang: Lang): List<Pair<List<String>, Kind>> = synchronized(phraseCache) {
        phraseCache.getOrPut(lang) {
            val raw = when (lang) {
                Lang.EN -> listOf(
                    "plus" to Kind.PLUS, "+" to Kind.PLUS, "minus" to Kind.MINUS, "-" to Kind.MINUS,
                    "times" to Kind.TIMES, "multiplied by" to Kind.TIMES, "x" to Kind.TIMES, "*" to Kind.TIMES,
                    "divided by" to Kind.DIVIDE, "/" to Kind.DIVIDE,
                    "to the power of" to Kind.POW, "raised to the power of" to Kind.POW, "raised to" to Kind.POW,
                    "squared" to Kind.SQUARED, "cubed" to Kind.CUBED,
                    "square root of" to Kind.SQRT, "cube root of" to Kind.CBRT,
                    "percent" to Kind.PERCENT, "per cent" to Kind.PERCENT, "%" to Kind.PERCENT, "of" to Kind.OF,
                )
                Lang.ES -> listOf(
                    "mas" to Kind.PLUS, "+" to Kind.PLUS, "menos" to Kind.MINUS, "-" to Kind.MINUS,
                    "por" to Kind.TIMES, "multiplicado por" to Kind.TIMES, "x" to Kind.TIMES, "*" to Kind.TIMES,
                    "entre" to Kind.DIVIDE, "dividido entre" to Kind.DIVIDE, "dividido por" to Kind.DIVIDE, "/" to Kind.DIVIDE,
                    "elevado a" to Kind.POW, "elevado a la" to Kind.POW, "elevado a la potencia de" to Kind.POW,
                    "al cuadrado" to Kind.SQUARED, "al cubo" to Kind.CUBED,
                    "raiz cuadrada de" to Kind.SQRT, "raiz cubica de" to Kind.CBRT,
                    "por ciento" to Kind.PERCENT, "porciento" to Kind.PERCENT, "%" to Kind.PERCENT, "de" to Kind.OF,
                )
            }
            raw.map { (p, k) -> p.split(' ') to k }.sortedByDescending { it.first.size }
        }
    }

    // ---- parsing ------------------------------------------------------------------------------

    private class Parser(private val t: List<Tok>) {
        private var pos = 0

        private fun peek(): Kind? = t.getOrNull(pos)?.kind

        fun parseAll(): Double {
            val v = expr()
            if (pos != t.size) throw Fail()
            return v
        }

        private fun expr(): Double {
            var v = term()
            while (true) {
                val k = peek()
                if (k != Kind.PLUS && k != Kind.MINUS) return v
                pos++
                if (bareRightPercent()) throw Fail() // "80 plus 15%" is ambiguous, see the class KDoc
                val r = term()
                v = if (k == Kind.PLUS) v + r else v - r
            }
        }

        /** The operand at [pos] is a number followed by `%` that is not the left side of "% of". */
        private fun bareRightPercent(): Boolean =
            t.getOrNull(pos)?.kind == Kind.NUM && t.getOrNull(pos + 1)?.kind == Kind.PERCENT && t.getOrNull(pos + 2)?.kind != Kind.OF_TIMES

        private fun term(): Double {
            var v = unary()
            while (true) {
                val k = peek()
                if (k != Kind.TIMES && k != Kind.DIVIDE && k != Kind.OF_TIMES) return v
                pos++
                val r = unary()
                if (k == Kind.DIVIDE) {
                    if (r == 0.0) throw Fail()
                    v /= r
                } else {
                    v *= r
                }
            }
        }

        private fun unary(): Double {
            if (peek() == Kind.MINUS) {
                pos++
                return -unary()
            }
            return power()
        }

        private fun power(): Double {
            val base = postfix()
            if (peek() != Kind.POW) return base
            pos++
            val exponent = unary() // right-associative, and "2 to the power of minus 1" works
            return base.pow(exponent)
        }

        private fun postfix(): Double {
            var v = primary()
            while (true) {
                when (peek()) {
                    Kind.SQUARED -> v *= v
                    Kind.CUBED -> v = v * v * v
                    Kind.PERCENT -> v /= 100.0
                    else -> return v
                }
                pos++
            }
        }

        private fun primary(): Double {
            val tok = t.getOrNull(pos) ?: throw Fail()
            pos++
            return when (tok.kind) {
                Kind.NUM -> tok.value
                Kind.SQRT -> {
                    val x = unary()
                    if (x < 0) throw Fail()
                    sqrt(x)
                }
                Kind.CBRT -> cbrt(unary())
                else -> throw Fail()
            }
        }
    }
}
