package io.github.sodafmr.cardo.ai

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.text.Fold

/** What some words are about, as far as it changes how the AI is asked. Everything here is decided on the phone. */
internal object Requests {
    private const val EN_START = "^(?:please |hey |ok |okay |now |can you |could you |would you |will you |i want you to |i need you to |id like you to |lets )*"
    private const val ES_START = "^(?:por favor |oye |vale |ahora |me puedes |puedes |podrias |quiero que |quiero que me |necesito que |necesito que me |vamos a )*"

    /** Things that are made of code. "Create a note" or "make a call" have words of their own and stay on the phone. */
    private const val EN_THING = "(?:apps?|applications?|mini apps?|calculators?|trackers?|quiz(?:zes)?|games?|tools?|planners?|counters?|converters?|scoreboards?|generators?|dashboards?|flash ?cards|puzzles?|web ?pages?|pages?|widgets?|charts?|simulators?|soundboards?|creations?)"
    private const val ES_THING = "(?:apps?|aplicacion(?:es)?|mini apps?|calculadoras?|seguimiento|registros?|cuestionarios?|test|quiz|juegos?|herramientas?|planificador(?:es)?|contador(?:es)?|conversor(?:es)?|marcador(?:es)?|generador(?:es)?|panel(?:es)?|tarjetas de estudio|puzles?|rompecabezas|paginas?|graficos?|simulador(?:es)?|creacion(?:es)?)"

    /** What Cardo makes itself, whatever it is for: "create an event for my game". */
    private const val EN_OF_THE_PHONE = "(?:\\w+ )?(?:events?|reminders?|notes?|alarms?|timers?|appointments?|meetings?|messages?|e ?mails?|calls?|contacts?)\\b"
    private const val ES_OF_THE_PHONE = "(?:eventos?|recordatorios?|notas?|alarmas?|temporizador(?:es)?|citas?|reunion(?:es)?|mensajes?|correos?|llamadas?|contactos?|fotos?|capturas?)\\b"

    private val build = mapOf(
        Lang.EN to Regex("$EN_START(?:(?:build|code|program)(?: me| us)? .+|(?:make|create|write|design|develop)(?: me| us)? (?:a|an|my|the|some|another) (?!$EN_OF_THE_PHONE)(?:[\\w-]+ ){0,5}$EN_THING\\b.*)"),
        Lang.ES to Regex("$ES_START(?:(?:construye|construyeme|construyas|construir|programa|programame|programes|programar)(?: me)? (?:un|una|unos|unas|mi|el|la|otro|otra) .+|(?:haz|hazme|hagas|hacer|crea|creame|crees|crear|escribe|escribeme|disena|disename|monta|montame) (?:un|una|unos|unas|mi|el|la|otro|otra) (?!$ES_OF_THE_PHONE)(?:\\w+ ){0,2}$ES_THING\\b.*)"),
    )

    private val screen = mapOf(
        Lang.EN to Regex("$EN_START(?:whats|what is|tell me whats|tell me what is|read|explain|summari[sz]e|translate|describe|look at|check) (?:this |that )?(?:on |in )?(?:my |the |this )?screen\\b.*|$EN_START(?:what am i looking at|what is this on my screen|help me with (?:whats on )?(?:my|this|the) screen)\\b.*"),
        Lang.ES to Regex("$ES_START(?:que hay|que pone|que sale|que se ve|que es (?:esto|lo) que hay|dime que hay|dime que pone|que estoy viendo|lee|leeme|explica|explicame|resume|resumeme|traduce|traduceme|describe|mira) ?(?:lo que hay |lo que pone |lo que sale )?(?:en |de )?(?:mi |la |esta )?pantalla\\b.*|${ES_START}que estoy viendo\\b.*"),
    )

    private val dot = mapOf(
        Lang.EN to Regex("$EN_START(?:tell|ask|message|email|write to|write|send(?: a message)? to) my dot(?: to| that| about| if| whether| for)?(?: (.+))?"),
        Lang.ES to Regex("$ES_START(?:dile|di|pidele|pide|preguntale|pregunta|escribe|escribele|manda un mensaje|envia un mensaje|mandale) a mi dot(?: que| si| sobre| para)?(?: (.+))?"),
    )

    private val fromDot = mapOf(
        Lang.EN to Regex("$EN_START(?:(?:whats|what is|what did|what does|what has|whats new|any news|anything|any messages?|any answers?|read|read me|read out|did|has|is there anything)(?: \\w+){0,4} my dots?(?: \\w+){0,4})"),
        Lang.ES to Regex("$ES_START(?:(?:que|lee|leeme|hay|hay algo|algo|ha|me ha|tengo)(?: \\w+){0,5} mi dot(?: \\w+){0,3})"),
    )

    /** Where one thing ends and the next one begins. A dot inside "7.30" is not one of these. */
    private val joint = Regex("[,;.!?]+(?:\\s+|$)|\\s+(?:and|then|also|plus|y|luego|después|despues|también|tambien|además|ademas)(?=\\s)", RegexOption.IGNORE_CASE)

    /** The beginnings that are surely a command of the phone. "Remind me to buy bread and milk" has one, and "and call Ana" may be part of the reminder. */
    private val step = mapOf(
        Lang.EN to Regex(
            "$EN_START(?:(?:set|start|create|make|add|schedule)(?: me)? (?:a|an|the|my|another) (?:\\w+ ){0,3}(?:alarm|timer|reminder|event|appointment|meeting)s?\\b.*|(?:remind|wake) me\\b.*|" +
                "(?:put|add|save|write) .+ (?:in|on|to) (?:my|the) (?:calendar|diary|notes?|list|shopping list)|(?:give me directions|take me to|navigate to)\\b.*|another(?: one)? (?:for|at|in)\\b.*)",
        ),
        Lang.ES to Regex(
            "$ES_START(?:(?:pon|ponme|programa|programame|crea|creame|anade|anademe|activa)(?: me)? (?:un|una|el|la|otro|otra) (?:\\w+ ){0,2}(?:alarma|temporizador|cuenta atras|recordatorio|evento|cita|reunion)\\b.*|" +
                "(?:recuerdame|recuerdamelo|recuerdamela|avisame|despiertame)\\b.*|(?:ponlo|ponla|apuntalo|apuntala|anotalo|anotala|anadelo|anadela|metelo|metela|guardalo|guardala) en (?:mi|mis|el|la|las) (?:calendario|agenda|notas?|lista)\\b.*|" +
                "(?:pon|apunta|anota|anade|mete) .+ en (?:mi|mis|el|la|las) (?:calendario|agenda|notas?|lista|lista de la compra)|(?:llevame a|dame indicaciones|guiame)\\b.*|otr[ao] (?:a las?|para|dentro de|en)\\b.*)",
        ),
    )

    /** What comes after these is dictated, so an "and" in it says nothing. In second place they are one more thing to do, but not after a reminder: "remind me to call the bank and send the papers". */
    private val dictation = mapOf(
        Lang.EN to Regex("$EN_START(?:text|message|tell|send|write|e ?mail|mail|reply|answer|say|note|(?:take|make|create|add) a note|jot)\\b.*"),
        Lang.ES to Regex("$ES_START(?:manda|mandale|envia|enviale|escribe|escribele|dile|di|responde|respondele|contesta|contestale|apunta|anota|toma nota|(?:crea|haz|anade|pon) una nota)\\b.*"),
    )

    private val reminder = Regex("\\b(?:remind me|recuerdame|avisame)\\b")

    /** Somebody would get a message, or a place would be looked up in the maps app. */
    private val towardsOthers = Regex(
        "\\b(?:message|messages|text|texts|sms|whatsapp|telegram|signal|e ?mails?|mail|send|reply|answer (?:him|her|them)|write to|tell (?:my|him|her|them)|let (?:him|her|them) know|directions|navigate|route|take me|way to|get to|" +
            "mensajes?|mandar?|mandale|manda|envia|enviar|enviale|correos?|escribe a|escribele|escribir|dile|diles|avisa|avisale|responde|contesta|contestale|llevame|como llego|como voy|como se va|ruta|indicaciones|navega)\\b",
    )

    private val undo = Regex("^(?:please |por favor )?(?:undo|undo that|undo it|undo the last change|go back|go back to the (?:last|previous) version|deshaz|deshaz eso|deshazlo|deshacer|deshaz el ultimo cambio|vuelve atras|vuelve a la version anterior|dejalo como estaba)(?: please| por favor)?$")

    private val stop = Regex("^(?:please |por favor )?(?:stop|stop it|stop that|stop building|stop working|cancel it|para|para eso|deja de construir|deja de trabajar|cancelalo|no sigas)(?: please| por favor)?$")
    private val yes = Regex("^(?:yes|yeah|yep|sure|ok|okay|do it|go ahead|yes please|yes do it|si|vale|claro|hazlo|adelante|si por favor|si hazlo|venga)$")
    private val no = Regex("^(?:no|nope|no thanks|no thank you|dont|dont do it|better not|no gracias|mejor no|no lo hagas|dejalo)$")

    /** Something about the creation the user is working on. Only asked while there is one. */
    private val change = mapOf(
        Lang.EN to Regex("$EN_START(?:make|change|add|put|remove|delete|take out|move|use|show|hide|give|turn|let|fix|replace|swap)\\b.*\\b(?:app|creation|buttons?|colou?rs?|background|font|letters|title|header|icons?|history|screen|page|layout|columns?|rows?|boxes|numbers|sound|dark|bigger|smaller|larger|wider|rounder|bolder|simpler|prettier)\\b.*"),
        Lang.ES to Regex("$ES_START(?:haz|hazme|hazlo|hazla|haz que|pon|ponle|ponlo|cambia|cambiale|anade|anadele|quita|quitale|borra|mueve|usa|muestra|oculta|dale|arregla|sustituye)\\b.*\\b(?:app|aplicacion|creacion|boton(?:es)?|color(?:es)?|fondo|letras?|titulo|cabecera|iconos?|historial|pantalla|pagina|columnas?|filas?|cajas?|numeros|sonido|oscur[oa]|mas grandes?|mas pequen[oa]s?|mas anch[oa]s?|mas redond[oa]s?|mas simple|mas bonit[oa])\\b.*"),
    )

    fun isChange(words: String, lang: Lang) = change.getValue(lang).matches(Fold.key(words))

    fun isStop(words: String) = stop.matches(Fold.key(words))

    fun isYes(words: String) = yes.matches(Fold.key(words))

    fun isNo(words: String) = no.matches(Fold.key(words))

    fun isBuild(words: String, lang: Lang) = build.getValue(lang).matches(Fold.key(words))

    fun isScreen(words: String, lang: Lang) = screen.getValue(lang).matches(Fold.key(words))

    /** Two or more things to do in one sentence. Cardo by itself does one, or takes the second for part of the first. */
    fun isSeveral(words: String, lang: Lang): Boolean {
        val parts = words.split(joint).map(Fold::key).filter { it.isNotEmpty() }
        val step = step.getValue(lang)
        val dictation = dictation.getValue(lang)
        if (parts.size < 2 || (dictation.matches(parts[0]) && !step.matches(parts[0]))) return false
        return parts.withIndex().count { (at, part) -> step.matches(part) || (at > 0 && dictation.matches(part) && !reminder.containsMatchIn(parts[at - 1])) } > 1
    }

    fun isUndo(words: String) = undo.matches(Fold.key(words))

    fun isTowardsOthers(words: String) = towardsOthers.containsMatchIn(Fold.key(words))

    fun isForTheDot(words: String, lang: Lang) = dot.getValue(lang).matches(Fold.key(words))

    /** The user wants to hear what their dot answered. */
    fun isFromTheDot(words: String, lang: Lang) = fromDot.getValue(lang).matches(Fold.key(words))

    /** What the dot should get, as it was said; empty when nothing was said after its name, and null when [words] are not for the dot. */
    fun forTheDot(words: String, lang: Lang): String? {
        val said = dot.getValue(lang).matchEntire(Fold.key(words)) ?: return null
        val count = said.groupValues[1].split(' ').count { it.isNotEmpty() }
        if (count == 0) return ""
        // The matching works on folded words; the message keeps the ones that were said, from the end.
        return words.trim().split(Regex("\\s+")).takeLast(count).joinToString(" ")
    }
}
