package io.github.sodafmr.cardo.assistant

import io.github.sodafmr.cardo.brain.Lang
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StopWordsTest {
    private val sky = "The air scatters blue light more than red."
    private val cielo = "El aire dispersa más la luz azul."

    @Test
    fun `the word that ends an answer is heard over it`() {
        assertTrue(StopWords.endIn("Stop.", sky, Lang.EN))
        assertTrue(StopWords.endIn("the air scatters blue cardo stop", sky, Lang.EN))
        assertTrue(StopWords.endIn("the air be quiet light", sky, Lang.EN))
        assertTrue(StopWords.endIn("el aire dispersa ¡para!", cielo, Lang.ES))
        assertTrue(StopWords.endIn("Cállate ya", cielo, Lang.ES))
    }

    @Test
    fun `what Cardo says does not stop it`() {
        assertFalse(StopWords.endIn("the bus stop", "Wait at the bus stop.", Lang.EN))
        assertFalse(StopWords.endIn("sirve para", "Sirve para cocinar.", Lang.ES))
        // The recogniser cuts words in two now and then.
        assertFalse(StopWords.endIn("la grasa se para", "La grasa se separa.", Lang.ES))
        assertFalse(StopWords.endIn("stop it says the sign on the road", sky, Lang.EN))
        assertFalse(StopWords.endIn("", sky, Lang.EN))
    }

    @Test
    fun `there is always another word`() = assertTrue(StopWords.endIn("sirve para cocinar basta", "Sirve para cocinar.", Lang.ES))
}
