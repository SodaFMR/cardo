package io.github.sodafmr.cardo.net

import org.json.JSONArray
import org.json.JSONObject
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Forecasts and place names from Open-Meteo. The variables are few enough to count as one call of its free tier. */
internal class WeatherService(private val http: Http) {
    suspend fun inTown(town: String, languageTag: String): NetAnswer? {
        val body = http.get(NetHost.PLACES, "/v1/search?name=${Http.encoded(town)}&count=1&language=$languageTag&format=json", Http.JSON) ?: return null
        val found = JSONObject(body).optJSONArray("results")?.optJSONObject(0) ?: return null
        val centre = CityCentre(found.getDouble("latitude"), found.getDouble("longitude"))
        return at(centre.latitude, centre.longitude, RemoteText(found.getString("name")))
    }

    suspend fun at(latitude: String, longitude: String, place: RemoteText?): NetAnswer? {
        val body = http.get(NetHost.FORECAST, "/v1/forecast?latitude=$latitude&longitude=$longitude&current=$NOW&daily=$DAILY&timezone=auto&forecast_days=7", Http.JSON) ?: return null
        val root = JSONObject(body)
        val now = root.getJSONObject("current")
        val daily = root.getJSONObject("daily")
        fun column(name: String): JSONArray = daily.getJSONArray(name)
        val dates = column("time")
        val days =
            (0 until dates.length()).map { i ->
                ForecastDay(
                    date = LocalDate.parse(dates.getString(i)),
                    code = column("weather_code").getInt(i),
                    minC = column("temperature_2m_min").getDouble(i),
                    maxC = column("temperature_2m_max").getDouble(i),
                    rainPercent = column("precipitation_probability_max").optDouble(i).takeIf { !it.isNaN() }?.toInt(),
                    windKmh = column("wind_speed_10m_max").getDouble(i),
                    sunrise = time(column("sunrise").optString(i)),
                    sunset = time(column("sunset").optString(i)),
                )
            }
        if (days.isEmpty()) return null
        return NetAnswer.Forecast(place, now.getDouble("temperature_2m"), now.getDouble("apparent_temperature"), now.getInt("weather_code"), days)
    }

    /** Midnight when there is none, as in a polar winter. */
    private fun time(text: String): LocalTime =
        try {
            LocalDateTime.parse(text).toLocalTime()
        } catch (_: DateTimeException) {
            LocalTime.MIDNIGHT
        }

    private companion object {
        const val NOW = "temperature_2m,apparent_temperature,weather_code"
        const val DAILY = "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max,sunrise,sunset"
    }
}
