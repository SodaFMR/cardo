package io.github.sodafmr.cardo.testing

import io.github.sodafmr.cardo.actions.clock.AlarmRow
import io.github.sodafmr.cardo.actions.clock.ClockBoard
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.AlarmItem
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.ReminderItem
import io.github.sodafmr.cardo.brain.schema.TimerItem
import io.github.sodafmr.cardo.ui.notes.NoteUi
import io.github.sodafmr.cardo.ui.panel.PanelSamples
import io.github.sodafmr.cardo.ui.settings.CalendarOption
import io.github.sodafmr.cardo.ui.settings.VoiceOption
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime

/** Content for the app-screen tests and goldens: reminders, notes, voices and calendars around Tuesday 3 November 2026. */
internal object ScreenSamples {
    val clock = PanelSamples.clock

    private val once = Recurrence(emptySet())
    private val weekdays = Recurrence(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY))
    private val weekly = Recurrence(setOf(DayOfWeek.SUNDAY))
    private val everyDay = Recurrence(DayOfWeek.entries.toSet())

    private fun at(day: Long, h: Int, m: Int) = PanelSamples.today.plusDays(day).atTime(h, m)

    val remindersEn = listOf(
        ReminderItem(1, "Call the dentist", at(0, 14, 30), once),
        ReminderItem(2, "Take out the recycling", at(0, 20, 0), Recurrence(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY, DayOfWeek.TUESDAY))),
        ReminderItem(3, "Pick up the parcel at the post office before it closes", at(1, 9, 0), once),
        ReminderItem(4, "Water the plants", at(1, 18, 0), weekly),
        ReminderItem(5, "Buy flowers for Mum's birthday", at(4, 10, 0), once),
        ReminderItem(6, "Renew the car insurance", at(11, 12, 0), once),
        ReminderItem(7, "Stand-up with the team", at(12, 9, 30), weekdays),
    )

    val remindersEs = listOf(
        ReminderItem(1, "Llamar al dentista", at(0, 14, 30), once),
        ReminderItem(2, "Sacar el reciclaje", at(0, 20, 0), Recurrence(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY, DayOfWeek.TUESDAY))),
        ReminderItem(3, "Recoger el paquete en correos antes de que cierren", at(1, 9, 0), once),
        ReminderItem(4, "Regar las plantas", at(1, 18, 0), weekly),
        ReminderItem(5, "Comprar flores para el cumpleaños de mamá", at(4, 10, 0), once),
        ReminderItem(6, "Renovar el seguro del coche", at(11, 12, 0), once),
        ReminderItem(7, "Reunión diaria con el equipo", at(12, 9, 30), weekdays),
    )

    /** A 200-character reminder and a daily repeat: the long end of what a row has to hold. */
    val longReminder = ReminderItem(
        8,
        "Ask the landlord about the broken heating in the second bedroom, the leaking tap in the kitchen and when the new washing machine will finally be delivered to the building",
        at(0, 17, 45),
        everyDay,
    )

    private fun ago(hours: Long) = PanelSamples.clock.instant().minus(Duration.ofHours(hours))

    val notesEn = listOf(
        NoteUi(1, "Buy oat milk, bread and tomatoes", ago(2)),
        NoteUi(2, "Wi-Fi password at Sam's place: blue-heron-42", ago(20)),
        NoteUi(3, "Ideas for the weekend: climb the old castle trail, finally try the ramen place by the station, call Grandma and ask for her lentil recipe", ago(50)),
        NoteUi(4, "Dentist is on the 14th, bring the X-rays", ago(100)),
        NoteUi(5, "Book title to look up: The Overstory", ago(300)),
    )

    val notesEs = listOf(
        NoteUi(1, "Comprar leche de avena, pan y tomates", ago(2)),
        NoteUi(2, "Contraseña del wifi de casa de Sam: garza-azul-42", ago(20)),
        NoteUi(3, "Ideas para el fin de semana: subir al castillo, probar por fin el ramen de la estación, llamar a la abuela y pedirle la receta de las lentejas", ago(50)),
        NoteUi(4, "El dentista es el día 14, llevar las radiografías", ago(100)),
        NoteUi(5, "Libro por buscar: El poder del perro", ago(300)),
    )

    /** A 300-character note. */
    val longNote = NoteUi(
        6,
        "Meeting notes: the first quarter goals are to ship the new onboarding, cut the start-up time in half, move the reminders to the new storage layer, write the migration guide for the beta testers, and set up the weekly review so nothing slips again. Remember to send the summary to everyone before Friday afternoon.",
        ago(1),
    )

    val voices = mapOf(
        "en" to listOf(VoiceOption("en-us-1", "English (US), voice 1"), VoiceOption("en-us-2", "English (US), voice 2"), VoiceOption("en-gb-1", "English (UK), voice 1")),
        "es" to listOf(VoiceOption("es-es-1", "Español (España), voz 1"), VoiceOption("es-es-2", "Español (España), voz 2"), VoiceOption("es-mx-1", "Español (México), voz 1")),
    )

    val calendars = listOf(CalendarOption(1, "Personal"), CalendarOption(2, "Work"), CalendarOption(3, "Family"))

    /**
     * Two timers, one running with a name and one paused, and three alarms: one for working days, one switched off
     * and one that rings once this afternoon.
     */
    fun board(lang: Lang): ClockBoard {
        val es = lang == Lang.ES
        val weekend = Recurrence(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))
        return ClockBoard(
            alarms = listOf(
                AlarmRow(AlarmItem(1, LocalTime.of(7, 0), null, weekdays, if (es) "Trabajo" else "Work", true), at(1, 7, 0)),
                AlarmRow(AlarmItem(2, LocalTime.of(9, 30), null, weekend, null, false), null),
                AlarmRow(AlarmItem(3, LocalTime.of(16, 45), null, once, if (es) "Recoger a los niños" else "Pick up the kids", true), at(0, 16, 45)),
            ),
            timers = listOf(
                TimerItem(10, Duration.ofMinutes(10), Duration.ofSeconds(522), clock.instant().plusSeconds(522), "Pasta"),
                TimerItem(11, Duration.ofMinutes(25), Duration.ofSeconds(725), null, null),
            ),
        )
    }

    /** Every permission granted except the given ones. */
    fun permissions(vararg missing: CardoPermission): Map<CardoPermission, Boolean> =
        CardoPermission.entries.associateWith { it !in missing }

    val someMissing = permissions(CardoPermission.CALL_LOG, CardoPermission.NOTIFICATION_ACCESS, CardoPermission.DND_ACCESS, CardoPermission.WRITE_SETTINGS, CardoPermission.EXACT_ALARMS)
}
