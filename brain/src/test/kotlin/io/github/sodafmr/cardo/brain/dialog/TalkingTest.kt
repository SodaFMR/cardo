package io.github.sodafmr.cardo.brain.dialog

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.firstWording
import io.github.sodafmr.cardo.brain.nlu.CommandBuilder
import io.github.sodafmr.cardo.brain.nlu.Interpretation
import io.github.sodafmr.cardo.brain.nlu.KeywordUnderstanding
import io.github.sodafmr.cardo.brain.nlu.TrainedModel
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

    /** What the trained model is not sure about, with the two meanings it hesitates between. */
    private val unclear = mapOf(
        "How is paper made" to ("knowledge.query" to "web.search"),
        "Paper for Ana" to ("knowledge.query" to "note.create"),
    )

    /** The rules, except that what starts with "why" or "por qué" is surely no command, as the trained model says. */
    private val understanding = object : Understanding {
        override fun interpret(text: String, lang: Lang): Interpretation {
            val meaning = rules.interpret(text, lang)
            val question = text.startsWith("why", ignoreCase = true) || text.startsWith("por qué", ignoreCase = true)
            unclear[text]?.let { (first, second) -> return meaning.copy(intent = first, confidence = 0.6f, slots = emptyList(), command = AskFact(text, FactAspect.SUMMARY, text), alternatives = listOf(second to 0.3f)) }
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
    fun `a question of an unclear kind is offered to the AI, and a doubt about a command is not`() {
        val d = dialog()
        assertTrue("your AI" in d.onUtterance("How is paper made").reply().response.speech)
        assertEquals(Turn.Ask("How is paper made"), d.onUtterance("yes"))
        assertFalse("your AI" in dialog().onUtterance("Paper for Ana").reply().response.speech)
        assertFalse("your AI" in dialog(external = null).onUtterance("How is paper made").reply().response.speech)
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
    fun `the questions that people ask go to the AI, and what they ask Cardo for does not`() {
        TrainedModel.open().use { model ->
            val trained = TrainedModel.understanding(model, clock)
            fun first(lang: Lang, words: String, ai: Boolean = true, before: String? = null): Turn {
                val dialog = CardoDialog(trained, ResponseWriter(clock, firstWording), clock) { throw it }
                dialog.start(SessionInfo(wokenByVoice = false, locked = false, lang = lang, external = { _: String -> false }.takeIf { ai }))
                before?.let { assertEquals(Turn.Ask(it), dialog.onUtterance(it)) }
                return dialog.onUtterance(words)
            }
            val questions = mapOf(
                Lang.EN to "why do cats purr, why is the sky blue, how do I get a wine stain out of a shirt, what should I cook with eggs and spinach, how can I sleep better, " +
                    "how many bones does a shark have, what are the symptoms of the flu, explain how a fridge works, write a short poem about rain, what is the difference between a virus and a bacteria",
                Lang.ES to "por qué ronronean los gatos, por qué el cielo es azul, cómo quito una mancha de vino de una camisa, qué puedo cocinar con huevos y espinacas, cómo puedo dormir mejor, " +
                    "cuántos huesos tiene un tiburón, cómo se hace el papel, escribe un poema corto sobre la lluvia, qué diferencia hay entre un virus y una bacteria, recomiéndame un libro",
            ).flatMap { (lang, all) -> all.split(", ").map { lang to it } }
            for ((lang, words) in questions) {
                assertEquals(Turn.Ask(words), first(lang, words))
                assertFalse(first(lang, words, ai = false) is Turn.Ask, words)
            }
            val doubts = listOf(Lang.EN to "how is paper made", Lang.EN to "give me three ideas for a birthday present for my dad", Lang.ES to "dame tres ideas de regalo para mi padre")
            for ((lang, words) in doubts) assertEquals(listOf(UiAction.Confirm, UiAction.CancelAction), first(lang, words).reply().response.buttons, words)

            val own = listOf(
                Lang.EN to "search the web for cheap flights to rome", Lang.EN to "look up the best pizza in madrid", Lang.EN to "google how to tie a tie", Lang.EN to "who was Marie Curie",
                Lang.EN to "what is the capital of France", Lang.EN to "set a timer for five minutes", Lang.EN to "what is the weather in Madrid", Lang.EN to "text Ana that I am late",
                Lang.ES to "busca en internet vuelos baratos a roma", Lang.ES to "busca la mejor pizza de madrid", Lang.ES to "quién fue Marie Curie", Lang.ES to "qué es un fiordo",
                Lang.ES to "cuál es la capital de Francia", Lang.ES to "pon un temporizador de cinco minutos", Lang.ES to "qué tiempo hace en Madrid",
            )
            for ((lang, words) in own) assertFalse(first(lang, words) is Turn.Ask, words)

            val talk = "why is the sky blue"
            for (words in listOf("who was Marie Curie", "how can I sleep better", "what is the capital of France")) assertEquals(Turn.Ask(words), first(Lang.EN, words, before = talk))
            for (words in listOf("set a timer for five minutes", "search the web for cheap flights to rome")) assertTrue(first(Lang.EN, words, before = talk) is Turn.Run, words)
        }
    }

    @Test
    fun `a new conversation starts without the last one`() {
        val d = talking()
        d.start(SessionInfo(wokenByVoice = false, locked = false, lang = Lang.EN))
        assertTrue(d.onUtterance("Why not?") is Turn.Reply)
    }
}
