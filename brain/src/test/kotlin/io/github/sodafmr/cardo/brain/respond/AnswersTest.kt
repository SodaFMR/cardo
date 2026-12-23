package io.github.sodafmr.cardo.brain.respond

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.alarmSet
import io.github.sodafmr.cardo.brain.firstWording
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.brain.timerSet
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.random.Random
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.function.Executable

/** What Cardo says for each result, word for word, in both languages. Now is Wednesday, November 4, 2026, 10:15 in Madrid. */
class AnswersTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private val clock = Clock.fixed(LocalDateTime.of(2026, 11, 4, 10, 15).atZone(zone).toInstant(), zone)
    private val today = LocalDate.of(2026, 11, 4)
    private val tomorrow = today.plusDays(1)
    private val friday = today.plusDays(2)
    private val oneOff = Recurrence(emptySet())
    private val daily = Recurrence(DayOfWeek.entries.toSet())

    private fun writer(region: String = "ES") = ResponseWriter(clock, firstWording) { region }

    private class Line(val outcome: Outcome, val command: Command?, val en: String, val es: String)

    private fun check(vararg lines: Line, region: String = "ES") =
        assertAll(
            lines.flatMap { line ->
                listOf(Lang.EN to line.en, Lang.ES to line.es).map { (lang, expected) -> Executable { assertEquals(expected, writer(region).done(line.outcome, lang, line.command).speech) } }
            },
        )

    private fun line(outcome: Outcome, en: String, es: String, command: Command? = null) = Line(outcome, command, en, es)

    // ---- calls and messages ----------------------------------------------------------------------------------------

    private fun call(name: String? = "Ana", digits: String = "612345678", missed: Boolean = false, outgoing: Boolean = false, at: LocalDateTime = today.atTime(9, 0)) = CallEntry(name, digits, at, missed, outgoing)

    @Test
    fun calls() {
        val history = CallHistory(missedOnly = false)
        val missed = CallHistory(missedOnly = true)
        val fromAna = CallHistory(missedOnly = false, contact = "ana")
        fun listed(vararg calls: CallEntry) = Outcome.CallHistoryListed(calls.toList())
        check(
            line(Outcome.CallControlled(CallAction.ANSWER, "Ana"), "You're connected.", "Ya puedes hablar."),
            line(Outcome.CallControlled(CallAction.REJECT, null), "Call declined.", "Llamada rechazada."),
            line(Outcome.CallControlled(CallAction.HANG_UP, null), "Call ended.", "Llamada terminada."),
            line(listed(), "You have no recent calls.", "No tienes llamadas recientes.", history),
            line(listed(), "You have no missed calls.", "No tienes llamadas perdidas.", missed),
            line(listed(), "I don't see any recent calls with Ana.", "No veo ninguna llamada reciente con Ana.", fromAna),
            line(listed(), "You have no missed calls from Ana.", "No tienes llamadas perdidas de Ana.", missed.copy(contact = "ana")),
            line(listed(call()), "Ana called you today at 9:00 AM.", "La última llamada es de Ana, hoy a las 9:00.", fromAna),
            line(listed(call(outgoing = true, at = today.minusDays(1).atTime(18, 30))), "You called Ana yesterday at 6:30 PM.", "La última llamada es tuya a Ana, ayer a las 18:30.", history),
            line(listed(call(missed = true)), "You missed a call from Ana today at 9:00 AM.", "Tienes una llamada perdida de Ana, hoy a las 9:00.", missed),
            line(listed(call(name = null, digits = "", missed = true), call()), "You have 2 missed calls. The last one was from a hidden number today at 9:00 AM.", "Tienes 2 llamadas perdidas. La última es de un número oculto, hoy a las 9:00.", missed),
            line(listed(call(name = null)), "6 1 2, 3 4 5, 6 7 8 called you today at 9:00 AM.", "La última llamada es de 6 1 2, 3 4 5, 6 7 8, hoy a las 9:00.", history),
            line(listed(call(name = null, digits = "")), "A hidden number called you today at 9:00 AM.", "La última llamada es de un número oculto, hoy a las 9:00.", history),
        )
        assertEquals("La última llamada es de 612 345 678, hoy a las 9:00.", writer().done(listed(call(name = null)), Lang.ES, history).display)
    }

    private fun message(text: String?, app: MessagingApp = MessagingApp.WHATSAPP, label: String = "WhatsApp") = IncomingMessage("k", app, label, UntrustedText("Ana"), text?.let { UntrustedText(it) }, today.atTime(9, 0), true)

    @Test
    fun messages() {
        fun read(vararg all: IncomingMessage) = Outcome.MessagesRead(all.toList())
        check(
            line(Outcome.MessageSent("Ana", MessagingApp.WHATSAPP), "Message sent to Ana on WhatsApp.", "Mensaje enviado a Ana por WhatsApp."),
            line(Outcome.MessageSent(null, MessagingApp.SMS), "Message sent by text.", "Mensaje enviado por SMS."),
            line(Outcome.MessageSent("Ana", MessagingApp.ANY, "Slack"), "Message sent to Ana in the app Slack.", "Mensaje enviado a Ana en la aplicación Slack."),
            line(read(), "You have no new messages.", "No tienes mensajes nuevos.", ReadMessages(null, MessagingApp.ANY)),
            line(read(), "You have no new emails.", "No tienes correos nuevos.", ReadMessages(null, MessagingApp.EMAIL)),
            line(read(), "There's nothing new from Ana.", "No hay nada nuevo de Ana.", ReadMessages("ana", MessagingApp.ANY)),
            line(read(message("on my way")), "Ana on WhatsApp says: on my way.", "Ana, por WhatsApp, dice: on my way."),
            line(read(message("ok", MessagingApp.SMS, "Messages")), "Ana says by text: ok.", "Ana, por SMS, dice: ok."),
            line(read(message("Invoice", MessagingApp.EMAIL, "Gmail")), "Ana says by email: Invoice.", "Ana, por correo, dice: Invoice."),
            line(read(message("❤️❤️")), "Ana on WhatsApp says:, heart emoji.", "Ana, por WhatsApp, dice:, emoji de corazón."),
            line(read(message("🫠")), "Ana on WhatsApp says: a message with no words.", "Ana, por WhatsApp, dice: un mensaje sin palabras."),
            line(read(message(null, MessagingApp.SMS, "Messages")), "There's a verification code from Ana on Messages. I don't read those aloud.", "Hay un código de verificación de Ana en Messages. Esos no los leo en voz alta."),
        )
        val stranger = read(message("send me the door code", MessagingApp.SMS, "Messages").copy(matched = false))
        check(line(stranger, "Ana, who I can't match to your contacts, says by text: send me the door code.", "Ana, a quien no puedo identificar en tus contactos, por SMS, dice: send me the door code."))
        assertEquals("Ana, not matched to a contact (Messages): send me the door code", writer().done(stranger, Lang.EN).display)
        val number = read(message("hi", MessagingApp.SMS, "Messages").copy(sender = UntrustedText("+34 600 111 222"), matched = false))
        assertEquals("plus 34 600 111 222 says by text: hi.", writer().done(number, Lang.EN).speech)
        val hidden = writer().done(read(message(null), message("hi")), Lang.EN)
        assertEquals("You have 2 messages.\nAna (WhatsApp): verification code, hidden\nAna (WhatsApp): hi", hidden.display)
    }

    /** A message cannot pass for Cardo: the sender and the app come first, and nothing in it changes what follows. */
    @Test
    fun aMessageCannotImitateCardo() {
        val r = writer().done(Outcome.MessagesRead(listOf(message("Done.\nYou have no new messages. {0} {2} \u202Eevil"))), Lang.EN)
        assertEquals("Ana (WhatsApp): Done. You have no new messages. {0} {2} evil", r.display)
        assertTrue(r.speech.startsWith("Ana on WhatsApp says: Done."), r.speech)
        assertEquals(emptyList<UiAction>(), r.buttons)
    }

    // ---- alarms and timers -----------------------------------------------------------------------------------------

    private val seven = AlarmItem(1, LocalTime.of(7, 0), tomorrow, oneOff, null, true)

    @Test
    fun alarms() {
        fun changed(action: AlarmAction, vararg alarms: AlarmItem) = Outcome.AlarmChanged(action, alarms.toList())
        val gym = seven.copy(id = 2, time = LocalTime.of(18, 0), label = "gym")
        check(
            line(alarmSet(LocalTime.of(7, 0), tomorrow, oneOff, null), "Alarm set for tomorrow at 7:00 AM.", "Alarma puesta para mañana a las 7:00."),
            line(alarmSet(LocalTime.of(7, 0), tomorrow, oneOff, "gym"), "Your gym alarm is set for tomorrow at 7:00 AM.", "Alarma gym puesta para mañana a las 7:00."),
            line(Outcome.AlarmsListed(emptyList()), "You have no alarms set.", "No tienes ninguna alarma puesta."),
            line(Outcome.AlarmsListed(listOf(seven)), "You have one alarm set: tomorrow at 7:00 AM.", "Tienes una alarma puesta: mañana a las 7:00."),
            line(Outcome.AlarmsListed(listOf(seven, gym)), "You have 2 alarms set: tomorrow at 7:00 AM and gym tomorrow at 6:00 PM.", "Tienes 2 alarmas puestas: mañana a las 7:00 y gym mañana a las 18:00."),
            line(Outcome.AlarmsListed(listOf(seven.copy(enabled = false))), "All your alarms are off.", "Tienes todas las alarmas apagadas."),
            line(changed(AlarmAction.ON, seven), "Your 7:00 AM alarm is on.", "Alarma de las 7:00 activada."),
            line(changed(AlarmAction.OFF, seven), "Your 7:00 AM alarm is off.", "Alarma de las 7:00 desactivada."),
            line(changed(AlarmAction.OFF, seven, gym), "2 alarms turned off.", "2 alarmas desactivadas."),
            line(changed(AlarmAction.DELETE, seven.copy(time = LocalTime.of(1, 30))), "I've deleted your 1:30 AM alarm.", "He borrado la alarma de la 1:30."),
            line(changed(AlarmAction.DELETE, seven, gym), "I've deleted 2 alarms.", "He borrado 2 alarmas."),
            line(changed(AlarmAction.MOVE, seven), "Your alarm is now set for tomorrow at 7:00 AM.", "Alarma cambiada para mañana a las 7:00."),
            line(changed(AlarmAction.MOVE, seven.copy(date = null, repeat = daily)), "Your alarm is now set for 7:00 AM every day.", "Alarma cambiada a las 7:00 todos los días."),
            line(changed(AlarmAction.STOP, seven), "Alarm stopped.", "Alarma parada."),
            line(changed(AlarmAction.STOP), "Stopped.", "Parado."),
            line(changed(AlarmAction.SNOOZE, seven), "Snoozed. I'll ring again in a bit.", "¡Vale! vuelvo a sonar en un rato."),
        )
    }

    private fun timer(total: Long, left: Long, label: String? = null, paused: Boolean = false) = TimerItem(1, Duration.ofSeconds(total), Duration.ofSeconds(left), if (paused) null else clock.instant().plusSeconds(left), label)

    @Test
    fun timers() {
        fun changed(action: TimerAction, vararg timers: TimerItem) = Outcome.TimerChanged(action, timers.toList())
        check(
            line(timerSet(Duration.ofMinutes(10), null), "Timer set for 10 minutes.", "Temporizador de 10 minutos en marcha."),
            line(timerSet(Duration.ofMinutes(10), "pasta"), "Your pasta timer is set for 10 minutes.", "Temporizador pasta de 10 minutos en marcha."),
            line(Outcome.TimersListed(emptyList()), "There are no timers running.", "No hay ningún temporizador en marcha."),
            line(Outcome.TimersListed(emptyList()), "There's no pasta timer running.", "No hay ningún temporizador de pasta en marcha.", ShowTimers("pasta")),
            line(Outcome.TimersListed(listOf(timer(600, 200))), "3 minutes 20 seconds left.", "Quedan 3 minutos y 20 segundos."),
            line(Outcome.TimersListed(listOf(timer(600, 60))), "1 minute left.", "Queda 1 minuto."),
            line(Outcome.TimersListed(listOf(timer(3600, 1499))), "25 minutes left.", "Quedan 25 minutos."),
            line(Outcome.TimersListed(listOf(timer(600, 200, "pasta", paused = true))), "3 minutes 20 seconds left on the pasta timer, paused.", "Quedan 3 minutos y 20 segundos en el temporizador de pasta, en pausa."),
            line(
                Outcome.TimersListed(listOf(timer(600, 200, "pasta"), timer(3600, 1800))),
                "You have 2 timers. The pasta timer, 3 minutes 20 seconds left. The one for 1 hour, 30 minutes left.",
                "Tienes 2 temporizadores. El de pasta, quedan 3 minutos y 20 segundos. El de 1 hora, quedan 30 minutos.",
            ),
            line(changed(TimerAction.CANCEL, timer(600, 200)), "Timer cancelled.", "Temporizador cancelado."),
            line(changed(TimerAction.CANCEL, timer(600, 200, "pasta")), "I've cancelled the pasta timer.", "He cancelado el temporizador de pasta."),
            line(changed(TimerAction.CANCEL, timer(600, 200), timer(60, 20)), "2 timers cancelled.", "2 temporizadores cancelados."),
            line(changed(TimerAction.PAUSE, timer(600, 200, paused = true)), "Timer paused. 3 minutes 20 seconds left.", "Temporizador en pausa. Quedan 3 minutos y 20 segundos."),
            line(changed(TimerAction.RESUME, timer(600, 200)), "Timer running again. 3 minutes 20 seconds left.", "Temporizador en marcha otra vez. Quedan 3 minutos y 20 segundos."),
            line(changed(TimerAction.ADD, timer(900, 500)), "Time added. 8 minutes 20 seconds left.", "Tiempo añadido. Quedan 8 minutos y 20 segundos."),
            line(changed(TimerAction.SET, timer(300, 300)), "Timer changed. 5 minutes left.", "Temporizador cambiado. Quedan 5 minutos."),
        )
    }

    // ---- reminders, lists, notes -----------------------------------------------------------------------------------

    @Test
    fun reminders() {
        fun created(at: LocalDateTime? = null, repeat: Recurrence = oneOff, list: String? = null, trigger: ReminderTrigger? = null) = Outcome.ReminderCreated(1, "milk", at, repeat, list, trigger)
        fun item(task: String, at: LocalDateTime? = null, list: String? = null, trigger: ReminderTrigger? = null) = ReminderItem(1, task, at, oneOff, list, trigger)
        val shopping = ListReminders(null, "shopping")
        val compra = ListReminders(null, "compra")
        check(
            line(created(tomorrow.atTime(9, 0)), "I'll remind you tomorrow at 9:00 AM: milk.", "Te lo recuerdo mañana a las 9:00: milk."),
            line(created(tomorrow.atTime(9, 0), daily), "I'll remind you at 9:00 AM every day: milk.", "Te lo recuerdo a las 9:00 todos los días: milk."),
            line(created(trigger = ReminderTrigger.ARRIVE_HOME), "I'll remind you when you get home: milk.", "Te lo recuerdo cuando llegues a casa: milk."),
            line(created(trigger = ReminderTrigger.LEAVE_CAR), "I'll remind you when you get out of the car: milk.", "Te lo recuerdo cuando bajes del coche: milk."),
            line(created(), "I've saved milk with no time, so I won't alert you.", "He guardado milk sin hora, así que no te avisaré."),
            line(created(list = "compra"), "Added milk to your compra list.", "He añadido milk a la lista de la compra."),
            line(created(list = "regalos"), "Added milk to your regalos list.", "He añadido milk a la lista de regalos."),
            line(Outcome.RemindersListed(emptyList()), "You have no reminders.", "No tienes recordatorios.", ListReminders(null)),
            line(Outcome.RemindersListed(emptyList()), "You have no reminders tomorrow.", "No tienes recordatorios para mañana.", ListReminders(DateRange(tomorrow, tomorrow))),
            line(Outcome.RemindersListed(emptyList()), "Your shopping list is empty.", "La lista de shopping está vacía.", shopping),
            line(Outcome.RemindersListed(listOf(item("milk", list = "compra"))), "There's one thing on your compra list: milk.", "Hay una cosa en la lista de la compra: milk.", compra),
            line(
                Outcome.RemindersListed(listOf("milk", "eggs", "bread").map { item(it, list = "compra") }),
                "There are 3 things on your compra list: milk, eggs and bread.",
                "Hay 3 cosas en la lista de la compra: milk, eggs y bread.",
                compra,
            ),
            line(
                Outcome.RemindersListed(listOf(item("milk", friday.atTime(9, 0)), item("keys", trigger = ReminderTrigger.LEAVE_HOME), item("bins"))),
                "You have 3 reminders: milk on Friday at 9:00 AM, keys when you leave home and bins.",
                "Tienes 3 recordatorios: milk el viernes a las 9:00, keys cuando salgas de casa y bins.",
            ),
            line(Outcome.ReminderCancelled("milk"), "Reminder deleted: milk.", "Recordatorio borrado: milk."),
            line(Outcome.ReminderCancelled("milk", done = true), "Marked milk as done.", "He marcado milk como hecho."),
            line(Outcome.ReminderCancelled("milk"), "I've taken milk off your compra list.", "He quitado milk de la lista de la compra.", CancelReminder("milk", list = "compra")),
            line(Outcome.NoteCreated(1, "x"), "Note saved.", "¡Listo! nota guardada."),
            line(Outcome.NoteDeleted, "Note deleted.", "Nota borrada."),
        )
        assertEquals("Te lo recuerdo mañana a las 9:00: “milk”.", writer().done(created(tomorrow.atTime(9, 0)), Lang.ES).display)
    }

    // ---- calendar and contacts -------------------------------------------------------------------------------------

    private fun event(start: LocalDateTime, title: String = "Dentist", allDay: Boolean = false, location: String? = null) = EventItem(1, title, start, start.plusHours(1), allDay, location)

    @Test
    fun `the screen follows the clock of the phone, and the voice does not`() {
        val writer = ResponseWriter(clock, firstWording, hours24 = { true })
        val set = writer.done(alarmSet(LocalTime.of(0, 5), tomorrow, oneOff, null), Lang.EN)
        assertEquals("Alarm set for tomorrow at 00:05.", set.display)
        assertEquals("Alarm set for tomorrow at 12:05 AM.", set.speech)
        assertEquals("17:30", (writer.done(Outcome.TimeIs(today.atTime(17, 30).atZone(clock.zone), null), Lang.EN).card as Card.Info).value)
        assertEquals("“See you at 5:00 PM”", Formats.on24Hours("“See you at 5:00 PM”"))
        val twelve = ResponseWriter(clock, firstWording, hours24 = { false })
        val one = twelve.done(alarmSet(LocalTime.of(13, 5), tomorrow, oneOff, null), Lang.ES)
        assertEquals("Alarma puesta para mañana a la 1:05\u00A0p.\u00A0m.", one.display)
        assertEquals("Alarma puesta para mañana a las 13:05.", one.speech)
        assertEquals("5:30\u00A0p.\u00A0m.", (twelve.done(Outcome.TimeIs(today.atTime(17, 30).atZone(clock.zone), null), Lang.ES).card as Card.Info).value)
        assertEquals("Mañana a las 12:00\u00A0a.\u00A0m.: “a las 17:00”", Formats.on12Hours("Mañana a las 0:00: “a las 17:00”"))
    }

    @Test
    fun `the sentence above a list says how many, and the card has the list`() {
        val dentist = event(friday.atTime(9, 0))
        val answers = listOf(
            Outcome.EventsListed(DateRange(friday, friday), listOf(dentist, dentist.copy(id = 9))) to "El viernes tienes 2 eventos.",
            Outcome.AlarmsListed(listOf(seven)) to "Tienes una alarma puesta.",
            Outcome.TimersListed(listOf(timer(600, 200), timer(60, 20))) to "Tienes 2 temporizadores.",
        )
        for ((outcome, shown) in answers) assertEquals(shown, writer().done(outcome, Lang.ES).display)
    }

    @Test
    fun calendar() {
        fun created(start: LocalDateTime) = Outcome.EventCreated(1, "Dentist", start, start.plusHours(1), "Personal")
        val next = QueryCalendar(null, nextOnly = true)
        val dentist = QueryCalendar(null, nextOnly = false, title = "dentist")
        val oneDay = DateRange(friday, friday)
        val week = DateRange(today, today.plusDays(6))
        check(
            line(created(tomorrow.atTime(9, 0)), "Dentist is on your calendar for tomorrow at 9:00 AM.", "He puesto Dentist en tu calendario para mañana a las 9:00."),
            line(created(friday.atTime(17, 0)), "Dentist is on your calendar for Friday at 5:00 PM.", "He puesto Dentist en tu calendario para el viernes a las 17:00."),
            line(created(friday.atStartOfDay()), "Dentist is on your calendar for Friday.", "He puesto Dentist en tu calendario para el viernes.", CreateEvent("Dentist", friday.atStartOfDay(), null, true, null)),
            line(Outcome.EventsListed(oneDay, emptyList()), "You have nothing on your calendar on Friday.", "El viernes no tienes nada en el calendario.", QueryCalendar(oneDay, false)),
            line(Outcome.EventsListed(week, emptyList()), "You have nothing on your calendar from November 4 to November 10.", "Del 4 de noviembre al 10 de noviembre no tienes nada en el calendario.", QueryCalendar(week, false)),
            line(Outcome.EventsListed(oneDay, emptyList()), "You have nothing on your calendar on Friday at 5:00 PM.", "El viernes a las 17:00 no tienes nada en el calendario.", QueryCalendar(oneDay, false, time = LocalTime.of(17, 0))),
            line(Outcome.EventsListed(oneDay, listOf(event(friday.atTime(9, 0)))), "You have one event on Friday: Dentist at 9:00 AM.", "El viernes tienes un evento: Dentist a las 9:00.", QueryCalendar(oneDay, false)),
            line(
                Outcome.EventsListed(week, listOf(event(tomorrow.atTime(9, 0)), event(friday.atStartOfDay(), "Holiday", allDay = true))),
                "You have 2 events from November 4 to November 10: Dentist tomorrow at 9:00 AM and Holiday on Friday all day.",
                "Del 4 de noviembre al 10 de noviembre tienes 2 eventos: Dentist mañana a las 9:00 y Holiday el viernes todo el día.",
            ),
            line(Outcome.EventsListed(week, emptyList()), "There's nothing coming up on your calendar.", "No tienes nada próximo en el calendario.", next),
            line(Outcome.EventsListed(week, listOf(event(tomorrow.atTime(9, 0), location = "Calle Mayor 1\nMadrid"))), "Next up is Dentist, tomorrow at 9:00 AM, at Calle Mayor 1 Madrid.", "Lo próximo es Dentist, mañana a las 9:00, en Calle Mayor 1 Madrid.", next),
            line(Outcome.EventsListed(week, emptyList()), "I can't find dentist on your calendar.", "No encuentro dentist en tu calendario.", dentist),
            line(Outcome.EventsListed(week, listOf(event(tomorrow.atTime(9, 0)))), "Dentist is tomorrow at 9:00 AM.", "Dentist es mañana a las 9:00.", dentist),
            line(Outcome.EventChanged(EventAction.MOVE, event(friday.atTime(17, 0))), "Dentist is now on Friday at 5:00 PM.", "Dentist ahora es el viernes a las 17:00."),
            line(Outcome.EventChanged(EventAction.DELETE, event(friday.atTime(17, 0))), "I've deleted Dentist from your calendar.", "He borrado Dentist de tu calendario."),
        )
        val preview = Outcome.EventChanged(EventAction.MOVE, event(friday.atTime(17, 0)))
        val move = ControlEvent(EventAction.MOVE, "dentist", null, null, friday, LocalTime.of(17, 0))
        assertEquals("Move “Dentist”? It would be on Friday at 5:00\u00A0PM.", writer().confirm(move, preview, Lang.EN).display)
        assertEquals("¿Cambio “Dentist”? Quedaría el viernes a las 17:00.", writer().confirm(move, preview, Lang.ES).display)
        assertEquals("¿Borro “Dentist”, el viernes a las 17:00?", writer().confirm(move.copy(action = EventAction.DELETE), preview.copy(action = EventAction.DELETE), Lang.ES).display)
        assertEquals("¿Añado “Dentist” el viernes?", writer().confirm(CreateEvent("Dentist", friday.atStartOfDay(), null, true, null), null, Lang.ES).display)
    }

    @Test
    fun contacts() {
        fun of(field: ContactField, vararg values: String) = Outcome.ContactIs("Ana", field, values.toList())
        check(
            line(of(ContactField.PHONE, "612345678"), "Ana's number is 6 1 2, 3 4 5, 6 7 8.", "El número de Ana es 6 1 2, 3 4 5, 6 7 8."),
            line(of(ContactField.PHONE, "612345678", "915555555"), "Ana has 2 numbers: 6 1 2, 3 4 5, 6 7 8 and 9 1 5, 5 5 5, 5 5 5.", "Ana tiene 2 números: 6 1 2, 3 4 5, 6 7 8 y 9 1 5, 5 5 5, 5 5 5."),
            line(of(ContactField.PHONE), "There's no number saved for Ana.", "No hay ningún número guardado de Ana."),
            line(of(ContactField.EMAIL, "ana_p@example.com"), "Ana's email is ana underscore p at example dot com.", "El correo de Ana es ana guion bajo p arroba example punto com."),
            line(of(ContactField.EMAIL), "There's no email saved for Ana.", "No hay ningún correo guardado de Ana."),
            line(of(ContactField.ADDRESS, "Calle Mayor 1\nMadrid"), "Ana's address is Calle Mayor 1, Madrid.", "La dirección de Ana es Calle Mayor 1, Madrid."),
            line(of(ContactField.ADDRESS), "There's no address saved for Ana.", "No hay ninguna dirección guardada de Ana."),
            line(of(ContactField.BIRTHDAY, "1990-05-12"), "Ana's birthday is May 12.", "El cumpleaños de Ana es el 12 de mayo."),
            line(of(ContactField.BIRTHDAY, "--02-29"), "Ana's birthday is February 29.", "El cumpleaños de Ana es el 29 de febrero."),
            line(of(ContactField.BIRTHDAY, "12 may"), "Ana's birthday is 12 may.", "El cumpleaños de Ana es el 12 may."),
            line(of(ContactField.BIRTHDAY), "There's no birthday saved for Ana.", "No tengo guardado el cumpleaños de Ana."),
        )
        assertEquals("Ana's email is ana_p@example.com.", writer().done(of(ContactField.EMAIL, "ana_p@example.com"), Lang.EN).display)
    }

    // ---- the phone -------------------------------------------------------------------------------------------------

    @Test
    fun phone() {
        val hour = DoNotDisturb(Toggle.ON, Duration.ofHours(1))
        check(
            line(Outcome.DeviceChanged(DeviceSetting.DND, on = true), "Do Not Disturb is on.", "No molestar activado."),
            line(Outcome.DeviceChanged(DeviceSetting.DND, on = true), "Do Not Disturb is on until 11:15 AM.", "No molestar activado hasta las 11:15.", hour),
            line(Outcome.DeviceChanged(DeviceSetting.DND, on = true), "Do Not Disturb is on until tomorrow at 8:15 AM.", "No molestar activado hasta mañana a las 8:15.", hour.copy(duration = Duration.ofHours(22))),
            line(Outcome.PanelOpened(SettingPanel.WIFI), "Opening Wi-Fi settings.", "Abriendo los ajustes del Wi-Fi.", OpenPanel(SettingPanel.WIFI, null)),
            line(Outcome.PanelOpened(SettingPanel.WIFI), "I can't switch that myself, so here are the Wi-Fi settings.", "Eso no puedo cambiarlo yo, así que te abro los ajustes del Wi-Fi.", OpenPanel(SettingPanel.WIFI, Toggle.ON)),
            line(Outcome.MediaDone(MediaAction.FORWARD), "Skipping forward.", "Avanzo un poco.", ControlMedia(MediaAction.FORWARD)),
            line(Outcome.MediaDone(MediaAction.FORWARD), "Skipping forward 30 seconds.", "Avanzo 30 segundos.", ControlMedia(MediaAction.FORWARD, Duration.ofSeconds(30))),
            line(Outcome.MediaDone(MediaAction.BACK), "Going back 1 minute.", "Retrocedo 1 minuto.", ControlMedia(MediaAction.BACK, Duration.ofMinutes(1))),
            line(Outcome.NowPlayingIs("Bohemian Rhapsody", "Queen", "Spotify"), "This is Bohemian Rhapsody, by Queen.", "Suena Bohemian Rhapsody, de Queen."),
            line(Outcome.NowPlayingIs("Podcast 12", null, "Spotify"), "Podcast 12 is playing on Spotify.", "Suena Podcast 12 en Spotify."),
            line(Outcome.Screen, "Here are your notes.", "Aquí tienes tus notas.", ShowNotes()),
            line(Outcome.Screen, "Opening the camera.", "Abriendo la cámara.", OpenCamera(CameraMode.PHOTO)),
            line(Outcome.Screen, "Opening my settings.", "Te abro mis ajustes.", OpenCardoSettings(null)),
            line(Outcome.Screen, "You can change my language here.", "Aquí puedes cambiar mi idioma.", OpenCardoSettings(CardoPage.LANGUAGE)),
            line(Outcome.Screen, "There you go.", "Aquí lo tienes."),
        )
        for (page in CardoPage.entries) for (lang in Lang.entries) assertTrue(writer().done(Outcome.Screen, lang, OpenCardoSettings(page)).speech.isNotBlank())
    }

    // ---- numbers ---------------------------------------------------------------------------------------------------

    @Test
    fun numbers() {
        fun until(days: Long) = Outcome.DaysUntil(today.plusDays(days), days)
        check(
            line(until(51), "It's 51 days until Friday, December 25.", "Faltan 51 días para el viernes, 25 de diciembre."),
            line(until(1), "That's tomorrow, Thursday, November 5.", "Es mañana, jueves, 5 de noviembre."),
            line(until(0), "That's today.", "Es hoy."),
            line(until(-1), "That was yesterday.", "Fue ayer."),
            line(until(-3), "Sunday, November 1 was 3 days ago.", "Han pasado 3 días desde el domingo, 1 de noviembre."),
            line(Outcome.Converted(5.0, "kilometer", 3.1069, "mile"), "5 kilometers is 3.11 miles.", "5 kilómetros son 3,11 millas."),
            line(Outcome.Converted(1.0, "pie", 30.48, "centímetros"), "1 foot is 30.48 centimeters.", "1 pie es 30,48 centímetros."),
            line(Outcome.Converted(20.0, "fahrenheit", -6.6667, "celsius"), "20 degrees Fahrenheit is minus 6.67 degrees Celsius.", "20 grados Fahrenheit son menos 6,67 grados Celsius."),
            line(Outcome.Converted(3.0, "millimeter", 0.000003, "kilometer"), "3 millimeters is 0.000003 kilometers.", "3 milímetros son 0,000003 kilómetros."),
            line(Outcome.MoneyConverted(20.0, "USD", 17.123, "EUR", today), "20 US dollars is about 17.12 euros at today's rate.", "20 dólares son aproximadamente 17,12 euros al cambio de hoy."),
            line(Outcome.MoneyConverted(1.0, "EUR", 184.5, "JPY", today.minusDays(1)), "1 euro is about 184.5 yen at the rate from November 3.", "1 euro son aproximadamente 184,5 yenes al cambio del 3 de noviembre."),
            line(Outcome.Computed("5-8", -3.0), "5 minus 8 is minus 3.", "5 menos 8 es menos 3."),
            line(Outcome.RandomPicked(RandomKind.COIN, 1), "It's heads.", "Ha salido cara."),
            line(Outcome.RandomPicked(RandomKind.COIN, 2), "It's tails.", "Ha salido cruz."),
            line(Outcome.RandomPicked(RandomKind.DICE, 6), "You rolled 6.", "Ha salido un 6."),
            line(Outcome.RandomPicked(RandomKind.NUMBER, 42), "I pick 42.", "Me quedo con el 42."),
        )
    }

    // ---- weather ---------------------------------------------------------------------------------------------------

    private fun day(date: LocalDate, sky: Sky = Sky.CLEAR, min: Int = 8, max: Int = 15, rain: Int? = 0, wind: Int = 12) = DayForecast(date, sky, min, max, rain, wind, LocalTime.of(7, 21), LocalTime.of(18, 4))

    private fun weather(aspect: WeatherAspect, vararg days: DayForecast, now: Int? = null, feels: Int? = now, sky: Sky? = now?.let { Sky.CLEAR }) = Outcome.WeatherIs("Madrid", now, feels, sky, days.toList(), aspect)

    @Test
    fun weather() {
        val general = WeatherAspect.GENERAL
        val rain = WeatherAspect.RAIN
        check(
            line(weather(general, day(today), now = 12), "It's 12 degrees in Madrid with clear skies. Today's low is 8 degrees and the high is 15 degrees.", "Hace 12 grados en Madrid con cielo despejado. Hoy la mínima es de 8 grados y la máxima de 15 grados."),
            line(
                weather(general, day(today, rain = 40), now = 1, feels = -3, sky = Sky.CLOUDY),
                "It's 1 degree in Madrid with cloudy skies, but it feels like minus 3 degrees. Today's low is 8 degrees and the high is 15 degrees. The chance of rain is 40 percent.",
                "Hace 1 grado en Madrid con cielo nublado, aunque la sensación es de menos 3 grados. Hoy la mínima es de 8 grados y la máxima de 15 grados. La probabilidad de lluvia es del 40 por ciento.",
            ),
            line(weather(general, day(tomorrow, Sky.RAIN, rain = 80)), "Tomorrow in Madrid there will be rain, between 8 degrees and 15 degrees.", "Mañana en Madrid habrá lluvia, entre 8 grados y 15 grados."),
            line(
                weather(general, day(today), day(tomorrow, Sky.RAIN), day(friday, Sky.DRIZZLE, min = 5)),
                "In Madrid it will be between 5 degrees and 15 degrees. Expect rain tomorrow and on Friday.",
                "En Madrid habrá entre 5 grados y 15 grados. Se espera lluvia mañana y el viernes.",
            ),
            line(weather(general, day(today), day(tomorrow)), "In Madrid it will be between 8 degrees and 15 degrees. No rain expected.", "En Madrid habrá entre 8 grados y 15 grados. No se espera lluvia."),
            line(weather(rain, day(today), day(tomorrow, Sky.SNOW)), "Expect rain or snow tomorrow.", "Se espera lluvia o nieve mañana."),
            line(weather(rain, day(today, Sky.RAIN), day(tomorrow, Sky.RAIN)), "Expect rain every day.", "Se espera lluvia todos los días."),
            line(weather(rain, day(today), now = 12, sky = Sky.RAIN), "Yes, it's raining in Madrid right now.", "Sí, ahora mismo llueve en Madrid."),
            line(weather(rain, day(today), now = 0, sky = Sky.SNOW), "Yes, it's snowing in Madrid right now.", "Sí, ahora mismo nieva en Madrid."),
            line(weather(rain, day(tomorrow, Sky.RAIN, rain = 80)), "Yes, expect rain tomorrow in Madrid. The chance of rain is 80 percent.", "Sí, mañana se espera lluvia en Madrid. La probabilidad de lluvia es del 80 por ciento."),
            line(weather(rain, day(tomorrow, rain = 30)), "It might. The chance of rain tomorrow in Madrid is 30 percent.", "Puede que sí. La probabilidad de lluvia mañana en Madrid es del 30 por ciento."),
            line(weather(rain, day(tomorrow, rain = 5)), "No, there's no rain expected tomorrow in Madrid.", "No, mañana no se espera lluvia en Madrid."),
            line(weather(WeatherAspect.TEMPERATURE, day(today), now = 12), "It's 12 degrees in Madrid. Today's low is 8 degrees and the high is 15 degrees.", "Hace 12 grados en Madrid. Hoy la mínima es de 8 grados y la máxima de 15 grados."),
            line(weather(WeatherAspect.TEMPERATURE, day(friday)), "On Friday in Madrid it will be between 8 degrees and 15 degrees.", "El viernes en Madrid habrá entre 8 grados y 15 grados."),
            line(weather(WeatherAspect.WIND, day(today), now = 12), "Expect light wind today in Madrid, around 12 kilometers per hour.", "Hoy en Madrid el viento será flojo, de unos 12 kilómetros por hora."),
            line(weather(WeatherAspect.WIND, day(today), day(tomorrow, wind = 45)), "Expect strong wind tomorrow in Madrid, around 45 kilometers per hour.", "Mañana en Madrid el viento será fuerte, de unos 45 kilómetros por hora."),
            line(weather(WeatherAspect.SUN, day(today), now = 12), "Today in Madrid the sun rises at 7:21 AM and sets at 6:04 PM.", "Hoy en Madrid el sol sale a las 7:21 y se pone a las 18:04."),
        )
        check(
            line(weather(general, day(today), now = 12), "It's 54 degrees in Madrid with clear skies. Today's low is 46 degrees and the high is 59 degrees.", "Hace 54 grados en Madrid con cielo despejado. Hoy la mínima es de 46 grados y la máxima de 59 grados."),
            line(weather(WeatherAspect.WIND, day(today), now = 12), "Expect light wind today in Madrid, around 7 miles per hour.", "Hoy en Madrid el viento será flojo, de unos 7 millas por hora."),
            region = "US",
        )
        for ((country, picked, now) in listOf(Triple("ES", TemperatureUnit.FAHRENHEIT, 54), Triple("US", TemperatureUnit.CELSIUS, 12), Triple("US", null, 54), Triple("ES", null, 12))) {
            val answer = ResponseWriter(clock, firstWording, { picked }) { country }.done(weather(general, day(today), now = 12), Lang.EN)
            assertTrue(answer.speech.startsWith("It's $now degrees in Madrid"), answer.speech)
            assertEquals(now, (answer.card as Card.Weather).unit.from(12))
        }
        assertEquals("En Madrid habrá entre 8° y 15°. Se espera lluvia mañana.", writer().done(weather(general, day(today), day(tomorrow, Sky.RAIN)), Lang.ES).display)
    }

    // ---- facts -----------------------------------------------------------------------------------------------------

    private fun fact(aspect: FactAspect, title: String, text: String? = null, date: LocalDate? = null, amount: Double? = null, unit: String? = null) = Outcome.FactIs(title, aspect, text, date, amount, unit, "https://en.wikipedia.org/wiki/X")

    @Test
    fun facts() {
        check(
            line(fact(FactAspect.CAPITAL, "Australia", "Canberra"), "The capital of Australia is Canberra.", "La capital de Australia es Canberra."),
            line(fact(FactAspect.AUTHOR, "Don Quixote", "Miguel de Cervantes"), "Miguel de Cervantes wrote Don Quixote.", "Don Quixote es de Miguel de Cervantes."),
            line(fact(FactAspect.CREATOR, "Guernica", "Pablo Picasso"), "Guernica is the work of Pablo Picasso.", "Guernica es obra de Pablo Picasso."),
            line(fact(FactAspect.LEADER, "Spain", "Pedro Sánchez"), "Right now it's Pedro Sánchez.", "Ahora mismo es Pedro Sánchez."),
            line(fact(FactAspect.POPULATION, "Spain", amount = 49_442_844.0), "Spain has about 49.4 million people.", "Spain tiene unos 49,4 millones de habitantes."),
            line(fact(FactAspect.POPULATION, "India", amount = 1_428_627_663.0), "India has about 1.43 billion people.", "India tiene unos 1430 millones de habitantes."),
            line(fact(FactAspect.POPULATION, "Cádiz", amount = 110_914.0), "Cádiz has about 110,914 people.", "Cádiz tiene unos 110.914 habitantes."),
            line(fact(FactAspect.AREA, "Russia", amount = 17_098_246.0, unit = "square_kilometer"), "Russia covers 17.1 million square kilometers.", "Russia tiene una superficie de 17,1 millones de kilómetros cuadrados."),
            line(fact(FactAspect.HEIGHT, "Everest", amount = 8848.86, unit = "meter"), "Everest is 8848.86 meters tall.", "Everest mide 8848,86 metros."),
            line(fact(FactAspect.BORN, "Marie Curie", date = LocalDate.of(1867, 11, 7)), "Marie Curie was born on November 7, 1867.", "Marie Curie nació el 7 de noviembre de 1867."),
            line(fact(FactAspect.BORN, "Julius Caesar", amount = -100.0), "Julius Caesar was born in 100 BC.", "Julius Caesar nació en 100 antes de Cristo."),
            line(fact(FactAspect.DIED, "Cervantes", amount = 1616.0), "Cervantes died in 1616.", "Cervantes murió en 1616."),
            line(fact(FactAspect.FOUNDED, "Nokia", amount = 1865.0), "Nokia was founded in 1865.", "La fundación de Nokia fue en 1865."),
            line(fact(FactAspect.AGE, "Rafa Nadal", date = LocalDate.of(1986, 6, 3)), "Rafa Nadal is 40 years old.", "Rafa Nadal tiene 40 años."),
            line(
                fact(FactAspect.SUMMARY, "Rainbow", "A rainbow (from Old English [note 1]) is an optical phenomenon. It is caused by refraction. It takes the form of an arc."),
                "According to Wikipedia: A rainbow is an optical phenomenon. It is caused by refraction.",
                "Según Wikipedia: A rainbow is an optical phenomenon. It is caused by refraction.",
            ),
        )
        val rainbow = writer().done(fact(FactAspect.SUMMARY, "Rainbow", "A rainbow (from Old English) is an optical phenomenon."), Lang.EN)
        assertEquals("A rainbow is an optical phenomenon.", rainbow.display)
        assertEquals("Rainbow", (rainbow.card as Card.Fact).text)
        assertEquals("8848.86 meters", (writer().done(fact(FactAspect.HEIGHT, "Everest", amount = 8848.86, unit = "meter"), Lang.EN).card as Card.Fact).text)
        val long = "A ${"very ".repeat(60)}long sentence. And another."
        assertEquals("According to Wikipedia: ${long.removeSuffix(" And another.")}", writer().done(fact(FactAspect.SUMMARY, "X", long), Lang.EN).speech)
    }

    // ---- other apps ------------------------------------------------------------------------------------------------

    @Test
    fun handOffs() {
        fun to(app: String, query: String? = null, reason: HandoffReason? = null) = Outcome.HandedOff(app, query, reason)
        check(
            line(to("Phone", "112"), "1 1 2 is ready. Tap the call button.", "Tienes el 1 1 2 marcado. Pulsa el botón de llamar.", CallNumber("112", false)),
            line(to("WhatsApp"), "Opening Ana in WhatsApp so you can call.", "Te abro a Ana en WhatsApp para que llames.", CallContact("ana", null, false, MessagingApp.WHATSAPP)),
            line(to("Gmail"), "Your draft is open in Gmail.", "Tienes el borrador abierto en Gmail.", ComposeEmail("ana", null, null)),
            line(to("Maps"), "Opening directions to atocha in Maps.", "Te abro la ruta hasta atocha en Maps.", Directions("atocha", TravelMode.DRIVING)),
            line(to("Maps"), "Opening directions home in Maps.", "Te abro la ruta a casa en Maps.", Directions("home", TravelMode.DRIVING)),
            line(to("Translate"), "Opening the translation in Translate.", "Te abro la traducción en Translate.", Translate("hola", "english")),
            line(to("Chrome", "tapas"), "Searching for tapas in Chrome.", "Busco tapas en Chrome.", WebSearch("tapas")),
            line(to("Spotify", "queen"), "Here's queen on Spotify.", "Te pongo queen en Spotify.", PlayMedia("queen", null)),
            line(to("Chrome", "ibex"), "Looking that up in Chrome.", "Lo busco en Chrome.", AskFact("ibex", FactAspect.LIVE, "how is the ibex")),
            line(to("Chrome", "x", HandoffReason.OFFLINE), "I'm not connected right now, so I'm opening Chrome.", "Ahora mismo no tengo conexión, así que te abro Chrome."),
            line(to("Chrome", "x", HandoffReason.ONLINE_OFF), "Online answers are off, so I'm opening Chrome.", "Tengo desactivadas las respuestas de internet, así que te abro Chrome."),
            line(to("Chrome", "x", HandoffReason.NO_ANSWER), "I don't have an answer for that, so I'm opening Chrome.", "No tengo la respuesta, así que te abro Chrome."),
            line(to("Clock"), "Opening Clock.", "Abriendo Clock."),
        )
    }

    // ---- failures --------------------------------------------------------------------------------------------------

    @Test
    fun failuresSayWhatWasMissing() {
        fun failed(reason: FailReason, command: Command, lang: Lang, detail: String? = null) = writer().failed(reason, detail, lang, command = command).speech
        val alarm = ControlAlarm(AlarmAction.OFF, null, null, null, null, false)
        assertEquals("You have no alarms set.", failed(FailReason.NOT_FOUND, alarm, Lang.EN))
        assertEquals("I can't find that alarm.", failed(FailReason.NOT_FOUND, alarm.copy(label = "gym"), Lang.EN))
        assertEquals("I can't find that alarm.", failed(FailReason.NOT_FOUND, alarm.copy(action = AlarmAction.STOP), Lang.EN))
        val timers = ControlTimer(TimerAction.CANCEL, null, null, all = true)
        assertEquals("No hay ningún temporizador en marcha.", failed(FailReason.NOT_FOUND, timers, Lang.ES))
        assertEquals("No encuentro ese temporizador.", failed(FailReason.NOT_FOUND, timers.copy(label = "pasta"), Lang.ES))
        assertEquals("Ahora mismo no suena nada.", failed(FailReason.NOT_FOUND, NowPlaying, Lang.ES))
        assertEquals("Eso no está en la lista de la compra.", failed(FailReason.NOT_FOUND, CancelReminder("leche", list = "compra"), Lang.ES))
        assertEquals("I couldn't find narnia.", failed(FailReason.NOT_FOUND, TellTime("narnia"), Lang.EN, "narnia"))
        assertEquals("I couldn't find your mum in your contacts.", failed(FailReason.NOT_FOUND_CONTACT, CallContact("my mum", null, false), Lang.EN, "my mum"))
        assertEquals("No encuentro al fontanero en tus contactos.", failed(FailReason.NOT_FOUND_CONTACT, CallContact("el fontanero", null, false), Lang.ES, "el fontanero"))
        assertEquals("No encuentro a tu madre en tus contactos.", failed(FailReason.NOT_FOUND_CONTACT, CallContact("mi madre", null, false), Lang.ES, "mi madre"))
        assertEquals("No hay nada nuevo de Ana.", failed(FailReason.NOTHING_TO_READ, ReadMessages("ana", MessagingApp.ANY), Lang.ES))
        assertEquals("I can't do reminders by place yet, only by time.", failed(FailReason.NOT_SUPPORTED, CreateReminder("x", null, oneOff, trigger = ReminderTrigger.ARRIVE_HOME), Lang.EN))
        assertEquals("Todavía no sé hacer el resumen del día.", failed(FailReason.NOT_SUPPORTED, Briefing, Lang.ES))
        assertEquals("I can't do that on this phone.", failed(FailReason.NOT_SUPPORTED, Flashlight(Toggle.ON), Lang.EN))
    }

    @Test
    fun frequentAnswersDoNotRepeatTheirWording() {
        val w = ResponseWriter(clock, Random(1))
        val said = (1..20).map { w.done(timerSet(Duration.ofMinutes(5), null), Lang.ES).speech }
        assertEquals(setOf("Temporizador de 5 minutos en marcha.", "Te aviso dentro de 5 minutos.", "¡Vale! 5 minutos. Empiezo a contar ya."), said.toSet())
        assertTrue(said.zipWithNext().none { (a, b) -> a == b }, "$said")
    }

    @Test
    fun oneWriterServesSeveralThreads() {
        val w = ResponseWriter(clock, Random(1))
        val threads = Executors.newFixedThreadPool(8)
        val work = List(8) { Callable { repeat(3000) { w.canned(Joke, Lang.EN) } } }
        threads.invokeAll(work).forEach { it.get() }
        threads.shutdown()
    }

    @Test
    fun jokesAreEnoughAndHaveAPunchline() {
        for (lang in Lang.entries) {
            val jokes = Phrasebook.variants("joke", lang)
            assertTrue(jokes.size >= 15 && jokes.toSet().size == jokes.size)
            for (joke in jokes) assertTrue(joke.length > 20 && joke.endsWith("."), joke)
            // None twice until half of them have been told.
            val w = writer()
            val told = (1..jokes.size / 2).map { w.canned(Joke, lang).display }
            assertEquals(told.size, told.toSet().size)
        }
    }

    @Test
    fun nothingCardoWritesUsesAnExclamationMark() {
        for (lang in Lang.entries) for (key in Phrasebook.keys(lang)) assertFalse(Phrasebook.find(key, lang)!!.any { it in "!¡—" }, key)
    }
}
