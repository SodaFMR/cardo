package io.github.sodafmr.cardo.brain.schema

/**
 * Text written by someone else: the sender and body of a message, taken from a notification or the SMS inbox. It is
 * data to show and speak, never a command: it must not reach `Understanding`, a `DialogManager` utterance or a URL.
 *
 * Creating one cleans it: control, format and direction-changing characters go, white space collapses to single
 * spaces, and it is cut to [MAX_LENGTH] characters. [toString] hides the content, so it cannot end up in a log.
 */
@JvmInline
value class UntrustedText private constructor(val shown: String) {
    override fun toString(): String = "UntrustedText(${shown.length})"

    companion object {
        const val MAX_LENGTH = 500

        operator fun invoke(raw: String): UntrustedText {
            val out = StringBuilder(minOf(raw.length, MAX_LENGTH + 1))
            var gap = false
            var i = 0
            while (i < raw.length) {
                val cp = raw.codePointAt(i)
                i += Character.charCount(cp)
                if (Character.isWhitespace(cp) || Character.isSpaceChar(cp)) {
                    gap = out.isNotEmpty()
                    continue
                }
                when (Character.getType(cp).toByte()) {
                    Character.CONTROL, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED -> continue
                    // Bidirectional marks and invisible characters are FORMAT; the joiner that builds emoji is kept.
                    Character.FORMAT -> if (cp != ZERO_WIDTH_JOINER) continue
                    else -> Unit
                }
                if (out.length + Character.charCount(cp) + (if (gap) 1 else 0) > MAX_LENGTH) return UntrustedText("$out…")
                if (gap) out.append(' ')
                gap = false
                out.appendCodePoint(cp)
            }
            return UntrustedText(out.toString())
        }

        private const val ZERO_WIDTH_JOINER = 0x200D
    }
}
