package io.github.sodafmr.cardo.ui.flower

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowerGeometryTest {

    @Test
    fun sameSeedGivesIdenticalArrays() {
        val a = FlowerGeometry(seed = 7)
        val b = FlowerGeometry(seed = 7)
        listOf<(FlowerGeometry) -> FloatArray>(
            { it.filamentBaseX }, { it.filamentBaseY }, { it.filamentAngle }, { it.filamentLength },
            { it.filamentBend }, { it.filamentWidthDp }, { it.filamentPhase }, { it.filamentAzimuth },
            { it.filamentDepth }, { it.filamentDelay },
            { it.bractX }, { it.bractY }, { it.bractWidth }, { it.bractHeight }, { it.bractAngle },
            { it.bractShade }, { it.bractRim }, { it.bractSpine },
            { it.seedX }, { it.seedY }, { it.seedDrift }, { it.seedRise }, { it.seedPhase }, { it.seedDelay },
            { it.seedHairAngle }, { it.seedHairLength },
        ).forEach { field -> assertArrayEquals(field(a), field(b), 0f) }
        assertArrayEquals(a.filamentTipColor, b.filamentTipColor)
        assertArrayEquals(a.filamentVariant, b.filamentVariant)
        assertArrayEquals(a.bractRow, b.bractRow)
    }

    @Test
    fun differentSeedsGiveDifferentFlowers() {
        assertFalse(FlowerGeometry(seed = 7).filamentLength.contentEquals(FlowerGeometry(seed = 8).filamentLength))
    }

    @Test
    fun defaultFilamentCountIsWithinTheThistleRange() {
        val g = FlowerGeometry()
        assertTrue(g.filamentCount in 60..90)
        assertEquals(g.filamentCount, g.filamentAngle.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTooFewFilaments() {
        FlowerGeometry(filamentCount = 40)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTooManyFilaments() {
        FlowerGeometry(filamentCount = 120)
    }

    @Test
    fun filamentWidthsStayFineAndGraceful() {
        FlowerGeometry().filamentWidthDp.forEach { assertTrue("width $it", it in 1.2f..2.4f) }
    }

    @Test
    fun filamentsAreDrawnBackToFront() {
        val depth = FlowerGeometry().filamentDepth
        for (i in 1 until depth.size) assertTrue(depth[i] >= depth[i - 1])
    }

    @Test
    fun everyBractRowIsPresent() {
        val g = FlowerGeometry(bractRows = 5)
        assertEquals((0 until 5).toSet(), g.bractRow.toSet())
        assertTrue(g.bractCount >= 5 * 5)
    }

    @Test
    fun seedCountIsBetweenSixAndTwelve() {
        (1..20).forEach { seed -> assertTrue(FlowerGeometry(seed = seed).seedCount in 6..12) }
    }

    @Test
    fun bloomRunsFromClosedToFullyOpen() {
        val g = FlowerGeometry()
        for (i in 0 until g.filamentCount) {
            assertEquals(0f, g.bloomAt(i, 0f), 0f)
            assertEquals(1f, g.bloomAt(i, 1f), 0f)
        }
        // Staggered: half way through, the centre is further along than the outermost filament.
        val centre = g.filamentAngle.indices.minBy { kotlin.math.abs(g.filamentAngle[it]) }
        val outer = g.filamentAngle.indices.maxBy { kotlin.math.abs(g.filamentAngle[it]) }
        assertTrue(g.bloomAt(centre, 0.4f) > g.bloomAt(outer, 0.4f))
    }
}
