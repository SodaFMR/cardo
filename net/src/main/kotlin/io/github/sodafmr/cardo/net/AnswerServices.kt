package io.github.sodafmr.cardo.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import java.io.IOException
import java.time.DateTimeException

/** Online answers from Open-Meteo, Wikipedia, Wikidata and the European Central Bank. [version] is the app's own. */
class AnswerServices internal constructor(private val gate: Gate, version: String) : OnlineServices {
    constructor(choices: NetChoices, version: String) : this(Gate(choices), version)

    private val http = Http(gate, "Cardo/$version (https://github.com/SodaFMR/cardo)")
    private val weather = WeatherService(http)
    private val facts = FactService(http)
    private val rates = RatesService(http)

    override val availableModes = setOf(NetMode.OFFLINE, NetMode.ONLINE_ANSWERS)
    override val hosts = NetHost.entries.filter { it.channel == Channel.ANSWERS }.map { it.host }.toSet()

    override suspend fun ask(query: NetQuery): NetAnswer {
        refusal(query)?.let { return it }
        return withTimeoutOrNull(OnlineServices.ANSWER_LIMIT_MILLIS) {
            coroutineScope {
                val work = async(start = CoroutineStart.UNDISPATCHED) { answer(query) }
                // Switching online answers off in the middle of a request ends it, and its answer is not used.
                while (true) {
                    val answer = withTimeoutOrNull(CHECK_MILLIS) { work.await() }
                    val refused = refusal(query)
                    if (refused != null) {
                        work.cancel()
                        return@coroutineScope refused
                    }
                    if (answer != null) return@coroutineScope answer
                }
                @Suppress("UNREACHABLE_CODE")
                NetAnswer.Failed
            }
        } ?: NetAnswer.Failed
    }

    /** Why [query] may not go out right now; null when it may. */
    private fun refusal(query: NetQuery): NetAnswer? = hostsOf(query).firstNotNullOfOrNull { gate.refusal(it) }

    private suspend fun answer(query: NetQuery): NetAnswer =
        try {
            when (query) {
                is NetQuery.Weather -> weather.at(query.city.latitude, query.city.longitude, place = null)
                is NetQuery.WeatherInTown -> weather.inTown(query.town.text, query.languageTag)
                is NetQuery.Fact -> facts.about(query.topic.text, query.property, query.languageTag)
                NetQuery.Rates -> rates.today()
            } ?: NetAnswer.NotFound
        } catch (e: CancellationException) {
            throw e
        } catch (_: NotAllowed) {
            NetAnswer.Off
        } catch (_: IOException) {
            NetAnswer.Failed
        } catch (_: JSONException) {
            NetAnswer.Failed
        } catch (_: DateTimeException) {
            NetAnswer.Failed
        } catch (_: NumberFormatException) {
            NetAnswer.Failed
        }

    private fun hostsOf(query: NetQuery): List<NetHost> =
        when (query) {
            is NetQuery.Weather -> listOf(NetHost.FORECAST)
            is NetQuery.WeatherInTown -> listOf(NetHost.PLACES, NetHost.FORECAST)
            is NetQuery.Fact -> listOf(wikipedia(query.languageTag), NetHost.WIKIDATA)
            NetQuery.Rates -> listOf(NetHost.RATES)
        }

    private companion object {
        const val CHECK_MILLIS = 100L
    }
}

/** Only the Wikipedia of the chosen language is ever asked. */
internal fun wikipedia(languageTag: String): NetHost = if (languageTag == "es") NetHost.WIKIPEDIA_ES else NetHost.WIKIPEDIA_EN
