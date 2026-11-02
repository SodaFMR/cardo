package io.github.sodafmr.cardo.brain.text

import java.text.Normalizer
import java.util.Locale

/**
 * Canonical text form used by every parser and matcher in `:brain`.
 *
 * The ML track (P3) mirrors these rules exactly in Python, so keep them literal. Steps, in order:
 *  1. Rule 2 first (in code): `’` (U+2019), `‘` (U+2018) and `´` (U+00B4) become `'`. This runs
 *     before NFKC on purpose: NFKC rewrites `´` to space + U+0301, so afterwards it could no longer
 *     be recognised. `’` and `‘` are NFKC-stable, so for them the order is unobservable.
 *  2. NFKC, then lowercase with [Locale.ROOT] (`str.lower()`; "İ" becomes `i` + U+0307).
 *  3. Everything below is evaluated per code point on that NFKC-lowercased string.
 *     `: . ,` survive only when the code points immediately before and after are both Nd.
 *  4. Kept as-is: Unicode categories L* (letters), M* (Mn/Mc/Me: combining marks, which retain the
 *     accents NFKC leaves uncomposed), and Nd (decimal digits only; No such as Ethiopic U+1369 does
 *     NOT count), plus space and `% + * / ' -`.
 *  5. Every other code point becomes a space.
 *  6. Runs of spaces collapse to one; the result is trimmed.
 *
 * Python mirror: category via `unicodedata.category(c)` (`c[0] in "LM"` or `== "Nd"`).
 */
object TextNormalizer {
    fun normalize(text: String): String {
        // Rule 2 runs before NFKC in code: NFKC rewrites `´` (U+00B4) to space + U+0301, so after
        // NFKC it could no longer be recognised. `’` and `‘` are NFKC-stable, so the order is
        // otherwise unobservable.
        val folded = Normalizer.normalize(
            text.replace('’', '\'').replace('‘', '\'').replace('´', '\''),
            Normalizer.Form.NFKC,
        ).lowercase(Locale.ROOT)
        val cps = folded.codePoints().toArray()
        val out = StringBuilder(folded.length)
        for ((i, cp) in cps.withIndex()) {
            when {
                cp == ':'.code || cp == '.'.code || cp == ','.code -> {
                    val between = i > 0 && i < cps.lastIndex &&
                        isNd(cps[i - 1]) && isNd(cps[i + 1])
                    if (between) out.appendCodePoint(cp) else out.append(' ')
                }
                isLetterMarkOrNd(cp) -> out.appendCodePoint(cp)
                cp == '%'.code || cp == '+'.code || cp == '*'.code || cp == '/'.code ||
                    cp == '\''.code || cp == '-'.code -> out.appendCodePoint(cp)
                else -> out.append(' ')
            }
        }
        return collapseSpaces(out)
    }

    private fun isNd(cp: Int) = Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER.toInt()

    private fun isLetterMarkOrNd(cp: Int): Boolean = when (Character.getType(cp).toByte()) {
        Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER,
        Character.MODIFIER_LETTER, Character.OTHER_LETTER,
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK,
        Character.DECIMAL_DIGIT_NUMBER,
        -> true
        else -> false
    }

    internal fun collapseSpaces(s: CharSequence): String {
        val out = StringBuilder(s.length)
        for (ch in s) {
            if (ch == ' ') {
                if (out.isNotEmpty() && out.last() != ' ') out.append(ch)
            } else {
                out.append(ch)
            }
        }
        if (out.isNotEmpty() && out.last() == ' ') out.setLength(out.length - 1)
        return out.toString()
    }
}
