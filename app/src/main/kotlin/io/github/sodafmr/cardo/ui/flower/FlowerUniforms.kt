package io.github.sodafmr.cardo.ui.flower

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * How much geometry the bloom gets at a given size on screen: fewer, broader florets when it is small, so it stays
 * full and cheap; more and finer ones when it is large.
 *
 * @param lobes pale corolla lobes
 * @param styles slender styles
 * @param clumps pollen clumps on a style that carries pollen
 * @param pollen share of the styles that carry pollen: all of them on a large bloom, few on a small one, where more
 *   would no longer be seen as pollen
 * @param rings rings of vertices along the body of a floret (four more round off its tip)
 * @param sides vertices around a floret
 * @param width half-width of a floret, in bloom radii
 */
internal enum class FlowerLod(val lobes: Int, val styles: Int, val rings: Int, val sides: Int, val clumps: Int, val pollen: Float, val width: Float) {
    Small(440, 220, 5, 4, 1, 0.25f, 0.0235f),
    Medium(760, 380, 8, 5, 1, 0.4f, 0.0180f),
    Large(1000, 500, 10, 6, 2, 1f, 0.0160f);

    val florets get() = lobes + styles

    /** Vertices sent through the vertex shader per frame: florets, pollen quads, seeds, halo. */
    val vertices get() = florets * (rings + CAP_RINGS) * sides + styles * clumps * 4 + FlowerUniforms.SEEDS * 4 + 4

    val triangles get() = florets * (rings + CAP_RINGS - 1) * sides * 2 + styles * clumps * 2 + FlowerUniforms.SEEDS * 2 + 2

    companion object {
        const val CAP_RINGS = 4

        /** The detail for a surface whose shorter side is [pixels]. */
        fun forSize(pixels: Int): FlowerLod = when {
            pixels <= 280 -> Small
            pixels <= 640 -> Medium
            else -> Large
        }
    }
}

/**
 * One frame of the bloom as the flat block of numbers its shaders read. The names are the GLSL uniforms in
 * `res/raw/flower_*.glsl`; everything that decides how a [FlowerPose] looks is either here or in those shaders.
 */
internal object FlowerUniforms {
    class Uniform(val name: String, val offset: Int, val size: Int)

    const val TIME = 0
    const val COUNT = 1
    const val CAMERA = 3
    const val FRAME = 7
    const val GROW = 11
    const val MOTION = 15
    const val WAVE = 19
    const val LEVEL = 23
    const val LEVEL_SHIFT = LEVEL + FlowerMotion.HISTORY
    const val LOOK = LEVEL_SHIFT + 1
    const val TINT = LOOK + 4
    const val HALO = TINT + 4
    const val SEEDS_AT = HALO + 4
    const val GRAIN = SEEDS_AT + 4
    const val GLOW = GRAIN + 4
    const val SIZE = GLOW + 4

    val all = listOf(
        Uniform("uTime", TIME, 1),
        Uniform("uCount", COUNT, 2),
        Uniform("uCamera", CAMERA, 4),
        Uniform("uFrame", FRAME, 4),
        Uniform("uGrow", GROW, 4),
        Uniform("uMotion", MOTION, 4),
        Uniform("uWave", WAVE, 4),
        Uniform("uLevel", LEVEL, FlowerMotion.HISTORY),
        Uniform("uLevelShift", LEVEL_SHIFT, 1),
        Uniform("uLook", LOOK, 4),
        Uniform("uTint", TINT, 4),
        Uniform("uHalo", HALO, 4),
        Uniform("uSeeds", SEEDS_AT, 4),
        Uniform("uGrain", GRAIN, 4),
        Uniform("uGlow", GLOW, 4),
    )

    /** Pappus seeds released on success. */
    const val SEEDS = 9

    /** Share of the shorter half-side that one bloom radius takes: room is left for loud florets, strays and glow. */
    const val FIT = 0.56f

    /** Camera distance in bloom radii: close enough for the nearer florets to loom and slide over the farther ones. */
    private const val CAMERA_DISTANCE = 4.6f
    private const val FLOW = 0.12f
    private const val TAU = (2.0 * PI).toFloat()

    /** Writes [pose] for a surface of [width] x [height] pixels into [out] (at least [SIZE] long). Allocates nothing. */
    fun fill(pose: FlowerPose, width: Int, height: Int, lod: FlowerLod, out: FloatArray) {
        val t = pose.time
        val still = pose.reducedMotion
        val open = pose.bloom.coerceIn(0f, 1f)
        out[TIME] = t
        out[COUNT] = lod.lobes.toFloat()
        out[COUNT + 1] = lod.styles.toFloat()

        // A slow tilt and spin, so nearer florets slide over farther ones. The rising bud leans back and squares up
        // to the camera as it opens.
        out[CAMERA] = 0.11f * sin(0.31f * t) + 0.05f * sin(0.83f * t + 1f) - 0.30f * (1f - open)
        out[CAMERA + 1] = 0.11f * cos(0.27f * t + 0.6f) + 0.05f * sin(0.71f * t)
        out[CAMERA + 2] = 0.05f * t
        out[CAMERA + 3] = CAMERA_DISTANCE

        // The bloom sits in the middle of the surface and comes up from below its bottom edge.
        val shorter = min(width, height).coerceAtLeast(1).toFloat()
        val scaleY = FIT * shorter / height.coerceAtLeast(1)
        out[FRAME] = FIT * shorter / width.coerceAtLeast(1)
        out[FRAME + 1] = scaleY
        out[FRAME + 2] = 0f
        out[FRAME + 3] = -(1f - pose.rise) * (1f + 1.35f * scaleY)

        out[GROW] = pose.bloom
        out[GROW + 1] = pose.fold
        out[GROW + 2] = 1f
        out[GROW + 3] = lod.width

        // The current slackens when the flower folds and quickens a little with the voice.
        out[MOTION] = FLOW * (1f - 0.5f * pose.fold) * (1f + 0.8f * pose.amplitude)
        out[MOTION + 1] = pose.swirl * TAU
        out[MOTION + 2] = if (still) 0f else pose.wave
        out[MOTION + 3] = 1f

        // Listening: crests that lengthen and part the florets as they run out. Speaking: rings of light leaving the
        // core, with hardly any reach.
        val speak = pose.speak
        out[WAVE] = 0.26f + (0.05f - 0.26f) * speak
        out[WAVE + 1] = 0.20f + (0.05f - 0.20f) * speak
        out[WAVE + 2] = 20f + (12f - 20f) * speak
        out[WAVE + 3] = if (still) 0f else speak
        for (i in 0 until FlowerMotion.HISTORY) out[LEVEL + i] = if (still) 0f else pose.levelAgo(i)
        out[LEVEL_SHIFT] = pose.levelShift

        out[LOOK] = pose.glow
        out[LOOK + 1] = pose.desaturate
        out[LOOK + 2] = pose.brighten
        out[LOOK + 3] = pose.alpha

        // With nothing moving, colour alone has to tell the states apart.
        out[TINT] = pose.wave * if (still) 0.6f else 0.35f
        out[TINT + 1] = speak * if (still) 0.7f else 0.2f
        out[TINT + 2] = 0.28f
        out[TINT + 3] = 0.24f

        out[HALO] = 1f
        out[HALO + 1] = open
        out[HALO + 2] = pose.amplitude
        out[HALO + 3] = 0f

        out[SEEDS_AT] = pose.seedsProgress
        out[SEEDS_AT + 1] = SEEDS.toFloat()
        out[SEEDS_AT + 2] = 0f
        out[SEEDS_AT + 3] = 0f

        out[GRAIN] = 1.75f
        out[GRAIN + 1] = lod.clumps.toFloat()
        out[GRAIN + 2] = lod.pollen
        out[GRAIN + 3] = 0f

        out[GLOW] = 0.10f + 0.06f * pose.glow + 0.20f * pose.brighten + 0.10f * pose.amplitude
        out[GLOW + 1] = 0.15f
        out[GLOW + 2] = 0f
        out[GLOW + 3] = 0f
    }
}
