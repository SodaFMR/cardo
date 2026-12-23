package io.github.sodafmr.cardo.brain.text

import io.github.sodafmr.cardo.brain.Lang
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WrittenTest {
    @Test
    fun `a command word with one letter wrong is put right`() {
        for ((heard, meant) in listOf(
            "Pon un tremporizador de diez minutos." to "Pon un temporizador de diez minutos.",
            "temporisador de 5 minutos" to "temporizador de 5 minutos",
            "Temporizdor de 5 minutos" to "Temporizador de 5 minutos",
            "para el cronmetro" to "para el cronómetro",
            "start the stopwach" to "start the stopwatch",
        )) assertEquals(meant, Written.mend(heard))
    }

    @Test
    fun `other words stay as they are`() {
        for (text in listOf("cronometra cinco minutos", "Pon el cronometro", "two calculators", "acuérdame a las seis", "contemporizador", "what's the remainder of 7 by 2", "")) {
            assertEquals(text, Written.mend(text))
        }
    }

    @Test
    fun `the screen shows a whole sentence`() {
        assertEquals("¿Qué hora es?", Written.heard("¿qué hora es?", Lang.ES))
        assertEquals("¿Quién fue Marie Curie?", Written.heard("Quién fue Marie Curie?", Lang.ES))
        assertEquals("Hola, ¿qué hora es?", Written.heard("hola, ¿qué hora es?", Lang.ES))
        assertEquals("What time is it?", Written.heard("what time is it?", Lang.EN))
        assertEquals("¿?", Written.heard("?", Lang.ES))
        assertEquals("", Written.heard("", Lang.ES))
    }
}
