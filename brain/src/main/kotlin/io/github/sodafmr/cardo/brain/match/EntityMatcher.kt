package io.github.sodafmr.cardo.brain.match

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.text.Fold

/**
 * Something that can be matched: [item] with every name it answers to (a contact's full name and nickname, an app's
 * English and Spanish labels) and optional explicit [relations] ("Mamá" is [Relation.MOTHER]).
 */
data class Candidate<T>(val item: T, val names: List<String>, val relations: Set<Relation> = emptySet())

data class Scored<T>(val item: T, val score: Float)

/**
 * Fuzzy, phonetic and relationship-aware matching of a query spoken in [lang] against [candidates]
 * (contacts, apps, cities, dialog choice labels), whatever language their names are in.
 *
 * Everything runs on [Fold.key] forms. For each candidate the score is the maximum over all of its names, and
 * over each name taken as a whole and token by token (first name, surname), of:
 *  - 1.0: the query is a relation ([Relations.fromWords]) the candidate carries. A candidate carries its explicit
 *    relations plus, implicitly, the relation of any name that is, taken whole, a relation word ("Mamá", "Mom",
 *    but not "Mama Africa Bar").
 *  - 1.0: the query equals a whole name.
 *  - 0.92: every token of the query is a token of the name ("Ana" in "Ana López"; "perez jose" in "José Pérez").
 *  - 0.85: equal [Phonetic.key] of query and name or one of its tokens, ignoring spaces, and that same
 *    pair is at least 0.6 similar by edit distance (so colliding short codes such as "bill"/"Paul" do not count).
 *  - otherwise normalized Levenshtein similarity (1 - distance / longer length) times 0.9.
 *
 * [match] keeps scores of at least 0.6, sorts them best first (ties keep candidate input order) and returns at most
 * 5 (or [limit]). A blank query gives an empty list; it never throws.
 */
class EntityMatcher<T>(candidates: List<Candidate<T>>, private val lang: Lang) {
    private class Name(val key: String, lang: Lang) {
        val tokens: List<String> = key.split(' ')
        val phonetic: String by lazy { Phonetic.key(key, lang) }
        val tokenPhonetic: List<String> by lazy { tokens.map { Phonetic.key(it, lang) } }
    }

    private class Prepared<T>(val item: T, val names: List<Name>, val relations: Set<Relation>)

    private val prepared: List<Prepared<T>> = candidates.map { c ->
        val keys = c.names.map { Fold.key(it) }.filter { it.isNotEmpty() }
        val implicit = c.names.mapNotNull { Relations.fromWords(it) }
        Prepared(c.item, keys.map { Name(it, lang) }, c.relations + implicit)
    }

    fun match(query: String, limit: Int = MAX_RESULTS): List<Scored<T>> {
        val key = Fold.key(query)
        if (key.isEmpty() || prepared.isEmpty()) return emptyList()
        val q = Query(key, Relations.fromWords(query), Phonetic.key(key, lang))
        return prepared
            .map { Scored(it.item, score(q, it)) }
            .filter { it.score >= MIN_SCORE - EPSILON }
            .sortedByDescending { it.score } // stable: ties keep input order
            .take(limit)
    }

    private class Query(val key: String, val relation: Relation?, val phonetic: String) {
        val tokens: Set<String> = key.split(' ').toSet()
    }

    private fun score(q: Query, c: Prepared<T>): Float {
        if (q.relation != null && q.relation in c.relations) return EXACT
        var best = 0.0
        for (name in c.names) {
            best = maxOf(best, scoreName(q, name))
            if (best >= EXACT) break
        }
        return best.toFloat()
    }

    private fun scoreName(q: Query, name: Name): Double {
        if (q.key == name.key) return EXACT.toDouble()
        var best = 0.0
        if (name.tokens.containsAll(q.tokens)) best = TOKEN_SUBSET.toDouble()
        if (q.phonetic.isNotEmpty()) {
            // A matching sound only counts when the same pair is also spelled alike: short codes collide
            // (Double Metaphone gives "bill" and "Paul" both PL), and 0.85 is high enough for a caller to act on.
            val sameSound = (name.phonetic == q.phonetic && editSimilarity(q.key, name.key) >= MIN_SPELLING_FOR_PHONETIC) ||
                name.tokens.indices.any { i ->
                    name.tokenPhonetic[i] == q.phonetic && editSimilarity(q.key, name.tokens[i]) >= MIN_SPELLING_FOR_PHONETIC
                }
            if (sameSound) best = maxOf(best, PHONETIC.toDouble())
        }
        if (best >= PHONETIC) return best
        var sim = editSimilarity(q.key, name.key)
        for (t in name.tokens) sim = maxOf(sim, editSimilarity(q.key, t))
        return maxOf(best, sim * EDIT_WEIGHT)
    }

    private companion object {
        const val EXACT = 1.0f
        const val TOKEN_SUBSET = 0.92f
        const val PHONETIC = 0.85f
        const val EDIT_WEIGHT = 0.9
        const val MIN_SCORE = 0.6
        const val EPSILON = 1e-9
        const val MAX_RESULTS = 5
        const val MIN_SPELLING_FOR_PHONETIC = 0.6
    }
}

/** Normalized Levenshtein similarity: 1 - distance / longer length (0 when both are empty). */
internal fun editSimilarity(a: String, b: String): Double {
    val longer = maxOf(a.length, b.length)
    return if (longer == 0) 0.0 else 1.0 - levenshtein(a, b).toDouble() / longer
}

private fun levenshtein(a: String, b: String): Int {
    var prev = IntArray(b.length + 1) { it }
    var cur = IntArray(b.length + 1)
    for (i in 1..a.length) {
        cur[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
        }
        val t = prev; prev = cur; cur = t
    }
    return prev[b.length]
}
