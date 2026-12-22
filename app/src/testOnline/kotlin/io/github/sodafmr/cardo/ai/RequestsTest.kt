package io.github.sodafmr.cardo.ai

import io.github.sodafmr.cardo.brain.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestsTest {
    private fun check(expected: Boolean, lang: Lang, what: (String, Lang) -> Boolean, vararg words: String) = words.forEach { assertEquals(it, expected, what(it, lang)) }

    @Test
    fun `building is told from the commands of the phone`() {
        check(
            true, Lang.EN, Requests::isBuild, "build me a tip calculator", "Can you make me a simple tip calculator?", "create a quiz about capitals", "please design a workout tracker",
            "make me an app that counts my coffees", "code a snake game",
        )
        check(
            true, Lang.ES, Requests::isBuild, "hazme una calculadora de propinas", "Constrúyeme un temporizador para mis entrenos", "crea un juego de memoria", "¿me puedes hacer una app para apuntar mis cafés?",
            "móntame un cuestionario de capitales", "quiero que me hagas un contador de vasos de agua",
        )
        check(false, Lang.EN, Requests::isBuild, "create a note", "make a call", "make it louder", "create a reminder to buy bread", "write a message to ana", "what is a calculator", "create an event for my game tomorrow at five")
        check(false, Lang.ES, Requests::isBuild, "crea una nota", "haz una llamada", "hazme una foto", "crea un recordatorio para comprar pan", "escribe un mensaje a ana", "qué es una calculadora")
    }

    @Test
    fun `only a question about the screen looks at the screen`() {
        check(true, Lang.EN, Requests::isScreen, "what's on my screen", "What is on the screen?", "summarize this screen", "what am I looking at", "read my screen to me")
        check(true, Lang.ES, Requests::isScreen, "qué hay en mi pantalla", "¿Qué pone en la pantalla?", "resume lo que hay en la pantalla", "qué estoy viendo", "tradúceme la pantalla")
        check(false, Lang.EN, Requests::isScreen, "turn on the screen", "take a screenshot", "how big is the screen of a phone", "screen brightness to fifty")
        check(false, Lang.ES, Requests::isScreen, "sube el brillo de la pantalla", "haz una captura", "cuánto mide la pantalla de un móvil")
    }

    @Test
    fun `several things to do in one sentence are told from one thing with an and`() {
        check(
            true, Lang.EN, Requests::isSeveral, "I have a dinner with Marta on Friday, remind me to buy wine and set an alarm", "Remind me to buy wine at six and set an alarm for 7.30",
            "set an alarm for seven and remind me to call mum", "set an alarm for seven and another one for eight", "I have an exam on Monday at nine. Put it in my calendar and wake me up at seven.",
            "create an event for lunch with Bob tomorrow at two and remind me one hour before", "add milk to my notes and set a timer for five minutes", "set an alarm for seven and text Ana that I will be early",
        )
        check(
            true, Lang.ES, Requests::isSeveral, "Tengo una cena con Marta el viernes, recuérdame comprar vino y pon una alarma", "recuérdame comprar vino a las seis y pon una alarma a las siete",
            "pon una alarma a las siete y recuérdame llamar a mamá", "pon una alarma a las siete y otra a las ocho", "Tengo un examen el lunes a las nueve, apúntalo en el calendario y despiértame a las siete",
            "crea un evento para comer con Bob mañana a las dos y recuérdamelo una hora antes", "apunta leche en mis notas y pon un temporizador de cinco minutos",
        )
        check(
            false, Lang.EN, Requests::isSeveral, "remind me to buy bread and milk", "remind me to call Ana and Luis tomorrow at five", "remind me to call the bank and send the papers to Luis", "set an alarm for 7.30",
            "remind me to turn off the oven and take out the cake", "note that the plumber comes on tuesday and he needs the keys", "text mum I will set an alarm and call you", "text Ana that I am late and remind me to buy wine",
            "take a note, buy eggs and set an alarm", "play rock and roll", "turn off the wifi and the bluetooth", "why is the sky blue and the sea too", "remind me",
        )
        check(
            false, Lang.ES, Requests::isSeveral, "recuérdame comprar pan y leche", "recuérdame llamar a Ana y a Luis mañana a las cinco", "recuérdame llamar al banco y mandar los papeles a Luis", "pon una alarma a las 7.30",
            "recuérdame apagar el horno y sacar la tarta", "apunta que el fontanero viene el martes y necesita las llaves", "manda un mensaje a Ana diciendo que llego tarde y recuérdame comprar vino",
            "apunta comprar huevos y llamar al dentista", "apaga el wifi y el bluetooth", "recuérdamelo",
        )
    }

    @Test
    fun `the dot gets the words as they were said`() {
        assertEquals("book a table for Two", Requests.forTheDot("Tell my dot to book a table for Two", Lang.EN))
        assertEquals("reserve mesa en Casa Paco", Requests.forTheDot("Dile a mi dot que reserve mesa en Casa Paco", Lang.ES))
        assertEquals("", Requests.forTheDot("tell my dot", Lang.EN))
        assertEquals(null, Requests.forTheDot("tell my mother to call", Lang.EN))
    }

    @Test
    fun `asking for what the dot said is not telling it something`() {
        check(true, Lang.EN, Requests::isFromTheDot, "What did my dot say?", "any news from my dot", "read my dot's messages", "has my dot answered", "read me the messages from my dot")
        check(true, Lang.ES, Requests::isFromTheDot, "¿Qué ha dicho mi dot?", "qué dice mi dot", "léeme los mensajes de mi dot", "¿ha contestado mi dot?", "¿hay algo de mi dot?")
        check(false, Lang.EN, Requests::isFromTheDot, "tell my dot to read the news", "ask my dot what it costs", "read my messages", "what is a dot")
        check(false, Lang.ES, Requests::isFromTheDot, "dile a mi dot que lea las noticias", "pregúntale a mi dot qué cuesta", "lee mis mensajes")
    }

    @Test
    fun `stop, undo, yes and no are whole sentences`() {
        assertTrue(Requests.isStop("Stop") && Requests.isStop("para") && Requests.isStop("deja de construir"))
        assertFalse(Requests.isStop("para mañana") || Requests.isStop("stop the music") || Requests.isStop("non stop flights"))
        assertTrue(Requests.isUndo("undo that") && Requests.isUndo("Deshazlo") && Requests.isUndo("vuelve a la versión anterior"))
        assertFalse(Requests.isUndo("how do I undo a commit"))
        assertTrue(Requests.isYes("Sí") && Requests.isNo("No, gracias"))
        assertFalse(Requests.isYes("yes but change the time") || Requests.isNo("no one came"))
    }

    @Test
    fun `sentences are cut where a voice would stop`() {
        val cut = Sentences()
        assertEquals(emptyList<String>(), cut.next("It is 3.5 degrees"))
        assertEquals(listOf("It is 3.5 degrees."), cut.next("It is 3.5 degrees. Dr. Smith"))
        assertEquals(listOf("Dr. Smith says yes!"), cut.next("It is 3.5 degrees. Dr. Smith says yes! And"))
        assertEquals(listOf("And no"), cut.next("It is 3.5 degrees. Dr. Smith says yes! And no", finished = true))
        assertEquals(emptyList<String>(), cut.next("It is 3.5 degrees. Dr. Smith says yes! And no", finished = true))
        assertEquals(listOf("Milk", "Two eggs"), Sentences().next("– Milk\n– Two eggs\n– Bre"))
    }
}
