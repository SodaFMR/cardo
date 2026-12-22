package io.github.sodafmr.cardo.actions

import io.github.sodafmr.cardo.brain.text.Fold

/** Finds a text by the words the user remembers of it: "the milk" finds "Buy milk and eggs". */
internal object Words {
    private val EMPTY = setOf(
        "the", "a", "an", "my", "to", "of", "for", "with", "about", "on", "in", "at", "and", "that", "called",
        "el", "la", "los", "las", "un", "una", "mi", "mis", "de", "del", "a", "al", "para", "con", "sobre", "en", "y", "que", "lo",
    )

    /** The items of [among] whose text has every word of [query]; the ones that say exactly that, when there are any. */
    fun <T> find(query: String, among: List<T>, text: (T) -> String): List<T> {
        val key = Fold.key(query)
        val same = among.filter { Fold.key(text(it)) == key }
        if (same.isNotEmpty()) return same
        val wanted = tokens(key).filter { it !in EMPTY }.ifEmpty { tokens(key) }
        if (wanted.isEmpty()) return emptyList()
        return among.filter { item -> tokens(Fold.key(text(item))).let { words -> wanted.all { word -> words.any { alike(word, it) } } } }
    }

    private fun tokens(key: String) = key.split(' ').filter { it.isNotEmpty() }

    /** The same word, in singular or plural, or heard with one letter wrong when it is long enough for that. */
    private fun alike(a: String, b: String): Boolean {
        if (a == b) return true
        val (short, long) = if (a.length <= b.length) a to b else b to a
        if (short.length < 4 || long.length - short.length > 2) return false
        return long.startsWith(short) || oneLetterApart(short, long)
    }

    private fun oneLetterApart(short: String, long: String): Boolean {
        val start = short.commonPrefixWith(long).length
        val end = short.drop(start).commonSuffixWith(long.drop(start)).length
        return long.length - start - end <= 1
    }
}
