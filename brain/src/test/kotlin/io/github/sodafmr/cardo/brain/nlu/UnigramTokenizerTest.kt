package io.github.sodafmr.cardo.brain.nlu

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Ids of the fixture `nlu/tiny-vocab.tsv` (line index = id). */
private const val PAD = 0L
private const val BOS = 1L
private const val EOS = 2L
private const val UNK = 3L
private const val SP = 4L // lone "▁"
private const val HOLA = 5L
private const val HO = 6L
private const val LA = 7L
private const val LLAMA = 8L
private const val A = 9L
private const val MA = 10L
private const val MA_ACUTE = 11L
private const val XY = 13L
private const val NZ = 31L // "ñz": a piece whose characters have no single-character piece
private const val X = 14L
private const val Y = 15L

class UnigramTokenizerTest {
    private val vocabText: String =
        UnigramTokenizerTest::class.java.getResource("/nlu/tiny-vocab.tsv")!!.readText()
    private val tokenizer = UnigramTokenizer.fromTsv(vocabText)

    /** The ids before the padding, without `<s>` and `</s>`. */
    private fun UnigramTokenizer.Encoding.pieces(): List<Long> =
        ids.indices.filter { mask[it] == 1L }.map { ids[it] }.drop(1).dropLast(1)

    @Test
    fun `viterbi prefers one whole-word piece over two cheaper-looking pieces`() {
        assertEquals(listOf(HOLA), tokenizer.encode("hola").pieces())
    }

    @Test
    fun `with a worse whole-word score the same text splits into ho and la`() {
        val worseHola = vocabText.lines().filter { it.isNotEmpty() }.map {
            val tab = it.indexOf('\t')
            val piece = it.substring(0, tab)
            piece to if (piece == "▁hola") -100f else it.substring(tab + 1).toFloat()
        }
        assertEquals(listOf(HO, LA), UnigramTokenizer(worseHola).encode("hola").pieces())
    }

    @Test
    fun `equal scores keep the first found path, which is the longer last piece`() {
        // "▁xy" = -5.0 and "▁x" + "y" = -2.5 + -2.5 = -5.0
        assertEquals(listOf(XY), tokenizer.encode("xy").pieces())
        assertEquals(listOf(XY, XY), tokenizer.encode("xy xy").pieces())
        assertEquals(listOf(X), tokenizer.encode("x").pieces())
        // "▁xy" + "y" and "▁x" + "y" + "y" also tie
        assertEquals(listOf(XY, Y), tokenizer.encode("xyy").pieces())
    }

    @Test
    fun `specials are framed and the rest is padded`() {
        val e = tokenizer.encode("hola")
        assertEquals(NLU_MAX_TOKENS, e.ids.size)
        assertEquals(NLU_MAX_TOKENS, e.mask.size)
        assertEquals(NLU_MAX_TOKENS, e.offsets.size)
        assertEquals(listOf(BOS, HOLA, EOS), e.ids.take(3))
        assertEquals(listOf(1L, 1L, 1L), e.mask.take(3))
        assertEquals(List(NLU_MAX_TOKENS - 3) { PAD }, e.ids.drop(3))
        assertEquals(List(NLU_MAX_TOKENS - 3) { 0L }, e.mask.drop(3))
    }

    @Test
    fun `an unknown character becomes unk`() {
        assertEquals(listOf(HOLA, SP, UNK), tokenizer.encode("hola ñ").pieces())
    }

    @Test
    fun `a run of unknown characters becomes a single unk`() {
        assertEquals(listOf(SP, UNK), tokenizer.encode("ñqq").pieces())
        assertEquals(listOf(HOLA, SP, UNK, LA), tokenizer.encode("hola ñqñla").pieces())
        val e = tokenizer.encode("hola ñqñla")
        // "hola ñqñla": the unk covers chars 5..7
        assertEquals(5..7, e.offsets[3])
    }

    @Test
    fun `unk is scored per character and merged only in the output`() {
        // "ñzz": ñ and z have no single-character piece, so each is an unk candidate of minScore - 10 = -18.
        //   per character: "ñz" (-1) + unk z (-18) = -19 beats unk ñ + unk z + unk z = -54
        //   whole run:     one unk for "ñzz" = -18 would beat -19, i.e. give [SP, UNK]
        val e = tokenizer.encode("ñzz")
        assertEquals(listOf(SP, NZ, UNK), e.pieces())
        assertEquals(0..1, e.offsets[2])
        assertEquals(2..2, e.offsets[3])
        // and consecutive unks on the chosen path still merge: "ñqq" has no piece at all
        assertEquals(listOf(SP, UNK), tokenizer.encode("ñqq").pieces())
    }

    @Test
    fun `sixty words truncate to exactly 48 ids`() {
        val e = tokenizer.encode(List(60) { "a" }.joinToString(" "))
        assertEquals(NLU_MAX_TOKENS, e.ids.size)
        assertEquals(BOS, e.ids[0])
        assertEquals(EOS, e.ids[47])
        // 46 pieces: the first word is "▁a" and every later word is "▁a" as well
        assertEquals(List(46) { A }, e.ids.slice(1..46))
        assertEquals(48L, e.mask.sum())
        assertEquals(46, e.offsets.drop(1).take(46).count { it != null })
        assertNull(e.offsets[0])
        assertNull(e.offsets[47])
    }

    @Test
    fun `short input has the mask sum of pieces plus two`() {
        val e = tokenizer.encode("llama a")
        assertEquals(listOf(LLAMA, A), e.pieces())
        assertEquals(4L, e.mask.sum())
    }

    @Test
    fun `offsets point at the real characters of each piece`() {
        val e = tokenizer.encode("hola mamá")
        // ▁hola ▁ma má
        assertEquals(listOf(BOS, HOLA, MA, MA_ACUTE, EOS, PAD), e.ids.take(6))
        assertEquals(listOf(HOLA, MA, MA_ACUTE), e.pieces())
        assertNull(e.offsets[0])
        assertEquals(0..3, e.offsets[1])
        assertEquals(5..6, e.offsets[2])
        assertEquals(7..8, e.offsets[3])
        assertNull(e.offsets[4])
        assertNull(e.offsets[5])
    }

    @Test
    fun `a piece that is only the word marker has no offset`() {
        val e = tokenizer.encode("ñ ñ")
        assertEquals(listOf(SP, UNK, SP, UNK), e.pieces())
        assertNull(e.offsets[1])
        assertEquals(0..0, e.offsets[2])
        assertNull(e.offsets[3])
        assertEquals(2..2, e.offsets[4])
        val xy = tokenizer.encode("xy xy")
        assertEquals(0..1, xy.offsets[1])
        assertEquals(3..4, xy.offsets[2])
    }

    @Test
    fun `whitespace runs collapse but offsets still index the original text`() {
        val e = tokenizer.encode("  hola   mamá  ")
        assertEquals(listOf(HOLA, MA, MA_ACUTE), e.pieces())
        assertEquals(2..5, e.offsets[1])
        assertEquals(9..10, e.offsets[2])
        assertEquals(11..12, e.offsets[3])
    }

    @Test
    fun `empty and blank input give only the specials`() {
        for (text in listOf("", "   ")) {
            val e = tokenizer.encode(text)
            assertEquals(listOf(BOS, EOS), e.ids.take(2))
            assertEquals(2L, e.mask.sum())
            assertEquals(NLU_MAX_TOKENS, e.ids.size)
        }
    }

    @Test
    fun `fromTsv reads piece and score per line, line index is the id`() {
        val t = UnigramTokenizer.fromTsv("<pad>\t0\r\n<s>\t0\n</s>\t0\n<unk>\t0\n▁a\t-1.5\n\n".trimEnd('\n') + "\n")
        assertEquals(listOf(4L), t.encode("a").pieces())
    }

    @Test
    fun `fromTsv rejects malformed vocabularies`() {
        assertThrows(IllegalArgumentException::class.java) { UnigramTokenizer.fromTsv("<pad>\t0\n<s>\t0\n") }
        assertThrows(IllegalArgumentException::class.java) { UnigramTokenizer.fromTsv("a\t0\nb\t0\nc\t0\nd\t0\n") }
        assertThrows(IllegalArgumentException::class.java) {
            UnigramTokenizer.fromTsv("<pad>\t0\n<s>\t0\n</s>\t0\n<unk>\t0\n▁a\tnotanumber\n")
        }
        assertThrows(IllegalArgumentException::class.java) {
            UnigramTokenizer.fromTsv("<pad>\t0\n<s>\t0\n</s>\t0\n<unk>\t0\n▁a\n")
        }
    }

    @Test
    fun `fromTsv rejects non-finite scores`() {
        for (bad in listOf("NaN", "Infinity", "-Infinity")) {
            val e = assertThrows(IllegalArgumentException::class.java) {
                UnigramTokenizer.fromTsv("<pad>\t0\n<s>\t0\n</s>\t0\n<unk>\t0\n▁a\t$bad\n")
            }
            assertTrue(e.message!!.contains("▁a"), e.message)
        }
    }
}
