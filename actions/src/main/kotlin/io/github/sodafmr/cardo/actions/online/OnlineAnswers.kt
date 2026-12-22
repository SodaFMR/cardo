package io.github.sodafmr.cardo.actions.online

import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.people.People
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.actions.web.Web
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.rules.Cities
import io.github.sodafmr.cardo.brain.rules.Currencies
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.AskFact
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.ConvertUnits
import io.github.sodafmr.cardo.brain.schema.DayForecast
import io.github.sodafmr.cardo.brain.schema.FactAspect
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.HandoffReason
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.Sky
import io.github.sodafmr.cardo.brain.schema.Weather
import io.github.sodafmr.cardo.brain.text.Fold
import io.github.sodafmr.cardo.net.CityCentre
import io.github.sodafmr.cardo.net.FactProperty
import io.github.sodafmr.cardo.net.ForecastDay
import io.github.sodafmr.cardo.net.NetAnswer
import io.github.sodafmr.cardo.net.NetChoices
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.net.NetQuery
import io.github.sodafmr.cardo.net.OnlineServices
import io.github.sodafmr.cardo.net.SafeTerm
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Weather, facts and currencies. Only a city, a checked term or nothing at all goes out, and only when the user allows it.
 * When there is no answer the question goes to the user's own browser, saying why.
 */
internal class OnlineAnswers(private val env: ActionEnv, private val services: OnlineServices, private val choices: NetChoices, private val people: People, private val web: Web) {
    private val rates by lazy { RatesTable(env.context) }

    private val languageTag get() = if (env.lang() == Lang.ES) "es" else "en"

    /** This app cannot go online, or the user does not want it to. */
    private val offline get() = NetMode.ONLINE_ANSWERS !in services.availableModes || choices.mode == NetMode.OFFLINE

    // ---- weather ---------------------------------------------------------------------------------------------------

    suspend fun weather(command: Weather, chosen: Choice?, confirmed: Boolean): ActionResult {
        // Without a place it is the user's own city, asked for once.
        val place = command.place ?: env.settings.homeCity ?: if (offline) null else stop(ActionResult.NeedsSlot("place"))
        val question = weatherQuestion(place)
        if (offline || place == null) return handOff(command, question, HandoffReason.ONLINE_OFF, confirmed)

        val known = Cities.find(place, env.lang())
        // A name that only sounds like a city of the table may be a town that is not in it, so look for the town first.
        val town = if (known != null && Cities.knows(place)) null else SafeTerm.place(place, people::isContact)
        // What does not read like a town goes nowhere, not even to the browser. It is asked for once.
        if (town == null && known == null) return if (chosen?.id == "place") ActionResult.Failed(FailReason.NOT_FOUND) else ActionResult.NeedsSlot("place")
        var answer: NetAnswer = town?.let { ask(command, NetQuery.WeatherInTown(it, languageTag)) } ?: NetAnswer.NotFound
        if (answer == NetAnswer.NotFound && known != null) answer = ask(command, NetQuery.Weather(CityCentre(known.latitude, known.longitude)))
        val forecast = answer as? NetAnswer.Forecast ?: return handOff(command, question, reason(answer), confirmed)

        val name = forecast.place?.shown?.ifEmpty { null } ?: known?.name ?: place
        if (chosen?.id == "place") env.settings.rememberHomeCity(name)
        val range = command.range
        val today = forecast.days.first().date
        val days = forecast.days.filter { if (range == null) it.date == today else it.date in range.start..range.endInclusive }
        if (days.isEmpty()) return handOff(command, question, HandoffReason.NO_ANSWER, confirmed)
        val now = days.first().date == today
        return Done(
            Outcome.WeatherIs(
                name,
                forecast.nowC.roundToInt().takeIf { now },
                forecast.feelsC.roundToInt().takeIf { now },
                sky(forecast.nowCode).takeIf { now },
                days.map(::day),
                command.aspect,
            ),
        )
    }

    private fun weatherQuestion(place: String?) = if (env.lang() == Lang.ES) "el tiempo" + place?.let { " en $it" }.orEmpty() else "weather" + place?.let { " in $it" }.orEmpty()

    private fun day(day: ForecastDay) = DayForecast(day.date, sky(day.code), day.minC.roundToInt(), day.maxC.roundToInt(), day.rainPercent, day.windKmh.roundToInt(), day.sunrise, day.sunset)

    // ---- facts -----------------------------------------------------------------------------------------------------

    suspend fun fact(command: AskFact, confirmed: Boolean): ActionResult {
        // Results, markets and news: no service that Cardo could use for everybody has them.
        if (command.aspect == FactAspect.LIVE) return unknown(command, if (offline) HandoffReason.ONLINE_OFF else null, confirmed)
        val topic = command.topic ?: stop(ActionResult.NeedsSlot("search_query"))
        if (offline) return handOff(command, command.question, HandoffReason.ONLINE_OFF, confirmed)
        val term = SafeTerm.from(topic, command.question, people::isContact) ?: return unknown(command, HandoffReason.NO_ANSWER, confirmed)
        val answer = ask(command, NetQuery.Fact(term, property(command.aspect, Fold.key(command.question), Fold.key(topic)), languageTag))
        if (answer !is NetAnswer.Fact) return unknown(command, reason(answer), confirmed)
        return Done(Outcome.FactIs(answer.title.shown, aspect(answer.property), answer.text?.shown, answer.date, answer.amount, answer.unit, answer.url))
    }

    /** The user's own AI gets the question next when there is one, and the browser when there is not. */
    private fun unknown(command: AskFact, reason: HandoffReason?, confirmed: Boolean): ActionResult =
        if (choices.mode == NetMode.YOUR_AI) ActionResult.Failed(FailReason.NOT_FOUND) else handOff(command, command.question, reason, confirmed)

    /** One aspect can be several properties, and the words of the [question] say which. */
    private fun property(aspect: FactAspect, question: String, topic: String): FactProperty {
        fun says(vararg starts: String) = question.split(' ').any { word -> starts.any(word::startsWith) }
        return when (aspect) {
            FactAspect.CREATOR -> if (says("invent")) FactProperty.INVENTOR else if (says("compos", "compus")) FactProperty.COMPOSER else FactProperty.CREATOR
            // In Spain "el presidente" is the one of the government; the head of state is the king.
            FactAspect.LEADER -> if (says("king", "queen", "rey", "reina") || (says("president") && topic !in SPAIN && !says("gobierno", "government"))) FactProperty.HEAD_OF_STATE else FactProperty.HEAD_OF_GOVERNMENT
            FactAspect.SUMMARY, FactAspect.LIVE -> FactProperty.SUMMARY
            FactAspect.CAPITAL -> FactProperty.CAPITAL
            FactAspect.POPULATION -> FactProperty.POPULATION
            FactAspect.AREA -> FactProperty.AREA
            FactAspect.HEIGHT -> FactProperty.HEIGHT
            FactAspect.BORN -> FactProperty.BORN
            FactAspect.DIED -> FactProperty.DIED
            FactAspect.AGE -> FactProperty.AGE
            FactAspect.FOUNDED -> FactProperty.FOUNDED
            FactAspect.AUTHOR -> FactProperty.AUTHOR
        }
    }

    private fun aspect(property: FactProperty): FactAspect =
        when (property) {
            FactProperty.SUMMARY -> FactAspect.SUMMARY
            FactProperty.CAPITAL -> FactAspect.CAPITAL
            FactProperty.POPULATION -> FactAspect.POPULATION
            FactProperty.AREA -> FactAspect.AREA
            FactProperty.HEIGHT -> FactAspect.HEIGHT
            FactProperty.BORN -> FactAspect.BORN
            FactProperty.DIED -> FactAspect.DIED
            FactProperty.AGE -> FactAspect.AGE
            FactProperty.FOUNDED -> FactAspect.FOUNDED
            FactProperty.AUTHOR -> FactAspect.AUTHOR
            FactProperty.CREATOR, FactProperty.INVENTOR, FactProperty.COMPOSER -> FactAspect.CREATOR
            FactProperty.HEAD_OF_STATE, FactProperty.HEAD_OF_GOVERNMENT -> FactAspect.LEADER
        }

    // ---- currencies ------------------------------------------------------------------------------------------------

    /** True when [command] is about money and not about a unit called the same. */
    fun isMoney(command: ConvertUnits): Boolean = command.from?.let(Currencies::resolve) != null && command.to?.let(Currencies::resolve) != null

    suspend fun money(command: ConvertUnits, confirmed: Boolean): ActionResult {
        val value = command.value ?: stop(ActionResult.NeedsSlot("quantity"))
        val from = Currencies.resolve(command.from.orEmpty()) ?: stop(ActionResult.NeedsSlot("unit_from"))
        val to = Currencies.resolve(command.to.orEmpty()) ?: stop(ActionResult.NeedsSlot("unit_to"))
        val kept = rates.load()
        var missing: HandoffReason? = null
        val table = when {
            offline -> kept.also { missing = HandoffReason.ONLINE_OFF }
            kept != null && rates.fetchedOn == env.today -> kept
            else -> when (val answer = ask(command, NetQuery.Rates)) {
                is NetAnswer.Rates -> answer.also { rates.save(it, env.today) }
                // Yesterday's rates, with their date, are better than none.
                else -> kept.also { missing = reason(answer) }
            }
        }
        val fromRate = table?.perEuro?.get(from)
        val toRate = table?.perEuro?.get(to)
        if (fromRate == null || toRate == null) {
            val amount = if (value % 1 == 0.0 && abs(value) < 1e15) "${value.toLong()}" else String.format(Locale.ROOT, "%s", value)
            return handOff(command, "$amount ${command.from} ${if (env.lang() == Lang.ES) "a" else "to"} ${command.to}", missing ?: HandoffReason.NO_ANSWER, confirmed)
        }
        return Done(Outcome.MoneyConverted(value, from, value / fromRate * toRate, to, table.asOf))
    }

    // ---- common ----------------------------------------------------------------------------------------------------

    private suspend fun ask(command: Command, query: NetQuery): NetAnswer {
        val answer = services.ask(query)
        // Nobody should allow this on a phone that may not be theirs.
        if (answer == NetAnswer.NeedsConsent) stop(if (env.isLocked()) ActionResult.NeedsUnlock(command) else ActionResult.NeedsPermission(CardoPermission.ONLINE))
        return answer
    }

    private fun reason(answer: NetAnswer): HandoffReason =
        when (answer) {
            NetAnswer.Failed -> HandoffReason.OFFLINE
            NetAnswer.Off, NetAnswer.NeedsConsent -> HandoffReason.ONLINE_OFF
            else -> HandoffReason.NO_ANSWER
        }

    /**
     * Opens the browser with [query]. The browser does go online, so to somebody who keeps Cardo offline it asks first.
     */
    private fun handOff(command: Command, query: String, reason: HandoffReason?, confirmed: Boolean): ActionResult {
        if (env.isLocked()) stop(ActionResult.NeedsUnlock(command))
        if (reason == HandoffReason.ONLINE_OFF && !confirmed) return ActionResult.NeedsConfirmation(command, web.plan(query, reason))
        // Who said yes to that question has just heard the reason.
        return web.search(query, reason.takeUnless { it == HandoffReason.ONLINE_OFF })
    }

    internal companion object {
        private val SPAIN = setOf("espana", "spain")

        /** The codes of the World Meteorological Organization that the forecast uses. */
        fun sky(code: Int): Sky =
            when (code) {
                0, 1 -> Sky.CLEAR
                2 -> Sky.PARTLY_CLOUDY
                45, 48 -> Sky.FOG
                in 51..57 -> Sky.DRIZZLE
                in 61..67, in 80..82 -> Sky.RAIN
                in 71..77, 85, 86 -> Sky.SNOW
                in 95..99 -> Sky.THUNDER
                else -> Sky.CLOUDY
            }
    }
}
