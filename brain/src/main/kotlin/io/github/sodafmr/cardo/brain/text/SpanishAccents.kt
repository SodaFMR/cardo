package io.github.sodafmr.cardo.brain.text

/**
 * Puts back the accents that people leave out when they type in Spanish, because the model learnt from text that has them.
 * Only in words that are no other word without the accent, and in the question that opens the sentence. The length never changes.
 */
internal object SpanishAccents {
    private val WORDS = (
        "mañana mañanas año años cumpleaños niño niña niños niñas español española españa señor señora pequeño pequeña sueño contraseña baño otoño montaña " +
            "añade añádeme añadir añádelo enseña enséñame día días sábado sábados miércoles mediodía móvil móviles teléfono teléfonos cámara música vídeo batería " +
            "número números médico médica película películas canción álbum fútbol inglés francés alemán portugués japonés próximo próxima próximos próximas " +
            "último última últimos últimas mínimo mínima máximo máxima más también después aquí así atrás según jamás están hará estará lloverá nevará " +
            "será frío café jardín salón buzón botón mamá papá mérida málaga cádiz córdoba león ávila almería cáceres parís méxico perú panamá " +
            "recuérdame despiértame avísame léeme llámame llévame déjame mándame mándale envíame envíale búscame ábreme cuéntame explícame tradúceme quítame bórrame " +
            "apúntame anótame créame pregúntale escríbele dímelo contéstale respóndele pásame muéstrame súbeme bájame cámbiame cállate párate repíteme "
        ).trim().split(' ').associateBy(Fold::ofNormalized)

    private val ENDING = Regex("(?<=[a-z]{2})ion(?= |$)")
    private val QUESTION = Regex("^((?:(?:oye|cardo|y|eh|pues|a|de|en|con|por|para|desde|hasta|dime|busca) )*)(que|cual|cuales|quien|quienes|como|cuando|cuanto|cuanta|cuantos|cuantas|donde|adonde)(?= )")
    private val ASKING = mapOf(
        "que" to "qué", "cual" to "cuál", "cuales" to "cuáles", "quien" to "quién", "quienes" to "quiénes", "como" to "cómo", "cuando" to "cuándo",
        "cuanto" to "cuánto", "cuanta" to "cuánta", "cuantos" to "cuántos", "cuantas" to "cuántas", "donde" to "dónde", "adonde" to "adónde",
    )

    /** [normalized] is the text after [TextNormalizer.normalize]. */
    fun restore(normalized: String): String = normalized.split(' ').joinToString(" ") { WORDS[it] ?: it }
        .replace(ENDING, "ión")
        .replace(QUESTION) { it.groupValues[1] + ASKING.getValue(it.groupValues[2]) }
}
