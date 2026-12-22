package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang

/** One `lang<TAB>input<TAB>expected` row of a rules TSV; `expected` is `null` when the parser must return null. */
internal data class Row(val lang: Lang, val input: String, val expected: String?)

internal object TsvRows {
    fun load(resource: String): List<Row> {
        val stream = checkNotNull(TsvRows::class.java.getResourceAsStream(resource)) { "$resource missing" }
        return stream.bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotEmpty() }
            .map { line ->
                val parts = line.split('\t')
                require(parts.size == 3) { "row needs 3 tab-separated columns: $line" }
                Row(Lang.valueOf(parts[0].uppercase()), parts[1], parts[2].takeUnless { it == "null" })
            }
    }
}
