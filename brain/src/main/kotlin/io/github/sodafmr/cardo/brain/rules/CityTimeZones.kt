package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.match.Candidate
import io.github.sodafmr.cardo.brain.match.EntityMatcher
import io.github.sodafmr.cardo.brain.match.editSimilarity
import io.github.sodafmr.cardo.brain.text.Fold
import java.time.DateTimeException
import java.time.ZoneId
import java.util.Locale

/**
 * Place name to time zone ("what time is it in Tokyo"), offline, EN and ES.
 *
 * Data comes from the `/cities.tsv` classpath resource (columns `name_en`, `name_es`, `country_code`,
 * `iana_zone`; see its header). A place matches on [Fold.key] of either name, so case, accents,
 * apostrophes and hyphens do not matter; on a duplicate folded name the first row wins. A country
 * name alone ("Japan", "Japón", "EE.UU.", "Holanda") resolves to its capital's zone, which is the
 * FIRST row of that country_code in the file. Country names come from
 * `Locale("", cc).getDisplayCountry` in English and Spanish plus the [aliases] below.
 *
 * A leading "in"/"en" is tolerated ("in Tokyo", "en Londres"). When the exact lookup misses, a fuzzy
 * fallback ([EntityMatcher] over every city and country name, matched with both the EN and the ES
 * phonetic key) rescues misheard or misspelled places ("tokyio", "nuebayork"). It accepts a score of at
 * least 0.85 only, and gives up when two different zones tie for the best score, so the fragment "new"
 * is not guessed as New York. Nothing here throws: an unknown place, blank text or a missing/corrupt
 * resource gives null.
 */
object CityTimeZones {
    fun resolve(place: String): ZoneId? {
        val key = Fold.key(place)
        if (key.isEmpty()) return null
        val index = index
        val bare = LEADING_PREPOSITIONS.firstOrNull { key.startsWith("$it ") }?.let { key.substring(it.length + 1) }
        return lookup(index, key) ?: bare?.let { lookup(index, it) } ?: fuzzy(bare ?: key)
    }

    /** True for the exact name of a city or country, without guessing. */
    fun knows(place: String): Boolean = lookup(index, Fold.key(place)) != null

    private const val FUZZY_ACCEPT = 0.85f
    private const val FUZZY_MIN_SIMILARITY = 0.6

    private class Place(val key: String, val zone: ZoneId)

    private val fuzzyMatcher: EntityMatcher<Place> by lazy {
        val index = index
        val places = index.cities.map { (name, zone) -> Candidate(Place(name, zone), listOf(name)) } +
            index.countryNames.mapNotNull { (name, cc) -> index.capitals[cc]?.let { Candidate(Place(name, it), listOf(name)) } }
        EntityMatcher(places)
    }

    /**
     * Double Metaphone keys are short and collide ("Tokyo" and "Dhaka" are both TK), so among the matches at 0.85 or
     * better the place spelled most like the query wins, and it must be at least 0.6 similar and not tied with a
     * place in another zone. A fragment such as "new" or "york" is therefore not guessed.
     */
    private fun fuzzy(key: String): ZoneId? {
        val ranked = Lang.entries
            .flatMap { fuzzyMatcher.match(key, it, limit = Int.MAX_VALUE) }
            .filter { it.score >= FUZZY_ACCEPT }
            .map { it.item to editSimilarity(key, it.item.key) }
            .sortedByDescending { it.second }
        val (top, similarity) = ranked.firstOrNull() ?: return null
        if (similarity < FUZZY_MIN_SIMILARITY) return null
        return if (ranked.any { it.second == similarity && it.first.zone != top.zone }) null else top.zone
    }

    private val LEADING_PREPOSITIONS = listOf("in", "en")

    private fun lookup(index: Index, key: String): ZoneId? {
        if (key.isEmpty()) return null
        index.cities[key]?.let { return it }
        val cc = index.countryNames[key] ?: return null
        return index.capitals[cc]
    }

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

    private class Index(
        val cities: Map<String, ZoneId>,
        val capitals: Map<String, ZoneId>,
        val countryNames: Map<String, String>,
    )

    private val index: Index by lazy { load() }

    private val parenthetical = Regex("\\s*\\(.*\\)")

    private fun load(): Index {
        val cities = HashMap<String, ZoneId>()
        val capitals = LinkedHashMap<String, ZoneId>()
        val lines = try {
            CityTimeZones::class.java.getResourceAsStream("/cities.tsv")?.bufferedReader(Charsets.UTF_8)?.use { it.readLines() }
        } catch (_: java.io.IOException) {
            null
        } ?: emptyList()
        for (line in lines) {
            if (line.isBlank() || line.startsWith("#")) continue
            val p = line.split('\t')
            if (p.size < 4) continue
            val zone = try {
                ZoneId.of(p[3].trim())
            } catch (_: DateTimeException) {
                continue
            }
            for (name in listOf(p[0], p[1])) Fold.key(name).takeIf { it.isNotEmpty() }?.let { cities.putIfAbsent(it, zone) }
            capitals.putIfAbsent(p[2].trim().uppercase(), zone)
        }
        val countryNames = HashMap<String, String>()
        for (cc in capitals.keys) {
            for (display in listOf(Locale.ENGLISH, Locale("es"))) {
                val name = Locale("", cc).getDisplayCountry(display)
                if (name.isBlank() || name == cc) continue
                for (variant in listOf(name, name.replace(parenthetical, ""))) {
                    Fold.key(variant).takeIf { it.isNotEmpty() }?.let { countryNames.putIfAbsent(it, cc) }
                }
            }
        }
        for ((name, cc) in aliases) if (cc in capitals) countryNames[Fold.key(name)] = cc
        return Index(cities, capitals, countryNames)
    }
}
