package io.github.sodafmr.cardo.voice.engine

import io.github.sodafmr.cardo.voice.VoiceLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenTextTest {
    private fun check(language: VoiceLanguage, vararg cases: Pair<String, String>) {
        val spoken = SpokenText(language)
        for ((written, said) in cases) assertEquals(said, spoken.of(written))
    }

    @Test
    fun `spanish figures become words`() = check(
        VoiceLanguage.ES,
        "Alarma a las 7:15." to "Alarma a las siete y cuarto.",
        "Es la 1:05" to "Es la una y cinco",
        "Son las 13:00." to "Es la una de la tarde.",
        "Te aviso mañana a las 17:30." to "Te aviso mañana a las cinco y media de la tarde.",
        "Comida a las 12:45 y cena a las 20:45." to "Comida a la una menos cuarto y cena a las nueve menos cuarto de la noche.",
        "Son las 23:40" to "Son las doce menos veinte de la noche",
        "Alarma puesta para las 0:07." to "Alarma puesta para las doce y siete de la noche.",
        "Nos vemos a las 5:00 de la tarde" to "Nos vemos a las cinco de la tarde",
        "Te aviso a las 17:00: Llamar al dentista." to "Te aviso a las cinco de la tarde: Llamar al dentista.",
        "Fue un escritor del siglo XIX." to "Fue un escritor del siglo diecinueve.",
        "Los siglos XV y XVI" to "Los siglos quince y dieciséis",
        "Felipe VI, Isabel II, Juan Pablo II y Alfonso XIII" to "Felipe sexto, Isabel segunda, Juan Pablo segundo y Alfonso trece",
        "La II Guerra Mundial" to "La segunda Guerra Mundial",
        "El iPhone X y el plan B" to "El iPhone X y el plan B",
        "¿Lo envío por SMS?" to "¿Lo envío por ese eme ese?",
        "Un MP3, el USB de la TV y la NASA" to "Un eme pe tres, el USB de la te uve y la NASA",
        "Skłodowska, Dvořák, València, Barça y pingüino" to "Sklodowska, Dvorák, Valéncia, Barsa y pingüino",
        "De 9:00 a 10:30" to "De nueve a diez treinta",
        "Mañana, máxima de 31 °C y mínima de -1°." to "Mañana, máxima de treinta y un grados y mínima de menos un grado.",
        "El 18 % de 250 es 45." to "El dieciocho por ciento de doscientos cincuenta es cuarenta y cinco.",
        "Tienes 21 llamadas y 1 mensaje." to "Tienes veintiuna llamadas y un mensaje.",
        "Son 1.250,50 €" to "Son mil doscientos cincuenta euros con cincuenta",
        "Cuesta 1 € o 1,50 €" to "Cuesta un euro o un euro con cincuenta",
        "Pesa 3,5 kg" to "Pesa tres coma cinco kilos",
        "Llama al 600 123 456" to "Llama al seis cero cero, uno dos tres, cuatro cinco seis",
        "Hay 1.000.021 personas y 0,05 % más" to "Hay un millón veintiuna personas y cero coma cero cinco por ciento más",
        "El año 2026, 31.500 votos" to "El año dos mil veintiséis, treinta y un mil quinientos votos",
        "Suena «Entre dos aguas» 🎵 — Paco de Lucía…" to "Suena Entre dos aguas, Paco de Lucía...",
    )

    @Test
    fun `english figures become words`() = check(
        VoiceLanguage.EN,
        "Alarm set for 7:05 AM." to "Alarm set for seven oh five AM.",
        "It is 10:00" to "It is ten",
        "High of 31°F & low of -2°." to "High of thirty-one degrees and low of minus two degrees.",
        "That is $1,250.50 or 3.5%" to "That is one thousand two hundred fifty dollars fifty or three point five percent",
        "June 22nd, 2026" to "June twenty-second, twenty twenty-six",
        "1 mi, 5 km" to "one mile, five kilometers",
        "The 12th, the 20th and 3.14, in 1905" to "The twelfth, the twentieth and three point one four, in nineteen oh five",
        "Call +34600123456" to "Call plus three four six, zero zero one, two three four, five six",
    )
}
