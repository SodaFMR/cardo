package io.github.sodafmr.cardo.brain.nlu

/**
 * SentencePiece unigram tokenizer: the Viterbi encoding `sentencepiece` does with a (trimmed) vocabulary,
 * so the ids match the training side exactly.
 *
 * [pieces] is the vocabulary, `(piece, score)` with the token id as list index. Ids 0-3 are the specials
 * `<pad>`, `<s>`, `</s>`, `<unk>`; they are never produced by matching.
 *
 * Encoding of an already normalized text (see `TextNormalizer`):
 *  1. Whitespace runs collapse to one `▁` (U+2581), the ends are trimmed, and a dummy `▁` prefix is added.
 *  2. Viterbi over code points: the path maximizing the sum of piece scores (accumulated in `Float`, like
 *     SentencePiece). **Ties keep the first-found path**: candidates for the same end position are tried
 *     in order of increasing start, and only a strictly better score replaces one, so on equal scores the
 *     piece that starts earliest (the longer last piece) wins.
 *  3. A position that no single-character piece starts gets one `<unk>` candidate of one character with
 *     score `minScore - 10` (`minScore` is the lowest piece score, specials excluded), as in SentencePiece;
 *     consecutive `<unk>` pieces on the chosen path merge into one `<unk>` id.
 *  4. The result is `<s>` + at most [MAX_PIECES] pieces + `</s>`, padded with `<pad>` to [NLU_MAX_TOKENS].
 *     The mask is 1 for `<s>`, the pieces and `</s>`, else 0.
 */
class UnigramTokenizer(pieces: List<Pair<String, Float>>) {
    /**
     * [offsets] has one entry per id. A piece's entry is the inclusive char range in the encoded text of its
     * real characters (a leading `▁` is not part of it, so the dummy prefix and the space before a word are
     * excluded). It is null for `<s>`, `</s>`, pads and for a piece that is only `▁`.
     */
    @Suppress("ArrayInDataClass")
    data class Encoding(val ids: LongArray, val mask: LongArray, val offsets: List<IntRange?>)

    private val ids: Map<String, Int>
    private val scores: FloatArray
    private val maxPieceLength: Int
    private val unkScore: Float

    init {
        require(pieces.size > SPECIALS.size) { "vocabulary has no pieces beyond the specials" }
        for ((i, name) in SPECIALS.withIndex()) {
            require(pieces[i].first == name) { "vocabulary id $i must be $name, was ${pieces[i].first}" }
        }
        val map = HashMap<String, Int>(pieces.size * 2)
        var longest = 1
        var minScore = Float.POSITIVE_INFINITY
        for (i in SPECIALS.size until pieces.size) {
            val (piece, score) = pieces[i]
            require(piece.isNotEmpty()) { "vocabulary id $i is an empty piece" }
            require(score.isFinite()) { "vocabulary id $i ('$piece') has a non-finite score: $score" }
            if (map.putIfAbsent(piece, i) == null) longest = maxOf(longest, piece.codePointCount(0, piece.length))
            if (score < minScore) minScore = score
        }
        ids = map
        scores = FloatArray(pieces.size) { pieces[it].second }
        maxPieceLength = longest
        unkScore = minScore - UNK_PENALTY
    }

    fun encode(normalized: String): Encoding {
        val text = SpText.of(normalized)
        val chosen = viterbi(text)

        val outIds = LongArray(NLU_MAX_TOKENS)
        val outMask = LongArray(NLU_MAX_TOKENS)
        val outOffsets = arrayOfNulls<IntRange>(NLU_MAX_TOKENS)
        outIds[0] = BOS
        outMask[0] = 1
        val count = minOf(chosen.size, MAX_PIECES)
        for (k in 0 until count) {
            outIds[k + 1] = chosen[k].id.toLong()
            outMask[k + 1] = 1
            outOffsets[k + 1] = text.range(chosen[k].start, chosen[k].end)
        }
        outIds[count + 1] = EOS
        outMask[count + 1] = 1
        return Encoding(outIds, outMask, outOffsets.asList())
    }

    private class Piece(val id: Int, val start: Int, val end: Int)

    /** Best path over [text] as pieces in order, with runs of `<unk>` already merged. */
    private fun viterbi(text: SpText): List<Piece> {
        val n = text.length
        val best = FloatArray(n + 1)
        val from = IntArray(n + 1) { -1 } // start of the best last piece ending here
        val via = IntArray(n + 1) // its id
        val reached = BooleanArray(n + 1)
        reached[0] = true
        for (start in 0 until n) {
            if (!reached[start]) continue
            var hasSingle = false
            for (end in start + 1..minOf(n, start + maxPieceLength)) {
                val id = ids[text.slice(start, end)] ?: continue
                if (end == start + 1) hasSingle = true
                relax(best, from, via, reached, start, end, id, best[start] + scores[id])
            }
            if (!hasSingle) relax(best, from, via, reached, start, start + 1, UNK.toInt(), best[start] + unkScore)
        }

        val path = ArrayList<Piece>()
        var end = n
        while (end > 0) {
            val start = from[end]
            path += Piece(via[end], start, end)
            end = start
        }
        path.reverse()

        val merged = ArrayList<Piece>(path.size)
        for (piece in path) {
            val last = merged.lastOrNull()
            if (piece.id == UNK.toInt() && last != null && last.id == UNK.toInt()) {
                merged[merged.size - 1] = Piece(last.id, last.start, piece.end)
            } else {
                merged += piece
            }
        }
        return merged
    }

    /** Strictly-better-only update: the first-found path wins ties. */
    private fun relax(
        best: FloatArray,
        from: IntArray,
        via: IntArray,
        reached: BooleanArray,
        start: Int,
        end: Int,
        id: Int,
        score: Float,
    ) {
        if (!reached[end] || score > best[end]) {
            reached[end] = true
            best[end] = score
            from[end] = start
            via[end] = id
        }
    }

    /**
     * The `▁`-form of a text as code points (`cp`), with for each the char index in the original text
     * (`charIndex`, -1 for the dummy prefix) and whether it is a word marker (`isMarker`).
     */
    private class SpText(
        private val cp: IntArray,
        private val charIndex: IntArray,
        private val charCount: IntArray,
        private val isMarker: BooleanArray,
    ) {
        val length: Int get() = cp.size

        fun slice(start: Int, end: Int): String = String(cp, start, end - start)

        /** Inclusive char range in the original text of the non-marker code points in `[start, end)`. */
        fun range(start: Int, end: Int): IntRange? {
            var first = -1
            var last = -1
            for (i in start until end) {
                if (isMarker[i]) continue
                if (first < 0) first = charIndex[i]
                last = charIndex[i] + charCount[i] - 1
            }
            return if (first < 0) null else first..last
        }

        companion object {
            fun of(text: String): SpText {
                val cps = ArrayList<Int>(text.length + 1)
                val index = ArrayList<Int>(text.length + 1)
                val count = ArrayList<Int>(text.length + 1)
                val marker = ArrayList<Boolean>(text.length + 1)
                var pendingSpace = -1
                var i = 0
                while (i < text.length) {
                    val c = text.codePointAt(i)
                    val width = Character.charCount(c)
                    if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                        if (cps.isNotEmpty() && pendingSpace < 0) pendingSpace = i
                    } else {
                        if (cps.isEmpty()) {
                            cps += WORD_MARKER; index += -1; count += 0; marker += true
                        } else if (pendingSpace >= 0) {
                            cps += WORD_MARKER; index += pendingSpace; count += 1; marker += true
                        }
                        pendingSpace = -1
                        cps += c; index += i; count += width; marker += false
                    }
                    i += width
                }
                return SpText(cps.toIntArray(), index.toIntArray(), count.toIntArray(), marker.toBooleanArray())
            }
        }
    }

    companion object {
        /** Pieces kept before `<s>` and `</s>` take two of the [NLU_MAX_TOKENS] slots. */
        const val MAX_PIECES = NLU_MAX_TOKENS - 2

        private const val BOS = 1L
        private const val EOS = 2L
        private const val UNK = 3L
        private const val WORD_MARKER = 0x2581
        private const val UNK_PENALTY = 10f
        private val SPECIALS = listOf("<pad>", "<s>", "</s>", "<unk>")

        /** Parses `vocab.tsv`: `piece<TAB>score` per line, line index = id. */
        fun fromTsv(text: String): UnigramTokenizer {
            val lines = text.split('\n').map { it.removeSuffix("\r") }.let {
                if (it.isNotEmpty() && it.last().isEmpty()) it.dropLast(1) else it
            }
            val pieces = lines.mapIndexed { i, line ->
                val tab = line.lastIndexOf('\t')
                require(tab > 0) { "vocab line ${i + 1} is not 'piece<TAB>score': '$line'" }
                val score = line.substring(tab + 1).trim().toFloatOrNull()
                    ?: throw IllegalArgumentException("vocab line ${i + 1} has no numeric score: '$line'")
                line.substring(0, tab) to score
            }
            return UnigramTokenizer(pieces)
        }
    }
}
