package io.github.sodafmr.cardo.brain.dialog

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.nlu.TrainedModel
import io.github.sodafmr.cardo.brain.respond.ResponseWriter
import io.github.sodafmr.cardo.brain.schema.*
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** With the trained model: what a person says to somebody else in the room does not send a message that waits for a yes. */
class PlainYesTest {
    private val clock = Clock.fixed(Instant.parse("2026-11-04T09:15:00Z"), ZoneId.of("Europe/Madrid"))
    private val message = SendMessage(Recipient.Number("600123123"), "i will be late", MessagingApp.SMS)

    @Test
    fun `only a plain yes sends a message`() {
        TrainedModel.open().use { model ->
            val understanding = TrainedModel.understanding(model, clock)
            fun sends(lang: Lang, answer: String): Boolean {
                val dialog = CardoDialog(understanding, ResponseWriter(clock, Random(1)), clock) { throw it }
                dialog.start(SessionInfo(wokenByVoice = false, locked = false, lang = lang))
                dialog.onUtterance(if (lang == Lang.EN) "text 600123123 i will be late" else "manda un mensaje al 600123123 que llego tarde")
                dialog.onResult(ActionResult.NeedsConfirmation(message, null))
                return dialog.onUtterance(answer) == Turn.Run(message, confirmed = true)
            }
            val no = listOf(
                "don't say yes", "sure why not", "say yes", "he said yes", "right now", "oh yes that one", "yes dear i am coming", "that sounds good to me i guess", "i guess so", "fine", "the answer is yes",
            )
            assertEquals(emptyList<String>(), no.filter { sends(Lang.EN, it) })
            assertEquals(emptyList<String>(), listOf("si quieres", "bueno si", "que si hombre").filter { sends(Lang.ES, it) })
            assertEquals(emptyList<String>(), listOf("Yes.", "yes?", "yeah", "okay", "send it", "go ahead", "yes please", "do it").filterNot { sends(Lang.EN, it) })
            assertEquals(emptyList<String>(), listOf("Sí.", "si", "Sil.", "vale", "claro", "envíalo", "sí, por favor", "hazlo", "por supuesto").filterNot { sends(Lang.ES, it) })
        }
    }
}
