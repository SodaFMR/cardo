package io.github.sodafmr.cardo

import io.github.sodafmr.cardo.net.AnswerServices
import io.github.sodafmr.cardo.net.NetChoices
import io.github.sodafmr.cardo.net.OnlineServices

/** Cardo: answers from the public services the user accepted. Cardo Offline has its own version of this file. */
internal fun createOnlineServices(choices: NetChoices, version: String): OnlineServices = AnswerServices(choices, version)

/** Where the credit under a forecast and under an exchange rate leads. */
internal val WEATHER_SOURCE: String? = "https://open-meteo.com/"
internal val RATES_SOURCE: String? = "https://www.ecb.europa.eu/stats/policy_and_exchange_rates/euro_reference_exchange_rates/html/index.en.html"
