package io.github.sodafmr.cardo.net.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelTextTest {
    private fun plain(raw: String) = ModelText.of(raw, finished = true).shown

    @Test
    fun `marks and links are gone, and the words stay`() {
        assertEquals("A title\n– One\n– Two bold and code", plain("## A title\n* One\n- Two **bold** and `code`"))
        assertEquals("See the page for more.", plain("See [the page](https://example.com/a?b=c) for more."))
        assertEquals("Look here now.", plain("Look here https://example.com/x now."))
        assertEquals("Look and here.", plain("Look ![x](https://example.com/p.png?data=secret)and <b>here</b>."))
        assertEquals("snake_case and 2 < 3", plain("snake_case and 2 < 3"))
        assertEquals("word and other", plain("_word_ and __other__"))
        assertEquals("ab", plain("a\u202Eb\u0007"))
        assertEquals("val x = 1", plain("```kotlin\nval x = 1\n```"))
    }

    @Test
    fun `what was shown does not change while the rest comes`() {
        val raw = "Hello there. See [the big page](https://example.com/long/address) and <b>this</b> or https://example.com now.\nBye **for** good."
        var before = ""
        for (end in raw.indices) {
            val now = ModelText.of(raw.substring(0, end + 1), finished = false).shown
            assertTrue("«$before» then «$now»", now.startsWith(before.trimEnd('–', ' ')))
            before = now
        }
        assertEquals("Hello there. See the big page and this or now.\nBye for good.", plain(raw))
    }

    @Test
    fun `a long text ends at the limit`() {
        val long = plain("word ".repeat(5_000))
        assertTrue(long.length <= ModelText.MAX_LENGTH && long.endsWith("…"))
    }
}
