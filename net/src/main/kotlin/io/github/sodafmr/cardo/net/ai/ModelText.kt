package io.github.sodafmr.cardo.net.ai

/**
 * What the user's AI wrote, made plain: words to show and to say, never a command. Markup, links, pictures and
 * characters that cannot be seen are gone, and it ends at [MAX_LENGTH]. As text it hides its content.
 */
class ModelText private constructor(val shown: String, /** The rest did not fit. */ val full: Boolean = false) {
    override fun equals(other: Any?) = other is ModelText && other.shown == shown

    override fun hashCode() = shown.hashCode()

    override fun toString() = "ModelText(${shown.length})"

    companion object {
        const val MAX_LENGTH = 6_000
        val EMPTY = ModelText("")

        private val FENCE = Regex("(?m)^\\s*```.*$")
        private val PICTURE = Regex("!\\[[^\\]\\n]*]\\([^)\\n]*\\)")
        private val NAMED_LINK = Regex("\\[([^\\]\\n]*)]\\([^)\\n]*\\)")
        private val TAG = Regex("</?[a-zA-Z!][^>\\n]*>")
        private val LINK = Regex("(?i)\\(?<?\\b(?:https?://|www\\.)[^\\s)>]+>?\\)?")
        private val HEADING = Regex("(?m)^\\s{0,3}(?:#{1,6}|>)\\s+")
        private val BULLET = Regex("(?m)^\\s*[*•‣-]\\s+")
        private val RULE = Regex("(?m)^\\s*(?:[-*_]\\s*){3,}$")
        private val EMPHASIS = Regex("\\*{1,3}|`+|(?<![\\p{L}\\p{N}])_{1,3}(?=\\p{L})|(?<=[\\p{L}\\p{N}.!?])_{1,3}(?![\\p{L}\\p{N}])")
        private val SPACES = Regex("[^\\S\\n]+")
        private val EDGES = Regex(" ?\\n ?")
        private val LINES = Regex("\\n{3,}")
        private val INVISIBLE = Regex("[\\p{Cc}\\p{Cf}\\p{Co}\\p{Cs}\\p{Cn}&&[^\\n]]")

        /** A link, a picture or a tag that began on the last line and is not whole. */
        private val OPEN = Regex("!?\\[(?:[^\\]\\n]*|[^\\]\\n]*]\\([^)\\n]*)\\z|</?[a-zA-Z!][^>\\n]*\\z")

        /** Everything that came until now. With [finished] false the end may still be half a link or half a mark, and waits. */
        fun of(raw: String, finished: Boolean): ModelText {
            val text = if (finished) raw else raw.substring(0, settled(raw))
            val clean = text.replace(FENCE, "").replace(PICTURE, "").replace(NAMED_LINK, "$1").replace(TAG, "").replace(LINK, "").replace(RULE, "")
                .replace(HEADING, "").replace(BULLET, "– ").replace(EMPHASIS, "").replace(INVISIBLE, "")
                .replace(SPACES, " ").replace(EDGES, "\n").replace(LINES, "\n\n").trim()
            return if (clean.length <= MAX_LENGTH) ModelText(clean) else ModelText(clean.take(MAX_LENGTH - 1).substringBeforeLast(' ') + "…", full = true)
        }

        /** Where the part of [raw] ends that no longer changes with what comes next: after a whole word, and before a link or a tag that has not closed. */
        private fun settled(raw: String): Int {
            val words = raw.substring(0, raw.lastIndexOfAny(charArrayOf(' ', '\n')) + 1)
            return OPEN.find(words)?.range?.first ?: words.length
        }
    }
}
