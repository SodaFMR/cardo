package io.github.sodafmr.cardo.brain.match

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class RelationsTest {
    private fun check(rel: Relation, vararg words: String) {
        for (w in words) assertEquals(rel, Relations.fromWords(w), w)
    }

    @Test
    fun mother() = check(
        Relation.MOTHER, "mom", "mum", "mommy", "mummy", "mother", "mama", "mamá", "mami", "madre",
        "mi madre", "my mom", "MY MUM", "mamá", "Mamá",
    )

    @Test
    fun father() = check(Relation.FATHER, "dad", "daddy", "father", "papa", "papá", "papi", "padre", "mi padre", "my dad", "el padre")

    @Test
    fun partner() = check(
        Relation.PARTNER, "wife", "husband", "partner", "girlfriend", "boyfriend", "esposa", "esposo", "marido",
        "mujer", "pareja", "novia", "novio", "my wife", "mi mujer", "mi pareja",
    )

    @Test
    fun siblingsAndChildren() {
        check(Relation.SISTER, "sis", "sister", "hermana", "mi hermana", "my sis")
        check(Relation.BROTHER, "bro", "brother", "hermano", "mi hermano", "my bro")
        check(Relation.SON, "son", "hijo", "mi hijo", "my son")
        check(Relation.DAUGHTER, "daughter", "hija", "mi hija", "my daughter")
    }

    @Test
    fun grandparents() {
        check(Relation.GRANDMOTHER, "abuela", "abuelita", "yaya", "grandma", "granny", "nana", "grandmother", "mi abuela", "my grandma")
        check(Relation.GRANDFATHER, "abuelo", "abuelito", "yayo", "grandpa", "grandfather", "mi abuelo", "my grandpa")
    }

    @Test
    fun bossAndFriend() {
        check(Relation.BOSS, "boss", "jefe", "jefa", "my boss", "el jefe", "la jefa", "the boss")
        check(Relation.FRIEND, "friend", "amigo", "amiga", "mi amigo", "my friend", "mi amiga")
    }

    @Test
    fun onlyAWholeRelationPhraseCounts() {
        assertNull(Relations.fromWords("llama a mi madre"))
        assertNull(Relations.fromWords("Mama Africa Bar"))
        assertNull(Relations.fromWords("my mom's work"))
        assertNull(Relations.fromWords("Ana"))
        assertNull(Relations.fromWords(""))
        assertNull(Relations.fromWords("mi"))
        assertNull(Relations.fromWords("my the"))
    }
}
