package io.github.sodafmr.cardo.net

import java.time.LocalDate
import java.time.LocalTime

/**
 * What the rest of Cardo knows about the internet: these types and nothing else. The code that connects is in `:net`,
 * which only the online app contains; Cardo Offline uses [NoOnlineServices].
 *
 * A query has no room for a transcript, a message, a contact or a position: only the centre of a city, a checked
 * [SafeTerm] or nothing at all.
 */
interface OnlineServices {
    /** The modes this app can offer; one that is not here cannot be chosen. */
    val availableModes: Set<NetMode>

    /** The hosts the answers come from, for the consent text and the mode screen. */
    val hosts: Set<String>

    /** One question from the user, answered within [ANSWER_LIMIT_MILLIS]. It never throws. */
    suspend fun ask(query: NetQuery): NetAnswer

    companion object {
        const val ANSWER_LIMIT_MILLIS = 6_000L
    }
}

/** For the app without internet permission. */
object NoOnlineServices : OnlineServices {
    override val availableModes = setOf(NetMode.OFFLINE)
    override val hosts = emptySet<String>()

    override suspend fun ask(query: NetQuery): NetAnswer = NetAnswer.Off
}

/** What may leave the phone. YOUR_AI includes the online answers. */
enum class NetMode { OFFLINE, ONLINE_ANSWERS, YOUR_AI }

/** What the user decided. It is read on every request and never cached, and any doubt means nothing leaves. */
interface NetChoices {
    /** Null until the user has decided. */
    val mode: NetMode?

    fun accepts(host: String): Boolean
}

sealed interface NetQuery {
    /** Seven days from today at [city]. */
    data class Weather(val city: CityCentre) : NetQuery

    /** The same for a [town] that is not in the bundled table, so its name has to be looked up first. */
    data class WeatherInTown(val town: SafeTerm, val languageTag: String) : NetQuery

    data class Fact(val topic: SafeTerm, val property: FactProperty, val languageTag: String) : NetQuery

    /** Every exchange rate of the day; it says nothing about which ones were asked for. */
    data object Rates : NetQuery
}

/** The part of an article to look for. */
enum class FactProperty {
    SUMMARY, CAPITAL, POPULATION, AREA, HEIGHT, BORN, DIED, AGE, FOUNDED, AUTHOR, CREATOR, INVENTOR, COMPOSER, HEAD_OF_STATE, HEAD_OF_GOVERNMENT,
}

sealed interface NetAnswer {
    /** [place] is null when the query already had it. [days] starts today and has no gaps. */
    data class Forecast(val place: RemoteText?, val nowC: Double, val feelsC: Double, val nowCode: Int, val days: List<ForecastDay>) : NetAnswer

    /**
     * One of [text], [date], [amount] is set. [property] can differ from the one asked for: the age of somebody who
     * died is answered with DIED. A year alone is an [amount], negative before our era. [unit] is a unit id of the
     * phone's own table.
     */
    data class Fact(val title: RemoteText, val property: FactProperty, val text: RemoteText?, val date: LocalDate?, val amount: Double?, val unit: String?, val url: String) : NetAnswer

    /** How much of each currency (ISO 4217) one euro is worth, the euro included. */
    data class Rates(val asOf: LocalDate, val perEuro: Map<String, Double>) : NetAnswer

    /** The user keeps this switched off, or this app has no internet permission. */
    data object Off : NetAnswer

    /** The user has not decided yet. */
    data object NeedsConsent : NetAnswer

    /** The service answered and does not know. */
    data object NotFound : NetAnswer

    /** No connection, too slow, or an answer that cannot be trusted. */
    data object Failed : NetAnswer
}

/** [code] is a WMO weather code. */
data class ForecastDay(val date: LocalDate, val code: Int, val minC: Double, val maxC: Double, val rainPercent: Int?, val windKmh: Double, val sunrise: LocalTime, val sunset: LocalTime)
