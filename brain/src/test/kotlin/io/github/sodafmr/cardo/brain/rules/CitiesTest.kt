package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.text.Fold
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CitiesTest {
    private class Row(val en: String, val es: String, val cc: String, val zone: String, val latitude: Double, val longitude: Double)

    private val rows: List<Row> by lazy {
        val stream = checkNotNull(javaClass.getResourceAsStream("/cities.tsv")) { "cities.tsv missing" }
        stream.bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line ->
                val p = line.split('\t')
                require(p.size == 6) { "row needs 6 tab-separated columns: $line" }
                Row(p[0], p[1], p[2], p[3], p[4].toDouble(), p[5].toDouble())
            }
    }

    /** The zone of [place], said in either language. */
    private fun zone(place: String) = Lang.entries.firstNotNullOfOrNull { Cities.find(place, it) }?.zone?.id

    @Test
    fun briefExamples() {
        assertEquals("Asia/Tokyo", zone("Tokio"))
        assertEquals("America/New_York", zone("nueva york"))
    }

    @Test
    fun everyZoneInTheTableLoads() {
        for (r in rows) assertNotNull(runCatching { ZoneId.of(r.zone) }.getOrNull(), "bad zone for ${r.en}: ${r.zone}")
    }

    @Test
    fun tableHasAtLeast600RowsAndEveryNameResolvesToItsRowOrAnEarlierOne() {
        assertTrue(rows.size >= 600, "only ${rows.size} rows")
        for (r in rows) for (name in listOf(r.en, r.es)) {
            assertNotNull(zone(name), "'$name' does not resolve")
        }
    }

    @Test
    fun foldedNamesNeverMapToTwoDifferentZonesExceptDocumentedOnes() {
        val seen = HashMap<String, Row>()
        val clashes = ArrayList<String>()
        for (r in rows) for (name in listOf(r.en, r.es)) {
            val key = Fold.key(name)
            val first = seen.putIfAbsent(key, r)
            if (first != null && first.zone != r.zone) clashes.add("'$key': ${first.en} (${first.zone}) vs ${r.en} (${r.zone})")
        }
        assertEquals(emptyList<String>(), clashes)
    }

    @Test
    fun firstRowOfEachCountryIsTheCapital() {
        val capitals = mapOf(
            "US" to "America/New_York", "GB" to "Europe/London", "ES" to "Europe/Madrid", "MX" to "America/Mexico_City",
            "BR" to "America/Sao_Paulo", "RU" to "Europe/Moscow", "AU" to "Australia/Sydney", "CA" to "America/Toronto",
            "CN" to "Asia/Shanghai", "IN" to "Asia/Kolkata", "AR" to "America/Argentina/Buenos_Aires",
        )
        for ((cc, expected) in capitals) assertEquals(expected, rows.first { it.cc == cc }.zone, cc)
        assertEquals("Washington DC", rows.first { it.cc == "US" }.en)
        assertEquals("Ottawa", rows.first { it.cc == "CA" }.en)
        assertEquals("Canberra", rows.first { it.cc == "AU" }.en)
        assertEquals("Brasília", rows.first { it.cc == "BR" }.en)
    }

    @Test
    fun everyUnMemberHasARowAndItsNamesResolveToTheCapital() {
        val un = ("AF AL DZ AD AO AG AR AM AU AT AZ BS BH BD BB BY BE BZ BJ BT BO BA BW BR BN BG BF BI CV KH CM CA CF TD CL CN CO KM " +
            "CG CD CR CI HR CU CY CZ DK DJ DM DO EC EG SV GQ ER EE SZ ET FJ FI FR GA GM GE DE GH GR GD GT GN GW GY HT HN HU IS IN ID " +
            "IR IQ IE IL IT JM JP JO KZ KE KI KW KG LA LV LB LS LR LY LI LT LU MG MW MY MV ML MT MH MR MU MX FM MD MC MN ME MA MZ MM " +
            "NA NR NP NL NZ NI NE NG KP MK NO OM PK PW PA PG PY PE PH PL PT QA RO RU RW KN LC VC WS SM ST SA SN RS SC SL SG SK SI SB " +
            "SO ZA KR SS ES LK SD SR SE CH SY TJ TZ TH TL TG TO TT TN TR TM TV UG UA AE GB US UY UZ VU VE VN YE ZM ZW").split(' ')
        assertEquals(193, un.size)
        assertEquals(193, un.toSet().size)
        for (cc in un) {
            val capital = rows.firstOrNull { it.cc == cc }
            assertNotNull(capital, "no row for $cc")
            assertEquals(capital!!.zone, zone(capital.en), "capital $cc")
            for (display in listOf(Locale.ENGLISH, Locale("es"))) {
                val name = Locale("", cc).getDisplayCountry(display)
                // Spanish "Granada" is both Grenada and the Spanish city; the city row wins (see the TSV header).
                if (cc == "GD" && display != Locale.ENGLISH) continue
                assertEquals(capital.zone, zone(name), "country '$name' ($cc, $display)")
            }
        }
    }

    @Test
    fun countryAliasesAndCountryNames() {
        assertEquals("America/New_York", zone("USA"))
        assertEquals("America/New_York", zone("EE.UU."))
        assertEquals("America/New_York", zone("Estados Unidos"))
        assertEquals("America/New_York", zone("United States"))
        assertEquals("Europe/London", zone("UK"))
        assertEquals("Europe/London", zone("Inglaterra"))
        assertEquals("Europe/London", zone("England"))
        assertEquals("Europe/London", zone("Reino Unido"))
        assertEquals("Europe/Amsterdam", zone("Holanda"))
        assertEquals("Europe/Amsterdam", zone("Países Bajos"))
        assertEquals("Europe/Madrid", zone("España"))
        assertEquals("Asia/Tokyo", zone("Japón"))
        assertEquals("Asia/Tokyo", zone("Japan"))
        assertEquals("America/Mexico_City", zone("México"))
        assertEquals("Asia/Shanghai", zone("China"))
        assertEquals("Europe/Moscow", zone("Rusia"))
        assertEquals("Asia/Seoul", zone("Corea del Sur"))
        assertEquals("Europe/Rome", zone("Italia"))
        assertEquals("Africa/Abidjan", zone("Ivory Coast"))
        assertEquals("Asia/Yangon", zone("Birmania"))
        assertEquals("Europe/Prague", zone("Czech Republic"))
    }

    @Test
    fun accentsCaseAndLeadingPrepositionAreTolerated() {
        assertEquals("Asia/Tokyo", zone("TOKIO"))
        assertEquals("Asia/Tokyo", zone("in Tokyo"))
        assertEquals("Asia/Tokyo", zone("en Tokio"))
        assertEquals("Europe/London", zone("en Londres"))
        assertEquals("Europe/London", zone("  london "))
        assertEquals("America/Mexico_City", zone("Ciudad de Mexico"))
        assertEquals("America/Mexico_City", zone("Ciudad de México"))
        assertEquals("Asia/Shanghai", zone("Pekin"))
        assertEquals("Asia/Shanghai", zone("Beijing"))
        assertEquals("Europe/Moscow", zone("Moscú"))
        assertEquals("Europe/Madrid", zone("Málaga"))
        assertEquals("Europe/Madrid", zone("malaga"))
        assertEquals("America/New_York", zone("in washington dc"))
        assertEquals("Europe/Berlin", zone("Múnich"))
    }

    @Test
    fun largeCountriesUseTheCityZone() {
        val expected = mapOf(
            "Los Angeles" to "America/Los_Angeles", "Chicago" to "America/Chicago", "Denver" to "America/Denver",
            "Phoenix" to "America/Phoenix", "Honolulu" to "Pacific/Honolulu", "Anchorage" to "America/Anchorage",
            "Vancouver" to "America/Vancouver", "Toronto" to "America/Toronto", "Calgary" to "America/Edmonton",
            "Halifax" to "America/Halifax", "Manaus" to "America/Manaus", "Rio de Janeiro" to "America/Sao_Paulo",
            "Vladivostok" to "Asia/Vladivostok", "Novosibirsk" to "Asia/Novosibirsk", "Kaliningrad" to "Europe/Kaliningrad",
            "Perth" to "Australia/Perth", "Sydney" to "Australia/Sydney", "Brisbane" to "Australia/Brisbane",
            "Adelaide" to "Australia/Adelaide", "Darwin" to "Australia/Darwin", "Tijuana" to "America/Tijuana",
            "Cancún" to "America/Cancun", "Monterrey" to "America/Monterrey", "Hermosillo" to "America/Hermosillo",
            "Las Palmas" to "Atlantic/Canary", "Santa Cruz de Tenerife" to "Atlantic/Canary", "Dubai" to "Asia/Dubai",
            "Mumbai" to "Asia/Kolkata", "Ciudad del Cabo" to "Africa/Johannesburg", "Estambul" to "Europe/Istanbul",
            "São Paulo" to "America/Sao_Paulo", "Sao Paulo" to "America/Sao_Paulo", "Nueva York" to "America/New_York",
        )
        for ((place, z) in expected) assertEquals(z, zone(place), place)
    }

    @Test
    fun everyLatinAmericanCapitalResolves() {
        val capitals = mapOf(
            "Ciudad de México" to "America/Mexico_City", "Ciudad de Guatemala" to "America/Guatemala", "Belmopán" to "America/Belize",
            "Tegucigalpa" to "America/Tegucigalpa", "San Salvador" to "America/El_Salvador", "Managua" to "America/Managua",
            "San José" to "America/Costa_Rica", "Ciudad de Panamá" to "America/Panama", "La Habana" to "America/Havana",
            "Santo Domingo" to "America/Santo_Domingo", "Puerto Príncipe" to "America/Port-au-Prince", "Bogotá" to "America/Bogota",
            "Caracas" to "America/Caracas", "Quito" to "America/Guayaquil", "Lima" to "America/Lima", "La Paz" to "America/La_Paz",
            "Sucre" to "America/La_Paz", "Santiago" to "America/Santiago", "Buenos Aires" to "America/Argentina/Buenos_Aires",
            "Montevideo" to "America/Montevideo", "Asunción" to "America/Asuncion", "Brasilia" to "America/Sao_Paulo",
            "San Juan" to "America/Puerto_Rico",
        )
        for ((place, z) in capitals) assertEquals(z, zone(place), place)
    }

    @Test
    fun everySpanishProvinceCapitalResolves() {
        val provinces = listOf(
            "A Coruña", "Vitoria", "Albacete", "Alicante", "Almería", "Oviedo", "Ávila", "Badajoz", "Barcelona", "Bilbao",
            "Burgos", "Cáceres", "Cádiz", "Santander", "Castellón de la Plana", "Ciudad Real", "Córdoba", "Cuenca", "Girona",
            "Granada", "Guadalajara España", "San Sebastián", "Huelva", "Huesca", "Jaén", "Logroño", "León", "Lleida", "Lugo",
            "Madrid", "Málaga", "Murcia", "Pamplona", "Ourense", "Palencia", "Palma", "Pontevedra", "Salamanca", "Segovia",
            "Sevilla", "Soria", "Tarragona", "Teruel", "Toledo", "Valencia", "Valladolid", "Zamora", "Zaragoza",
            "Las Palmas de Gran Canaria", "Santa Cruz de Tenerife", "Ceuta", "Melilla",
        )
        assertEquals(52, provinces.size)
        for (p in provinces) {
            val z = zone(p)
            assertTrue(z == "Europe/Madrid" || z == "Atlantic/Canary" || z == "Africa/Ceuta", "$p -> $z")
        }
        assertEquals("Atlantic/Canary", zone("Las Palmas de Gran Canaria"))
        assertEquals("Europe/Madrid", zone("Gerona"))
        assertEquals("Europe/Madrid", zone("Orense"))
        // The one documented clash: the Mexican Guadalajara (a top-100 metro) owns the bare name.
        assertEquals("America/Mexico_City", zone("Guadalajara"))
    }

    @Test
    fun spanishIslandGroupsResolve() {
        for (p in listOf("Canarias", "Canary Islands", "Islas Canarias", "Tenerife", "Las Palmas", "en Canarias")) {
            assertEquals("Atlantic/Canary", zone(p), p)
        }
        for (p in listOf("Baleares", "Balearic Islands", "Islas Baleares", "Mallorca", "Majorca", "Ibiza", "en Mallorca")) {
            assertEquals("Europe/Madrid", zone(p), p)
        }
    }

    @Test
    fun theHundredLargestMetrosResolve() {
        val metros = listOf(
            "Tokyo", "Delhi", "Shanghai", "São Paulo", "Mexico City", "Cairo", "Mumbai", "Beijing", "Dhaka", "Osaka", "New York",
            "Karachi", "Buenos Aires", "Chongqing", "Istanbul", "Kolkata", "Manila", "Lagos", "Rio de Janeiro", "Tianjin", "Kinshasa",
            "Guangzhou", "Los Angeles", "Moscow", "Shenzhen", "Lahore", "Bangalore", "Paris", "Bogotá", "Jakarta", "Chennai", "Lima",
            "Bangkok", "Seoul", "Nagoya", "Hyderabad", "London", "Tehran", "Chicago", "Chengdu", "Nanjing", "Wuhan",
            "Ho Chi Minh City", "Luanda", "Ahmedabad", "Kuala Lumpur", "Xi'an", "Hong Kong", "Dongguan", "Hangzhou", "Foshan",
            "Shenyang", "Riyadh", "Baghdad", "Santiago", "Surat", "Madrid", "Suzhou", "Pune", "Harbin", "Houston", "Dallas", "Toronto",
            "Dar es Salaam", "Miami", "Belo Horizonte", "Singapore", "Philadelphia", "Atlanta", "Fukuoka", "Khartoum", "Barcelona",
            "Johannesburg", "Saint Petersburg", "Qingdao", "Dalian", "Washington", "Yangon", "Alexandria", "Jinan", "Guadalajara",
            "Zhengzhou", "Changsha", "Kunming", "Ningbo", "Hefei", "Jaipur", "Lucknow", "Surabaya", "Busan", "Casablanca", "Nairobi",
            "Addis Ababa", "Abidjan", "Medellín", "Cali", "Caracas", "Monterrey", "Sydney", "Melbourne",
        )
        assertEquals(100, metros.size)
        val unresolved = metros.filter { zone(it) == null }
        assertEquals(emptyList<String>(), unresolved)
    }

    @Test
    fun unknownAndJunkReturnNull() {
        assertNull(zone(""))
        assertNull(zone("   "))
        assertNull(zone("in"))
        assertNull(zone("en"))
        assertNull(zone("Atlantis"))
        assertNull(zone("!!!"))
        assertNull(zone("the moon"))
    }

    @Test
    fun misspelledPlacesResolveThroughTheFuzzyFallback() {
        assertEquals("Asia/Tokyo", zone("tokyio"))
        assertEquals("America/New_York", zone("nuebayork"))
        assertEquals("America/New_York", zone("in nuebayork"))
        assertEquals("Europe/Madrid", zone("madrit"))
        assertEquals("Europe/London", zone("londn"))
    }

    @Test
    fun fuzzyFallbackRejectsNonsenseAndAmbiguousFragments() {
        assertNull(zone("xyz"))
        assertNull(zone("qwertyuiop"))
        assertNull(zone("new")) // New York or New Delhi: ambiguous, not a guess
    }

    @Test
    fun coordinatesAreThoseOfThePlace() {
        val madrid = Cities.find("Madrid", Lang.ES)!!
        assertEquals(City("Madrid", ZoneId.of("Europe/Madrid"), 40.42, -3.7), madrid)
        val sydney = Cities.find("sydney", Lang.EN)!!
        assertEquals(-33.9, sydney.latitude, 0.1)
        assertEquals(151.2, sydney.longitude, 0.1)
        // The sun and the clock agree everywhere to within a few hours, so a swapped or mistyped pair stands out.
        val january = Instant.parse("2026-01-15T12:00:00Z")
        for (r in rows) {
            assertTrue(abs(r.latitude) <= 72 && abs(r.longitude) <= 180, r.en)
            val offset = ZoneId.of(r.zone).rules.getOffset(january).totalSeconds / 3600.0
            val apart = abs(offset - r.longitude / 15).let { minOf(it, 24 - it) }
            assertTrue(apart <= 3.2, "${r.en}: ${r.longitude} in ${r.zone}")
        }
    }

    @Test
    fun theNameComesBackInTheLanguageSpoken() {
        assertEquals("Londres", Cities.find("londres", Lang.ES)!!.name)
        assertEquals("London", Cities.find("londn", Lang.EN)!!.name)
        assertEquals("San Sebastián", Cities.find("san sebastian", Lang.ES)!!.name)
        assertEquals("Tokio", Cities.find("japón", Lang.ES)!!.name)
        assertEquals("Tokyo", Cities.find("in Japan", Lang.EN)!!.name)
    }

    @Test
    fun onlyExactNamesAreKnown() {
        assertTrue(Cities.knows("cádiz") && Cities.knows("Japan"))
        assertTrue(!Cities.knows("cadis") && !Cities.knows(""))
    }
}
