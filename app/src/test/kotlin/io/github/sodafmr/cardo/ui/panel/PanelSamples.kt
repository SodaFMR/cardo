package io.github.sodafmr.cardo.ui.panel

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.AlarmItem
import io.github.sodafmr.cardo.brain.schema.CallEntry
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.DayForecast
import io.github.sodafmr.cardo.brain.schema.EventItem
import io.github.sodafmr.cardo.brain.schema.IncomingMessage
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.NumberLabel
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.ReminderItem
import io.github.sodafmr.cardo.brain.schema.Response
import io.github.sodafmr.cardo.brain.schema.Sky
import io.github.sodafmr.cardo.brain.schema.TemperatureUnit
import io.github.sodafmr.cardo.brain.schema.TimerItem
import io.github.sodafmr.cardo.brain.schema.UiAction
import io.github.sodafmr.cardo.brain.schema.UntrustedText
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Realistic panel content for tests and goldens, pinned to Tuesday 3 November 2026, 10:15 in Madrid. */
internal object PanelSamples {
    val zone: ZoneId = ZoneId.of("Europe/Madrid")
    val today: LocalDate = LocalDate.of(2026, 11, 3)
    val now: LocalDateTime = today.atTime(10, 15)
    val clock: Clock = Clock.fixed(now.atZone(zone).toInstant(), zone)

    private val weekdays = Recurrence(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY))
    private val once = Recurrence(emptySet())
    private fun at(day: Long, h: Int, m: Int): LocalDateTime = today.plusDays(day).atTime(h, m)

    /** A timer of [total] minutes with [left] still to go; [paused] ones have no end. */
    fun timer(id: Long, total: Long, left: Duration, label: String?, paused: Boolean = false) =
        TimerItem(id, Duration.ofMinutes(total), left, if (paused) null else clock.instant().plus(left), label)

    private fun day(offset: Long, sky: Sky, min: Int, max: Int, rain: Int?) =
        DayForecast(today.plusDays(offset), sky, min, max, rain, windKmh = 12, sunrise = LocalTime.of(7, 46), sunset = LocalTime.of(18, 12))

    private fun message(key: String, app: MessagingApp, label: String, sender: String, text: String?, at: LocalDateTime) =
        IncomingMessage(key, app, label, UntrustedText(sender), text?.let { UntrustedText(it) }, at, true)

    /** One sample per card type: the transcript, Cardo's reply and the card, in English and Spanish. */
    class Sample(val transcript: String, val display: String, val card: Card, val buttons: List<UiAction> = emptyList())

    private val anaChoices = listOf(
        Choice("201", "Ana García", "+34 612 345 678", NumberLabel.MOBILE),
        Choice("202", "Ana García", "+34 915 550 123", NumberLabel.WORK),
        Choice("317", "Ana Martín", "+34 699 102 334", NumberLabel.MOBILE),
    )

    fun samples(lang: Lang): Map<String, Sample> {
        val es = lang == Lang.ES
        return linkedMapOf(
            "Timer" to Sample(
                if (es) "Pon un temporizador de diez minutos" else "Set a timer for ten minutes",
                if (es) "Listo, diez minutos. Empiezo ya." else "Done. Ten minutes, starting now.",
                Card.Timers(listOf(timer(1, 10, Duration.ofSeconds(522), "Pasta"))),
            ),
            "Timers" to Sample(
                if (es) "¿Qué temporizadores tengo?" else "What timers do I have?",
                if (es) "Tienes tres temporizadores. Al de la pasta le quedan casi nueve minutos." else "You have three timers. Pasta has almost nine minutes left.",
                Card.Timers(
                    listOf(
                        timer(1, 10, Duration.ofSeconds(522), "Pasta"),
                        timer(2, 45, Duration.ofSeconds(1_930), if (es) "Horno" else "Oven"),
                        timer(3, 5, Duration.ofSeconds(140), null, paused = true),
                    ),
                ),
            ),
            "Alarm" to Sample(
                if (es) "Despiértame a las siete y media entre semana" else "Wake me up at seven thirty on weekdays",
                if (es) "Tu alarma está puesta a las 7:30 de lunes a viernes." else "Your alarm is set for 7:30 AM on weekdays.",
                Card.Alarm(LocalTime.of(7, 30), null, weekdays, if (es) "Gimnasio" else "Gym"),
            ),
            "Alarms" to Sample(
                if (es) "¿Qué alarmas tengo?" else "What alarms do I have?",
                if (es) "Tienes tres alarmas. La siguiente suena mañana a las 7:30." else "You have three alarms. The next one rings tomorrow at 7:30 AM.",
                Card.Alarms(
                    listOf(
                        AlarmItem(1, LocalTime.of(7, 30), null, weekdays, if (es) "Gimnasio" else "Gym", enabled = true),
                        AlarmItem(2, LocalTime.of(9, 0), null, Recurrence(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)), null, enabled = false),
                        AlarmItem(3, LocalTime.of(16, 45), today.plusDays(3), once, if (es) "Recoger a Leo" else "Pick up Leo", enabled = true),
                    ),
                ),
            ),
            "Contact" to Sample(
                if (es) "Llama a Ana al móvil" else "Call Ana on her mobile",
                if (es) "¿Llamo a Ana García al móvil?" else "Call Ana García, mobile?",
                Card.Contact("Ana García", "+34 612 345 678", NumberLabel.MOBILE),
                listOf(UiAction.CancelAction, UiAction.Confirm),
            ),
            "Message" to Sample(
                if (es) "Dile a Ana por WhatsApp que llego diez minutos tarde" else "Tell Ana on WhatsApp I'm running ten minutes late",
                if (es) "Este es tu mensaje para Ana. ¿Lo envío?" else "Here's your message to Ana. Ready to send it?",
                Card.Message(
                    "Ana García",
                    if (es) "Llego diez minutos tarde, ¡guárdame un sitio!" else "I'm running ten minutes late, save me a seat!",
                    MessagingApp.WHATSAPP,
                ),
                listOf(UiAction.CancelAction, UiAction.Confirm),
            ),
            "Messages" to Sample(
                if (es) "Lee mis mensajes" else "Read my messages",
                if (es) "Tienes tres mensajes nuevos." else "You have three new messages.",
                Card.Messages(
                    listOf(
                        message("k1", MessagingApp.WHATSAPP, "WhatsApp", "Ana García", if (es) "¿Seguimos con la cena de esta noche?" else "Are we still on for dinner tonight?", at(0, 9, 52)),
                        message("k2", MessagingApp.SMS, if (es) "Mensajes" else "Messages", if (es) "Mamá" else "Mum", if (es) "Llámame cuando puedas, nada urgente." else "Call me when you can, nothing urgent.", at(0, 8, 30)),
                        message("k3", MessagingApp.SMS, if (es) "Mensajes" else "Messages", if (es) "Banco" else "Bank", null, at(-1, 21, 4)),
                    ),
                ),
            ),
            "Events" to Sample(
                if (es) "¿Qué tengo hoy?" else "What's on my calendar today?",
                if (es) "Hoy tienes cuatro eventos. El siguiente es la reunión de diseño a las 11." else "You have four events today. Next up is the design review at 11.",
                Card.Events(DateRange(today, today), events(4, es)),
            ),
            "Reminders" to Sample(
                if (es) "¿Qué recordatorios tengo?" else "What are my reminders?",
                if (es) "Tienes cuatro recordatorios." else "You have four reminders.",
                Card.Reminders(
                    listOf(
                        ReminderItem(1, if (es) "Recoger el paquete en correos" else "Pick up the parcel at the post office", at(0, 18, 0), once),
                        ReminderItem(2, if (es) "Llamar al dentista" else "Call the dentist", at(1, 9, 0), once),
                        ReminderItem(3, if (es) "Sacar la basura" else "Take out the bins", at(1, 21, 0), Recurrence(setOf(DayOfWeek.WEDNESDAY))),
                        ReminderItem(4, if (es) "Tomates" else "Tomatoes", null, once, list = if (es) "Compra" else "Shopping"),
                    ),
                ),
            ),
            "Calls" to Sample(
                if (es) "¿Quién me ha llamado?" else "Who called me?",
                if (es) "Tienes dos llamadas perdidas: Pablo y un número desconocido." else "You missed two calls: Pablo and an unknown number.",
                Card.Calls(
                    listOf(
                        CallEntry("Pablo Ruiz", "+34 655 010 203", at(0, 9, 41), missed = true),
                        CallEntry(null, "+34 910 000 000", at(0, 8, 12), missed = true),
                        CallEntry(if (es) "Mamá" else "Mum", "+34 600 111 222", at(-1, 19, 30), missed = false),
                        CallEntry("Ana García", "+34 612 345 678", at(-1, 13, 5), missed = false),
                    ),
                ),
            ),
            "Reminder" to Sample(
                if (es) "Recuérdame llamar al dentista mañana a las nueve" else "Remind me to call the dentist tomorrow at nine",
                if (es) "Te lo recordaré mañana a las 9:00." else "OK, I'll remind you tomorrow at 9 AM.",
                Card.Reminder(if (es) "Llamar al dentista" else "Call the dentist", at(1, 9, 0)),
            ),
            "Note" to Sample(
                if (es) "Toma nota: ideas para el jardín" else "Take a note: ideas for the garden",
                if (es) "Guardado en tus notas." else "Saved to your notes.",
                Card.Note(
                    if (es) "Ideas para el jardín: lavanda junto a la valla y un pequeño macizo de cardos junto a la puerta."
                    else "Ideas for the garden: lavender along the fence and a small bed of thistles by the gate.",
                ),
            ),
            "Calc" to Sample(
                if (es) "¿Cuánto es el quince por ciento de ochenta y cuatro con cincuenta?" else "What's fifteen percent of eighty-four fifty?",
                if (es) "Son 12,68." else "That's 12.68.",
                Card.Calc(if (es) "15 % de 84,50" else "15% of 84.50", if (es) "12,68" else "12.68"),
            ),
            "Currency" to Sample(
                if (es) "¿Cuánto son cien dólares en euros?" else "How much is a hundred dollars in euros?",
                if (es) "Cien dólares son 92,31 euros." else "A hundred dollars is 92.31 euros.",
                Card.Calc(if (es) "100 USD" else "100 USD", if (es) "92,31 EUR" else "92.31 EUR", rateDate = today.minusDays(1)),
            ),
            "Weather" to Sample(
                if (es) "¿Qué tiempo hace en Madrid?" else "What's the weather in Madrid?",
                if (es) "En Madrid hay 18 grados y está poco nuboso. Mañana llueve." else "It's 64 degrees and partly cloudy in Madrid. Rain tomorrow.",
                Card.Weather(
                    "Madrid", 18, Sky.PARTLY_CLOUDY,
                    listOf(
                        day(0, Sky.PARTLY_CLOUDY, 9, 19, 10),
                        day(1, Sky.RAIN, 8, 14, 80),
                        day(2, Sky.DRIZZLE, 7, 13, 45),
                        day(3, Sky.CLOUDY, 6, 15, null),
                        day(4, Sky.CLEAR, 4, 17, 0),
                    ),
                    if (es) TemperatureUnit.CELSIUS else TemperatureUnit.FAHRENHEIT,
                ),
            ),
            "Fact" to Sample(
                if (es) "¿Cuánto mide el Mulhacén?" else "How tall is Mulhacén?",
                if (es) "El Mulhacén mide 3479 metros." else "Mulhacén is 3,479 metres tall.",
                Card.Fact(
                    "Mulhacén",
                    if (es) "Con 3479 metros, es la montaña más alta de la península ibérica. Está en Sierra Nevada, en la provincia de Granada."
                    else "At 3,479 metres it is the highest mountain in the Iberian Peninsula. It stands in the Sierra Nevada, in the province of Granada.",
                    if (es) "https://es.wikipedia.org/wiki/Mulhac%C3%A9n" else "https://en.wikipedia.org/wiki/Mulhac%C3%A9n",
                ),
            ),
            "Playing" to Sample(
                if (es) "¿Qué está sonando?" else "What's playing?",
                if (es) "Suena Gymnopédie n.º 1, de Erik Satie." else "This is Gymnopédie No. 1, by Erik Satie.",
                Card.Info(if (es) "Erik Satie, Música" else "Erik Satie, Music", if (es) "Gymnopédie n.º 1" else "Gymnopédie No. 1"),
            ),
            "Info" to Sample(
                if (es) "¿Cuánta batería me queda?" else "How much battery do I have?",
                if (es) "Te queda un 82 % de batería, suficiente para el día." else "You're at 82%, plenty for the day.",
                Card.Info(if (es) "Batería" else "Battery", if (es) "82 %" else "82%"),
            ),
            "Handoff" to Sample(
                if (es) "Llévame a la estación de Atocha" else "Take me to Atocha station",
                if (es) "Abro Maps con la ruta." else "Opening Maps with the route.",
                Card.Handoff("Maps", if (es) "estación de Atocha" else "Atocha station"),
            ),
            "Choices" to Sample(
                if (es) "Llama a Ana" else "Call Ana",
                if (es) "¿A qué Ana?" else "Which Ana?",
                Card.Choices(anaChoices),
                listOf(UiAction.CancelAction),
            ),
        )
    }

    fun response(lang: Lang, sample: Sample): Response =
        Response(display = sample.display, speech = sample.display, lang = lang, card = sample.card, buttons = sample.buttons)

    fun events(count: Int, es: Boolean): List<EventItem> {
        val pool = if (es) {
            listOf(
                Triple("Revisión de diseño", 11 to 0, "Sala Cardo"),
                Triple("Comida con Ana", 14 to 0, "Casa Lucio"),
                Triple("Dentista", 16 to 30, "Calle Mayor 12"),
                Triple("Clase de yoga", 19 to 0, null),
                Triple("Llamada con el equipo de Lisboa", 9 to 30, null),
                Triple("Revisión trimestral de presupuestos y previsiones", 12 to 0, "Sala grande"),
            )
        } else {
            listOf(
                Triple("Design review", 11 to 0, "Cardo room"),
                Triple("Lunch with Ana", 14 to 0, "Casa Lucio"),
                Triple("Dentist", 16 to 30, "12 Calle Mayor"),
                Triple("Yoga class", 19 to 0, null),
                Triple("Call with the Lisbon team", 9 to 30, null),
                Triple("Quarterly budget and forecast review", 12 to 0, "Big room"),
            )
        }
        return List(count) { i ->
            val (title, hm, place) = pool[i % pool.size]
            val start = today.plusDays((i / 4).toLong()).atTime(hm.first, hm.second)
            EventItem(i + 1L, title, start, start.plusMinutes(if (i % 3 == 0) 60 else 45), allDay = false, location = place)
        }.sortedBy { it.start }.let { list ->
            // One all-day event on the first day, as calendars report them.
            if (count >= 4) listOf(EventItem(100, if (es) "Cumpleaños de Pablo" else "Pablo's birthday", today.atStartOfDay(), today.plusDays(1).atStartOfDay(), allDay = true, location = null)) + list.dropLast(1) else list
        }
    }
}
