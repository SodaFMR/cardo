package io.github.sodafmr.cardo.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class HeardWordsTest {
    @Test
    fun `the heard sentence starts with a capital letter`() {
        assertEquals("¿Qué hora es?", "¿qué hora es?".withCapital())
        assertEquals("What time is it?", "what time is it?".withCapital())
        assertEquals("10 minutos", "10 minutos".withCapital())
        assertEquals("¿?", "¿?".withCapital())
        assertEquals("", "".withCapital())
    }
}
