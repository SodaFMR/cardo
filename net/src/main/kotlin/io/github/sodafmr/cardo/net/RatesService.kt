package io.github.sodafmr.cardo.net

import java.time.LocalDate

/** The reference rates of the European Central Bank. The whole table is fetched, whatever pair was asked for. */
internal class RatesService(private val http: Http) {
    suspend fun today(): NetAnswer? {
        val body = http.get(NetHost.RATES, "/stats/eurofxref/eurofxref-daily.xml", "text/xml") ?: return null
        val asOf = LocalDate.parse(DAY.find(body)?.groupValues?.get(1) ?: return null)
        val rates = RATE.findAll(body).associate { it.groupValues[1] to it.groupValues[2].toDouble() }.filterValues { it > 0 }
        return if (rates.isEmpty()) null else NetAnswer.Rates(asOf, rates + ("EUR" to 1.0))
    }

    private companion object {
        val DAY = Regex("<Cube time=['\"](\\d{4}-\\d\\d-\\d\\d)['\"]")
        val RATE = Regex("<Cube currency=['\"]([A-Z]{3})['\"] rate=['\"]([0-9.]+)['\"]")
    }
}
