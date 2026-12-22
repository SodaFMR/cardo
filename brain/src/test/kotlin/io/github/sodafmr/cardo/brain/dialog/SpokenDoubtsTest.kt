package io.github.sodafmr.cardo.brain.dialog

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.nlu.TrainedModel
import io.github.sodafmr.cardo.brain.respond.ResponseWriter
import io.github.sodafmr.cardo.brain.schema.ControlAlarm
import io.github.sodafmr.cardo.brain.schema.OpenApp
import io.github.sodafmr.cardo.brain.schema.OpenCardoSettings
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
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
                is Turn.Reply -> turn.response.display
                Turn.Close -> turn
            }
        }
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
    fun `a time written as one number`() {
        val command = asked("Change my seven hundred thirty alarm to eight." to Lang.EN).single() as ControlAlarm
        assertEquals(LocalTime.of(7, 30) to LocalTime.of(8, 0), command.time to command.newTime)
    }
}
