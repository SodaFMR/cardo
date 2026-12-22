package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.match.Candidate
import io.github.sodafmr.cardo.brain.match.EntityMatcher
import io.github.sodafmr.cardo.brain.match.editSimilarity
import io.github.sodafmr.cardo.brain.text.Fold
import java.time.DateTimeException
import java.time.ZoneId
import java.util.Locale

/** A place of the table: its [name] in the language asked for, its time zone, and where it is to two decimals. */
data class City(val name: String, val zone: ZoneId, val latitude: Double, val longitude: Double)

/**
 * Place name to [City] ("what time is it in Tokyo", "the weather in Cádiz"), offline, EN and ES.
 *
 * Data comes from the `/cities.tsv` classpath resource; see its header. A place matches on [Fold.key] of either name,
 * whatever the language, so case, accents, apostrophes and hyphens do not matter; on a duplicate folded name the first
 * row wins. A country name alone ("Japan", "Japón", "EE.UU.", "Holanda") resolves to its capital, which is the FIRST
 * row of that country_code in the file. Country names come from `Locale("", cc).getDisplayCountry` in English and
 * Spanish plus the [aliases] below.
 *
 * A leading "in"/"en" is tolerated ("in Tokyo", "en Londres"). When the exact lookup misses, a fuzzy fallback
 * ([EntityMatcher] over every city and country name in both languages, by how it sounds in the one spoken) rescues
 * misheard or misspelled places ("tokyio", "nuebayork"). It accepts a score of at least 0.85 only, and gives up when
 * two different places tie for the best score, so the fragment "new" is not guessed as New York. Nothing here throws:
 * an unknown place, blank text or a missing/corrupt resource gives null.
 */
object Cities {
    fun find(place: String, lang: Lang): City? {
        val key = Fold.key(place)
        if (key.isEmpty()) return null
        val bare = LEADING_PREPOSITIONS.firstOrNull { key.startsWith("$it ") }?.let { key.substring(it.length + 1) }
        val row = byName[key] ?: bare?.let { byName[it] } ?: fuzzy(bare ?: key, lang) ?: return null
        return City(row.name(bare ?: key, lang), row.zone, row.latitude, row.longitude)
    }

    /** True for the exact name of a city or country, without guessing. */
    fun knows(place: String): Boolean = Fold.key(place) in byName

    private class Row(val en: String, val es: String, val country: String, val zone: ZoneId, val latitude: Double, val longitude: Double) {
        /** As the user said it when that is one of its names ("San Sebastián", not "Donostia"), else the one in [lang]. */
        fun name(key: String, lang: Lang): String = listOf(en, es).let { if (lang == Lang.EN) it else it.reversed() }.let { names -> names.firstOrNull { Fold.key(it) == key } ?: names.first() }
    }

    private const val FUZZY_ACCEPT = 0.85f
    private const val FUZZY_MIN_SIMILARITY = 0.6

    private val matchers: Map<Lang, Lazy<EntityMatcher<Map.Entry<String, Row>>>> =
        Lang.entries.associateWith { lang -> lazy { EntityMatcher(byName.entries.map { Candidate(it, listOf(it.key)) }, lang) } }

    /**
     * Double Metaphone keys are short and collide ("Tokyo" and "Dhaka" are both TK), so among the matches at 0.85 or
     * better the place spelled most like the query wins, and it must be at least 0.6 similar and not tied with
     * another place. A fragment such as "new" or "york" is therefore not guessed.
     */
    private fun fuzzy(key: String, lang: Lang): Row? {
        val ranked = matchers.getValue(lang).value.match(key, limit = Int.MAX_VALUE)
            .filter { it.score >= FUZZY_ACCEPT }
            .map { it.item.value to editSimilarity(key, it.item.key) }
            .sortedByDescending { it.second }
        val (top, similarity) = ranked.firstOrNull() ?: return null
        if (similarity < FUZZY_MIN_SIMILARITY) return null
        return if (ranked.any { it.second == similarity && it.first !== top }) null else top
    }

    private val LEADING_PREPOSITIONS = listOf("in", "en")

    /** Spoken or abbreviated country names that [Locale] display names do not cover, by [Fold.key]. */
    private val aliases: Map<String, String> = mapOf(
        "usa" to "US", "us" to "US", "u s" to "US", "u s a" to "US", "america" to "US", "united states of america" to "US",
        "estados unidos de america" to "US", "eeuu" to "US", "ee uu" to "US", "estados unidos" to "US",
        "uk" to "GB", "u k" to "GB", "great britain" to "GB", "gran bretana" to "GB", "britain" to "GB",
        "england" to "GB", "inglaterra" to "GB", "scotland" to "GB", "escocia" to "GB", "wales" to "GB", "gales" to "GB",
        "northern ireland" to "GB", "irlanda del norte" to "GB",
        "holland" to "NL", "holanda" to "NL", "paises bajos" to "NL", "the netherlands" to "NL",
        "russian federation" to "RU", "rusia" to "RU",
        "korea" to "KR", "corea" to "KR", "south korea" to "KR", "corea del sur" to "KR",
        "north korea" to "KP", "corea del norte" to "KP",
        "czech republic" to "CZ", "czechia" to "CZ", "republica checa" to "CZ", "chequia" to "CZ",
        "ivory coast" to "CI", "cote divoire" to "CI", "costa de marfil" to "CI",
        "burma" to "MM", "myanmar" to "MM", "birmania" to "MM",
        "east timor" to "TL", "timor oriental" to "TL", "timor leste" to "TL",
        "swaziland" to "SZ", "eswatini" to "SZ", "esuatini" to "SZ",
        "cape verde" to "CV", "cabo verde" to "CV",
        "vatican" to "VA", "vaticano" to "VA", "the vatican" to "VA",
        "uae" to "AE", "united arab emirates" to "AE", "emiratos arabes" to "AE", "emiratos arabes unidos" to "AE",
        "macedonia" to "MK", "north macedonia" to "MK", "macedonia del norte" to "MK",
        "turkey" to "TR", "turquia" to "TR", "turkiye" to "TR",
        "palestine" to "PS", "palestina" to "PS",
        "the bahamas" to "BS", "the gambia" to "GM",
        "congo" to "CG", "republic of the congo" to "CG", "republica del congo" to "CG",
        "dr congo" to "CD", "drc" to "CD", "democratic republic of the congo" to "CD", "republica democratica del congo" to "CD",
        "congo kinshasa" to "CD", "congo brazzaville" to "CG",
        "bosnia" to "BA", "bosnia and herzegovina" to "BA", "bosnia y herzegovina" to "BA",
        "trinidad" to "TT", "trinidad and tobago" to "TT", "trinidad y tobago" to "TT",
        "saint kitts and nevis" to "KN", "san cristobal y nieves" to "KN",
        "antigua and barbuda" to "AG", "antigua y barbuda" to "AG",
        "st vincent" to "VC", "saint vincent" to "VC", "san vicente y las granadinas" to "VC",
        "sao tome and principe" to "ST", "santo tome y principe" to "ST",
        "viet nam" to "VN", "laos" to "LA", "bolivia" to "BO", "venezuela" to "VE", "iran" to "IR", "syria" to "SY",
        "taiwan" to "TW", "kosovo" to "XK", "micronesia" to "FM", "brunei" to "BN", "moldova" to "MD", "tanzania" to "TZ",
        "palestinian territories" to "PS", "territorios palestinos" to "PS", "hong kong" to "HK", "macao" to "MO", "macau" to "MO",
        "puerto rico" to "PR", "greenland" to "GL", "groenlandia" to "GL", "new caledonia" to "NC", "nueva caledonia" to "NC",
        "french polynesia" to "PF", "polinesia francesa" to "PF", "bermuda" to "BM", "bermudas" to "BM",
    )

    /** Every folded city name, and every folded country name that is not a city's for its capital. */
    private val byName: Map<String, Row> by lazy { load() }

    private val parenthetical = Regex("\\s*\\(.*\\)")

    private fun load(): Map<String, Row> {
        val byName = HashMap<String, Row>()
        val capitals = LinkedHashMap<String, Row>()
        val lines = try {
            Cities::class.java.getResourceAsStream("/cities.tsv")?.bufferedReader(Charsets.UTF_8)?.use { it.readLines() }
        } catch (_: java.io.IOException) {
            null
        } ?: emptyList()
        for (line in lines) {
            if (line.isBlank() || line.startsWith("#")) continue
            val row = row(line.split('\t')) ?: continue
            for (name in listOf(row.en, row.es)) byName.putIfAbsent(Fold.key(name), row)
            capitals.putIfAbsent(row.country, row)
        }
        val countries = HashMap<String, Row>()
        for ((cc, capital) in capitals) {
            for (display in listOf(Locale.ENGLISH, Locale("es"))) {
                val name = Locale("", cc).getDisplayCountry(display)
                if (name.isBlank() || name == cc) continue
                for (variant in listOf(name, name.replace(parenthetical, ""))) countries.putIfAbsent(Fold.key(variant), capital)
            }
        }
        for ((name, cc) in aliases) capitals[cc]?.let { countries[Fold.key(name)] = it }
        for ((name, capital) in countries) byName.putIfAbsent(name, capital)
        return byName
    }

    private fun row(p: List<String>): Row? {
        if (p.size < 6) return null
        val zone = try {
            ZoneId.of(p[3].trim())
        } catch (_: DateTimeException) {
            return null
        }
        return Row(p[0], p[1], p[2].trim().uppercase(), zone, p[4].toDoubleOrNull() ?: return null, p[5].toDoubleOrNull() ?: return null)
    }
}
