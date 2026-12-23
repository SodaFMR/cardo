package io.github.sodafmr.cardo.brain.text

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SpanishAccentsTest {
    @Test
    fun `words and questions get their accents back`() {
        assertEquals("qué tiempo hará mañana en madrid", SpanishAccents.restore("que tiempo hara manana en madrid"))
        assertEquals("a qué hora es la próxima reunión", SpanishAccents.restore("a que hora es la proxima reunion"))
        assertEquals("recuérdame que llame a la niña", SpanishAccents.restore("recuerdame que llame a la nina"))
    }

    @Test
    fun `what already is right does not change`() {
        for (text in listOf("qué tiempo hará mañana", "dile que esta noche no voy", "pon el temporizador", "avión", "")) assertEquals(text, SpanishAccents.restore(text))
    }
}
