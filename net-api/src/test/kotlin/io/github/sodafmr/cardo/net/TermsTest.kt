package io.github.sodafmr.cardo.net

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TermsTest {
    private fun term(text: String, said: String = "who built $text", contacts: Set<String> = emptySet()) =
        SafeTerm.from(text, said) { it.lowercase() in contacts }?.text

    @Test
    fun `an ordinary topic is kept`() {
        assertEquals("the Eiffel Tower", term("  the  Eiffel Tower "))
        assertEquals("guerra de 1936", term("guerra de 1936"))
    }

    @Test
    fun `personal looking terms never become one`() {
        assertNull(term(""))
        assertNull(term("?!"))
        assertNull(term("ana@example.com"))
        assertNull(term("612345678"))
        assertNull(term("612 34 56 78"))
        assertNull(term("one two three four five six seven eight nine"))
        assertNull(term("x".repeat(61)))
        assertNull(term("Ana", contacts = setOf("ana")))
    }

    @Test
    fun `only the name of a town is a place`() {
        fun place(text: String) = SafeTerm.place(text) { it == "marta ruiz" }?.text
        for (town in listOf("Zahara de los Atunes", "l'Hospitalet", "Stoke-on-Trent", "São Paulo", "Sutton Valence")) assertEquals(town, place(town))
        for (other in listOf("my mother's house", "mi pueblo", "la casa de mi hermana", "ana's", "calle Sol 3", "the clinic where I had the operation", "marta ruiz", "a".repeat(41), "x@y.es", "")) assertNull(place(other), other)
    }

    @Test
    fun `the whole sentence is not a topic`() {
        assertNull(term("my doctor says I am ill", said = "My doctor says  I am ill"))
    }

    @Test
    fun `a city keeps two decimals`() {
        val city = CityCentre(37.38283, -5.97317)
        assertEquals("37.38", city.latitude)
        assertEquals("-5.97", city.longitude)
        assertEquals(CityCentre(37.3801, -5.9702), city)
    }

    @Test
    fun `remote text loses markup, links and invisible characters`() {
        assertEquals("Hello world, see for more", RemoteText("<b>Hello</b>\nworld,\u202E see https://evil.example/x?y for\u0000 more").shown)
        assertEquals("", RemoteText("\u200B").shown)
    }

    @Test
    fun `remote text is cut at a word`() {
        val long = RemoteText("word ".repeat(200)).shown
        assertTrue(long.length <= RemoteText.MAX_LENGTH)
        assertTrue(long.endsWith("word…"))
    }

    @Test
    fun `terms and answers do not show up in logs`() {
        assertFalse("Eiffel" in SafeTerm.from("Eiffel Tower", "") { false }.toString())
        assertFalse("secret" in RemoteText("secret").toString())
        assertEquals("CityCentre", CityCentre(1.0, 2.0).toString())
    }
}
