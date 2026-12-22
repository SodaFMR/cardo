package io.github.sodafmr.cardo.brain.text

import io.github.sodafmr.cardo.brain.Lang
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class WakeWordTest {
    private fun assertNoWake(text: String, lang: Lang, bare: Boolean) {
        assertNull(WakeWord.end(text, lang, bare), "$lang bare=$bare '$text'")
        assertEquals(text, WakeWord.strip(text, lang, bare))
    }

    @Test
    fun `each language accepts only its own phrase`() {
        for ((lang, phrases) in mapOf(
            Lang.EN to listOf("hey cardo", "hei cardo", "hey kardo", "hey car do"),
            Lang.ES to listOf("oye cardo", "oie cardo", "oye kardo", "oye car do"),
        )) {
            val other = Lang.entries.first { it != lang }
            for (phrase in phrases) for (bare in listOf(false, true)) {
                assertEquals(phrase.length, WakeWord.end(phrase, lang, bare), phrase)
                assertEquals(phrase.length, WakeWord.end("$phrase uno dos", lang, bare), phrase)
                assertEquals("uno dos", WakeWord.strip("$phrase uno dos", lang, bare))
                assertNoWake(phrase, other, bare)
            }
        }
    }

    @Test
    fun `the bare word counts only when it is allowed`() {
        for (lang in Lang.entries) for (word in listOf("cardo", "kardo", "car do", "cardó")) {
            assertNoWake(word, lang, bare = false)
            assertNoWake("$word llama a ana", lang, bare = false)
            assertEquals("llama a ana", WakeWord.strip("$word llama a ana", lang, bare = true))
            assertEquals("", WakeWord.strip(word, lang, bare = true))
        }
    }

    @Test
    fun `ricardo and other lookalikes never pass, in any language or setting`() {
        val lookalikes = listOf("ricardo", "ricardó", "cardio", "cardos", "cardós", "cardo's", "cardó's", "cardo-x", "cardo2", "car dos", "leocardo")
        for (lang in Lang.entries) for (bare in listOf(false, true)) for (word in lookalikes) {
            for (text in listOf(word, "$word dice hola", "hey $word", "oye $word", "hey $word dice hola", "oye $word dice hola")) assertNoWake(text, lang, bare)
        }
    }

    @Test
    fun `the phrase must be complete and at the start`() {
        for (bare in listOf(false, true)) {
            for (text in listOf("", "hey", "llama a cardo", "please hey cardo", "hey hey cardo", "ok cardo", "heycardo")) assertNoWake(text, Lang.EN, bare)
            for (text in listOf("oye", "oye hola cardo", "por favor oye cardo")) assertNoWake(text, Lang.ES, bare)
        }
    }

    @Test
    fun `accents are ignored on every token and offsets point into the input`() {
        assertEquals("pon una alarma", WakeWord.strip("óye cardó pon una alarma", Lang.ES))
        assertEquals("hola", WakeWord.strip("hey cardò hola", Lang.EN))
        assertEquals("qué hora es", WakeWord.strip(TextNormalizer.normalize("¡Oye, Cardó! ¿Qué hora es?"), Lang.ES))
        // a decomposed accent takes one more character
        assertEquals("hola", WakeWord.strip("oye cardo\u0301 hola", Lang.ES))
    }

    @Test
    fun `only the first phrase and its separator are stripped`() {
        assertEquals("oye cardo llama a ana", WakeWord.strip("oye cardo oye cardo llama a ana", Lang.ES))
        assertEquals("hola", WakeWord.strip("oye cardo, hola", Lang.ES))
    }
}
