package io.github.sodafmr.cardo.voice.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class PocketVoiceTest {
    /** The expected numbers come from the original SentencePiece library. */
    @Test
    fun `text is split like the original library does`() {
        val tokenizer = PieceTokenizer(File("src/main/assets/voice/en/speech/tokenizer.model").readBytes())
        assertArrayEquals(
            longArrayOf(343, 290, 434, 1039, 278, 583, 261, 3244, 322, 340, 383, 559, 263),
            tokenizer.encode("You have two missed calls: one from Ana."),
        )
        assertArrayEquals(
            longArrayOf(260, 234, 155, 169, 234, 160, 176, 260, 244, 163, 156, 132, 260, 230, 134, 176),
            tokenizer.encode("日本 😀 €"),
        )
    }

    @Test
    fun `long text is cut at sentences, then at commas, then between words`() {
        val fit = { s: String -> s.length <= 20 }
        assertEquals(listOf("Hecho. ¿Algo más?"), sentences("hecho. ¿algo más?", fit))
        assertEquals(listOf("Hecho. ¿Algo más?", "Hasta luego."), sentences("hecho. ¿algo más? hasta luego.", fit))
        assertEquals(listOf("Pan, leche, huevos,", "Queso y tomates."), sentences("Pan, leche, huevos, queso y tomates", fit))
        assertEquals(listOf("Uno dos tres.", "Cuatro cinco seis."), sentences("uno dos tres cuatro cinco seis", fit))
        assertEquals(emptyList<String>(), sentences("  \n ", fit))
    }

    @Test
    fun `signs that the model never read are changed`() {
        val signs = mapOf('¿' to "", '¡' to "", '’' to "'")
        assertEquals("Algo más? O'Donnell, hecho!", PocketVoice.known("¿Algo más? O’Donnell, ¡hecho!", signs))
        assertEquals("¿Algo más?", PocketVoice.known("¿Algo más?", emptyMap()))
    }

    @Test
    fun `only the sizes that mean the memory change`() {
        val size = byteArrayOf(0x0a, 3, 8, 0xe8.toByte(), 7)
        val model = ByteBuffer.wrap(byteArrayOf(9, 8, 0xe8.toByte(), 7, 1) + size + size + byteArrayOf(0x0a, 3, 8, 0xe9.toByte(), 7))
        val short = byteArrayOf(0x0a, 3, 8, 0x90.toByte(), 3)
        assertArrayEquals(
            byteArrayOf(9, 8, 0xe8.toByte(), 7, 1) + short + short + byteArrayOf(0x0a, 3, 8, 0xe9.toByte(), 7),
            PocketVoice.shorten(model).array(),
        )
    }
}
