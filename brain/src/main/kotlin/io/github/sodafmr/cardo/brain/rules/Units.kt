package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.text.Fold
import java.math.BigDecimal
import java.math.MathContext

/**
 * Unit names and conversion, EN and ES. Nothing here throws; unknown names, cross-dimension
 * conversions and non-finite results are null.
 *
 * Dimensions (`UnitDef.dimension`): `length`, `mass`, `volume`, `temperature`, `speed`, `area`,
 * `time`, `digital_storage`. `UnitDef.id` is a stable lowercase id (`celsius`, `milliliter`, `cup`,
 * `square_meter`, `kilometer_per_hour`...).
 *
 * Choices worth knowing:
 *  - Volume is US customary (cup 236.5882365 ml, gallon 3.785411784 l, fl oz 29.5735295625 ml).
 *  - Digital storage: kB/MB/GB/TB are SI decimal (1 kB = 1000 B); KiB/MiB/GiB/TiB are 1024-based.
 *  - "ton"/"tons"/"tonelada" are the metric tonne (1000 kg), not the US short ton.
 *  - "oz"/"onza" is the mass ounce; the volume one needs "fl oz"/"fluid ounce"/"onza líquida".
 *  - A bare "degrees" is Fahrenheit in EN and a bare "grados" is Celsius in ES (the [Lang] argument
 *    of [resolve] only matters for that); every other name is accepted in either language.
 *
 * [resolve] matches the WHOLE phrase, accent- and case-insensitively ([Fold.key]): names, plurals
 * and abbreviations, optionally preceded by connectives ("in celsius", "en celsius", "a la taza")
 * and, for temperatures, "degrees/grados" ("grados centígrados", "degrees F").
 */
object Units {
    data class UnitDef(
        val id: String,
        val dimension: String,
        val toBase: (Double) -> Double,
        val fromBase: (Double) -> Double,
    )

    private val byName = HashMap<String, UnitDef>()
    private val conflicts = ArrayList<String>()

    /** Names registered for two different units (always empty; checked by a test). */
    internal val registrationConflicts: List<String> get() = conflicts

    private fun register(def: UnitDef, names: String) {
        for (raw in names.split('|')) {
            val forms = if (raw.endsWith("+")) listOf(raw.dropLast(1), raw.dropLast(1) + "s") else listOf(raw)
            for (form in forms) {
                val key = Fold.key(form)
                val previous = byName.putIfAbsent(key, def)
                if (previous != null && previous !== def) conflicts.add("'$key': ${previous.id} vs ${def.id}")
            }
        }
    }

    /** A unit that is [factor] base units; a trailing "+" on a name also registers its "s" plural. */
    private fun linear(id: String, dimension: String, factor: Double, names: String): UnitDef {
        val def = UnitDef(id, dimension, { it * factor }, { it / factor })
        register(def, names)
        return def
    }

    private fun temperature(id: String, toCelsius: (Double) -> Double, fromCelsius: (Double) -> Double, names: String): UnitDef {
        val def = UnitDef(id, "temperature", toCelsius, fromCelsius)
        register(def, names)
        return def
    }

    private val fahrenheit: UnitDef
    private val celsius: UnitDef

    init {
        // length, base meter
        linear("millimeter", "length", 0.001, "millimeter+|millimetre+|milimetro+|mm")
        linear("centimeter", "length", 0.01, "centimeter+|centimetre+|centimetro+|cm")
        linear("meter", "length", 1.0, "meter+|metre+|metro+|m|mt|mts")
        linear("kilometer", "length", 1000.0, "kilometer+|kilometre+|kilometro+|km|kms")
        linear("inch", "length", 0.0254, "inch|inches|pulgada+|in")
        linear("foot", "length", 0.3048, "foot|feet|pie+|ft")
        linear("yard", "length", 0.9144, "yard+|yarda+|yd|yds")
        linear("mile", "length", 1609.344, "mile+|milla+|mi")
        linear("nautical_mile", "length", 1852.0, "nautical mile+|milla nautica+|nmi")

        // mass, base gram
        linear("milligram", "mass", 0.001, "milligram+|milligramme+|miligramo+|mg")
        linear("gram", "mass", 1.0, "gram+|gramme+|gramo+|g|gr|grs")
        linear("kilogram", "mass", 1000.0, "kilogram+|kilogramme+|kilogramo+|kilo+|kg|kgs")
        linear("tonne", "mass", 1_000_000.0, "tonne+|metric ton+|ton+|tonelada+|tonelada metrica|toneladas metricas|t")
        linear("pound", "mass", 453.59237, "pound+|libra+|lb|lbs")
        linear("ounce", "mass", 28.349523125, "ounce+|onza+|oz")
        linear("stone", "mass", 6350.29318, "stone|stones|st")

        // volume, base milliliter (US customary)
        linear("milliliter", "volume", 1.0, "milliliter+|millilitre+|mililitro+|ml|mls|cc|cubic centimeter+|cubic centimetre+|centimetro cubico|centimetros cubicos")
        linear("centiliter", "volume", 10.0, "centiliter+|centilitre+|centilitro+|cl")
        linear("liter", "volume", 1000.0, "liter+|litre+|litro+|l|lt|lts")
        linear("cup", "volume", 236.5882365, "cup+|taza+")
        linear("tablespoon", "volume", 14.78676478125, "tablespoon+|tbsp|tbs|cucharada+|cucharada sopera|cucharadas soperas")
        linear("teaspoon", "volume", 4.92892159375, "teaspoon+|tsp|cucharadita+")
        linear("fluid_ounce", "volume", 29.5735295625, "fluid ounce+|fl oz|floz|onza liquida|onzas liquidas|onza fluida|onzas fluidas")
        linear("pint", "volume", 473.176473, "pint+|pt|pinta+")
        linear("quart", "volume", 946.352946, "quart+|qt|cuarto de galon|cuartos de galon")
        linear("gallon", "volume", 3785.411784, "gallon+|gal|galon|galones")

        // temperature, base Celsius
        celsius = temperature("celsius", { it }, { it }, "celsius|centigrade+|centigrado+|c")
        fahrenheit = temperature("fahrenheit", { (it - 32.0) * 5.0 / 9.0 }, { it * 9.0 / 5.0 + 32.0 }, "fahrenheit|f")
        temperature("kelvin", { it - 273.15 }, { it + 273.15 }, "kelvin+|k")

        // speed, base m/s
        linear("meter_per_second", "speed", 1.0, "meter per second|meters per second|metre per second|metres per second|metro por segundo|metros por segundo|m/s|mps")
        linear("kilometer_per_hour", "speed", 1.0 / 3.6, "kilometer per hour|kilometers per hour|kilometre per hour|kilometres per hour|kilometro por hora|kilometros por hora|km/h|km/hr|kmh|kph|kmph")
        linear("mile_per_hour", "speed", 0.44704, "mile per hour|miles per hour|milla por hora|millas por hora|mph|mi/h|mi/hr")
        linear("knot", "speed", 1852.0 / 3600.0, "knot+|kn|kt|kts|nudo+")
        linear("foot_per_second", "speed", 0.3048, "foot per second|feet per second|pie por segundo|pies por segundo|ft/s|fps")

        // area, base square meter
        linear("square_meter", "area", 1.0, "square meter+|square metre+|metro cuadrado|metros cuadrados|m2|sq m|sqm")
        linear("square_centimeter", "area", 1e-4, "square centimeter+|square centimetre+|centimetro cuadrado|centimetros cuadrados|cm2|sq cm")
        linear("square_kilometer", "area", 1e6, "square kilometer+|square kilometre+|kilometro cuadrado|kilometros cuadrados|km2|sq km")
        linear("hectare", "area", 1e4, "hectare+|hectarea+|ha")
        linear("acre", "area", 4046.8564224, "acre+")
        linear("square_foot", "area", 0.09290304, "square foot|square feet|sq ft|sqft|ft2|pie cuadrado|pies cuadrados")
        linear("square_inch", "area", 0.00064516, "square inch|square inches|sq in|in2|pulgada cuadrada|pulgadas cuadradas")
        linear("square_yard", "area", 0.83612736, "square yard+|sq yd|yd2|yarda cuadrada|yardas cuadradas")
        linear("square_mile", "area", 2589988.110336, "square mile+|sq mi|mi2|milla cuadrada|millas cuadradas")

        // time, base second
        linear("millisecond", "time", 0.001, "millisecond+|milisegundo+|ms")
        linear("second", "time", 1.0, "second+|segundo+|sec|secs|s")
        linear("minute", "time", 60.0, "minute+|minuto+|min|mins")
        linear("hour", "time", 3600.0, "hour+|hora+|h|hr|hrs")
        linear("day", "time", 86400.0, "day+|dia+|d")
        linear("week", "time", 604800.0, "week+|semana+|wk|wks")

        // digital storage, base byte
        linear("bit", "digital_storage", 0.125, "bit+")
        linear("byte", "digital_storage", 1.0, "byte+|b|octeto+")
        linear("kilobyte", "digital_storage", 1e3, "kilobyte+|kb")
        linear("megabyte", "digital_storage", 1e6, "megabyte+|mb")
        linear("gigabyte", "digital_storage", 1e9, "gigabyte+|gb|giga+")
        linear("terabyte", "digital_storage", 1e12, "terabyte+|tb")
        linear("kibibyte", "digital_storage", 1024.0, "kibibyte+|kib")
        linear("mebibyte", "digital_storage", 1048576.0, "mebibyte+|mib")
        linear("gibibyte", "digital_storage", 1073741824.0, "gibibyte+|gib")
        linear("tebibyte", "digital_storage", 1099511627776.0, "tebibyte+|tib")
    }

    private val connectives = setOf("a", "an", "the", "el", "la", "los", "las", "un", "una", "in", "en", "to", "into", "of", "de")
    private val degreeWords = setOf("degree", "degrees", "deg", "grado", "grados")

    fun resolve(text: String, lang: Lang): UnitDef? {
        val words = Fold.key(text).split(' ').filter { it.isNotEmpty() }
        var from = 0
        while (from < words.size) {
            val phrase = words.subList(from, words.size).joinToString(" ")
            byName[phrase]?.let { return it }
            val head = words[from]
            if (head in degreeWords) {
                if (from == words.size - 1) return if (lang == Lang.EN) fahrenheit else celsius
                val rest = byName[words.subList(from + 1, words.size).joinToString(" ")]
                return rest?.takeIf { it.dimension == "temperature" }
            }
            if (head !in connectives) return null
            from++
        }
        return null
    }

    /** "singular|plural" for the answers, English then Spanish. */
    private val spoken: Map<String, List<String>> =
        """
        millimeter|millimeter|millimeters|milímetro|milímetros
        centimeter|centimeter|centimeters|centímetro|centímetros
        meter|meter|meters|metro|metros
        kilometer|kilometer|kilometers|kilómetro|kilómetros
        inch|inch|inches|pulgada|pulgadas
        foot|foot|feet|pie|pies
        yard|yard|yards|yarda|yardas
        mile|mile|miles|milla|millas
        nautical_mile|nautical mile|nautical miles|milla náutica|millas náuticas
        milligram|milligram|milligrams|miligramo|miligramos
        gram|gram|grams|gramo|gramos
        kilogram|kilogram|kilograms|kilo|kilos
        tonne|metric ton|metric tons|tonelada|toneladas
        pound|pound|pounds|libra|libras
        ounce|ounce|ounces|onza|onzas
        stone|stone|stone|stone|stones
        milliliter|milliliter|milliliters|mililitro|mililitros
        centiliter|centiliter|centiliters|centilitro|centilitros
        liter|liter|liters|litro|litros
        cup|cup|cups|taza|tazas
        tablespoon|tablespoon|tablespoons|cucharada|cucharadas
        teaspoon|teaspoon|teaspoons|cucharadita|cucharaditas
        fluid_ounce|fluid ounce|fluid ounces|onza líquida|onzas líquidas
        pint|pint|pints|pinta|pintas
        quart|quart|quarts|cuarto de galón|cuartos de galón
        gallon|gallon|gallons|galón|galones
        celsius|degree Celsius|degrees Celsius|grado Celsius|grados Celsius
        fahrenheit|degree Fahrenheit|degrees Fahrenheit|grado Fahrenheit|grados Fahrenheit
        kelvin|kelvin|kelvins|kelvin|kelvins
        meter_per_second|meter per second|meters per second|metro por segundo|metros por segundo
        kilometer_per_hour|kilometer per hour|kilometers per hour|kilómetro por hora|kilómetros por hora
        mile_per_hour|mile per hour|miles per hour|milla por hora|millas por hora
        knot|knot|knots|nudo|nudos
        foot_per_second|foot per second|feet per second|pie por segundo|pies por segundo
        square_meter|square meter|square meters|metro cuadrado|metros cuadrados
        square_centimeter|square centimeter|square centimeters|centímetro cuadrado|centímetros cuadrados
        square_kilometer|square kilometer|square kilometers|kilómetro cuadrado|kilómetros cuadrados
        hectare|hectare|hectares|hectárea|hectáreas
        acre|acre|acres|acre|acres
        square_foot|square foot|square feet|pie cuadrado|pies cuadrados
        square_inch|square inch|square inches|pulgada cuadrada|pulgadas cuadradas
        square_yard|square yard|square yards|yarda cuadrada|yardas cuadradas
        square_mile|square mile|square miles|milla cuadrada|millas cuadradas
        millisecond|millisecond|milliseconds|milisegundo|milisegundos
        second|second|seconds|segundo|segundos
        minute|minute|minutes|minuto|minutos
        hour|hour|hours|hora|horas
        day|day|days|día|días
        week|week|weeks|semana|semanas
        bit|bit|bits|bit|bits
        byte|byte|bytes|byte|bytes
        kilobyte|kilobyte|kilobytes|kilobyte|kilobytes
        megabyte|megabyte|megabytes|megabyte|megabytes
        gigabyte|gigabyte|gigabytes|gigabyte|gigabytes
        terabyte|terabyte|terabytes|terabyte|terabytes
        kibibyte|kibibyte|kibibytes|kibibyte|kibibytes
        mebibyte|mebibyte|mebibytes|mebibyte|mebibytes
        gibibyte|gibibyte|gibibytes|gibibyte|gibibytes
        tebibyte|tebibyte|tebibytes|tebibyte|tebibytes
        """.trimIndent().lines().associate { line -> line.substringBefore('|') to line.split('|').drop(1) }

    /** "miles" / "millas": the name of [unit] (an id, or a name as the user said it) for [value] of them; [unit] itself when unknown. */
    fun name(unit: String, value: Double, lang: Lang): String {
        val names = spoken[unit] ?: resolve(unit, lang)?.let { spoken[it.id] } ?: return unit
        return names[(if (lang == Lang.EN) 0 else 2) + (if (value == 1.0) 0 else 1)]
    }

    /** [value] of [from] expressed in [to]; null across dimensions or when the result is not finite. */
    fun convert(value: Double, from: UnitDef, to: UnitDef): Double? {
        if (from.dimension != to.dimension || !value.isFinite()) return null
        val base = from.toBase(value)
        if (!base.isFinite()) return null
        val result = to.fromBase(base)
        if (!result.isFinite()) return null
        return BigDecimal(result).round(MathContext(15)).toDouble()
    }
}
