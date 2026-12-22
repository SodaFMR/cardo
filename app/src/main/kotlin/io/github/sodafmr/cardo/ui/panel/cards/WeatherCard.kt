package io.github.sodafmr.cardo.ui.panel.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.schema.Card
import io.github.sodafmr.cardo.brain.schema.DayForecast
import io.github.sodafmr.cardo.brain.schema.Sky
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.Space
import kotlin.math.roundToInt

/** Days shown before the card would outgrow the sheet. */
private const val DAYS_SHOWN = 5

/**
 * The weather of a place: the temperature now in large numerals with the sky beside it, then one row per day with the
 * sky, the chance of rain and the lowest and highest temperature. Degrees follow the country of the phone, as the
 * spoken answer does. The source is credited under the data.
 */
@Composable
fun WeatherCard(card: Card.Weather, modifier: Modifier = Modifier) {
    val formats = rememberPanelFormats()
    val fahrenheit = formats.locale.country in FAHRENHEIT_COUNTRIES
    fun degrees(celsius: Int) = formats.degrees(if (fahrenheit) (celsius * 9 / 5.0 + 32).roundToInt() else celsius)
    val nowC = card.nowC
    val nowSky = card.nowSky
    PanelCard(modifier) {
        CardHeader(CardoIcons.Place, card.place)
        if (nowC != null && nowSky != null) {
            val sky = stringResource(nowSky.label)
            Row(
                Modifier.clearAndSetSemantics { contentDescription = "${degrees(nowC)}, $sky" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(degrees(nowC), style = PanelType.Huge, color = PanelPalette.Text, maxLines = 1)
                Spacer(Modifier.width(Space.L))
                Icon(nowSky.icon, contentDescription = null, tint = PanelPalette.Accent, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(Space.S))
                Text(sky, style = PanelType.Body, color = PanelPalette.Secondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(Space.M)) {
            card.days.take(DAYS_SHOWN).forEach { DayRow(it, formats, ::degrees) }
        }
        SourceCredit(stringResource(R.string.credit_weather), OPEN_METEO)
    }
}

@Composable
private fun DayRow(day: DayForecast, formats: PanelFormats, degrees: (Int) -> String) {
    val sky = stringResource(day.sky.label)
    val rain = day.rainPercent?.takeIf { it >= 10 }?.let { stringResource(R.string.card_weather_rain, it) }
    val range = stringResource(R.string.card_weather_range, degrees(day.minC), degrees(day.maxC))
    val description = listOfNotNull(formats.day(day.date), sky, rain, range).joinToString(", ")
    Row(Modifier.clearAndSetSemantics { contentDescription = description }, verticalAlignment = Alignment.CenterVertically) {
        Text(formats.day(day.date), style = PanelType.TitleSmall, color = PanelPalette.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (rain != null) {
            Text(rain, style = PanelType.Caption, color = PanelPalette.Secondary, maxLines = 1)
            Spacer(Modifier.width(Space.S))
        }
        Icon(day.sky.icon, contentDescription = null, tint = PanelPalette.Accent, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(Space.M))
        Text(range, style = PanelType.TitleSmall.copy(fontFeatureSettings = "tnum"), color = PanelPalette.Text, maxLines = 1, textAlign = TextAlign.End)
    }
}

private const val OPEN_METEO = "https://open-meteo.com/"

/** The countries that read temperatures in Fahrenheit, the same list as the spoken answer. */
private val FAHRENHEIT_COUNTRIES = setOf("US", "LR", "BS", "BZ", "KY", "PW", "FM", "MH")

private val Sky.icon: ImageVector
    get() = when (this) {
        Sky.CLEAR -> CardoIcons.Sunny
        Sky.PARTLY_CLOUDY -> CardoIcons.CloudQueue
        Sky.CLOUDY -> CardoIcons.Cloud
        Sky.FOG -> CardoIcons.Fog
        Sky.DRIZZLE -> CardoIcons.Drizzle
        Sky.RAIN -> CardoIcons.Rain
        Sky.SNOW -> CardoIcons.Snow
        Sky.THUNDER -> CardoIcons.Thunder
    }

private val Sky.label: Int
    get() = when (this) {
        Sky.CLEAR -> R.string.sky_clear
        Sky.PARTLY_CLOUDY -> R.string.sky_partly_cloudy
        Sky.CLOUDY -> R.string.sky_cloudy
        Sky.FOG -> R.string.sky_fog
        Sky.DRIZZLE -> R.string.sky_drizzle
        Sky.RAIN -> R.string.sky_rain
        Sky.SNOW -> R.string.sky_snow
        Sky.THUNDER -> R.string.sky_thunder
    }
