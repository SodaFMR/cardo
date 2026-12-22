package io.github.sodafmr.cardo.net

import java.time.LocalDate
import java.time.LocalTime
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AnswerServicesTest {
    private val server = FakeServer()
    private val choices = FakeChoices()
    private val services = AnswerServices(Gate(choices, server::connect), "1.2.3")
    private val seville = NetQuery.Weather(CityCentre(37.38283, -5.97317))

    @After
    fun close() = server.close()

    private fun ask(query: NetQuery) = runBlocking { services.ask(query) }

    private fun term(text: String) = checkNotNull(SafeTerm.from(text, "") { false })

    private fun fact(topic: String, property: FactProperty, tag: String = "es") = ask(NetQuery.Fact(term(topic), property, tag))

    // ---- weather ---------------------------------------------------------------------------------------------------

    @Test
    fun `the forecast sends two decimals and reads every day`() {
        server.recorded("/v1/forecast", "forecast-sevilla.json")
        val answer = ask(seville) as NetAnswer.Forecast
        assertEquals(10.7, answer.nowC, 0.0)
        assertEquals(9.8, answer.feelsC, 0.0)
        assertEquals(3, answer.nowCode)
        assertNull(answer.place)
        assertEquals(7, answer.days.size)
        assertEquals(ForecastDay(LocalDate.of(2026, 12, 22), 3, 10.7, 18.8, 3, 17.0, LocalTime.of(8, 34), LocalTime.of(18, 10)), answer.days.first())
        assertEquals(
            "/api.open-meteo.com/v1/forecast?latitude=37.38&longitude=-5.97&current=temperature_2m,apparent_temperature,weather_code" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max,sunrise,sunset&timezone=auto&forecast_days=7",
            server.requests.single(),
        )
    }

    @Test
    fun `a town outside the table is looked up first`() {
        server.recorded("/v1/search", "places-zahara.json").recorded("/v1/forecast", "forecast-sevilla.json")
        val answer = ask(NetQuery.WeatherInTown(term("Zahara de los Atunes"), "es")) as NetAnswer.Forecast
        assertEquals("Zahara de los Atunes", answer.place?.shown)
        assertEquals("/geocoding-api.open-meteo.com/v1/search?name=Zahara%20de%20los%20Atunes&count=1&language=es&format=json", server.requests[0])
        assertTrue(server.requests[1].startsWith("/api.open-meteo.com/v1/forecast?latitude=36.14&longitude=-5.85&"))
    }

    @Test
    fun `an unknown town is not found and nothing else is asked`() {
        server.recorded("/v1/search", "places-none.json")
        assertEquals(NetAnswer.NotFound, ask(NetQuery.WeatherInTown(term("Xyzzyqwv"), "es")))
        assertEquals(1, server.requests.size)
    }

    // ---- facts -----------------------------------------------------------------------------------------------------

    @Test
    fun `a summary is the start of the article`() {
        server.recorded("titles=Torre%20Eiffel", "wiki-es-torre-eiffel.json")
        val answer = fact("Torre Eiffel", FactProperty.SUMMARY) as NetAnswer.Fact
        assertEquals("Torre Eiffel", answer.title.shown)
        assertTrue(answer.text!!.shown.startsWith("La torre Eiffel (en francés"))
        assertEquals("https://es.wikipedia.org/wiki/Torre_Eiffel", answer.url)
        assertEquals(1, server.requests.size)
        assertTrue(server.requests.single().startsWith("/es.wikipedia.org/w/api.php?"))
    }

    @Test
    fun `a misspelled topic takes the closest title, and a height the one that holds today`() {
        server.recorded("titles=torre%20eifel", "wiki-es-missing.json").recorded("action=opensearch", "wiki-es-opensearch.json")
            .recorded("titles=Torre%20Eiffel", "wiki-es-torre-eiffel.json").recorded("Q243/statements?property=P2048", "wd-eiffel-height.json")
        val answer = fact("torre eifel", FactProperty.HEIGHT) as NetAnswer.Fact
        assertEquals(330.0, answer.amount!!, 0.0)
        assertEquals("meter", answer.unit)
        assertEquals(4, server.requests.size)
    }

    @Test
    fun `an ambiguous topic is not found`() {
        server.recorded("titles=Mercurio", "wiki-es-mercurio.json")
        assertEquals(NetAnswer.NotFound, fact("Mercurio", FactProperty.SUMMARY))
    }

    @Test
    fun `the preferred population and the preferred capital win over the old ones`() {
        server.on("titles=Madrid", page("Madrid", "Q2807")).recorded("Q2807/statements?property=P1082", "wd-madrid-population.json")
            .on("titles=Francia", page("Francia", "Q142")).recorded("Q142/statements?property=P36", "wd-france-capital.json").recorded("Q90/labels/es", "wd-paris-label.json")
        val people = fact("Madrid", FactProperty.POPULATION) as NetAnswer.Fact
        assertEquals(3506730.0, people.amount!!, 0.0)
        assertNull(people.unit)
        assertEquals("París", (fact("Francia", FactProperty.CAPITAL) as NetAnswer.Fact).text?.shown)
    }

    @Test
    fun `a name kept for every language is used when there is none in Spanish`() {
        server.on("titles=Francia", page("Francia", "Q142")).on("property=P35", statements("P35", "\"Q3052772\"")).on("Q3052772/labels/mul", FakeServer.Answer("\"Emmanuel Macron\"".toByteArray()))
        assertEquals("Emmanuel Macron", (fact("Francia", FactProperty.HEAD_OF_STATE) as NetAnswer.Fact).text?.shown)
        assertEquals(listOf("es", "mul"), server.requests.filter { "/labels/" in it }.map { it.substringAfterLast('/') })
    }

    @Test
    fun `somebody who died has no age`() {
        server.recorded("titles=albert%20einstein", "wiki-en-einstein.json").recorded("property=P570", "wd-einstein-died.json").recorded("property=P569", "wd-einstein-born.json")
        val age = fact("albert einstein", FactProperty.AGE, "en") as NetAnswer.Fact
        assertEquals(FactProperty.DIED to LocalDate.of(1955, 4, 18), age.property to age.date)
        val born = fact("albert einstein", FactProperty.BORN, "en") as NetAnswer.Fact
        assertEquals(LocalDate.of(1879, 3, 14), born.date)
        assertTrue(server.requests.none { "es.wikipedia.org" in it })
    }

    @Test
    fun `a year before our era is a negative amount`() {
        server.on("titles=Roma", page("Roma", "Q220")).recorded("Q220/statements?property=P571", "wd-rome-founded.json")
        val founded = fact("Roma", FactProperty.FOUNDED) as NetAnswer.Fact
        assertEquals(-753.0, founded.amount!!, 0.0)
        assertNull(founded.date)
    }

    @Test
    fun `a property nobody wrote down is not found`() {
        server.recorded("titles=Torre%20Eiffel", "wiki-es-torre-eiffel.json").on("/statements", FakeServer.Answer("{}".toByteArray()))
        assertEquals(NetAnswer.NotFound, fact("Torre Eiffel", FactProperty.AUTHOR))
    }

    // ---- rates -----------------------------------------------------------------------------------------------------

    @Test
    fun `the whole table of rates is fetched`() {
        server.recorded("/stats/eurofxref/eurofxref-daily.xml", "ecb.xml", "text/xml")
        val rates = ask(NetQuery.Rates) as NetAnswer.Rates
        assertEquals(LocalDate.of(2026, 12, 21), rates.asOf)
        assertEquals(30, rates.perEuro.size)
        assertEquals(1.0707, rates.perEuro.getValue("USD"), 0.0)
        assertEquals(1.0, rates.perEuro.getValue("EUR"), 0.0)
    }

    // ---- the gate --------------------------------------------------------------------------------------------------

    @Test
    fun `nothing is opened without the mode and the consent`() {
        val all = choices.accepted
        val cases =
            listOf(
                Triple(null, all, NetAnswer.NeedsConsent),
                Triple(NetMode.OFFLINE, all, NetAnswer.Off),
                Triple(NetMode.OFFLINE, emptySet(), NetAnswer.Off),
                Triple(NetMode.ONLINE_ANSWERS, emptySet(), NetAnswer.NeedsConsent),
                Triple(NetMode.ONLINE_ANSWERS, all - NetHost.FORECAST.host, NetAnswer.NeedsConsent),
                Triple(NetMode.YOUR_AI, emptySet(), NetAnswer.NeedsConsent),
            )
        for ((mode, accepted, expected) in cases) {
            choices.mode = mode
            choices.accepted = accepted
            assertEquals("$mode $accepted", expected, ask(seville))
        }
        assertEquals(emptyList<String>(), server.requests)
        assertEquals(emptyList<String>(), server.headers)
    }

    @Test
    fun `the mode with an account includes the online answers`() {
        server.recorded("/v1/forecast", "forecast-sevilla.json")
        choices.mode = NetMode.YOUR_AI
        assertTrue(ask(seville) is NetAnswer.Forecast)
    }

    @Test
    fun `switching it off in the middle of a request drops the answer`() = runBlocking {
        server.on("/v1/forecast", FakeServer.Answer("{}".toByteArray(), delayMillis = 3_000))
        val asked = async { services.ask(seville) }
        while (server.requests.isEmpty()) delay(20)
        choices.mode = NetMode.OFFLINE
        val waited = measureTimeMillis { assertEquals(NetAnswer.Off, asked.await()) }
        assertTrue("took $waited ms", waited < 1_500)
    }

    // ---- hostile and broken services -------------------------------------------------------------------------------

    @Test
    fun `nothing identifies the phone`() {
        server.recorded("/v1/forecast", "forecast-sevilla.json")
        ask(seville)
        val sent = server.headers.single()
        assertEquals("Cardo/1.2.3 (https://github.com/SodaFMR/cardo)", sent["user-agent"])
        val plain = setOf("user-agent", "accept", "host", "connection", "accept-encoding", "cache-control", "pragma")
        assertEquals(emptySet<String>(), sent.keys - plain)
    }

    @Test
    fun `anything but a small complete answer of the expected type fails`() {
        val forecast = javaClass.getResourceAsStream("/recorded/forecast-sevilla.json")!!.readBytes()
        val bad =
            mapOf(
                "redirect" to FakeServer.Answer(forecast, status = 302, headers = listOf("Location: /elsewhere")),
                "server error" to FakeServer.Answer(forecast, status = 500),
                "too many requests" to FakeServer.Answer(forecast, status = 429, headers = listOf("Retry-After: 1")),
                "web page" to FakeServer.Answer("<html>".toByteArray(), type = "text/html"),
                "not json" to FakeServer.Answer("sign in to this network".toByteArray()),
                "missing fields" to FakeServer.Answer("{\"current\":{}}".toByteArray()),
                "too large" to FakeServer.Answer(ByteArray(1024 * 1024) { ' '.code.toByte() }),
                "grows when unpacked" to FakeServer.Answer(FakeServer.gzip(ByteArray(4 * 1024 * 1024) { ' '.code.toByte() }), headers = listOf("Content-Encoding: gzip")),
            )
        for ((name, answer) in bad) {
            FakeServer().use { one ->
                one.on("/v1/forecast", answer)
                assertEquals(name, NetAnswer.Failed, runBlocking { AnswerServices(Gate(choices, one::connect), "1").ask(seville) })
                assertEquals("$name is asked once", 1, one.requests.size)
            }
        }
    }

    @Test
    fun `no connection fails at once`() {
        server.close()
        assertEquals(NetAnswer.Failed, ask(seville))
    }

    @Test
    fun `a slow chain of answers ends within the limit`() {
        // Each answer is fast enough on its own, but four of them are not.
        server.on("titles=torre", FakeServer.Answer(resource("wiki-es-missing.json"), delayMillis = 2_500)).on("opensearch", FakeServer.Answer(resource("wiki-es-opensearch.json"), delayMillis = 2_500))
            .on("titles=Torre", FakeServer.Answer(resource("wiki-es-torre-eiffel.json"), delayMillis = 2_500))
        val taken = measureTimeMillis { assertEquals(NetAnswer.Failed, fact("torre eifel", FactProperty.HEIGHT)) }
        assertTrue("took $taken ms", taken in 5_500..6_800)
    }

    private fun resource(name: String) = javaClass.getResourceAsStream("/recorded/$name")!!.readBytes()

    private fun page(title: String, item: String) = FakeServer.Answer("""{"query":{"pages":[{"title":"$title","extract":"x","pageprops":{"wikibase_item":"$item"}}]}}""".toByteArray())

    private fun statements(property: String, content: String) = FakeServer.Answer("""{"$property":[{"rank":"normal","qualifiers":[],"value":{"type":"value","content":$content}}]}""".toByteArray())
}
