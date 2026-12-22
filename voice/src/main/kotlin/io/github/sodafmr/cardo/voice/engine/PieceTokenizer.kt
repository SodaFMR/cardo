package io.github.sodafmr.cardo.voice.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Splits text into the pieces of a SentencePiece unigram model, choosing the split with the highest total score. Characters without a
 * piece become their UTF-8 bytes. It covers what the voice models use: no text normalisation, and a space before the first word.
 */
internal class PieceTokenizer(model: ByteArray) {
    private class Piece(val id: Int, val score: Float)

    private val pieces = HashMap<String, Piece>()
    private val longest: Int
    private val unknownScore: Float

    init {
        // Only the first field of the file matters: the list of pieces, each with its text (1), score (2) and type (3).
        val data = ByteBuffer.wrap(model).order(ByteOrder.LITTLE_ENDIAN)
        var id = 0
        var lowest = 0f
        while (data.hasRemaining() && data.varint() == PIECE) {
            val end = data.varint().let { it + data.position() }
            var text = ""
            var score = 0f
            var type = NORMAL
            while (data.position() < end) {
                when (val tag = data.varint()) {
                    TEXT -> text = ByteArray(data.varint()).also { data.get(it) }.decodeToString()
                    SCORE -> score = data.getFloat()
                    TYPE -> type = data.varint()
                    else -> error("Unexpected field $tag in the tokenizer")
                }
            }
            if (type == NORMAL) {
                pieces[text] = Piece(id, score)
                lowest = minOf(lowest, score)
            } else if (type == BYTE) {
                pieces[text] = Piece(id, score)
            }
            id++
        }
        longest = pieces.keys.maxOf { it.length }
        unknownScore = lowest - UNKNOWN_PENALTY
    }

    fun encode(text: String): LongArray {
        val s = SPACE + text.replace(" ", SPACE)
        val best = FloatArray(s.length + 1) { Float.NEGATIVE_INFINITY }
        val from = IntArray(s.length + 1)
        val chosen = arrayOfNulls<Piece>(s.length + 1)
        best[0] = 0f
        for (start in s.indices) {
            if (best[start] == Float.NEGATIVE_INFINITY) continue
            fun offer(end: Int, score: Float, piece: Piece?) {
                if (best[start] + score > best[end]) {
                    best[end] = best[start] + score
                    from[end] = start
                    chosen[end] = piece
                }
            }
            for (end in start + 1..minOf(s.length, start + longest)) {
                pieces[s.substring(start, end)]?.let { offer(end, it.score, it) }
            }
            val next = start + if (s[start].isHighSurrogate() && start + 1 < s.length) 2 else 1
            offer(next, unknownScore, null)
        }
        val out = ArrayDeque<Long>()
        var end = s.length
        while (end > 0) {
            val piece = chosen[end]
            if (piece != null) {
                out.addFirst(piece.id.toLong())
            } else {
                for (byte in s.substring(from[end], end).encodeToByteArray().reversed()) {
                    out.addFirst(pieces.getValue("<0x%02X>".format(byte)).id.toLong())
                }
            }
            end = from[end]
        }
        return out.toLongArray()
    }

    private fun ByteBuffer.varint(): Int {
        var value = 0
        var shift = 0
        while (true) {
            val b = get().toInt()
            value = value or ((b and 0x7f) shl shift)
            if (b >= 0) return value
            shift += 7
        }
    }

    private companion object {
        const val SPACE = "\u2581"
        const val PIECE = 1 shl 3 or 2
        const val TEXT = 1 shl 3 or 2
        const val SCORE = 2 shl 3 or 5
        const val TYPE = 3 shl 3
        const val NORMAL = 1
        const val BYTE = 6
        const val UNKNOWN_PENALTY = 10f
    }
}
