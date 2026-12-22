package io.github.sodafmr.cardo.brain.match

import io.github.sodafmr.cardo.brain.Lang
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

class PhoneticTest {
    private fun es(s: String) = Phonetic.key(s, Lang.ES)
    private fun en(s: String) = Phonetic.key(s, Lang.EN)

    @Test
    fun valenciaAndBalensiaShareASpanishKey() {
        assertEquals(es("Valencia"), es("Balensia"))
    }

    @Test
    fun spanishSoundAlikes() {
        assertEquals(es("Gerardo"), es("Jerardo")) // g(e,i) = j
        assertEquals(es("Zapata"), es("Sapata")) // z = s
        assertEquals(es("Cecilia"), es("Sesilia")) // c(e,i) = s
        assertEquals(es("Carlos"), es("Karlos")) // c(a,o,u) = k
        assertEquals(es("Quique"), es("Kike")) // qu = k
        assertEquals(es("Hugo"), es("Ugo")) // silent h
        assertEquals(es("Guerra"), es("Guera")) // rr = r
        assertNotEquals(es("Guerra"), es("Gerra")) // gu(e) is a hard g, not j
        assertEquals(es("Guillermo"), es("Guiyermo")) // gu(i) = g, ll = y
        assertEquals(es("Pollo"), es("Poyo")) // ll = y
        assertEquals(es("Muñoz"), es("Munos")) // ñ = n, z = s
        assertEquals(es("Mónica"), es("Monika"))
    }

    @Test
    fun spanishKeepsVowelsAndTreatsFinalYAsI() {
        assertNotEquals(es("Mari"), es("Mara"))
        assertEquals(es("Rey"), es("Rei"))
        assertEquals(es("Ney"), es("Neí"))
        assertNotEquals(es("Rey"), es("Re"))
    }

    @Test
    fun spanishKeyIgnoresCaseAccentsAndSpaces() {
        assertEquals(es("José"), es("jose"))
        assertEquals(es("Nueva York"), es("nuebayork"))
        assertEquals("", es(""))
        assertEquals("", es("!!!"))
    }

    @Test
    fun englishUsesDoubleMetaphonePrimaryCode() {
        assertEquals(en("Spotify"), en("spotifai"))
        assertEquals(en("Smith"), en("Smyth"))
        assertEquals(en("Catherine"), en("Katherine"))
        assertNotEquals(en("Tokyo"), en("Madrid"))
        assertEquals("", en(""))
    }
}
