package io.github.sodafmr.cardo.voice.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer

class PiperVoiceTest {
    /** `python -m cardo_voice.spanish_phonemes golden` writes the file. */
    @Test
    fun `phonemes are the same as in the bench`() {
        val lines = javaClass.getResource("/phonemes_es.tsv")!!.readText().trimEnd('\n').split('\n').map { it.split('\t') }
        val wrong = lines.filter { (text, phonemes) -> SpanishPhonemes.of(text) != phonemes }.map { "$it -> ${SpanishPhonemes.of(it[0])}" }
        assertEquals(emptyList<String>(), wrong)
        assertEquals(431, lines.size)
    }

    @Test
    fun `symbols the voice does not know are left out, and a diphthong can be one`() {
        val symbols = PiperSymbols(mapOf("a" to 14L, "ɪ" to 74L, "aɪ" to 161L, "ˈ" to 120L, "ç" to 40L))
        assertArrayEquals(longArrayOf(1, 0, 120, 0, 161, 0, 14, 0, 2), symbols.of("ˈaɪ¿a"))
        assertArrayEquals(longArrayOf(1, 0, 74, 0, 14, 0, 2), symbols.of("ɪa"))
    }

    @Test
    fun `pieces cover the sentence without a tiny last one`() {
        assertEquals(listOf(0 to 16, 16 to 40, 40 to 80, 80 to 140, 140 to 207), PiperVoice.pieces(207))
        assertEquals(listOf(0 to 16, 16 to 40, 40 to 48), PiperVoice.pieces(48))
        assertEquals(listOf(0 to 5), PiperVoice.pieces(5))
        assertEquals(emptyList<Pair<Int, Int>>(), PiperVoice.pieces(0))
    }

    @Test
    fun `a model is cut before the first node of the decoder`() {
        val graph = node("/enc/a", "x", "h", weight = "w1") + node("/enc/b", "h", "plan") + node("/dec/c", "plan", "sound", weight = "w2") +
            node("/last", "sound", "out") + field(5, field(8, "w1") + field(9, "111")) + field(5, field(8, "w2") + field(9, "2222")) +
            field(11, field(1, "x")) + field(12, field(1, "out")) + field(13, field(1, "h"))
        val version = byteArrayOf(0x08, 0x09)
        val (first, second) = OnnxCut.cut(ByteBuffer.wrap(version + field(7, graph)), "/dec/")

        val plan = field(1, "plan") + byteArrayOf(0x12, 4, 0x0a, 2, 8, 1)
        assertArrayEquals(
            version + field(
                7,
                node("/enc/a", "x", "h", weight = "w1") + node("/enc/b", "h", "plan") + field(5, field(8, "w1") + field(9, "111")) +
                    field(11, field(1, "x")) + field(12, plan),
            ),
            first.content(),
        )
        assertArrayEquals(
            version + field(
                7,
                node("/dec/c", "plan", "sound", weight = "w2") + node("/last", "sound", "out") + field(5, field(8, "w2") + field(9, "2222")) +
                    field(12, field(1, "out")) + field(11, plan),
            ),
            second.content(),
        )
    }

    private fun ByteBuffer.content() = ByteArray(remaining()).also { duplicate().get(it) }

    private fun node(name: String, input: String, output: String, weight: String? = null) =
        field(1, field(1, input) + (weight?.let { field(1, it) } ?: ByteArray(0)) + field(2, output) + field(3, name))

    private fun field(number: Int, text: String) = field(number, text.toByteArray())

    private fun field(number: Int, body: ByteArray): ByteArray {
        val size = if (body.size < 128) byteArrayOf(body.size.toByte()) else byteArrayOf((body.size and 0x7f or 0x80).toByte(), (body.size shr 7).toByte())
        return byteArrayOf((number shl 3 or 2).toByte()) + size + body
    }
}
