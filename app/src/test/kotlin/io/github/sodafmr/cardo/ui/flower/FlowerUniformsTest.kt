package io.github.sodafmr.cardo.ui.flower

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FlowerUniformsTest {
    private fun uniforms(frame: FlowerFrame, width: Int = 400, height: Int = 400, reduced: Boolean = false): FloatArray {
        val out = FloatArray(FlowerUniforms.SIZE)
        FlowerUniforms.fill(StaticFlowerPose(frame, reduced), width, height, FlowerLod.forSize(minOf(width, height)), out)
        return out
    }

    @Test
    fun everyStateGivesFiniteValuesTheShadersExpect() {
        for (reduced in listOf(false, true)) {
            for (state in FlowerState.entries) {
                for (step in 0..10) {
                    val u = uniforms(FlowerFrame(state, step / 10f, level = 1f), reduced = reduced)
                    val where = "$state at ${step / 10f}, reduced=$reduced"
                    assertTrue(where, u.all { it.isFinite() })
                    assertTrue("$where bloom ${u[FlowerUniforms.GROW]}", u[FlowerUniforms.GROW] in 0f..1.15f)
                    assertTrue("$where alpha", u[FlowerUniforms.LOOK + 3] in 0f..1f)
                    assertTrue("$where seeds", u[FlowerUniforms.SEEDS_AT] in 0f..1f)
                    for (i in 0 until FlowerMotion.HISTORY) assertTrue("$where level $i", u[FlowerUniforms.LEVEL + i] in 0f..1f)
                }
            }
        }
    }

    @Test
    fun theUniformBlockHasNoGapsOrOverlaps() {
        var next = 0
        FlowerUniforms.all.forEach {
            assertEquals(it.name, next, it.offset)
            next += it.size
        }
        assertEquals(FlowerUniforms.SIZE, next)
    }

    @Test
    fun theBloomStaysRoundAndCentredOnAnySurface() {
        for ((w, h) in listOf(400 to 400, 1080 to 600, 300 to 900)) {
            val u = uniforms(FlowerFrame(FlowerState.Listening, 0.5f, 0f), w, h)
            assertEquals("$w x $h", u[FlowerUniforms.FRAME] * w, u[FlowerUniforms.FRAME + 1] * h, 0.01f)
            assertEquals(0f, u[FlowerUniforms.FRAME + 2], 0f)
            assertEquals("resting bloom sits in the middle", 0f, u[FlowerUniforms.FRAME + 3], 0f)
        }
    }

    @Test
    fun aHiddenBloomIsWhollyBelowTheBottomEdge() {
        val u = uniforms(FlowerFrame(FlowerState.Hidden, 0f, 0f), 600, 400)
        val radius = u[FlowerUniforms.FRAME + 1] * 1.3f
        assertTrue("top of the bloom is below the edge", u[FlowerUniforms.FRAME + 3] + radius <= -1f)
    }

    @Test
    fun loudAndQuietVoicesDiffer() {
        val quiet = uniforms(FlowerFrame(FlowerState.Listening, 0.5f, 0.15f))
        val loud = uniforms(FlowerFrame(FlowerState.Listening, 0.5f, 0.95f))
        val quietPeak = (0 until FlowerMotion.HISTORY).maxOf { quiet[FlowerUniforms.LEVEL + it] }
        val loudPeak = (0 until FlowerMotion.HISTORY).maxOf { loud[FlowerUniforms.LEVEL + it] }
        assertTrue("$quietPeak vs $loudPeak", loudPeak > quietPeak * 4f)
        assertTrue("louder glows more", loud[FlowerUniforms.GLOW] > quiet[FlowerUniforms.GLOW])
    }

    @Test
    fun reducedMotionSendsNoWavesAndNoSwirlButKeepsTheStateColours() {
        val thinking = uniforms(FlowerFrame(FlowerState.Thinking, 0.5f, 0.8f), reduced = true)
        val speaking = uniforms(FlowerFrame(FlowerState.Speaking, 0.5f, 0.8f), reduced = true)
        val listening = uniforms(FlowerFrame(FlowerState.Listening, 0.5f, 0.8f), reduced = true)
        assertEquals("no swirl", 0f, thinking[FlowerUniforms.MOTION + 2], 0f)
        for (i in 0 until FlowerMotion.HISTORY) assertEquals(0f, speaking[FlowerUniforms.LEVEL + i], 0f)
        assertEquals("the bloom is frozen at one moment", listening[FlowerUniforms.TIME], thinking[FlowerUniforms.TIME], 0f)
        assertTrue("thinking is cooler", thinking[FlowerUniforms.TINT] > 0.5f)
        assertTrue("speaking is warmer", speaking[FlowerUniforms.TINT + 1] > 0.5f)
        assertEquals(0f, listening[FlowerUniforms.TINT], 0f)
    }

    @Test
    fun detailGrowsWithSizeAndStaysWithinBudget() {
        assertEquals(FlowerLod.Small, FlowerLod.forSize(140))
        assertEquals(FlowerLod.Medium, FlowerLod.forSize(480))
        assertEquals(FlowerLod.Large, FlowerLod.forSize(720))
        assertEquals(FlowerLod.Hero, FlowerLod.forSize(1024))
        FlowerLod.entries.zipWithNext { a, b -> assertTrue("$a < $b", a.florets < b.florets && a.triangles < b.triangles) }
        assertTrue("the panel's bloom has enough florets", FlowerLod.Medium.florets in 700..1500)
        assertTrue("and few enough triangles: ${FlowerLod.Large.triangles}", FlowerLod.Large.triangles < 160_000)
        FlowerLod.entries.forEach { assertTrue("$it fits 16-bit indices", (it.rings + FlowerLod.CAP_RINGS) * it.sides < 65_536) }
    }

    /**
     * Not a check: with `CARDO_FLOWER_FRAMES=<dir>` set, writes the uniform blocks of a walk through every state as
     * JSON, so the same GLSL can be rendered off the device frame by frame (`CARDO_FLOWER_SIZE=<w>x<h>`, default 400).
     */
    @Test
    fun writesFramesWhenAsked() {
        val dir = System.getenv("CARDO_FLOWER_FRAMES") ?: return
        val (width, height) = (System.getenv("CARDO_FLOWER_SIZE") ?: "400x400").split("x").map { it.toInt() }
        val steps = (System.getenv("CARDO_FLOWER_STEPS") ?: "48").toInt()
        val lod = FlowerLod.forSize(minOf(width, height))
        fun json(name: String, frame: FlowerFrame, reduced: Boolean): String {
            val u = uniforms(frame, width, height, reduced)
            val fields = FlowerUniforms.all.joinToString(",") { f ->
                "\"${f.name}\":[" + (0 until f.size).joinToString(",") { u[f.offset + it].toString() } + "]"
            }
            return "{\"name\":\"$name\",\"lod\":[${lod.lobes},${lod.styles},${lod.rings},${lod.sides},${lod.clumps}],\"uniforms\":{$fields}}"
        }
        File(dir).mkdirs()
        val walks = FlowerState.entries.filter { it != FlowerState.Hidden }.map { it.name.lowercase() to (it to 0.9f) } +
            ("listening_quiet" to (FlowerState.Listening to 0.15f))
        for ((name, walk) in walks) {
            val frames = (0 until steps).map { json("%s_%03d".format(name, it), FlowerFrame(walk.first, it / (steps - 1f), walk.second), false) }
            File(dir, "$name.json").writeText(frames.joinToString(",\n", "[", "]"))
        }
        val stills = FlowerState.entries.filter { it != FlowerState.Hidden && it != FlowerState.Dismiss }.map {
            json("reduced_" + it.name.lowercase(), FlowerFrame(it, 1f, 0.6f), true)
        } + json("rest", FlowerFrame(FlowerState.Listening, 0.35f, 0f), false)
        File(dir, "stills.json").writeText(stills.joinToString(",\n", "[", "]"))
    }
}
