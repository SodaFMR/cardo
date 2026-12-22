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
