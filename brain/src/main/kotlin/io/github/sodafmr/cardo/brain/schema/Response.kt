package io.github.sodafmr.cardo.brain.schema

import io.github.sodafmr.cardo.brain.Lang
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What the user sees and hears. */
data class Response(val display: String, val speech: String, val lang: Lang, val card: Card? = null, val buttons: List<UiAction> = emptyList())

sealed interface Card {
    /** Running timers count down to [TimerItem.endsAt]; paused ones show [TimerItem.remaining]. */
    data class Timers(val items: List<TimerItem>) : Card

    data class Alarm(val time: LocalTime, val date: LocalDate? = null, val repeat: Recurrence, val label: String?) : Card

    data class Alarms(val items: List<AlarmItem>) : Card

    data class Contact(val name: String, val digits: String?, val label: NumberLabel?) : Card

    data class Message(val recipient: String, val body: String, val app: MessagingApp) : Card

    data class Messages(val items: List<IncomingMessage>) : Card

    data class Events(val range: DateRange, val items: List<EventItem>) : Card

    data class Reminders(val items: List<ReminderItem>) : Card

    data class Calls(val entries: List<CallEntry>) : Card

    data class Reminder(val task: String, val at: LocalDateTime?) : Card

    data class Note(val text: String) : Card

    /** [rateDate] is set for money: the day of the exchange rate, shown with the credit of its source. */
    data class Calc(val expression: String, val result: String, val rateDate: LocalDate? = null) : Card

    data class Info(val title: String, val value: String) : Card

    /**
     * Temperatures are kept in Celsius and shown in [unit], the one of the spoken answer. Needs the credit line and link
     * of the weather source next to the data.
     */
    data class Weather(val place: String, val nowC: Int?, val nowSky: Sky?, val days: List<DayForecast>, val unit: TemperatureUnit) : Card

    /** [url] is the article, shown as a link with the credit line. */
    data class Fact(val title: String, val text: String, val url: String) : Card

    data class Handoff(val appLabel: String, val query: String?) : Card

    data class Choices(val options: List<Choice>) : Card
}

sealed interface UiAction {
    data object Confirm : UiAction

    data object CancelAction : UiAction

    data class Pick(val choice: Choice) : UiAction

    data class Grant(val permission: CardoPermission) : UiAction

    data object Unlock : UiAction

    data object Type : UiAction
}
