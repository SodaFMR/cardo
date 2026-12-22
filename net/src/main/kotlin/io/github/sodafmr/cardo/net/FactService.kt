package io.github.sodafmr.cardo.net

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.LocalDate

/** The start of a Wikipedia article, or one exact property of its subject from Wikidata. */
internal class FactService(private val http: Http) {
    private class Page(val title: String, val extract: String, val item: String?)

    suspend fun about(topic: String, property: FactProperty, languageTag: String): NetAnswer? {
        val wiki = wikipedia(languageTag)
        val page = page(wiki, topic) ?: suggestion(wiki, topic)?.let { page(wiki, it) } ?: return null
        val url = "https://${wiki.host}/wiki/${Http.encoded(page.title.replace(' ', '_'))}"
        fun fact(text: String? = null, date: LocalDate? = null, amount: Double? = null, unit: String? = null, about: FactProperty = property) =
            NetAnswer.Fact(RemoteText(page.title), about, text?.let { RemoteText(it) }, date, amount, unit, url)

        if (property == FactProperty.SUMMARY) return page.extract.takeIf { it.isNotBlank() }?.let { fact(text = it) }
        val item = page.item ?: return null
        if (property == FactProperty.AGE) {
            // Nobody who died has an age today, so the answer is the day they died.
            statement(item, "P570")?.let { time(it) }?.let { (date, year) -> return fact(date = date, amount = year, about = FactProperty.DIED) }
        }
        for (id in PROPERTIES.getValue(property)) {
            when (val value = statement(item, id) ?: continue) {
                is String -> label(value, languageTag)?.let { return fact(text = it) }
                is JSONObject -> {
                    if (value.has("time")) time(value)?.let { (date, year) -> return fact(date = date, amount = year) }
                    if (value.has("amount")) quantity(value)?.let { (amount, unit) -> return fact(amount = amount, unit = unit) }
                }
            }
        }
        return null
    }

    /** The article called [title], following redirects; null when there is none or the name has several meanings. */
    private suspend fun page(wiki: NetHost, title: String): Page? {
        val body = http.get(wiki, "$API&action=query&redirects=1&prop=extracts%7Cpageprops&exintro=1&explaintext=1&exsentences=2&ppprop=wikibase_item%7Cdisambiguation&titles=${Http.encoded(title)}", Http.JSON)
        val found = body?.let { JSONObject(it).optJSONObject("query")?.optJSONArray("pages")?.optJSONObject(0) } ?: return null
        val props = found.optJSONObject("pageprops")
        if (found.optBoolean("missing") || found.optBoolean("invalid") || props?.has("disambiguation") == true) return null
        return Page(found.getString("title"), found.optString("extract"), props?.optString("wikibase_item")?.takeIf { ITEM.matches(it) })
    }

    /** The closest title: "torre eifel" is "Torre Eiffel". */
    private suspend fun suggestion(wiki: NetHost, topic: String): String? {
        val body = http.get(wiki, "$API&action=opensearch&limit=3&search=${Http.encoded(topic)}", Http.JSON) ?: return null
        return JSONArray(body).optJSONArray(1)?.optString(0)?.ifEmpty { null }
    }

    /** The value that holds today: the preferred one, or the latest of those that have not ended. */
    private suspend fun statement(item: String, property: String): Any? {
        val body = http.get(NetHost.WIKIDATA, "$ITEMS/$item/statements?property=$property", Http.JSON) ?: return null
        val all = JSONObject(body).optJSONArray(property) ?: return null
        val statements = (0 until all.length()).map { all.getJSONObject(it) }.filter { it.getJSONObject("value").optString("type") == "value" }
        val best = statements.filter { it.optString("rank") == "preferred" }.ifEmpty { statements.filter { it.optString("rank") == "normal" && qualifier(it, "P582") == null } }
        return best.maxByOrNull { qualifier(it, "P585") ?: qualifier(it, "P580") ?: "" }?.getJSONObject("value")?.get("content")
    }

    /** A date qualifier as Wikidata writes it (`+2025-01-01T00:00:00Z`), which sorts as text. */
    private fun qualifier(statement: JSONObject, property: String): String? {
        val all = statement.optJSONArray("qualifiers") ?: return null
        for (i in 0 until all.length()) {
            val one = all.getJSONObject(i)
            // An end that is known to exist without its date is still an end.
            if (one.getJSONObject("property").optString("id") == property) return one.getJSONObject("value").optJSONObject("content")?.optString("time").orEmpty()
        }
        return null
    }

    /** The name in the user's language, or the one kept for every language ("mul"), where most people have theirs. */
    private suspend fun label(item: String, languageTag: String): String? {
        if (!ITEM.matches(item)) return null
        for (tag in listOf(languageTag, "mul", "en").distinct()) {
            val body = http.get(NetHost.WIKIDATA, "$ITEMS/$item/labels/$tag", Http.JSON) ?: continue
            (JSONTokener(body).nextValue() as? String)?.ifBlank { null }?.let { return it }
        }
        return null
    }

    /** The day, or only the year when no more is known; years before our era are negative. */
    private fun time(content: Any): Pair<LocalDate?, Double?>? {
        val time = content as? JSONObject ?: return null
        val (sign, year, month, day) = TIME.find(time.getString("time"))?.destructured ?: return null
        val precision = time.getInt("precision")
        return when {
            precision >= PRECISION_DAY && sign == "+" -> LocalDate.of(year.toInt(), month.toInt(), day.toInt()) to null
            precision >= PRECISION_YEAR -> null to if (sign == "-") -year.toDouble() else year.toDouble()
            else -> null
        }
    }

    /** The amount with its unit, null for a unit the phone has no name for. */
    private fun quantity(value: JSONObject): Pair<Double, String?>? {
        val amount = value.getString("amount").toDouble()
        val unit = value.getString("unit")
        if (unit == "1") return amount to null
        return UNITS[unit.substringAfterLast('/')]?.let { amount to it }
    }

    private companion object {
        const val API = "/w/api.php?format=json&formatversion=2"
        const val ITEMS = "/w/rest.php/wikibase/v1/entities/items"
        const val PRECISION_YEAR = 9
        const val PRECISION_DAY = 11
        val ITEM = Regex("Q\\d{1,12}")
        val TIME = Regex("^([+-])(\\d{4,})-(\\d\\d)-(\\d\\d)T")

        /** In the order to try them: a mountain has an elevation (P2044) and no height (P2048). */
        val PROPERTIES =
            mapOf(
                FactProperty.CAPITAL to listOf("P36"),
                FactProperty.POPULATION to listOf("P1082"),
                FactProperty.AREA to listOf("P2046"),
                FactProperty.HEIGHT to listOf("P2048", "P2044"),
                FactProperty.BORN to listOf("P569"),
                FactProperty.AGE to listOf("P569"),
                FactProperty.DIED to listOf("P570"),
                FactProperty.FOUNDED to listOf("P571"),
                FactProperty.AUTHOR to listOf("P50"),
                FactProperty.CREATOR to listOf("P170"),
                FactProperty.INVENTOR to listOf("P61", "P170"),
                FactProperty.COMPOSER to listOf("P86", "P170"),
                FactProperty.HEAD_OF_STATE to listOf("P35", "P6"),
                FactProperty.HEAD_OF_GOVERNMENT to listOf("P6", "P35"),
            )

        val UNITS =
            mapOf(
                "Q11573" to "meter", "Q828224" to "kilometer", "Q174728" to "centimeter", "Q174789" to "millimeter", "Q3710" to "foot", "Q218593" to "inch",
                "Q712226" to "square_kilometer", "Q25343" to "square_meter", "Q35852" to "hectare", "Q232291" to "square_mile", "Q81292" to "acre",
            )
    }
}
