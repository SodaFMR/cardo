package io.github.sodafmr.cardo.brain.text

import java.text.Normalizer
import java.util.Locale

/**
 * Canonical text form used by every parser and matcher in `:brain`.
 *
 * The model training code mirrors these rules exactly in Python, so keep them literal. Steps, in order:
 *  1. Rule 2 first (in code): `’` (U+2019), `‘` (U+2018) and `´` (U+00B4) become `'`. This runs
 *     before NFKC on purpose: NFKC rewrites `´` to space + U+0301, so afterwards it could no longer
 *     be recognised. `’` and `‘` are NFKC-stable, so for them the order is unobservable.
 *  2. NFKC, then lowercase with [Locale.ROOT] (`str.lower()`; "İ" becomes `i` + U+0307).
 *  3. Everything below is evaluated per code point on that NFKC-lowercased string.
 *     `: . ,` survive only when the code points immediately before and after are both Nd.
 *  4. Kept as-is: Unicode categories L* (letters) and Nd (decimal digits only; No such as Ethiopic
 *     U+1369 does NOT count), plus space and `% + * / ' -`. A combining mark (M*: Mn/Mc/Me) is kept
 *     only when the code point immediately before it in the output built so far (after rule 5
 *     substitutions, before step 6) is a letter (L*) or a kept mark; so it keeps the accents NFKC
 *     leaves uncomposed ("İ" -> `i` + U+0307). Any other mark (after a digit, space, punctuation,
 *     a dropped symbol such as an emoji, or at the very start) becomes a space as in rule 5, e.g.
 *     the variation selector U+FE0F in "❤️".
 *  5. Every other code point becomes a space.
 *  6. Runs of spaces collapse to one; the result is trimmed.
 *
 * Python mirror: categories via `unicodedata.category(c)`: letter is `c[0] == "L"`, digit is
 * `== "Nd"`, mark is `c[0] == "M"` with the previous-output rule above (not `str.isalpha` or
 * `str.isdigit`).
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
        var afterLetterOrMark = false // previous output code point is L* or a kept M*
        for ((i, cp) in cps.withIndex()) {
            val isMark = isMark(cp)
            val keepMark = isMark && afterLetterOrMark
            val isLetter = Character.isLetter(cp)
            afterLetterOrMark = isLetter || keepMark
            when {
                isMark -> if (keepMark) out.appendCodePoint(cp) else out.append(' ')
                cp == ':'.code || cp == '.'.code || cp == ','.code -> {
                    val between = i > 0 && i < cps.lastIndex &&
                        isNd(cps[i - 1]) && isNd(cps[i + 1])
                    if (between) out.appendCodePoint(cp) else out.append(' ')
                }
                isLetter || isNd(cp) -> out.appendCodePoint(cp)
                cp == '%'.code || cp == '+'.code || cp == '*'.code || cp == '/'.code ||
                    cp == '\''.code || cp == '-'.code -> out.appendCodePoint(cp)
                else -> out.append(' ')
            }
        }
        return collapseSpaces(out)
    }

    private fun isNd(cp: Int) = Character.getType(cp) == Character.DECIMAL_DIGIT_NUMBER.toInt()

    private fun isMark(cp: Int): Boolean = when (Character.getType(cp).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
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
