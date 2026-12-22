package io.github.sodafmr.cardo.brain.match

import io.github.sodafmr.cardo.brain.text.Fold

enum class Relation { MOTHER, FATHER, PARTNER, SISTER, BROTHER, SON, DAUGHTER, GRANDMOTHER, GRANDFATHER, BOSS, FRIEND }

/**
 * Spoken family and social relations in English and Spanish ("my mom", "mi madre", "la jefa").
 *
 * [fromWords] works on the [Fold.key] form, so case and accents do not matter ("Mamá" is "mama").
 * Possessives and articles (my, mi, mis, our, nuestro, nuestra, la, el, the) are ignored. The relation is
 * returned only when what is left is entirely one relation word or phrase: "mi madre" is [Relation.MOTHER],
 * "llama a mi madre" and "Mama Africa Bar" are null.
 */
object Relations {
    private val ignored = setOf("my", "mi", "mis", "our", "nuestro", "nuestra", "la", "el", "the")

    private val words: Map<String, Relation> = buildMap {
        fun add(relation: Relation, vararg forms: String) = forms.forEach { put(Fold.key(it), relation) }
        add(Relation.MOTHER, "mom", "mum", "mommy", "mummy", "mother", "mama", "mamma", "mami", "mamita", "madre")
        add(Relation.FATHER, "dad", "daddy", "father", "papa", "papi", "papito", "padre", "pop", "pops")
        add(
            Relation.PARTNER, "wife", "husband", "partner", "spouse", "girlfriend", "boyfriend", "significant other",
            "esposa", "esposo", "marido", "mujer", "pareja", "novia", "novio",
        )
        add(Relation.SISTER, "sis", "sister", "sissy", "hermana", "hermanita")
        add(Relation.BROTHER, "bro", "brother", "hermano", "hermanito")
        add(Relation.SON, "son", "hijo")
        add(Relation.DAUGHTER, "daughter", "hija")
        add(
            Relation.GRANDMOTHER, "grandmother", "grandma", "granny", "grannie", "nana", "nan", "gran",
            "abuela", "abuelita", "yaya",
        )
        add(Relation.GRANDFATHER, "grandfather", "grandpa", "grandad", "granddad", "abuelo", "abuelito", "yayo")
        add(Relation.BOSS, "boss", "jefe", "jefa")
        add(Relation.FRIEND, "friend", "best friend", "amigo", "amiga", "mejor amigo", "mejor amiga")
    }

    fun fromWords(text: String): Relation? {
        val rest = Fold.key(text).split(' ').filter { it.isNotEmpty() && it !in ignored }
        if (rest.isEmpty()) return null
        return words[rest.joinToString(" ")]
    }
}
