package io.github.sodafmr.cardo.brain.text

import io.github.sodafmr.cardo.brain.Lang
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EmojiTest {
    @Test
    fun `an emoji asked for by name goes into the message`() {
        assertEquals("happy birthday 🎂", Emoji.insert("happy birthday cake emoji", Lang.EN))
        assertEquals("look 🎂", Emoji.insert("look a birthday cake emoji", Lang.EN))
        assertEquals("i love you ❤️", Emoji.insert("i love you heart emoji", Lang.EN))
        assertEquals("good one 😂", Emoji.insert("good one crying laughing face emoji", Lang.EN))
        assertEquals("te quiero ❤️", Emoji.insert("te quiero emoji de corazón", Lang.ES))
        assertEquals("vale 👍", Emoji.insert("vale emoji del pulgar arriba", Lang.ES))
        assertEquals("gracias 😘", Emoji.insert("gracias emoji beso", Lang.ES))
    }

    @Test
    fun `other words stay as they are`() {
        for (text in listOf("the cake is ready", "i hate the word emoji", "purple dragon emoji", "send it")) assertEquals(text, Emoji.insert(text, Lang.EN))
        for (text in listOf("me duele el corazón", "qué emoji usas", "emoji de dragón")) assertEquals(text, Emoji.insert(text, Lang.ES))
    }

    @Test
    fun `an emoji is read by its name once`() {
        assertEquals("ok, thumbs up emoji ", Emoji.spoken("ok👍", Lang.EN))
        assertEquals("te quiero , emoji de corazón ", Emoji.spoken("te quiero ❤️", Lang.ES))
        assertEquals(1, Regex("risa").findAll(Emoji.spoken("😂😂😂", Lang.ES)).count())
        assertEquals("plain text, ñ and ¿", Emoji.spoken("plain text, ñ and ¿", Lang.EN))
    }
}
