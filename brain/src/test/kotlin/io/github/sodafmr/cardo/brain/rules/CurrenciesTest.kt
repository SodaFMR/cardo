package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CurrenciesTest {
    @Test
    fun `spoken names and codes resolve in both languages`() {
        val expected = mapOf(
            "dollars" to "USD", "el dólar" to "USD", "the dollar" to "USD", "USD" to "USD", "euros" to "EUR", "Euro" to "EUR",
            "libras esterlinas" to "GBP", "la libra" to "GBP", "pounds" to "GBP", "yenes" to "JPY", "swiss francs" to "CHF",
            "coronas suecas" to "SEK", "pesos" to "MXN", "pesos argentinos" to "ARS", "canadian dollars" to "CAD", "zlotys" to "PLN",
        )
        for ((name, code) in expected) assertEquals(code, Currencies.resolve(name), name)
        for (name in listOf("", "the", "kilos", "corona", "el", "dollar store")) assertNull(Currencies.resolve(name), name)
    }

    @Test
    fun `every currency of the central bank is known and named in both languages`() {
        val published = "USD JPY CZK DKK GBP HUF PLN RON SEK CHF ISK NOK TRY AUD BRL CAD CNY HKD IDR ILS INR KRW MXN MYR NZD PHP SGD THB ZAR".split(" ")
        assertEquals(29, published.size)
        for (code in published + "EUR") for (lang in Lang.entries) for (value in listOf(1.0, 2.5)) {
            assertEquals(code, Currencies.resolve(Currencies.name(code, value, lang)), "$code $value $lang")
        }
    }

    @Test
    fun `names follow the amount`() {
        assertEquals("euro", Currencies.name("EUR", 1.0, Lang.EN))
        assertEquals("francos suizos", Currencies.name("CHF", 43.2, Lang.ES))
        assertEquals("XYZ", Currencies.name("XYZ", 2.0, Lang.ES))
    }
}
