package io.github.sodafmr.cardo.brain.text

import io.github.sodafmr.cardo.brain.Lang

/**
 * Emoji by name, both ways: "happy birthday cake emoji" is sent with the emoji, and an emoji in a message is read out
 * by its name. Only the common ones; any other stays silent.
 */
object Emoji {
    private class Entry(val symbol: String, val en: List<String>, val es: List<String>)

    /** `symbol|english names|spanish names`; the first name of each language is the one spoken. */
    private val entries: List<Entry> =
        """
        ❤️|heart,red heart,love|corazón,corazón rojo,amor
        💔|broken heart|corazón roto
        😍|heart eyes,heart eye|ojos de corazón,enamorado,enamorada
        😘|kiss,blowing a kiss,kissing|beso,besito
        😂|laughing,crying laughing,tears of joy,laugh|risa,risas,llorando de risa
        🤣|rolling on the floor,rofl|partido de risa,partida de risa
        😊|smiling,smile,smiley,happy|sonrisa,sonriente,feliz
        🙂|slight smile|media sonrisa
        😀|grinning,grin|cara sonriente
        😉|wink,winking|guiño
        😎|sunglasses,cool|gafas de sol
        😢|crying,sad,tear|triste,lágrima
        😭|sobbing,sob|llorando,llorar,llorón
        😡|angry,mad|enfadado,enfadada,enfado
        😱|screaming,scream,shocked|susto,grito
        😮|surprised,wow|sorpresa,sorprendido,sorprendida
        🤔|thinking|pensando,pensativo,pensativa
        🙄|eye roll,rolling eyes|ojos en blanco
        😴|sleeping,sleepy|dormido,dormida,sueño
        🤒|sick,ill|enfermo,enferma
        😅|sweating,nervous laugh|sudor,risa nerviosa
        🤗|hug,hugging|abrazo
        🥳|party face,partying|cara de fiesta
        🎉|party,party popper,celebration|fiesta,confeti
        🎂|cake,birthday cake,birthday|tarta,cumpleaños,pastel
        🎁|gift,present|regalo
        👍|thumbs up,thumb up|pulgar arriba,pulgar hacia arriba,dedo arriba
        👎|thumbs down,thumb down|pulgar abajo,pulgar hacia abajo,dedo abajo
        👏|clapping,clap,applause|aplauso,aplausos
        🙏|praying,praying hands,please,folded hands|manos juntas,rezando,por favor
        👋|waving,wave,waving hand|saludo,mano saludando
        💪|muscle,strong arm,flexed arm|fuerza,músculo,bíceps
        👌|okay,ok|okey,perfecto
        🔥|fire,flame|fuego,llama
        ⭐|star|estrella
        ☀️|sun|sol
        🌙|moon|luna
        🌈|rainbow|arcoíris
        🌹|rose|rosa
        🍕|pizza|pizza
        🍺|beer|cerveza
        🍻|beers,cheers|cervezas,brindis
        ☕|coffee|café
        🍷|wine|vino
        🚗|car|coche
        ✈️|plane,airplane|avión
        🏠|house,home|casa
        ⚽|football,soccer,soccer ball|fútbol,balón,pelota
        🎵|music,musical note|música,nota musical
        ✅|check mark,check,tick|visto,tic
        ❌|cross,red cross|cruz,equis
        💩|poop,poo|caca
        💃|dancing,dancer|bailando,bailarina,flamenca
        🐶|dog|perro
        🐱|cat|gato
        """.trimIndent().lines().map { line ->
            val (symbol, en, es) = line.split('|')
            Entry(symbol, en.split(','), es.split(','))
        }

    private fun Entry.names(lang: Lang) = if (lang == Lang.EN) en else es

    private val bySpokenName: Map<Lang, Map<String, String>> = Lang.entries.associateWith { lang -> entries.flatMap { e -> e.names(lang).map { Fold.key(it) to e.symbol } }.toMap() }

    // The longest name first, so that "crying laughing" is not taken for "laughing".
    private fun anyName(lang: Lang) = entries.flatMap { it.names(lang) }.flatMap { listOf(it, Fold.key(it)) }.distinct().sortedByDescending { it.length }.joinToString("|", "(", ")") { Regex.escape(it) }

    private val asked: Map<Lang, Regex> =
        mapOf(
            // In "happy birthday cake emoji" the wish keeps its birthday.
            Lang.EN to Regex("(?:\\b(?:a|an|the) )?\\b(?!(?<=happy )birthday cake)${anyName(Lang.EN)}(?: face)? emojis?\\b", RegexOption.IGNORE_CASE),
            Lang.ES to Regex("(?:\\b(?:un|el) )?\\bemojis? (?:de |del |de la |de un |de una )?${anyName(Lang.ES)}(?![\\p{L}])", RegexOption.IGNORE_CASE),
        )

    /** [text] with "heart emoji" / "emoji de corazón" turned into the emoji. */
    fun insert(text: String, lang: Lang): String = asked.getValue(lang).replace(text) { m -> bySpokenName.getValue(lang)[Fold.key(m.groupValues[1])] ?: m.value }

    private val symbols = Regex(entries.map { it.symbol.removeSuffix(VARIATION) }.joinToString("|", "(", ")$VARIATION?") { Regex.escape(it) })

    private val byName: Map<String, Entry> = entries.associateBy { it.symbol.removeSuffix(VARIATION) }

    /** [text] with each known emoji as words, said once however many times it repeats. */
    fun spoken(text: String, lang: Lang): String {
        if (text.none { it.isSurrogate() || it.code >= FIRST_SYMBOL }) return text
        var last: Entry? = null
        var end = -1
        return symbols.replace(text) { m ->
            val entry = byName.getValue(m.groupValues[1])
            val repeated = entry === last && text.substring(end, m.range.first).isBlank()
            last = entry
            end = m.range.last + 1
            if (repeated) " " else if (lang == Lang.EN) ", ${entry.en.first()} emoji " else ", emoji de ${entry.es.first()} "
        }
    }

    private const val VARIATION = "\uFE0F"
    private const val FIRST_SYMBOL = 0x2600
}
