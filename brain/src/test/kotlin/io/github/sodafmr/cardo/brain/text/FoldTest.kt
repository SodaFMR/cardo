package io.github.sodafmr.cardo.brain.text

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FoldTest {
    @Test
    fun stripsDiacriticsAndKeepsNAsN() {
        assertEquals("mama", Fold.key("Mamá"))
        assertEquals("mama", Fold.key("MAMÁ!!"))
        assertEquals("jose", Fold.key("José"))
        assertEquals(Fold.key("Jose"), Fold.key("José"))
        assertEquals("nandu", Fold.key("Ñandú"))
        assertEquals("que hora es", Fold.key("¿Qué hora es?"))
    }

    @Test
    fun foldsUncomposedMarksFromLowercasedDottedI() {
        assertEquals("istanbul", Fold.key("İstanbul"))
    }

    @Test
    fun removesApostrophesAndHyphens() {
        assertEquals("obrien", Fold.key("O'Brien"))
        assertEquals("obrien", Fold.key("O’Brien"))
        assertEquals("jeanluc", Fold.key("Jean-Luc"))
    }

    @Test
    fun keepsOtherNormalizationBehaviour() {
        assertEquals("1,5 kilos", Fold.key("1,5 kilos"))
        assertEquals("7:30", Fold.key("７：３０"))
        assertEquals("a b", Fold.key("a - b"))
        assertEquals("", Fold.key(" ' - "))
    }

    @Test
    fun isIdempotent() {
        for (s in listOf("Mamá", "O'Brien", "Zoë", "Café", "¿Qué?")) {
            assertEquals(Fold.key(s), Fold.key(Fold.key(s)))
        }
    }
}
