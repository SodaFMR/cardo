package io.github.sodafmr.cardo.brain.text

import java.text.Normalizer
import java.util.Locale

/**
 * Canonical text form used by every parser and matcher in `:brain`.
 *
 * The ML track (P3) mirrors these rules exactly in Python, so keep them literal:
 *  1. NFKC; lowercase with [Locale.ROOT].
 *  2. `’ ‘ ´` become `'` (applied before NFKC in code, see below).
 *  3. `: . ,` survive only when a digit is on both sides.
 *  4. Letters (any script, accents kept), digits, spaces and `% + * / ' -` are kept.
 *  5. Every other character becomes a space.
 *  6. Runs of whitespace collapse to one space; the result is trimmed.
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
                        Character.isDigit(cps[i - 1]) && Character.isDigit(cps[i + 1])
                    if (between) out.appendCodePoint(cp) else out.append(' ')
                }
                Character.isLetter(cp) || Character.isDigit(cp) -> out.appendCodePoint(cp)
                cp == '%'.code || cp == '+'.code || cp == '*'.code || cp == '/'.code ||
                    cp == '\''.code || cp == '-'.code -> out.appendCodePoint(cp)
                else -> out.append(' ')
            }
        }
        return collapseSpaces(out)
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
