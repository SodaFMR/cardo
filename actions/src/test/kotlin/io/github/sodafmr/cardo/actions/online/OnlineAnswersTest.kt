package io.github.sodafmr.cardo.actions.online

import android.content.Intent
import io.github.sodafmr.cardo.actions.ActionsTest
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.AskFact
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.ConvertUnits
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.FactAspect
import io.github.sodafmr.cardo.brain.schema.HandoffReason
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.Sky
import io.github.sodafmr.cardo.brain.schema.Weather
import io.github.sodafmr.cardo.brain.schema.WeatherAspect
import io.github.sodafmr.cardo.net.CityCentre
import io.github.sodafmr.cardo.net.FactProperty
import io.github.sodafmr.cardo.net.ForecastDay
import io.github.sodafmr.cardo.net.NetAnswer
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.net.NetQuery
import io.github.sodafmr.cardo.net.RemoteText
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OnlineAnswersTest : ActionsTest() {
    private val today = LocalDate.of(2026, 12, 22)

    @Before
    fun browser() = install("com.browser", "Browser", accepts(Intent.ACTION_VIEW, scheme = "https", category = Intent.CATEGORY_BROWSABLE))

    private fun forecast(place: String? = null) = NetAnswer.Forecast(
        place?.let { RemoteText(it) }, 17.6, 16.2, 3,
        (0L..6L).map { ForecastDay(today.plusDays(it), if (it == 1L) 61 else 0, 8.4, 19.5, 10, 12.3, LocalTime.of(8, 30), LocalTime.of(18, 10)) },
    )

    private fun weather(place: String? = null, range: DateRange? = null) = Weather(place, range, WeatherAspect.GENERAL)

    // ---- weather ---------------------------------------------------------------------------------------------------

    @Test
    fun `asks for the city once and remembers it`() {
        net.answer = { forecast() }
        assertEquals(ActionResult.NeedsSlot("place"), run(weather()))
        assertEquals(emptyList<NetQuery>(), net.asked)
        val answer = done<Outcome.WeatherIs>(weather("Sevilla"), chosen = Choice("place", "Sevilla", null))
        assertEquals(listOf("Sevilla", 18, 16, Sky.CLOUDY), listOf(answer.place, answer.nowC, answer.feelsC, answer.nowSky))
        assertEquals(listOf(today) to 20, answer.days.map { it.date } to answer.days.single().maxC)
        assertEquals("Sevilla", settings.homeCity)
        done<Outcome.WeatherIs>(weather("Madrid"))
        assertEquals("another city does not become home", "Sevilla", settings.homeCity)
        assertEquals("Sevilla", done<Outcome.WeatherIs>(weather()).place)
        assertTrue("only the centre of a city goes out", net.asked.all { it is NetQuery.Weather })
        assertEquals(CityCentre(37.38, -5.97).latitude, (net.asked.first() as NetQuery.Weather).city.latitude)
    }

    @Test
    fun `tomorrow has no now`() {
        net.answer = { forecast() }
        val answer = done<Outcome.WeatherIs>(weather("Sevilla", DateRange(today.plusDays(1), today.plusDays(1))))
        assertNull(answer.nowC)
        assertEquals(Sky.RAIN, answer.days.single().sky)
        assertEquals(HandoffReason.NO_ANSWER, done<Outcome.HandedOff>(weather("Sevilla", DateRange(today.plusDays(30), today.plusDays(30)))).reason)
    }

    @Test
    fun `a town that is not in the table is looked up by name`() {
        net.answer = { if (it is NetQuery.WeatherInTown) forecast("Zahara de los Atunes") else NetAnswer.NotFound }
        assertEquals("Zahara de los Atunes", done<Outcome.WeatherIs>(weather("zahara de los atunes")).place)
        assertEquals("zahara de los atunes", (net.asked.single() as NetQuery.WeatherInTown).town.text)
        // A contact is never a place to look up.
        net.asked.clear()
        for (phrase in listOf("Marta Ruiz", "my mother's house", "la casa de mi hermana", "calle Sol 3")) {
            assertEquals(phrase, ActionResult.NeedsSlot("place"), run(weather(phrase)))
            assertEquals(phrase, ActionResult.Failed(FailReason.NOT_FOUND), run(weather(phrase), chosen = Choice("place", phrase, null)))
        }
        assertEquals(emptyList<NetQuery>(), net.asked)
        assertEquals("nor to the browser", emptyList<Intent>(), started)
    }

    // ---- consent and failures --------------------------------------------------------------------------------------

    @Test
    fun `asks for consent, but not on a locked phone`() {
        net.answer = { NetAnswer.NeedsConsent }
        net.mode = null
        assertNeeds(CardoPermission.ONLINE, weather("Sevilla"))
        locked = true
        assertEquals(ActionResult.NeedsUnlock(weather("Sevilla")), run(weather("Sevilla")))
    }

    @Test
    fun `offline it asks before opening the browser and sends nothing`() {
        net.mode = NetMode.OFFLINE
        val command = AskFact("Torre Eiffel", FactAspect.HEIGHT, "how tall is the torre eiffel")
        assertEquals(ActionResult.NeedsConfirmation(command, Outcome.HandedOff("Browser", command.question, HandoffReason.ONLINE_OFF)), run(command))
        assertEquals(emptyList<Intent>(), started)
        assertEquals(HandoffReason.ONLINE_OFF, done<Outcome.HandedOff>(command, confirmed = true).reason)
        assertEquals("https://duckduckgo.com/?q=how%20tall%20is%20the%20torre%20eiffel", started.single().dataString)
        assertTrue(run(weather()) is ActionResult.NeedsConfirmation)
        assertTrue(run(AskFact("Betis", FactAspect.LIVE, "how did betis do")) is ActionResult.NeedsConfirmation)
        assertEquals(emptyList<NetQuery>(), net.asked)
    }

    @Test
    fun `Cardo Offline behaves the same whatever is saved`() {
        net.availableModes = setOf(NetMode.OFFLINE)
        assertTrue(run(weather("Sevilla")) is ActionResult.NeedsConfirmation)
        assertEquals(emptyList<NetQuery>(), net.asked)
    }

    @Test
    fun `without a connection it opens the browser and says why, after unlocking`() {
        net.answer = { NetAnswer.Failed }
        locked = true
        assertEquals(ActionResult.NeedsUnlock(weather("Sevilla")), run(weather("Sevilla")))
        assertEquals(emptyList<Intent>(), started)
        locked = false
        lang = Lang.ES
        assertEquals(Outcome.HandedOff("Browser", "el tiempo en Sevilla", HandoffReason.OFFLINE), done<Outcome.HandedOff>(weather("Sevilla")))
    }

    // ---- facts -----------------------------------------------------------------------------------------------------

    private fun property(topic: String, aspect: FactAspect, question: String): FactProperty {
        net.asked.clear()
        run(AskFact(topic, aspect, question))
        return (net.asked.single() as NetQuery.Fact).property
    }

    @Test
    fun `answers with the source`() {
        net.answer = { NetAnswer.Fact(RemoteText("Torre Eiffel"), FactProperty.HEIGHT, null, null, 330.0, "meter", "https://es.wikipedia.org/wiki/Torre_Eiffel") }
        lang = Lang.ES
        val answer = done<Outcome.FactIs>(AskFact("la torre eiffel", FactAspect.HEIGHT, "cuanto mide la torre eiffel"))
        assertEquals(Outcome.FactIs("Torre Eiffel", FactAspect.HEIGHT, null, null, 330.0, "meter", "https://es.wikipedia.org/wiki/Torre_Eiffel"), answer)
        val query = net.asked.single() as NetQuery.Fact
        assertEquals(listOf("la torre eiffel", "es"), listOf(query.topic.text, query.languageTag))
    }

    @Test
    fun `the words of the question say which property`() {
        assertEquals(FactProperty.INVENTOR, property("the telephone", FactAspect.CREATOR, "who invented the telephone"))
        assertEquals(FactProperty.COMPOSER, property("la novena sinfonia", FactAspect.CREATOR, "quien compuso la novena sinfonia"))
        assertEquals(FactProperty.CREATOR, property("las meninas", FactAspect.CREATOR, "quien pinto las meninas"))
        assertEquals(FactProperty.HEAD_OF_STATE, property("France", FactAspect.LEADER, "who is the president of france"))
        assertEquals(FactProperty.HEAD_OF_GOVERNMENT, property("España", FactAspect.LEADER, "quien es el presidente de espana"))
        assertEquals(FactProperty.HEAD_OF_STATE, property("España", FactAspect.LEADER, "quien es el rey de espana"))
        assertEquals(FactProperty.HEAD_OF_GOVERNMENT, property("Cádiz", FactAspect.LEADER, "quien es el alcalde de cadiz"))
    }

    @Test
    fun `people of the address book and long phrases never go out`() {
        for (topic in listOf("Ana Pérez", "the number 600 111 222", "ana@example.com", "one two three four five six seven eight nine")) {
            assertEquals(HandoffReason.NO_ANSWER, done<Outcome.HandedOff>(AskFact(topic, FactAspect.SUMMARY, "who is $topic")).reason)
        }
        assertEquals(emptyList<NetQuery>(), net.asked)
    }

    @Test
    fun `results and news go to the browser without asking the services`() {
        assertEquals(Outcome.HandedOff("Browser", "how did betis do"), done<Outcome.HandedOff>(AskFact(null, FactAspect.LIVE, "how did betis do")))
        assertEquals(emptyList<NetQuery>(), net.asked)
    }

    // ---- currencies ------------------------------------------------------------------------------------------------

    private val rates = NetAnswer.Rates(LocalDate.of(2026, 12, 21), mapOf("EUR" to 1.0, "USD" to 1.2, "GBP" to 0.8))

    @Test
    fun `one download a day answers every pair, also offline and with its date`() {
        net.answer = { rates }
        assertEquals(Outcome.MoneyConverted(12.0, "USD", 8.0, "GBP", LocalDate.of(2026, 12, 21)), done<Outcome.MoneyConverted>(ConvertUnits(12.0, "dollars", "pounds")).let { it.copy(result = Math.round(it.result * 1e9) / 1e9) })
        assertEquals(120.0, done<Outcome.MoneyConverted>(ConvertUnits(100.0, "euros", "USD")).result, 1e-9)
        assertEquals(listOf<NetQuery>(NetQuery.Rates), net.asked)

        clock.advance(Duration.ofDays(1))
        net.answer = { NetAnswer.Failed }
        assertEquals(LocalDate.of(2026, 12, 21), done<Outcome.MoneyConverted>(ConvertUnits(1.0, "euros", "USD")).asOf)
        assertEquals(2, net.asked.size)
        net.mode = NetMode.OFFLINE
        done<Outcome.MoneyConverted>(ConvertUnits(1.0, "euros", "USD"))
        assertEquals(2, net.asked.size)
    }

    @Test
    fun `a currency without a rate goes to the browser`() {
        net.answer = { rates }
        assertEquals(Outcome.HandedOff("Browser", "100 euros to argentine pesos", HandoffReason.NO_ANSWER), done<Outcome.HandedOff>(ConvertUnits(100.0, "euros", "argentine pesos")))
        // Pounds to kilos is not about money.
        assertEquals("pound", done<Outcome.Converted>(ConvertUnits(1.0, "pounds", "kilos")).from)
    }

    // ---- what the user decided -------------------------------------------------------------------------------------

    @Test
    fun `the decision is undecided until there is one, and any doubt is a no`() {
        val choices = OnlineChoices(context)
        assertNull(choices.mode)
        choices.decide(NetMode.ONLINE_ANSWERS, setOf("a.example"))
        assertEquals(NetMode.ONLINE_ANSWERS, OnlineChoices(context).mode)
        assertTrue(choices.accepts("a.example"))
        assertFalse("a host added later was not accepted", choices.accepts("b.example"))
        choices.decide(NetMode.OFFLINE, setOf("a.example"))
        assertFalse(choices.accepts("a.example"))
        context.getSharedPreferences("online", 0).edit().putString("mode", "SOMETHING_NEW").commit()
        assertEquals(NetMode.OFFLINE, choices.mode)
        context.getSharedPreferences("online", 0).edit().putInt("mode", 3).commit()
        assertEquals(NetMode.OFFLINE, choices.mode)
    }

    @Test
    fun `the codes of the forecast`() {
        val codes = mapOf(0 to Sky.CLEAR, 1 to Sky.CLEAR, 2 to Sky.PARTLY_CLOUDY, 3 to Sky.CLOUDY, 45 to Sky.FOG, 53 to Sky.DRIZZLE, 65 to Sky.RAIN, 81 to Sky.RAIN, 75 to Sky.SNOW, 86 to Sky.SNOW, 95 to Sky.THUNDER, 99 to Sky.THUNDER)
        assertEquals(codes, codes.mapValues { OnlineAnswers.sky(it.key) })
    }
}
