package io.github.sodafmr.cardo.voice.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

class PocketVoiceTest {
    private fun tokenizer(language: String) =
        PieceTokenizer(File("src/main/assets/voice/$language/speech/tokenizer.model").readBytes())

    /** The expected numbers come from the original SentencePiece library. */
    @Test
    fun `text is split like the original library does`() {
        val es = tokenizer("es")
        assertArrayEquals(longArrayOf(302, 1169, 321, 276, 3382, 281, 296), es.encode("¿Me lo repites?"))
        assertArrayEquals(
            longArrayOf(787, 715, 365, 268, 260, 94, 292, 288, 472, 684, 333, 735, 943, 261, 273, 278, 260, 1702, 2024, 453, 262, 284, 3592, 269, 274, 2659, 265, 264),
            es.encode("Mañana en Zaragoza hará sol, con una máxima de treinta y un grados."),
        )
        assertArrayEquals(
            longArrayOf(260, 260, 3393, 260, 260, 1623, 1748, 230, 132, 170, 260, 266, 287, 260, 344, 320, 62, 490, 320, 260),
            es.encode("  Hola   Lucía…  a las 10:30 "),
        )
        val unknown = longArrayOf(260, 234, 155, 169, 234, 160, 176, 260, 244, 163, 156, 132, 260, 230, 134, 176)
        assertArrayEquals(unknown, es.encode("日本 😀 €"))
        val en = tokenizer("en")
        assertArrayEquals(unknown, en.encode("日本 😀 €"))
        assertArrayEquals(
            longArrayOf(343, 290, 434, 1039, 278, 583, 261, 3244, 322, 340, 383, 559, 263),
            en.encode("You have two missed calls: one from Ana."),
        )
    }

    @Test
    fun `long text is cut at sentences, then at commas, then between words`() {
        val fit = { s: String -> s.length <= 20 }
        assertEquals(listOf("Hecho.", "¿Algo más?"), PocketVoice.sentences("hecho. ¿algo más?", fit))
        assertEquals(listOf("Pan, leche, huevos,", "Queso y tomates."), PocketVoice.sentences("Pan, leche, huevos, queso y tomates", fit))
        assertEquals(listOf("Uno dos tres.", "Cuatro cinco seis."), PocketVoice.sentences("uno dos tres cuatro cinco seis", fit))
        assertEquals(emptyList<String>(), PocketVoice.sentences("  \n ", fit))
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
