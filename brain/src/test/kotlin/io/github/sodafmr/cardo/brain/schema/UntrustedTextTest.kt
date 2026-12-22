package io.github.sodafmr.cardo.brain.schema

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UntrustedTextTest {
    private fun clean(raw: String) = UntrustedText(raw).shown

    @Test
    fun `controls, direction marks and invisible characters are removed`() {
        assertEquals("call 900 123 123", clean("call \u202E900\u202C 123\u0000 1\u200B23\u2066\u2069"))
        assertEquals("Ana", clean("\u200FAna\uFEFF"))
    }

    @Test
    fun `line breaks and runs of spaces collapse to one space`() {
        assertEquals("one two three", clean("  one\n\n\ttwo \u00A0 three \r\n"))
        assertEquals("", clean(" \n "))
    }

    @Test
    fun `long text is cut to the limit without splitting a surrogate pair`() {
        val long = clean("a".repeat(10_000))
        assertEquals("a".repeat(UntrustedText.MAX_LENGTH) + "…", long)
        val emoji = clean("a".repeat(UntrustedText.MAX_LENGTH - 1) + "😀😀")
        assertEquals("a".repeat(UntrustedText.MAX_LENGTH - 1) + "…", emoji)
        assertEquals(UntrustedText.MAX_LENGTH, clean("b".repeat(UntrustedText.MAX_LENGTH)).length)
    }

    @Test
    fun `accents and joined emoji survive`() {
        assertEquals("¡Qué día! 👩‍🚀", clean("¡Qué día! 👩‍🚀"))
    }

    @Test
    fun `toString never shows the content`() {
        val item = IncomingMessage("k", MessagingApp.SMS, "SMS", UntrustedText("Ana"), UntrustedText("secret"), java.time.LocalDateTime.MIN, true)
        assertTrue("secret" !in item.toString() && "Ana" !in item.toString())
    }
}
