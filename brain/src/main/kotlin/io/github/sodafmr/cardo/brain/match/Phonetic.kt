package io.github.sodafmr.cardo.brain.match

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.text.Fold
import org.apache.commons.codec.language.DoubleMetaphone

/**
 * Sound-alike keys for names, so a mis-transcribed "spotifai" can still find "Spotify" and
 * "balensia" can still find "Valencia".
 *
 * [key] works on the [Fold.key] form of the text (lower case, no accents, `ñ` is `n`, no `'` or `-`),
 * encodes each space-separated word on its own, and concatenates the results without separators, so
 * "Nueva York" and "nuebayork" share a key. Text with no letters or digits gives `""`.
 *
 * English ([Lang.EN]): the primary code of Apache commons-codec [DoubleMetaphone], up to 6 characters per word.
 *
 * Spanish ([Lang.ES]): our own key; vowels are kept (so "Mari" and "Mara" differ). Letters are rewritten
 * left to right as follows, then a doubled consonant in the output collapses to one (`rr` gives `r`, `nn` gives `n`):
 *  - `b`, `v` give `b`; `w` gives `u`
 *  - `c` before `e`/`i`, `z`, `s` give `s`; any other `c`, plus `k`, `q` and `qu`, give `k`
 *  - `ch` gives `c` (a code of its own; no other rule produces `c`)
 *  - `g` before `e`/`i`, and `j`, give `j`; `gu` before `e`/`i` gives `g` (the `u` is silent); other `g` stays `g`
 *  - `ll` gives `y`; `y` before a vowel is the consonant `y`; a final `y` (or one before a consonant)
 *    is the vowel `i`, so "Rey" and "Rei" agree
 *  - `h` is silent and dropped; `x` gives `ks`
 *  - everything else (vowels, `d f l m n p r t`, digits) is kept as is
 */
object Phonetic {
    private const val MAX_CODE_LENGTH = 6

    fun key(s: String, lang: Lang): String {
        val tokens = Fold.key(s).split(' ').filter { it.isNotEmpty() }
        return tokens.joinToString("") { token ->
            when (lang) {
                Lang.EN -> english(token)
                Lang.ES -> spanish(token)
            }
        }
    }

    private fun english(token: String): String {
        // A fresh encoder per call: its max-length setting is mutable state, so it is not shared.
        val encoder = DoubleMetaphone().apply { maxCodeLen = MAX_CODE_LENGTH }
        return try {
            encoder.doubleMetaphone(token).orEmpty()
        } catch (_: RuntimeException) {
            ""
        }
    }

    private fun isVowel(c: Char) = c in "aeiou"

    private fun spanish(token: String): String {
        val out = StringBuilder(token.length)
        fun emit(code: String) {
            for (c in code) {
                if (!isVowel(c) && out.isNotEmpty() && out.last() == c) continue
                out.append(c)
            }
        }
        var i = 0
        while (i < token.length) {
            val c = token[i]
            val next = token.getOrNull(i + 1)
            when {
                c == 'c' && next == 'h' -> { emit("c"); i++ }
                c == 'c' -> emit(if (next == 'e' || next == 'i') "s" else "k")
                c == 'q' -> { emit("k"); if (next == 'u') i++ }
                c == 'g' && next == 'u' && token.getOrNull(i + 2).let { it == 'e' || it == 'i' } -> { emit("g"); i++ }
                c == 'g' -> emit(if (next == 'e' || next == 'i') "j" else "g")
                c == 'l' && next == 'l' -> { emit("y"); i++ }
                c == 'y' -> emit(if (next != null && isVowel(next)) "y" else "i")
                c == 'b' || c == 'v' -> emit("b")
                c == 'w' -> emit("u")
                c == 'z' || c == 's' -> emit("s")
                c == 'k' -> emit("k")
                c == 'j' -> emit("j")
                c == 'x' -> emit("ks")
                c == 'h' -> Unit
                c.isLetterOrDigit() -> emit(c.toString())
            }
            i++
        }
        return out.toString()
    }
}
