package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CreateNote
import io.github.sodafmr.cardo.brain.schema.CreateReminder
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.ReplyMessage
import io.github.sodafmr.cardo.brain.schema.SendMessage
import io.github.sodafmr.cardo.brain.text.Written
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DictationTest {
    private val clock = Clock.fixed(Instant.parse("2026-11-04T09:15:00Z"), ZoneId.of("Europe/Madrid"))

    private fun dictated(understanding: Understanding, said: String, lang: Lang): String? =
        when (val command = understanding.interpret(said, lang).command) {
            is SendMessage -> command.body
            is ReplyMessage -> command.body
            is CreateNote -> command.text
            is CreateReminder -> command.task
            else -> "$command"
        }

    @Test
    fun `long messages and notes are taken whole, as they were said`() {
        val english = "I just left the office and the traffic is terrible, so please start dinner without me and I'll warm mine up when I finally get home tonight"
        val more = "the boiler has to be checked before the winter, the plumber said the pressure was too low, and he left his number on the fridge door for whenever we need it again"
        val spanish = "acabo de salir de la oficina y hay muchísimo tráfico, así que empezad a cenar sin mí y ya me caliento yo lo mío cuando llegue a casa esta noche"
        val nota = "hay que revisar la caldera antes del invierno, el fontanero dijo que la presión estaba muy baja y dejó su número en la puerta de la nevera por si hace falta llamarlo otra vez"
        for (text in listOf(english, more, spanish, nota)) assertTrue(text.split(' ').size > 20, text)
        TrainedModel.open().use { model ->
            val understanding = TrainedModel.understanding(model, clock)
            assertEquals(english, dictated(understanding, "Tell mom $english.", Lang.EN))
            assertEquals(Written.capital(more), dictated(understanding, "Take a note: $more.", Lang.EN))
            assertEquals(Written.capital(spanish), dictated(understanding, "Dile a mamá que $spanish.", Lang.ES))
            assertEquals(Written.capital(nota), dictated(understanding, "Apunta que $nota.", Lang.ES))
        }
    }

    private fun span(type: String, text: String, words: String) = words.indexOf(text).let { SlotSpan(type, text, it, it + text.length) }

    @Test
    fun `pieces become one text, and what comes after it stays apart`() {
        val words = "text ana i will be late on whatsapp please"
        val pieces = listOf(span("contact", "ana", words), span("message_body", "i will", words), span("message_body", "late", words), span("messaging_app", "whatsapp", words))
        val whole = Dictation.whole("message.send", pieces, words, words.length).associate { it.type to it.text }
        assertEquals("whatsapp", whole["messaging_app"])
        assertEquals("i will be late", whole["message_body"])
        assertEquals("ana", whole["contact"])
    }

    @Test
    fun `the day in the middle of a reminder is not part of what to remember`() {
        val words = "remind me to call tomorrow the dentist"
        val slots = listOf(span("task", "call", words), span("datetime", "tomorrow", words), span("task", "the dentist", words))
        assertEquals("call the dentist", Dictation.whole("reminder.create", slots, words, words.length).single { it.type == "task" }.text)
    }

    @Test
    fun `the words come back with their capitals and without the last full stop`() {
        assertEquals("I'm at Ana's, see you", Dictation.asSaid("Tell mom I'm at Ana's, see you.", "i'm at ana's see you"))
        assertEquals("not there", Dictation.asSaid("Something else", "not there"))
        assertEquals("Call Ana", Dictation.after("Hey Cardo, Call Ana", "call ana"))
    }

    @Test
    fun `a message by its app`() {
        TrainedModel.open().use { model ->
            val command = TrainedModel.understanding(model, clock).interpret("send a WhatsApp to Ana saying I'm on my way", Lang.EN).command as SendMessage
            assertEquals(MessagingApp.WHATSAPP to "I'm on my way", command.app to command.body)
        }
    }
}
