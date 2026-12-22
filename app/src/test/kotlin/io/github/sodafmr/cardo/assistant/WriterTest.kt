package io.github.sodafmr.cardo.assistant

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.DayForecast
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.Sky
import io.github.sodafmr.cardo.brain.schema.TemperatureUnit
import io.github.sodafmr.cardo.brain.schema.WeatherAspect
import io.github.sodafmr.cardo.settings.CardoPrefs
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WriterTest {
    @Test
    fun theWeatherComesInTheDegreesOfTheSettings() {
        val today = DayForecast(LocalDate.now(), Sky.CLEAR, 8, 18, 0, 10, LocalTime.of(7, 30), LocalTime.of(18, 5))
        val answer = writer { CardoPrefs(temperatureUnit = TemperatureUnit.FAHRENHEIT) }.done(Outcome.WeatherIs("Seville", 10, 10, Sky.CLEAR, listOf(today), WeatherAspect.GENERAL), Lang.EN)
        assertTrue(answer.speech, "50 degrees" in answer.speech)
        assertEquals(TemperatureUnit.FAHRENHEIT, (answer.card as Card.Weather).unit)
    }
}
