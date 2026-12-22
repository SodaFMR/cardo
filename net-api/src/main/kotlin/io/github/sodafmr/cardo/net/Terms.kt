package io.github.sodafmr.cardo.net

import java.util.Locale

/** The centre of a city from the bundled table, rounded to two decimals (about one kilometre). Never the phone's position. */
class CityCentre(latitude: Double, longitude: Double) {
    val latitude: String = "%.2f".format(Locale.ROOT, latitude)
    val longitude: String = "%.2f".format(Locale.ROOT, longitude)

    override fun equals(other: Any?) = other is CityCentre && latitude == other.latitude && longitude == other.longitude

    override fun hashCode() = 31 * latitude.hashCode() + longitude.hashCode()

    override fun toString() = "CityCentre"
}

/** A short term that may be looked up online. [toString] hides it, so it cannot end up in a log. */
@JvmInline
value class SafeTerm private constructor(val text: String) {
    override fun toString(): String = "SafeTerm(${text.length})"

    companion object {
        const val MAX_LENGTH = 60
        const val MAX_WORDS = 8
        private val WHITE_SPACE = Regex("\\s+")
        private const val MAX_PLACE_LENGTH = 40
        private const val MAX_PLACE_WORDS = 4
        private val PLACE = Regex("[\\p{L}\\p{M}][\\p{L}\\p{M} '’-]*")
        private val SOMEBODYS = Regex("(?i)(?<!\\p{L})(?:my|your|his|her|its|our|their|mi|mis|tu|tus|su|sus|nuestr[oa]s?|vuestr[oa]s?)(?!\\p{L})|['’]s(?!\\p{L})")
        private val DIGITS = Regex("\\d(?:[ .-]?\\d){4}")

        /**
         * [text] when it reads like the name of a town: a few words of letters, and nobody's ("my mother's house"). Null
         * for anything else, and for somebody in the address book.
         */
        fun place(text: String, isContact: (String) -> Boolean): SafeTerm? =
            from(text, said = "", isContact)?.takeIf { term ->
                term.text.length <= MAX_PLACE_LENGTH && term.text.count { it == ' ' } < MAX_PLACE_WORDS && PLACE.matches(term.text) && !SOMEBODYS.containsMatchIn(term.text)
            }

        /**
         * [text] when it is safe to send; null when it is long, has an email address or five digits in a row, is the
         * whole sentence the user [said], or [isContact] knows it as somebody in the address book.
         */
        fun from(text: String, said: String, isContact: (String) -> Boolean): SafeTerm? {
            val term = text.trim().replace(WHITE_SPACE, " ")
            return when {
                term.none { it.isLetterOrDigit() } || term.any { it.isISOControl() } -> null
                term.length > MAX_LENGTH || term.count { it == ' ' } >= MAX_WORDS -> null
                '@' in term || DIGITS.containsMatchIn(term) -> null
                term.equals(said.trim().replace(WHITE_SPACE, " "), ignoreCase = true) -> null
                isContact(term) -> null
                else -> SafeTerm(term)
            }
        }
    }
}

/**
 * Text from a service: data to show and speak, never a command. Creating one drops control and direction-changing
 * characters, markup and links, and cuts it to [MAX_LENGTH] characters. [toString] hides the content.
 */
@JvmInline
value class RemoteText private constructor(val shown: String) {
    override fun toString(): String = "RemoteText(${shown.length})"

    companion object {
        const val MAX_LENGTH = 400
        private val MARKUP = Regex("<[^>]*>")
        private val LINK = Regex("(?i)\\b(?:https?://|www\\.)\\S+")
        private val WHITE_SPACE = Regex("[\\s\\p{Z}]+")
        private val INVISIBLE = Regex("[\\p{Cc}\\p{Cf}\\p{Co}\\p{Cs}\\p{Cn}]")

        operator fun invoke(raw: String): RemoteText {
            val spaced = raw.take(MAX_LENGTH * 4).replace(MARKUP, " ").replace(LINK, " ").replace(WHITE_SPACE, " ")
            val clean = spaced.replace(INVISIBLE, "").trim()
            return RemoteText(if (clean.length <= MAX_LENGTH) clean else clean.take(MAX_LENGTH - 1).substringBeforeLast(' ') + "…")
        }
    }
}
