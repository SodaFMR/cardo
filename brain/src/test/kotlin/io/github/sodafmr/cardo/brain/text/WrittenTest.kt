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
            "Cancela los trenporizadores" to "Cancela los temporizadores",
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
    fun `a timer, an alarm or a reminder is set also when its first word was not heard well`() {
        for ((heard, meant) in listOf(
            "That a timer for ten minutes." to "Set a timer for ten minutes.",
            "It's set a timer for an hour." to "Set a timer for an hour.",
            "is that a timer for ten minutes?" to "Set a timer for ten minutes?",
            "Had an alarm for seven thirty" to "Set an alarm for seven thirty",
            "Set her reminder to call the dentist" to "Set a reminder to call the dentist",
            "Fue un temporizador de diez minutos." to "Pon un temporizador de diez minutos.",
            "con un alarma a las siete" to "Pon una alarma a las siete",
        )) assertEquals(meant, Written.mendCommand(heard))
        for (text in listOf("Set a timer for ten minutes", "Did I set an alarm for seven?", "Cancel that alarm", "What's that timer for?", "It's time for dinner", "Quita una alarma de mañana", "Set the timer for five minutes", "Pon una alarma a las siete")) {
            assertEquals(text, Written.mendCommand(text))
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
