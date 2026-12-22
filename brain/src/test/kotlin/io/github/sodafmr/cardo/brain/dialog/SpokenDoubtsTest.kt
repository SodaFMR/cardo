package io.github.sodafmr.cardo.brain.dialog

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.nlu.TrainedModel
import io.github.sodafmr.cardo.brain.respond.ResponseWriter
import io.github.sodafmr.cardo.brain.schema.CallContact
import io.github.sodafmr.cardo.brain.schema.CallNumber
import io.github.sodafmr.cardo.brain.schema.ControlAlarm
import io.github.sodafmr.cardo.brain.schema.OpenApp
import io.github.sodafmr.cardo.brain.schema.OpenCardoSettings
import io.github.sodafmr.cardo.brain.schema.SetTimer
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Sentences as the recognisers of the app wrote them, through the model the app ships. */
class SpokenDoubtsTest {
    private val clock = Clock.fixed(Instant.parse("2026-11-04T09:15:00Z"), ZoneId.of("Europe/Madrid"))

    private fun asked(vararg sentences: Pair<String, Lang>): List<Any> = TrainedModel.open().use { model ->
        sentences.map { (text, lang) ->
            val dialog = CardoDialog(TrainedModel.understanding(model, clock), ResponseWriter(clock, Random(1)), clock) { throw it }
            dialog.start(SessionInfo(wokenByVoice = false, locked = false, lang = lang))
            when (val turn = dialog.onUtterance(text)) {
                is Turn.Run -> turn.command
                else -> shown(turn)
            }
        }
    }

    private fun shown(turn: Turn): Any = when (turn) {
        is Turn.Run -> turn.command
        is Turn.Reply -> turn.response.display
        is Turn.Ask, Turn.Close -> turn
    }

    @Test
    fun `the settings are those of the phone unless they are Cardo's`() {
        val answers = asked(
            "Abre los ajustes." to Lang.ES, "Abre ajustes." to Lang.ES, "Open the settings." to Lang.EN, "Open settings." to Lang.EN,
            "Abre los ajustes de Cardo." to Lang.ES, "Open Cardo settings." to Lang.EN,
        )
        assertEquals(listOf(OpenApp("ajustes"), OpenApp("ajustes"), OpenApp("settings"), OpenApp("settings"), OpenCardoSettings(null), OpenCardoSettings(null)), answers)
    }

    @Test
    fun `a number said in full is called, and a call for help needs no number`() {
        val answers = asked(
            "Llama al ciento doce." to Lang.ES, "Llama al uno uno dos." to Lang.ES, "Llama a emergencias." to Lang.ES, "Llama emergencias." to Lang.ES,
            "Llama a una ambulancia." to Lang.ES, "Llama al cero noventa y uno." to Lang.ES,
            "Call nine one one." to Lang.EN, "Call one one two." to Lang.EN, "Dial 911, please." to Lang.EN, "Call an ambulance." to Lang.EN, "Call emergency services." to Lang.EN,
            "Call five five five one two three four." to Lang.EN,
            // As the recognisers write "nine one one", "one one two" and "uno uno dos".
            "Call nine hundred eleven." to Lang.EN, "Call nine one." to Lang.EN, "Cole one two" to Lang.EN, "Llama al uno dos." to Lang.ES, "Clama el uno uno dos." to Lang.ES,
        )
        assertEquals(listOf("112", "112", "112", "112", "112", "091", "911", "112", "911", "112", "112", "5551234", "911", "911", "112", "112", "112").map { CallNumber(it, speaker = false) }, answers)
    }

    @Test
    fun `a timer is set however its first word was written`() {
        // "Pon un temporizador", as the recogniser wrote it for sixteen voices.
        val answers = asked(*listOf("Pon", "pon", "Con", "con", "Por", "Pone").map { "$it un temporizador de diez minutos." to Lang.ES }.toTypedArray())
        assertEquals(List(6) { SetTimer(Duration.ofMinutes(10), label = null) }, answers)
    }

    @Test
    fun `a call for help is heard while something else is asked`() = TrainedModel.open().use { model ->
        val dialog = CardoDialog(TrainedModel.understanding(model, clock), ResponseWriter(clock, Random(1)), clock) { throw it }
        dialog.start(SessionInfo(wokenByVoice = false, locked = false, lang = Lang.ES))
        assertTrue(dialog.onUtterance("Pon una alarma.") is Turn.Reply)
        assertEquals(CallNumber("112", speaker = false), (dialog.onUtterance("Llama a emergencias.") as Turn.Run).command)
    }

    @Test
    fun `a call that lost its first sound is asked about and not done`() = TrainedModel.open().use { model ->
        fun first(text: String, lang: Lang): Pair<CardoDialog, Turn> {
            val dialog = CardoDialog(TrainedModel.understanding(model, clock), ResponseWriter(clock, Random(1)), clock) { throw it }
            dialog.start(SessionInfo(wokenByVoice = false, locked = false, lang = lang))
            return dialog to dialog.onUtterance(text)
        }
        for ((text, lang, yes) in listOf(Triple("Tall my sister.", Lang.EN, "Yes."), Triple("Clama a mi hermana.", Lang.ES, "Sí."))) {
            val (dialog, asked) = first(text, lang)
            val answer = dialog.onUtterance(yes)
            assertTrue(asked is Turn.Reply && (answer as? Turn.Run)?.command is CallContact, "$text ${shown(asked)} $yes ${shown(answer)}")
        }
        assertFalse((first("Cool, thanks.", Lang.EN).second as? Turn.Reply)?.response?.display.orEmpty().contains("call"))
    }

    @Test
    fun `a time written as one number`() {
        val command = asked("Change my seven hundred thirty alarm to eight." to Lang.EN).single() as ControlAlarm
        assertEquals(LocalTime.of(7, 30) to LocalTime.of(8, 0), command.time to command.newTime)
    }
}
