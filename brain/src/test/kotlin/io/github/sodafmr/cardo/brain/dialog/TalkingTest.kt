package io.github.sodafmr.cardo.brain.dialog

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.firstWording
import io.github.sodafmr.cardo.brain.nlu.CommandBuilder
import io.github.sodafmr.cardo.brain.nlu.Interpretation
import io.github.sodafmr.cardo.brain.nlu.KeywordUnderstanding
import io.github.sodafmr.cardo.brain.nlu.Understanding
import io.github.sodafmr.cardo.brain.respond.ResponseWriter
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.brain.timerSet
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** What goes to the user's own AI and what never does. */
class TalkingTest {
    private val clock = Clock.fixed(Instant.parse("2026-11-04T09:15:00Z"), ZoneId.of("Europe/Madrid"))
    private val rules = KeywordUnderstanding(CommandBuilder(clock) { "EUR" })

    /** The rules, except that what starts with "why" or "por qué" is surely no command, as the trained model says. */
    private val understanding = object : Understanding {
        override fun interpret(text: String, lang: Lang): Interpretation {
            val meaning = rules.interpret(text, lang)
            val question = text.startsWith("why", ignoreCase = true) || text.startsWith("por qué", ignoreCase = true)
            return if (question) meaning.copy(intent = "out_of_scope", confidence = 0.97f, slots = emptyList(), command = OutOfScope(text)) else meaning
        }
    }

    private fun dialog(lang: Lang = Lang.EN, external: ((String) -> Boolean)? = { it.startsWith("Build", true) }) =
        CardoDialog(understanding, ResponseWriter(clock, firstWording), clock) { throw it }
            .also { it.start(SessionInfo(wokenByVoice = false, locked = false, lang = lang, external = external)) }

    private fun talking() = dialog().also { assertEquals(Turn.Ask("Why is the sky blue?"), it.onUtterance("Why is the sky blue?")) }

    private fun Turn.reply() = this as Turn.Reply

    @Test
    fun `without an AI nothing changes`() {
        val offer = dialog(external = null).onUtterance("Why is the sky blue?").reply()
        assertTrue("search the web" in offer.response.speech, offer.response.speech)
    }

    @Test
    fun `what is surely no command goes to the AI as it was said`() {
        assertEquals(Turn.Ask("Why is the sky blue?"), dialog().onUtterance("Why is the sky blue?"))
        assertEquals(Turn.Ask("Por qué el cielo es azul"), dialog(Lang.ES).onUtterance("Por qué el cielo es azul"))
    }

    @Test
    fun `with a doubt the user is asked before anything leaves`() {
        val d = dialog()
        val offer = d.onUtterance("banana split for my cousins")
        assertTrue(offer.reply().listen && "your AI" in offer.reply().response.speech)
        assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), offer.reply().response.buttons)
        assertEquals(Turn.Ask("banana split for my cousins"), d.onUtterance("yes"))

        val tapped = dialog().also { it.onUtterance("banana split for my cousins") }
        assertEquals(Turn.Ask("banana split for my cousins"), tapped.onUiAction(UiAction.Confirm))

        val refused = dialog().also { it.onUtterance("banana split for my cousins") }
        assertFalse(refused.onUtterance("no").reply().listen)
        assertEquals(Turn.Close, refused.onUtterance("banana"))
    }

    @Test
    fun `a command never goes to the AI, also in the middle of a talk`() {
        assertEquals(Turn.Run(SetTimer(Duration.ofMinutes(5), null)), dialog().onUtterance("set a timer for 5 minutes"))
        val d = talking()
        assertEquals(Turn.Run(SetTimer(Duration.ofMinutes(5), null)), d.onUtterance("set a timer for 5 minutes"))
        assertTrue(d.onResult(ActionResult.Done(timerSet(Duration.ofMinutes(5), null))).reply().followUp)
        assertEquals(Turn.Ask("and is it also blue on Mars"), d.onUtterance("and is it also blue on Mars"))
    }

    @Test
    fun `in a talk everything else is part of it`() {
        val d = talking()
        for (words in listOf("Yes", "No", "shorter please", "say that again", "undo that", "hello")) assertEquals(Turn.Ask(words), d.onUtterance(words), words)
    }

    @Test
    fun `a talk ends with never mind, with thanks and with silence`() {
        assertFalse(talking().onUtterance("never mind").reply().listen)
        assertFalse(talking().onUtterance("thank you").reply().listen)
        assertEquals(Turn.Close, talking().onUtterance(""))
    }

    @Test
    fun `words that are for the AI go there whatever command they sound like`() {
        assertEquals(Turn.Ask("Build me a timer for 5 minutes"), dialog().onUtterance("Build me a timer for 5 minutes"))
        assertEquals(Turn.Ask("Build me a timer for 5 minutes"), talking().onUtterance("Build me a timer for 5 minutes"))
    }

    @Test
    fun `the answer to a question of Cardo stays on the phone`() {
        val d = dialog()
        assertTrue(d.onUtterance("take a note").reply().listen)
        assertEquals(Turn.Run(CreateNote("Build a shed")), d.onUtterance("Build a shed"))
    }

    @Test
    fun `a fact that nobody knew goes to the AI, and any other failure does not`() {
        val question = "Who is Marie Curie?"
        val d = dialog()
        assertTrue((d.onUtterance(question) as Turn.Run).command is AskFact)
        assertEquals(Turn.Ask(question), d.onResult(ActionResult.Failed(FailReason.NOT_FOUND)))

        val broken = dialog().also { it.onUtterance(question) }
        assertTrue(broken.onResult(ActionResult.Failed(FailReason.ERROR)) is Turn.Reply)
        val alone = dialog(external = null).also { it.onUtterance(question) }
        assertTrue(alone.onResult(ActionResult.Failed(FailReason.NOT_FOUND)) is Turn.Reply)
    }

    @Test
    fun `a question dropped in the middle of a talk goes back to it`() {
        val d = talking()
        d.onUtterance("take a note")
        assertTrue(d.onUtterance("never mind").reply().listen)
        assertEquals(Turn.Ask("why not"), d.onUtterance("why not"))
    }

    @Test
    fun `a new conversation starts without the last one`() {
        val d = talking()
        d.start(SessionInfo(wokenByVoice = false, locked = false, lang = Lang.EN))
        assertTrue(d.onUtterance("Why not?") is Turn.Reply)
    }
}
