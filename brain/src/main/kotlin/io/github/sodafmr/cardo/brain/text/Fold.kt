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

    fun key(s: String): String {
        val decomposed = Normalizer.normalize(TextNormalizer.normalize(s), Normalizer.Form.NFD)
        val stripped = combiningMarks.replace(decomposed, "")
            .replace("'", "")
            .replace("-", "")
        return TextNormalizer.collapseSpaces(stripped)
    }
}
