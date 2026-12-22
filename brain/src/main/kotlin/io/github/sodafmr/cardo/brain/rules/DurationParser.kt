package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration

/**
 * Bilingual duration parsing. The WHOLE input must be a duration, otherwise null (zero and negative
 * durations are null too); nothing here throws.
 *
 * Forms: unit phrases ("5 minutes", "an hour and a half", "dos horas y cuarto", "media hora",
 * "1 hour 30 minutes", "1,5 horas"), compact ("1h30", "1h 30m", "90s", "1.5h") and clock ("1:30" is
 * h:mm, "1:30:15" is h:mm:ss). Units: hour/minute/second words per language plus the shared
 * `h hr hrs min mins sec secs seg`; `m` and `s` count only when attached to a number ("30m").
 * Each unit may appear once. Quantities go through [NumberParser], so "twenty five", "2,5" and
 * "half" work; "and a half"/"y medio" after a unit applies to that unit.
 */
object DurationParser {
    fun parse(text: String, lang: Lang): Duration? {
        val tokens = RuleText.tokens(text)
        if (tokens.isEmpty()) return null
        val duration = try {
            clock(tokens) ?: units(tokens, lang)
        } catch (_: ArithmeticException) {
            null
        }
        return duration?.takeIf { !it.isZero && !it.isNegative }
    }

    private enum class Unit(val nanos: Long) {
        HOUR(3_600_000_000_000L),
        MINUTE(60_000_000_000L),
        SECOND(1_000_000_000L),
    }

    private val sharedUnits = mapOf(
        "h" to Unit.HOUR, "hr" to Unit.HOUR, "hrs" to Unit.HOUR,
        "min" to Unit.MINUTE, "mins" to Unit.MINUTE,
        "sec" to Unit.SECOND, "secs" to Unit.SECOND, "seg" to Unit.SECOND, "segs" to Unit.SECOND,
    )
    private val enUnits = sharedUnits + mapOf(
        "hour" to Unit.HOUR, "hours" to Unit.HOUR,
        "minute" to Unit.MINUTE, "minutes" to Unit.MINUTE,
        "second" to Unit.SECOND, "seconds" to Unit.SECOND,
    )
    private val esUnits = sharedUnits + mapOf(
        "hora" to Unit.HOUR, "horas" to Unit.HOUR,
        "minuto" to Unit.MINUTE, "minutos" to Unit.MINUTE,
        "segundo" to Unit.SECOND, "segundos" to Unit.SECOND,
    )

    private val clockForm = Regex("(\\d{1,6}):(\\d{2})(?::(\\d{2}))?")
    private val hoursMinutes = Regex("(\\d{1,6})h(\\d{1,2})")
    private val compactForm = Regex(
        "(?:(\\d{1,9})(?:h|hr|hrs))?(?:(\\d{1,9})(?:min|mins|m))?(?:(\\d{1,9})(?:sec|secs|seg|s))?",
    )
    private val compactDecimal = Regex("(\\d+[.,]\\d+)(h|hr|hrs|min|mins|m|sec|secs|seg|s)")

    /** "1:30" (h:mm) and "1:30:15" (h:mm:ss) as the whole input. */
    private fun clock(tokens: List<String>): Duration? {
        val m = clockForm.matchEntire(tokens.singleOrNull() ?: return null) ?: return null
        val minutes = m.groupValues[2].toLong()
        val seconds = m.groups[3]?.value?.toLong() ?: 0L
        if (minutes >= 60 || seconds >= 60) return null
        return Duration.ofHours(m.groupValues[1].toLong()).plusMinutes(minutes).plusSeconds(seconds)
    }

    private fun units(tokens: List<String>, lang: Lang): Duration? {
        val unitWords = if (lang == Lang.EN) enUnits else esUnits
        val fractions = NumberParser.fractionWords(lang)
        val used = HashSet<Unit>()
        var total = Duration.ZERO
        var last: Unit? = null

        fun add(unit: Unit, quantity: BigDecimal): Boolean {
            if (quantity.signum() < 0 || !used.add(unit)) return false
            val nanos = quantity.multiply(BigDecimal(unit.nanos)).setScale(0, RoundingMode.HALF_UP).longValueExact()
            total = total.plusNanos(nanos)
            last = unit
            return true
        }

        var i = 0
        while (i < tokens.size) {
            val token = tokens[i]
            val lastUnit = last
            if (lastUnit != null) {
                val tail = NumberParser.exactTail(tokens.subList(i, tokens.size), lang)
                if (tail != null) {
                    return total.plusNanos(tail.multiply(BigDecimal(lastUnit.nanos)).setScale(0, RoundingMode.HALF_UP).longValueExact())
                }
                if (token == (if (lang == Lang.EN) "and" else "y")) {
                    i++
                    if (i >= tokens.size) return null
                    continue
                }
            }

            val compact = compact(token)
            if (compact != null) {
                if (!compact.all { (unit, quantity) -> add(unit, quantity) }) return null
                i++
                continue
            }

            val unitAt = (i until tokens.size).firstOrNull { tokens[it] in unitWords } ?: return null
            val unit = unitWords.getValue(tokens[unitAt])
            var phrase = tokens.subList(i, unitAt)
            if (phrase.size > 1 && phrase.last() in setOf("a", "an") && phrase[phrase.size - 2] in setOf("half", "of")) {
                phrase = phrase.dropLast(1) // "half an hour", "a quarter of an hour"
            }
            if (phrase.size > 1 && phrase.last() in setOf("of", "de") && phrase[phrase.size - 2] in fractions) {
                phrase = phrase.dropLast(1) // "quarter of ... hour", "cuarto de hora"
            }
            val quantity = when {
                phrase.isEmpty() ->
                    // bare unit: only "hora y media" / "hour and a half"
                    if (NumberParser.exactTail(tokens.subList(unitAt + 1, tokens.size), lang) != null) BigDecimal.ONE else return null
                lang == Lang.EN && (phrase == listOf("a") || phrase == listOf("an")) -> BigDecimal.ONE
                else -> NumberParser.cardinal(phrase, lang) ?: return null
            }
            if (!add(unit, quantity)) return null
            i = unitAt + 1
        }
        return if (last != null) total else null
    }

    /** "1h30", "1h30m15s", "90s", "30m", "1.5h" as one token; null when [token] is not compact. */
    private fun compact(token: String): List<Pair<Unit, BigDecimal>>? {
        hoursMinutes.matchEntire(token)?.let { m ->
            return listOf(Unit.HOUR to BigDecimal(m.groupValues[1]), Unit.MINUTE to BigDecimal(m.groupValues[2]))
        }
        compactDecimal.matchEntire(token)?.let { m ->
            val unit = (sharedUnits + mapOf("m" to Unit.MINUTE, "s" to Unit.SECOND))[m.groupValues[2]] ?: return null
            return listOf(unit to BigDecimal(m.groupValues[1].replace(',', '.')))
        }
        val m = compactForm.matchEntire(token) ?: return null
        val parts = listOf(Unit.HOUR, Unit.MINUTE, Unit.SECOND).mapIndexedNotNull { n, unit ->
            m.groups[n + 1]?.value?.let { unit to BigDecimal(it) }
        }
        return parts.ifEmpty { null }
    }
}
