package io.github.sodafmr.cardo.actions.online

import android.content.Context
import android.content.SharedPreferences
import io.github.sodafmr.cardo.net.NetAnswer
import java.time.DateTimeException
import java.time.LocalDate

/** The last exchange rates, so that one download a day is enough and the answer also comes without a connection. */
internal class RatesTable(context: Context) {
    private val saved: SharedPreferences = context.getSharedPreferences("rates", Context.MODE_PRIVATE)

    val fetchedOn: LocalDate? get() = day(FETCHED)

    fun load(): NetAnswer.Rates? {
        val asOf = day(AS_OF) ?: return null
        val rates = saved.getString(TABLE, null).orEmpty().split(' ').mapNotNull { pair -> pair.substringAfter('=', "").toDoubleOrNull()?.let { pair.substringBefore('=') to it } }.toMap()
        return if (rates.isEmpty()) null else NetAnswer.Rates(asOf, rates)
    }

    fun save(rates: NetAnswer.Rates, today: LocalDate) =
        saved.edit().putString(FETCHED, "$today").putString(AS_OF, "${rates.asOf}").putString(TABLE, rates.perEuro.entries.joinToString(" ") { "${it.key}=${it.value}" }).apply()

    private fun day(key: String): LocalDate? =
        try {
            saved.getString(key, null)?.let(LocalDate::parse)
        } catch (_: DateTimeException) {
            null
        }

    private companion object {
        const val FETCHED = "fetched"
        const val AS_OF = "as_of"
        const val TABLE = "table"
    }
}
