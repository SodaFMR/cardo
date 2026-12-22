package io.github.sodafmr.cardo.voice.engine

import java.text.Normalizer

/**
 * Spanish text to the phonemes that the voice learned, with the pronunciation of Spain. The rules live in
 * `ml/voice/cardo_voice/spanish_phonemes.py` too, and `phonemes_es.tsv` checks that both give the same.
 */
internal object SpanishPhonemes {
    /** One sound of a word. [marked] when it is a vowel with an accent mark. */
    private class Sound(val name: String, val marked: Boolean = false)

    fun of(text: String): String {
        val pieces = PIECES.findAll(Normalizer.normalize(text.lowercase(), Normalizer.Form.NFC)).map { it.value }.toList()
        val out = StringBuilder()
        var last = ""
        var pause = true
        pieces.forEachIndexed { k, piece ->
            if (piece[0] !in LETTERS) {
                val marks = piece.filter { it in ".,;:!?¿¡" }
                val closing = marks.trimEnd('¿', '¡')
                out.append(closing).append(' ').append(marks.substring(closing.length))
                pause = pause || closing.isNotEmpty()
                return@forEachIndexed
            }
            val ends = k + 2 >= pieces.size || pieces[k + 1].any { it in ".,;:!?" }
            val said = SPECIAL[piece] ?: if (piece.length > 1 && piece.none { it in "aeiouáéíóúüy" }) {
                spell(piece)
            } else {
                val stress = if (ends) "ˈ" else if (piece in LIGHT) "" else if (piece in HALF) "ˌ" else "ˈ"
                word(piece, stress, pause, last, if (ends) "" else sounds(pieces[k + 2]).firstOrNull()?.name.orEmpty())
            }
            out.append(said)
            if (said.isNotEmpty()) {
                last = sounds(piece).lastOrNull()?.name.orEmpty()
                pause = false
            }
        }
        return out.trim().toString()
    }

    /** Abbreviations without vowels, letter by letter. */
    private fun spell(piece: String) = piece.mapIndexedNotNull { i, c ->
        NAMES[c]?.let { word(it, if (i == piece.lastIndex) "ˈ" else "ˌ", false, "e", "") }
    }.joinToString("")

    private fun sounds(word: String): List<Sound> {
        val out = ArrayList<Sound>()
        var i = 0
        while (i < word.length) {
            val c = word[i]
            val next = word.getOrNull(i + 1)
            val front = next != null && next in "eiéí"
            var length = 1
            fun add(name: String, letters: Int = 1) {
                out += Sound(name)
                length = letters
            }
            when {
                c in ACCENTS -> out += Sound(ACCENTS.getValue(c), true)
                c in "aeiou" -> add(c.toString())
                c == 'ü' -> add("U")
                c == 'y' -> add(if (next != null && next in "aeiouáéíóú") "ʝ" else "i")
                c == 'c' -> if (next == 'h') add("tʃ", 2) else add(if (front) "θ" else "k")
                c == 'q' -> add("k", if (next == 'u') 2 else 1)
                c == 'g' -> if (front) add("x") else add("g", if (next == 'u' && word.getOrElse(i + 2) { ' ' } in "eiéí") 2 else 1)
                c == 'l' && next == 'l' -> add("ʎ", 2)
                c == 'r' -> add(if (next == 'r' || i == 0 || word[i - 1] in "nls") "r" else "ɾ", if (next == 'r') 2 else 1)
                c == 'x' -> {
                    if (i > 0) add("k")
                    add("s")
                }
                c == 'z' && next == 'z' -> {
                    add("t")
                    add("s", 2)
                }
                c == 's' && next == 'h' && !word.startsWith("des") -> add("ʃ", 2)
                c == 'p' && next == 's' && i == 0 -> Unit
                else -> SOUNDS[c]?.let { add(it) }
            }
            i += length
        }
        return out
    }

    /** The main vowel of each syllable. A weak vowel without an accent mark next to another vowel is not one. */
    private fun nuclei(s: List<Sound>): List<Int> {
        val out = ArrayList<Int>()
        for ((i, sound) in s.withIndex()) {
            if (sound.name !in VOWELS) continue
            val before = s.getOrNull(i - 1)
            val after = s.getOrNull(i + 1)
            if (sound.name in WEAK && !sound.marked) {
                if (before != null && before.name in STRONG) continue // aire
                if (after != null && after.name in VOWELS && after.name != "U" && out.lastOrNull() != i - 1) continue // tiene, ciudad
                if (before != null && before.name in WEAK && before.marked) continue
            }
            out += i
        }
        return out
    }

    /** Index in [nuclei] of the stressed syllable. */
    private fun stressed(word: String, s: List<Sound>, nuclei: List<Int>): Int {
        val marked = nuclei.indexOfFirst { s[it].marked }
        return if (marked >= 0) marked else if (nuclei.size > 1 && word.last() in "aeiouns") nuclei.size - 2 else nuclei.size - 1
    }

    /** [last] is the sound before the word, [following] the one after it, and [pause] says that there is silence before it. */
    private fun word(word: String, stress: String, pause: Boolean, last: String, following: String): String {
        val s = sounds(word)
        val nuclei = nuclei(s)
        val marks = HashMap<Int, String>()
        if (nuclei.isNotEmpty() && stress.isNotEmpty()) {
            val main = stressed(word, s, nuclei)
            if (word.endsWith("mente") && nuclei.size > 3) {
                val root = word.dropLast(5)
                val sounds = sounds(root)
                val vowels = nuclei(sounds)
                marks[nuclei[nuclei.size - 2]] = "ˈ"
                marks[vowels[stressed(root, sounds, vowels)]] = "ˈ"
            } else {
                for (k in 0 until main - 1 step 2) marks[nuclei[k]] = "ˌ"
                marks[nuclei[main]] = stress
            }
        }
        val out = StringBuilder()
        for ((i, sound) in s.withIndex()) {
            val c = sound.name
            val before = if (i > 0) s[i - 1].name else last
            val inside = i < s.lastIndex
            val after = if (inside) s[i + 1].name else following
            val silent = pause && i == 0
            out.append(marks[i].orEmpty()).append(
                when {
                    c == "b" -> if (silent || before == "n" || before == "m") "b" else "β"
                    c == "d" -> if (silent || before == "n" || !inside && before in PLAIN) "d" else "ð"
                    c == "g" -> if (silent || before == "n" || after == "n") "ɡ" else "ɣ"
                    c == "n" -> if (after == "b" || after == "p") "m" else if (after == "g" || after == "x") "ŋ" else "n"
                    c == "U" && i in nuclei -> "u"
                    c in WEAK && i !in nuclei -> when {
                        i == 0 || before !in STRONG -> if (c == "i") "j" else "w"
                        s[i - 1].marked -> c
                        else -> if (c == "i") "ɪ" else "ʊ"
                    }
                    c == "e" && marks[i] == "ˈ" && !sound.marked && after == "n" && i + 2 < s.size && s[i + 2].name !in VOWELS -> "ɛ"
                    else -> c
                },
            )
        }
        return out.toString()
    }

    private const val LETTERS = "abcdefghijklmnopqrstuvwxyzñçáéíóúü"
    private val PIECES = Regex("[$LETTERS]+|[^$LETTERS]+")
    private val ACCENTS = mapOf('á' to "a", 'é' to "e", 'í' to "i", 'ó' to "o", 'ú' to "u")
    private val STRONG = setOf("a", "e", "o")
    private val WEAK = setOf("i", "u", "U")
    private val VOWELS = STRONG + WEAK
    private val PLAIN = VOWELS - "U"

    /** Said without stress, or with little, unless they end a phrase. */
    private val LIGHT = "a al con de del e el en la las le les lo los me mi mis nos o os por que se si su sus te tu tus u y".split(' ').toSet()
    private val HALF = "como cuando desde donde entre hacia hasta para pero porque sobre".split(' ').toSet()

    /** Names with a pronunciation of their own. */
    private val SPECIAL = mapOf(
        "whatsapp" to "wˈatsap", "youtube" to "ʝutˈuβ", "google" to "ɡˈuɣel", "bluetooth" to "blutˈuθ", "spotify" to "ˈespotˌifaɪ",
        "wifi" to "wˈifi", "gmail" to "ʝˈimeɪl", "email" to "ˈimeɪl", "maps" to "mˈaps", "méxico" to "mˈexiko", "texas" to "tˈexas",
        "ok" to "okˈeɪ", "chrome" to "kɾˈom", "telegram" to "tˈeleɣɾam", "instagram" to "ˈinstaɣɾam", "podcast" to "pˈoðkast",
        "podcasts" to "pˈoðkasts", "jazz" to "ʝˈas", "usb" to "ˌuˌeseβˈe", "dni" to "dˌeˌeneˈi",
    )
    private val NAMES = mapOf(
        'b' to "be", 'c' to "ce", 'd' to "de", 'f' to "efe", 'g' to "ge", 'h' to "hache", 'j' to "jota", 'k' to "ka", 'l' to "ele",
        'm' to "eme", 'n' to "ene", 'p' to "pe", 'q' to "cu", 'r' to "erre", 's' to "ese", 't' to "te", 'v' to "uve", 'w' to "uvedoble",
        'x' to "equis", 'z' to "ceta",
    )
    private val SOUNDS = mapOf(
        'b' to "b", 'v' to "b", 'd' to "d", 'f' to "f", 'j' to "x", 'k' to "k", 'l' to "l", 'm' to "m", 'n' to "n", 'ñ' to "ɲ",
        'p' to "p", 's' to "s", 't' to "t", 'w' to "w", 'z' to "θ", 'ç' to "s",
    )
}
