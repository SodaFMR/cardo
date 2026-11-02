package io.github.sodafmr.cardo.brain.rules

import io.github.sodafmr.cardo.brain.Lang
import kotlin.math.abs
import kotlin.math.max
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Table-driven tests for [Units]. `units.tsv` columns: `lang`, `value|from|to`, `expected|null`
 * (null when a name does not resolve or the dimensions differ).
 */
class UnitsTest {
    private val rows = TsvRows.load("/rules/units.tsv")

    private fun close(expected: Double, actual: Double) = abs(expected - actual) <= 1e-9 * max(1.0, abs(expected))

    private fun convert(lang: Lang, spec: String): Double? {
        val (value, from, to) = spec.split('|')
        val a = Units.resolve(from, lang) ?: return null
        val b = Units.resolve(to, lang) ?: return null
        return Units.convert(value.toDouble(), a, b)
    }

    @Test
    fun tsvHasAtLeast150Rows() {
        assertTrue(rows.size >= 150, "only ${rows.size} rows")
        assertTrue(rows.count { it.lang == Lang.EN } >= 70)
        assertTrue(rows.count { it.lang == Lang.ES } >= 40)
    }

    @Test
    fun tsvRowsConvertAsExpected() {
        val failures = rows.mapNotNull { (lang, input, expected) ->
            val actual = convert(lang, input)
            val ok = if (expected == null) actual == null else actual != null && close(expected.toDouble(), actual)
            if (ok) null else "$lang '$input' -> $actual (expected $expected)"
        }
        assertTrue(failures.isEmpty(), "${failures.size} mismatches:\n" + failures.joinToString("\n"))
    }

    @Test
    fun briefExamples() {
        val f = Units.resolve("fahrenheit", Lang.EN)!!
        val c = Units.resolve("celsius", Lang.EN)!!
        assertEquals(37.78, Units.convert(100.0, f, c)!!, 0.005)
        val cups = Units.resolve("tazas", Lang.ES)!!
        val ml = Units.resolve("mililitros", Lang.ES)!!
        assertEquals(709.76, Units.convert(3.0, cups, ml)!!, 0.005)
    }

    @Test
    fun idsAreStableLowercaseAndNamesShareOneDefinition() {
        assertEquals("celsius", Units.resolve("grados celsius", Lang.ES)!!.id)
        assertEquals("celsius", Units.resolve("°C", Lang.EN)!!.id)
        assertEquals("milliliter", Units.resolve("ml", Lang.EN)!!.id)
        assertEquals("milliliter", Units.resolve("mililitros", Lang.ES)!!.id)
        assertEquals("cup", Units.resolve("Cups", Lang.EN)!!.id)
        assertEquals("cup", Units.resolve("tazas", Lang.ES)!!.id)
        assertSame(Units.resolve("kilometres", Lang.EN), Units.resolve("kilómetros", Lang.ES))
        assertEquals("kilometer_per_hour", Units.resolve("km/h", Lang.EN)!!.id)
        assertEquals("square_meter", Units.resolve("m²", Lang.ES)!!.id)
        assertEquals("square_meter", Units.resolve("metros cuadrados", Lang.ES)!!.id)
        assertEquals("square_mile", Units.resolve("sq mi", Lang.EN)!!.id)
        assertNotSame(Units.resolve("kb", Lang.EN), Units.resolve("kib", Lang.EN))
    }

    @Test
    fun dimensions() {
        val dims = mapOf(
            "meters" to "length", "pounds" to "mass", "gallons" to "volume", "kelvin" to "temperature",
            "knots" to "speed", "acres" to "area", "weeks" to "time", "gigabytes" to "digital_storage",
        )
        for ((name, dim) in dims) assertEquals(dim, Units.resolve(name, Lang.EN)!!.dimension, name)
    }

    @Test
    fun accentFreeAndSurroundingWords() {
        assertEquals("celsius", Units.resolve("centígrados", Lang.ES)!!.id)
        assertEquals("celsius", Units.resolve("centigrados", Lang.ES)!!.id)
        assertEquals("celsius", Units.resolve("grados centígrados", Lang.ES)!!.id)
        assertEquals("fahrenheit", Units.resolve("degrees fahrenheit", Lang.EN)!!.id)
        assertEquals("celsius", Units.resolve("grados", Lang.ES)!!.id)
        assertEquals("fahrenheit", Units.resolve("degrees", Lang.EN)!!.id)
        assertEquals("celsius", Units.resolve("in celsius", Lang.EN)!!.id)
        assertEquals("celsius", Units.resolve("en celsius", Lang.ES)!!.id)
        assertEquals("inch", Units.resolve("in", Lang.EN)!!.id)
        assertEquals("fluid_ounce", Units.resolve("fl oz", Lang.EN)!!.id)
        assertEquals("ounce", Units.resolve("oz", Lang.EN)!!.id)
        assertEquals("gallon", Units.resolve("galones", Lang.ES)!!.id)
    }

    @Test
    fun volumeConstantsAreUsCustomary() {
        fun ml(name: String) = Units.convert(1.0, Units.resolve(name, Lang.EN)!!, Units.resolve("ml", Lang.EN)!!)!!
        assertEquals(236.5882365, ml("cup"), 1e-9)
        assertEquals(14.78676478125, ml("tablespoon"), 1e-9)
        assertEquals(4.92892159375, ml("teaspoon"), 1e-9)
        assertEquals(29.5735295625, ml("fl oz"), 1e-9)
        assertEquals(473.176473, ml("pint"), 1e-9)
        assertEquals(946.352946, ml("quart"), 1e-9)
        assertEquals(3785.411784, ml("gallon"), 1e-9)
    }

    @Test
    fun storageIsSiDecimalPlusBinaryPrefixes() {
        fun bytes(name: String) = Units.convert(1.0, Units.resolve(name, Lang.EN)!!, Units.resolve("bytes", Lang.EN)!!)!!
        assertEquals(1000.0, bytes("kB"))
        assertEquals(1_000_000.0, bytes("MB"))
        assertEquals(1024.0, bytes("KiB"))
        assertEquals(1_073_741_824.0, bytes("GiB"))
    }

    @Test
    fun crossDimensionAndUnknownAreNull() {
        val m = Units.resolve("meters", Lang.EN)!!
        val kg = Units.resolve("kg", Lang.EN)!!
        assertNull(Units.convert(1.0, m, kg))
        assertNull(Units.resolve("", Lang.EN))
        assertNull(Units.resolve("   ", Lang.ES))
        assertNull(Units.resolve("banana", Lang.EN))
        assertNull(Units.resolve("meters and feet", Lang.EN))
        assertNotNull(Units.resolve("  Metros  ", Lang.ES))
    }

    @Test
    fun nonFiniteResultsAreNull() {
        val m = Units.resolve("m", Lang.EN)!!
        val km = Units.resolve("km", Lang.EN)!!
        assertNull(Units.convert(Double.NaN, m, km))
        assertNull(Units.convert(Double.POSITIVE_INFINITY, m, km))
        assertNull(Units.convert(1e308, km, Units.resolve("mm", Lang.EN)!!))
    }

    @Test
    fun noNameIsRegisteredForTwoUnits() {
        assertEquals(emptyList<String>(), Units.registrationConflicts)
    }
}
