package io.github.sodafmr.cardo.brain.match

import io.github.sodafmr.cardo.brain.Lang
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EntityMatcherTest {
    /** The same candidates, asked for in either language. */
    private class Candidates<T>(private val all: List<Candidate<T>>) {
        fun match(query: String, lang: Lang) = EntityMatcher(all, lang).match(query)
    }

    private fun contacts() = Candidates(
        listOf(
            Candidate("mama", listOf("Mamá"), setOf(Relation.MOTHER)),
            Candidate("bar", listOf("Mama Africa Bar")),
            Candidate("jose", listOf("José Pérez")),
            Candidate("ana1", listOf("Ana López")),
            Candidate("ana2", listOf("Ana María")),
            Candidate("dad", listOf("Papá")),
            Candidate("boss", listOf("Laura Gómez"), setOf(Relation.BOSS)),
        ),
    )

    private fun apps() = Candidates(
        listOf(
            Candidate("spotify", listOf("Spotify")),
            Candidate("maps", listOf("Maps", "Mapas")),
            Candidate("whatsapp", listOf("WhatsApp")),
            Candidate("camera", listOf("Camera", "Cámara")),
        ),
    )

    @Test
    fun relationQueryPrefersTheCandidateCarryingTheRelation() {
        val explicit = Candidates(
            listOf(
                Candidate("a", listOf("Mamá"), setOf(Relation.MOTHER)),
                Candidate("b", listOf("Mama Africa Bar")),
            ),
        )
        val m = explicit.match("mi madre", Lang.ES)
        assertEquals("a", m.first().item)
        assertEquals(1.0f, m.first().score)
        assertEquals("a", explicit.match("my mom", Lang.EN).first().item)
    }

    @Test
    fun relationOnAnotherNamedCandidate() {
        val m = contacts().match("my boss", Lang.EN)
        assertEquals("boss", m.first().item)
        assertEquals(1.0f, m.first().score)
    }

    @Test
    fun everyMotherSpellingFindsMamaButNotTheBar() {
        val c = contacts()
        for (q in listOf("Mamá", "mama", "mum", "mi madre", "mom", "my mother", "mamá")) {
            for (lang in Lang.entries) {
                val m = c.match(q, lang)
                assertEquals("mama", m.first().item, "$q/$lang")
                assertEquals(1.0f, m.first().score, "$q/$lang")
                val bar = m.firstOrNull { it.item == "bar" }
                if (bar != null) assertTrue(bar.score < 1.0f, "$q/$lang")
            }
        }
    }

    @Test
    fun aRelationNameImplicitlyCarriesItsRelationButALongerNameDoesNot() {
        val c = Candidates(listOf(Candidate("bar", listOf("Mama Africa Bar")), Candidate("mum", listOf("Mum"))))
        val m = c.match("mi madre", Lang.ES)
        assertEquals("mum", m.first().item)
        assertTrue(m.none { it.item == "bar" && it.score == 1.0f })
        assertEquals("dad", contacts().match("my father", Lang.EN).first().item)
    }

    @Test
    fun accentsAndCaseDoNotMatter() {
        val c = contacts()
        for (q in listOf("José", "jose", "Jose", "JOSÉ", "pérez jose")) {
            assertEquals("jose", c.match(q, Lang.ES).first().item, q)
        }
        assertEquals(1.0f, c.match("josé pérez", Lang.ES).first().score)
        assertEquals(1.0f, c.match("Jose Perez", Lang.EN).first().score)
    }

    @Test
    fun firstNameMatchesBothAnasAbovePointNine() {
        val m = contacts().match("Ana", Lang.ES)
        assertEquals(listOf("ana1", "ana2"), m.take(2).map { it.item })
        assertTrue(m.take(2).all { it.score >= 0.9f })
        assertEquals(0.92f, m[0].score)
    }

    @Test
    fun surnameAloneMatches() {
        assertEquals("ana1", contacts().match("lopez", Lang.ES).first().item)
    }

    @Test
    fun misspelledAppRanksFirst() {
        val m = apps().match("spotifai", Lang.EN)
        assertEquals("spotify", m.first().item)
        assertTrue(m.first().score >= 0.85f)
    }

    @Test
    fun levenshteinCatchesTyposBelowPhoneticScore() {
        val m = apps().match("whatsap", Lang.EN)
        assertEquals("whatsapp", m.first().item)
        assertTrue(m.first().score in 0.6f..0.9f)
    }

    @Test
    fun spanishPhoneticMatch() {
        val c = Candidates(listOf(Candidate(1, listOf("Valencia")), Candidate(2, listOf("Madrid"))))
        val m = c.match("balensia", Lang.ES)
        assertEquals(1, m.first().item)
        assertEquals(0.85f, m.first().score)
    }

    @Test
    fun nothingCloseGivesAnEmptyList() {
        assertTrue(contacts().match("xyz", Lang.EN).isEmpty())
        assertTrue(apps().match("xyz", Lang.ES).isEmpty())
    }

    @Test
    fun blankOrSymbolQueryGivesAnEmptyList() {
        assertTrue(contacts().match("", Lang.EN).isEmpty())
        assertTrue(contacts().match("   ", Lang.ES).isEmpty())
        assertTrue(contacts().match("?!", Lang.ES).isEmpty())
    }

    @Test
    fun emptyCandidatesAndBlankNamesAreSafe() {
        assertTrue(Candidates<String>(emptyList()).match("ana", Lang.EN).isEmpty())
        val c = Candidates(listOf(Candidate("x", listOf("", "  ")), Candidate("y", emptyList())))
        assertTrue(c.match("ana", Lang.EN).isEmpty())
    }

    @Test
    fun resultsAreSortedCappedAtFiveAndTiesKeepInputOrder() {
        val many = Candidates((1..8).map { Candidate(it, listOf("Ana $it")) })
        val m = many.match("ana", Lang.EN)
        assertEquals(listOf(1, 2, 3, 4, 5), m.map { it.item })
        val mixed = Candidates(
            listOf(
                Candidate("partial", listOf("Ana López")),
                Candidate("exact", listOf("Ana")),
            ),
        ).match("ana", Lang.EN)
        assertEquals(listOf("exact", "partial"), mixed.map { it.item })
    }

    @Test
    fun bestNameWinsAcrossAllNames() {
        val m = apps().match("mapas", Lang.ES)
        assertEquals("maps", m.first().item)
        assertEquals(1.0f, m.first().score)
        assertEquals("camera", apps().match("camara", Lang.ES).first().item)
    }

    @Test
    fun apostrophesAndHyphensAreFolded() {
        val c = Candidates(listOf(Candidate(1, listOf("O'Brien")), Candidate(2, listOf("Ana-María"))))
        assertEquals(1.0f, c.match("obrien", Lang.EN).first().score)
        val m = c.match("ana maria", Lang.ES)
        assertEquals(2, m.first().item)
        assertTrue(m.first().score >= 0.85f)
    }

    @Test
    fun collidingPhoneticCodeWithoutSimilarSpellingDoesNotReachActThreshold() {
        val c = Candidates(listOf(Candidate("paul", listOf("Paul")), Candidate("dan", listOf("Dan"))))
        assertTrue(c.match("bill", Lang.EN).none { it.score >= 0.85f })
        val tokens = Candidates(listOf(Candidate("paul", listOf("Paul Smith"))))
        assertTrue(tokens.match("bill", Lang.EN).none { it.score >= 0.85f })
    }

    @Test
    fun shortCodesStillMatchWhenSpelledAlike() {
        val c = Candidates(listOf(Candidate("anna", listOf("Anna")), Candidate("john", listOf("John"))))
        assertEquals(0.85f, c.match("ana", Lang.EN).first().score)
        assertEquals(0.85f, c.match("jon", Lang.EN).first().score)
    }

    @Test
    fun mariaFindsBothMarioAndMaria() {
        val c = Candidates(listOf(Candidate("mario", listOf("Mario")), Candidate("maria", listOf("María"))))
        for (lang in Lang.entries) {
            val m = c.match("maria", lang)
            assertEquals(listOf("maria", "mario"), m.map { it.item }, "$lang")
        }
    }
}
