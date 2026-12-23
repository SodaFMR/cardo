package io.github.sodafmr.cardo.voice.engine

import java.text.Normalizer

/** Writes in words what the Spanish voice reads wrong: Roman numerals, acronyms and the letters of other languages. */
internal object SpanishReading {
    private const val ROMAN = "(?:X{1,3}(?:IX|IV|V?I{0,3})|IX|IV|VI{0,3}|I{1,3})"
    private val CENTURIES = Regex("\\b[Ss]iglos? $ROMAN(?:(?:,| y| o| al?) $ROMAN)*\\b")
    private val NUMERAL = Regex("\\b$ROMAN\\b")
    private val WAR = Regex("\\b(I{1,3}) (?=Guerra|República)")

    /** Kings, queens and popes. Not a lonely X, which is the name of a phone. */
    private val MONARCH = Regex("\\b(\\p{Lu}\\p{Ll}+) (?!X\\b)($ROMAN)(?![\\p{L}\\p{N}'’])")

    /** Consonants only, because "NASA" is read as a word. */
    private val ACRONYM = Regex("(?<![\\p{L}\\p{N}])[B-DF-HJ-NP-TV-XZ]{2,5}(?!\\p{L})")

    private val ORDINALS = "primero segundo tercero cuarto quinto sexto séptimo octavo noveno décimo".split(' ')
    private val LETTERS = mapOf(
        'B' to "be", 'C' to "ce", 'D' to "de", 'F' to "efe", 'G' to "ge", 'H' to "hache", 'J' to "jota", 'K' to "ka", 'L' to "ele", 'M' to "eme", 'N' to "ene",
        'P' to "pe", 'Q' to "cu", 'R' to "erre", 'S' to "ese", 'T' to "te", 'V' to "uve", 'W' to "uve doble", 'X' to "equis", 'Z' to "zeta",
    )
    private val FOREIGN = mapOf('ł' to "l", 'Ł' to "L", 'ø' to "o", 'Ø' to "O", 'đ' to "d", 'Đ' to "D", 'ß' to "ss", 'æ' to "e", 'œ' to "e")
    private val FEMININE = setOf("Isabel", "Beatriz")
    private val words = NumberWords(spanish = true)

    fun of(text: String): String {
        var s = CENTURIES.replace(letters(text)) { found -> NUMERAL.replace(found.value) { words.cardinal(value(it.value)) } }
        s = WAR.replace(s) { ordinal(value(it.groupValues[1]), feminine = true) + " " }
        s = MONARCH.replace(s) {
            val (name, numeral) = it.destructured
            val n = value(numeral)
            "$name " + if (n > ORDINALS.size) words.cardinal(n) else ordinal(n, name.endsWith("a") || name in FEMININE)
        }
        val written = s
        return ACRONYM.replace(s) { found ->
            found.value.map(LETTERS::getValue).joinToString(" ") + if (written.getOrNull(found.range.last + 1)?.isDigit() == true) " " else ""
        }
    }

    private fun ordinal(n: Long, feminine: Boolean) = ORDINALS[n.toInt() - 1].let { if (feminine) it.dropLast(1) + "a" else it }

    private fun value(roman: String): Long {
        val n = roman.map { when (it) { 'X' -> 10L; 'V' -> 5L; else -> 1L } }
        return n.indices.sumOf { if (it < n.lastIndex && n[it] < n[it + 1]) -n[it] else n[it] }
    }

    /** "Dvořák" is "Dvorák" and "València" is "Valéncia": only the accents of Spanish stay. */
    private fun letters(text: String): String {
        if (text.all { it < '\u0080' || it in "áéíóúüñÁÉÍÓÚÜÑ¿¡" }) return text
        val apart = Normalizer.normalize(text, Normalizer.Form.NFD).replace('\u0300', '\u0301')
        val kept = buildString {
            for (c in apart) {
                val last = lastOrNull()?.lowercaseChar() ?: ' '
                when (c) {
                    '\u0301' -> if (last in "aeiou") append(c)
                    '\u0303' -> if (last == 'n') append(c)
                    '\u0308' -> if (last == 'u') append(c)
                    '\u0327' -> if (last == 'c') { deleteCharAt(lastIndex); append('s') }
                    else -> if (c.category != CharCategory.NON_SPACING_MARK) append(FOREIGN[c] ?: c.toString())
                }
            }
        }
        return Normalizer.normalize(kept, Normalizer.Form.NFC)
    }
}
