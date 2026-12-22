package io.github.sodafmr.cardo.brain.text

import java.text.Normalizer

/**
 * Accent- and punctuation-insensitive matching key ("Mamá" and "mama" share one key).
 *
 * [TextNormalizer.normalize], then NFD with all combining marks removed (so `ñ` becomes `n`),
 * then `'` and `-` removed; spaces left behind by the removal are collapsed again.
 */
object Fold {
    private val combiningMarks = Regex("\\p{Mn}+")

    fun key(s: String): String = ofNormalized(TextNormalizer.normalize(s))

    /** [key] for text that is already normalized; plain ASCII words come back as they are. */
    internal fun ofNormalized(normalized: String): String {
        if (normalized.all { it in 'a'..'z' || it == ' ' || it in '0'..'9' }) return normalized
        val decomposed = Normalizer.normalize(normalized, Normalizer.Form.NFD)
        val stripped = combiningMarks.replace(decomposed, "")
            .replace("'", "")
            .replace("-", "")
        return TextNormalizer.collapseSpaces(stripped)
    }
}
