package io.github.sodafmr.cardo.brain.respond

import io.github.sodafmr.cardo.brain.Lang
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

class FormatsTest {
    private val today = LocalDate.of(2026, 11, 4) // Wednesday

    @Test
    fun `times are 12 hour in English and 24 hour in Spanish`() {
        assertEquals("7:30\u00A0AM", Formats.time(LocalTime.of(7, 30), Lang.EN))
        assertEquals("7:30", Formats.time(LocalTime.of(7, 30), Lang.ES))
        assertEquals("12:00\u00A0PM", Formats.time(LocalTime.NOON, Lang.EN))
        assertEquals("12:05\u00A0AM", Formats.time(LocalTime.of(0, 5), Lang.EN))
        assertEquals("7:30\u00A0PM", Formats.time(LocalTime.of(19, 30), Lang.EN))
        assertEquals("19:30", Formats.time(LocalTime.of(19, 30), Lang.ES))
        assertEquals("0:00", Formats.time(LocalTime.MIDNIGHT, Lang.ES))
    }

    @Test
    fun `the phone's own locale never changes the digits`() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"))
            assertEquals("7:05\u00A0AM", Formats.time(LocalTime.of(7, 5), Lang.EN))
            assertEquals("19:05", Formats.time(LocalTime.of(19, 5), Lang.ES))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun `spoken time phrase`() {
        assertEquals("at 7:30\u00A0AM", Formats.atTime(LocalTime.of(7, 30), Lang.EN))
        assertEquals("a las 7:30", Formats.atTime(LocalTime.of(7, 30), Lang.ES))
        assertEquals("a las 19:30", Formats.atTime(LocalTime.of(19, 30), Lang.ES))
        assertEquals("a la 1:05", Formats.atTime(LocalTime.of(1, 5), Lang.ES))
        assertEquals("a las 13:05", Formats.atTime(LocalTime.of(13, 5), Lang.ES))
    }

    @Test
    fun `durations`() {
        assertEquals("5 minutes", Formats.duration(Duration.ofMinutes(5), Lang.EN))
        assertEquals("5 minutos", Formats.duration(Duration.ofMinutes(5), Lang.ES))
        assertEquals("1 minute", Formats.duration(Duration.ofMinutes(1), Lang.EN))
        assertEquals("1 minuto", Formats.duration(Duration.ofMinutes(1), Lang.ES))
        assertEquals("1 hour 30 minutes", Formats.duration(Duration.ofMinutes(90), Lang.EN))
        assertEquals("1 hora y 30 minutos", Formats.duration(Duration.ofMinutes(90), Lang.ES))
        assertEquals("2 hours", Formats.duration(Duration.ofHours(2), Lang.EN))
        assertEquals("2 horas", Formats.duration(Duration.ofHours(2), Lang.ES))
        assertEquals("1 minute 5 seconds", Formats.duration(Duration.ofSeconds(65), Lang.EN))
        assertEquals("1 minuto y 5 segundos", Formats.duration(Duration.ofSeconds(65), Lang.ES))
        assertEquals("30 seconds", Formats.duration(Duration.ofSeconds(30), Lang.EN))
        assertEquals("1 segundo", Formats.duration(Duration.ofSeconds(1), Lang.ES))
        assertEquals("1 hour 1 minute 1 second", Formats.duration(Duration.ofSeconds(3661), Lang.EN))
        assertEquals("1 hora, 1 minuto y 1 segundo", Formats.duration(Duration.ofSeconds(3661), Lang.ES))
        assertEquals("0 seconds", Formats.duration(Duration.ZERO, Lang.EN))
        assertEquals("25 hours", Formats.duration(Duration.ofHours(25), Lang.EN))
    }

    @Test
    fun `numbers trim zeros, cap at four decimals and use the Spanish decimal comma`() {
        assertEquals("12", Formats.number(12.0, Lang.EN))
        assertEquals("12", Formats.number(12.0, Lang.ES))
        assertEquals("1.5", Formats.number(1.5, Lang.EN))
        assertEquals("1,5", Formats.number(1.5, Lang.ES))
        assertEquals("3.1416", Formats.number(Math.PI, Lang.EN))
        assertEquals("3,1416", Formats.number(Math.PI, Lang.ES))
        assertEquals("1500", Formats.number(1500.0, Lang.EN))
        assertEquals("1500", Formats.number(1500.0, Lang.ES))
        assertEquals("-2.5", Formats.number(-2.5, Lang.EN))
        assertEquals("0.00001", Formats.number(0.00001, Lang.EN))
        assertEquals("0", Formats.number(0.3 - 0.1 - 0.2, Lang.EN))
        assertEquals("0.0001", Formats.number(0.0001, Lang.EN))
        assertEquals("1234567.891", Formats.number(1234567.891, Lang.EN))
        assertEquals("NaN", Formats.number(Double.NaN, Lang.ES))
    }

    @Test
    fun `lists`() {
        assertEquals("", Formats.list(emptyList(), Lang.EN))
        assertEquals("Ana", Formats.list(listOf("Ana"), Lang.EN))
        assertEquals("Ana and Luis", Formats.list(listOf("Ana", "Luis"), Lang.EN))
        assertEquals("Ana, Luis and Marta", Formats.list(listOf("Ana", "Luis", "Marta"), Lang.EN))
        assertEquals("Ana, Luis y Marta", Formats.list(listOf("Ana", "Luis", "Marta"), Lang.ES))
        assertEquals("Ana or Luis", Formats.listOr(listOf("Ana", "Luis"), Lang.EN))
        assertEquals("Ana, Luis o Marta", Formats.listOr(listOf("Ana", "Luis", "Marta"), Lang.ES))
        // Spanish euphony: y -> e before i-/hi-, o -> u before o-/ho-
        assertEquals("Ana e Isabel", Formats.list(listOf("Ana", "Isabel"), Lang.ES))
        assertEquals("Ana y Hielo", Formats.list(listOf("Ana", "Hielo"), Lang.ES))
        assertEquals("Marta u Óscar", Formats.listOr(listOf("Marta", "Óscar"), Lang.ES))
        assertEquals("Marta and Isabel", Formats.list(listOf("Marta", "Isabel"), Lang.EN))
    }

    @Test
    fun `days are relative to today`() {
        assertEquals("today", Formats.day(today, today, Lang.EN))
        assertEquals("hoy", Formats.day(today, today, Lang.ES))
        assertEquals("tomorrow", Formats.day(today.plusDays(1), today, Lang.EN))
        assertEquals("mañana", Formats.day(today.plusDays(1), today, Lang.ES))
        assertEquals("yesterday", Formats.day(today.minusDays(1), today, Lang.EN))
        assertEquals("ayer", Formats.day(today.minusDays(1), today, Lang.ES))
        assertEquals("Friday", Formats.day(today.plusDays(2), today, Lang.EN))
        assertEquals("on Friday", Formats.day(today.plusDays(2), today, Lang.EN, on = true))
        assertEquals("el viernes", Formats.day(today.plusDays(2), today, Lang.ES))
        assertEquals("last Monday", Formats.day(today.minusDays(2), today, Lang.EN))
        assertEquals("el lunes pasado", Formats.day(today.minusDays(2), today, Lang.ES))
        assertEquals("November 20", Formats.day(LocalDate.of(2026, 11, 20), today, Lang.EN))
        assertEquals("on November 20", Formats.day(LocalDate.of(2026, 11, 20), today, Lang.EN, on = true))
        assertEquals("el 20 de noviembre", Formats.day(LocalDate.of(2026, 11, 20), today, Lang.ES))
        assertEquals("December 3, 2027", Formats.day(LocalDate.of(2027, 12, 3), today, Lang.EN))
        assertEquals("el 3 de diciembre de 2027", Formats.day(LocalDate.of(2027, 12, 3), today, Lang.ES))
    }

    @Test
    fun `full dates`() {
        assertEquals("Wednesday, November 4", Formats.fullDate(today, today, Lang.EN))
        assertEquals("miércoles, 4 de noviembre", Formats.fullDate(today, today, Lang.ES))
        assertEquals("Sunday, March 7, 2027", Formats.fullDate(LocalDate.of(2027, 3, 7), today, Lang.EN))
        assertEquals("domingo, 7 de marzo de 2027", Formats.fullDate(LocalDate.of(2027, 3, 7), today, Lang.ES))
    }

    @Test
    fun `day and time together`() {
        val tomorrowAt9 = LocalDateTime.of(2026, 11, 5, 9, 0)
        assertEquals("tomorrow at 9:00\u00A0AM", Formats.whenText(tomorrowAt9, today, Lang.EN))
        assertEquals("mañana a las 9:00", Formats.whenText(tomorrowAt9, today, Lang.ES))
        val fri = LocalDateTime.of(2026, 11, 6, 15, 0)
        assertEquals("on Friday at 3:00\u00A0PM", Formats.whenText(fri, today, Lang.EN, on = true))
        assertEquals("el viernes a las 15:00", Formats.whenText(fri, today, Lang.ES, on = true))
    }

    @Test
    fun `phone digits are grouped for display and spoken digit by digit`() {
        assertEquals("612 345 678", Formats.digits("612345678", spoken = false, lang = Lang.EN))
        assertEquals("+34 612 345 678", Formats.digits("+34612345678", spoken = false, lang = Lang.ES))
        assertEquals("6 1 2, 3 4 5, 6 7 8", Formats.digits("612345678", spoken = true, lang = Lang.EN))
        assertEquals("más 3 4, 6 1 2, 3 4 5, 6 7 8", Formats.digits("+34612345678", spoken = true, lang = Lang.ES))
        assertEquals("112", Formats.digits("112", spoken = false, lang = Lang.ES))
    }

    @Test
    fun `speech is stripped of symbols, markdown and emoji`() {
        assertEquals("15 percent of 80", Formats.speakable("15% of 80", Lang.EN))
        assertEquals("el 15 por ciento de 80", Formats.speakable("el 15% de 80", Lang.ES))
        assertEquals("It is 21 degrees", Formats.speakable("It is 21°", Lang.EN))
        assertEquals("¡Hola, qué tal!", Formats.speakable("¡Hola, *qué* tal!", Lang.ES))
        assertEquals("llego tarde", Formats.speakable("«llego tarde»", Lang.ES))
        assertEquals("Bring it", Formats.speakable("**Bring** it 😀", Lang.EN))
        assertEquals("Don't go", Formats.speakable("\"Don't go\"", Lang.EN))
        assertEquals("a and b", Formats.speakable("a & b", Lang.EN))
        assertEquals("Wi-Fi is on.", Formats.speakable("Wi-Fi  is on .", Lang.EN))
    }

    @Test
    fun `emoji variation selectors, joiners and orphan marks leave no trace in speech`() {
        assertEquals("love you.", Formats.speakable("love you ❤️.", Lang.EN))
        assertEquals("family ok", Formats.speakable("family 👨\u200D👩\u200D👧 ok", Lang.EN))
        assertEquals("press 1 now", Formats.speakable("press 1\uFE0F\u20E3 now", Lang.EN))
        assertEquals("stray mark", Formats.speakable("stray \u0301 mark", Lang.EN))
        assertEquals("café", Formats.speakable("cafe\u0301", Lang.ES))
        assertEquals("zerowidth", Formats.speakable("zero\u200Bwidth", Lang.EN))
    }

    @Test
    fun `expressions are spoken`() {
        assertEquals("15 percent of 80", Formats.speakExpression("15% of 80", Lang.EN))
        assertEquals("10 divided by 4", Formats.speakExpression("10/4", Lang.EN))
        assertEquals("10 entre 4", Formats.speakExpression("10/4", Lang.ES))
        assertEquals("2 times 3 plus 1", Formats.speakExpression("2*3+1", Lang.EN))
        assertEquals("2 por 3 más 1", Formats.speakExpression("2×3+1", Lang.ES))
        assertEquals("5 minus 3", Formats.speakExpression("5-3", Lang.EN))
    }
}
