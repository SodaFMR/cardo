package io.github.sodafmr.cardo.ui.flower

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import io.github.sodafmr.cardo.ui.theme.CardoColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The thistle's shape, computed once and deterministic per [seed]. Nothing here changes per frame.
 *
 * Unit space: x to the right, **y up**, origin at the receptacle (the bottom of the bulb, where the stem joins).
 * One unit is roughly the resting height of the whole flower from receptacle to crown top. The drawer scales unit
 * space to pixels and flips y.
 *
 * - **Crown:** [filamentCount] filaments rooted on the crown disc at the top of the bulb (a Vogel sunflower spiral, so
 *   the brush is evenly dense). Each has an angle from vertical (more upright in the centre, splaying to the sides),
 *   a length (a dome-shaped brush), an outward bend, a width in dp (1.2–2.4), a noise phase, an azimuth around the
 *   crown (for the thinking hue wave), a depth (0 back … 1 front), a bloom delay (centre first) and a tip colour.
 *   Arrays are in back-to-front draw order.
 * - **Involucre:** [bractRows] rows of overlapping lanceolate bracts on the ovoid bulb. Each bract places one canonical
 *   pointed outline (the drawer's lanceolate bract: base at the origin, tip one height above) at a position, size and tilt, with a shade (roundness and light from the upper
 *   left), a rim-light strength and a spine curl. Arrays are in draw order: top row first, so lower bracts overlap the
 *   bases of the ones above, and within a row from the silhouette inwards.
 * - **Seeds:** 6–12 thistle-down seeds (a dot plus [SEED_HAIRS] radial hairs) for the success flourish.
 */
class FlowerGeometry(val seed: Int = 7, val filamentCount: Int = 72, val bractRows: Int = 4) {

    init {
        require(filamentCount in 60..90) { "a thistle crown has 60–90 filaments, not $filamentCount" }
        require(bractRows in 2..6) { "bractRows must be 2–6, not $bractRows" }
    }

    // --- crown ----------------------------------------------------------------------------------------
    val filamentBaseX = FloatArray(filamentCount)
    val filamentBaseY = FloatArray(filamentCount)

    /** Degrees from vertical, positive leans right. */
    val filamentAngle = FloatArray(filamentCount)

    /** Unit length at full bloom and zero level. */
    val filamentLength = FloatArray(filamentCount)

    /** Sideways offset of the tip as a fraction of the length (positive bends right). */
    val filamentBend = FloatArray(filamentCount)
    val filamentWidthDp = FloatArray(filamentCount)
    val filamentPhase = FloatArray(filamentCount)

    /** Position around the crown in turns (0..1), the coordinate the thinking hue wave travels along. */
    val filamentAzimuth = FloatArray(filamentCount)

    /** 0 = back of the brush, 1 = front. Arrays are sorted by this ascending. */
    val filamentDepth = FloatArray(filamentCount)

    /** Bloom start, in units of the bloom timeline (0..[BLOOM_STAGGER]); the centre opens first. */
    val filamentDelay = FloatArray(filamentCount)

    /** Index into the drawer's three crown gradients (violet-leaning, classic, magenta-leaning). */
    val filamentVariant = IntArray(filamentCount)

    /** ARGB of the luminous tip, between Lilac and Petal White. */
    val filamentTipColor = IntArray(filamentCount)

    // --- involucre ------------------------------------------------------------------------------------
    val bractCount: Int
    val bractRow: IntArray
    val bractX: FloatArray
    val bractY: FloatArray
    val bractWidth: FloatArray
    val bractHeight: FloatArray

    /** Degrees from vertical, positive leans right. */
    val bractAngle: FloatArray

    /** Darkening overlay alpha 0..0.7. */
    val bractShade: FloatArray

    /** Rim-light alpha 0..1. */
    val bractRim: FloatArray

    /** Spine curl: sign is the side it curls to, magnitude its length relative to the bract. */
    val bractSpine: FloatArray

    // --- seeds ----------------------------------------------------------------------------------------
    val seedCount: Int
    val seedX: FloatArray
    val seedY: FloatArray
    val seedDrift: FloatArray
    val seedRise: FloatArray
    val seedPhase: FloatArray
    val seedDelay: FloatArray
    val seedSize: FloatArray

    /** [seedCount] × [SEED_HAIRS] hair angles in degrees from vertical. */
    val seedHairAngle: FloatArray

    /** [seedCount] × [SEED_HAIRS] hair lengths in units. */
    val seedHairLength: FloatArray

    init {
        val rnd = Random(seed)
        buildCrown(rnd)

        // Bracts: each row a ring of bracts over the visible hemisphere plus the silhouette (longitude ±104°).
        val placements = ArrayList<FloatArray>()
        for (row in 0 until bractRows) {
            val t = row / (bractRows - 1f) // 0 bottom … 1 top
            val perRow = 12
            val step = 208f / (perRow - 1)
            val offset = if (row % 2 == 1) step / 2f else 0f
            var k = 0
            while (true) {
                val lonDeg = -104f + offset + k * step + rnd.nextFloat(-4f, 4f)
                k++
                if (lonDeg > 104f) break
                val lon = lonDeg * DEG
                val baseY = BULB_BASE_Y + row * (BULB_ROW_SPAN / bractRows)
                val height = (0.15f - 0.008f * row) * rnd.nextFloat(0.92f, 1.08f)
                val surfaceY = baseY + height * 0.25f
                val facing = cos(lon).coerceAtLeast(0f)
                val x = bulbRadius(surfaceY) * sin(lon)
                val width = (0.068f - 0.006f * row) * (0.4f + 0.6f * facing) * rnd.nextFloat(0.9f, 1.1f)
                // Lower rows spread outward like the reflexed outer bracts of a Cirsium; top rows hug the crown.
                val splay = 22f + 34f * (1f - t)
                val angle = sin(lon) * splay + rnd.nextFloat(-5f, 5f)
                val side = sin(lon)
                val shade = (0.06f + 0.42f * side * side + 0.24f * (1f - t) + 0.14f * side + rnd.nextFloat(0f, 0.06f))
                    .coerceIn(0f, 0.7f)
                val rim = ((0.55f - 0.45f * side) * (0.55f + 0.45f * t) * facing.coerceAtLeast(0.25f)).coerceIn(0f, 1f)
                val curl = if (abs(lonDeg) < 12f) (if (rnd.nextBoolean()) 1f else -1f) else sign(lonDeg)
                val spine = curl * rnd.nextFloat(0.4f, 0.65f)
                // Draw key: top rows first, then from the silhouette inwards (the front bract overlaps its neighbours).
                val order = (bractRows - row) * 1000f + (90f - abs(lonDeg).coerceAtMost(110f))
                placements += floatArrayOf(order, row.toFloat(), x, baseY, width, height, angle, shade, rim, spine)
            }
        }
        placements.sortBy { it[0] }
        bractCount = placements.size
        bractRow = IntArray(bractCount) { placements[it][1].toInt() }
        bractX = FloatArray(bractCount) { placements[it][2] }
        bractY = FloatArray(bractCount) { placements[it][3] }
        bractWidth = FloatArray(bractCount) { placements[it][4] }
        bractHeight = FloatArray(bractCount) { placements[it][5] }
        bractAngle = FloatArray(bractCount) { placements[it][6] }
        bractShade = FloatArray(bractCount) { placements[it][7] }
        bractRim = FloatArray(bractCount) { placements[it][8] }
        bractSpine = FloatArray(bractCount) { placements[it][9] }

        // Seeds lift off the upper crown.
        seedCount = 6 + rnd.nextInt(7)
        seedX = FloatArray(seedCount)
        seedY = FloatArray(seedCount)
        seedDrift = FloatArray(seedCount)
        seedRise = FloatArray(seedCount)
        seedPhase = FloatArray(seedCount)
        seedDelay = FloatArray(seedCount)
        seedSize = FloatArray(seedCount)
        seedHairAngle = FloatArray(seedCount * SEED_HAIRS)
        seedHairLength = FloatArray(seedCount * SEED_HAIRS)
        for (s in 0 until seedCount) {
            val a = (-40f + 80f * (s + rnd.nextFloat(0.2f, 0.8f)) / seedCount) * DEG
            val r = rnd.nextFloat(0.28f, 0.46f)
            seedX[s] = sin(a) * r
            seedY[s] = CROWN_Y + cos(a) * r
            seedDrift[s] = sin(a) * 0.18f + rnd.nextFloat(-0.06f, 0.06f)
            seedRise[s] = rnd.nextFloat(0.26f, 0.44f)
            seedPhase[s] = rnd.nextFloat(0f, TAU)
            seedDelay[s] = rnd.nextFloat(0f, 0.24f)
            seedSize[s] = rnd.nextFloat(0.8f, 1.15f)
            for (h in 0 until SEED_HAIRS) {
                val spread = -78f + 156f * h / (SEED_HAIRS - 1)
                seedHairAngle[s * SEED_HAIRS + h] = spread + rnd.nextFloat(-7f, 7f)
                seedHairLength[s * SEED_HAIRS + h] = rnd.nextFloat(0.034f, 0.05f) * seedSize[s]
            }
        }
    }

    private fun buildCrown(rnd: Random) {
        val n = filamentCount
        val depth = FloatArray(n)
        val x = FloatArray(n)
        val y = FloatArray(n)
        val angle = FloatArray(n)
        val length = FloatArray(n)
        val bend = FloatArray(n)
        val width = FloatArray(n)
        val phase = FloatArray(n)
        val azimuth = FloatArray(n)
        val delay = FloatArray(n)
        val variant = IntArray(n)
        val tip = IntArray(n)
        for (i in 0 until n) {
            // Vogel spiral over the crown disc: even density, deterministic layout; the seed only adds jitter.
            val r = sqrt((i + 0.5f) / n)
            val az = (i * GOLDEN_ANGLE + rnd.nextFloat(-0.12f, 0.12f)).mod(TAU)
            val across = r * cos(az) // -1 left … 1 right
            val toward = r * sin(az) // -1 back … 1 front
            x[i] = CROWN_RX * across
            y[i] = CROWN_Y - CROWN_RY * toward
            angle[i] = (CROWN_SPLAY * across * rnd.nextFloat(0.85f, 1.1f) + rnd.nextFloat(-4f, 4f))
                .coerceIn(-CROWN_SPLAY - 5f, CROWN_SPLAY + 5f)
            length[i] = 0.5f * (1f - 0.3f * across * across) * (1f - 0.12f * toward.coerceAtLeast(0f)) *
                rnd.nextFloat(0.9f, 1.05f)
            val outward = (abs(angle[i]) / CROWN_SPLAY).coerceAtMost(1f)
            bend[i] = sign(angle[i]) * (0.02f + 0.08f * outward) * rnd.nextFloat(0.6f, 1.3f) + rnd.nextFloat(-0.02f, 0.02f)
            depth[i] = ((toward + 1f) / 2f).coerceIn(0f, 1f)
            width[i] = (1.2f + 1.2f * (0.4f * depth[i] + 0.6f * rnd.nextFloat())).coerceIn(1.2f, 2.4f)
            phase[i] = rnd.nextFloat(0f, TAU)
            azimuth[i] = az / TAU
            delay[i] = (BLOOM_STAGGER * (0.78f * outward + 0.22f * rnd.nextFloat())).coerceIn(0f, BLOOM_STAGGER)
            val pick = rnd.nextFloat()
            variant[i] = if (pick < 0.28f) 0 else if (pick < 0.68f) 1 else 2
            tip[i] = lerp(CardoColors.Lilac, CardoColors.PetalWhite, (0.25f + 0.45f * depth[i] + 0.3f * rnd.nextFloat()).coerceIn(0f, 1f))
                .toArgb()
        }
        // Back-to-front draw order.
        val order = (0 until n).sortedBy { depth[it] }
        order.forEachIndexed { to, from ->
            filamentDepth[to] = depth[from]
            filamentBaseX[to] = x[from]
            filamentBaseY[to] = y[from]
            filamentAngle[to] = angle[from]
            filamentLength[to] = length[from]
            filamentBend[to] = bend[from]
            filamentWidthDp[to] = width[from]
            filamentPhase[to] = phase[from]
            filamentAzimuth[to] = azimuth[from]
            filamentDelay[to] = delay[from]
            filamentVariant[to] = variant[from]
            filamentTipColor[to] = tip[from]
        }
    }

    /**
     * How far filament [i] has bloomed (0 closed … 1 open) when the shared bloom timeline is at [progress] (0..1).
     * Centre filaments start first. Each one unfurls like a released spring: it starts from rest, overshoots by about
     * 5% and settles at exactly 1, which every filament reaches by progress 1.
     */
    fun bloomAt(i: Int, progress: Float): Float {
        if (progress <= 0f) return 0f
        if (progress >= 1f) return 1f
        val x = (progress * (1f + BLOOM_STAGGER) - filamentDelay[i]).coerceIn(0f, 1f)
        val u = 1f - x
        return 1f - u * u * u * (1f + 3f * x) + BLOOM_OVERSHOOT * x * x * u
    }

    companion object {
        /** Hairs per thistle-down seed. */
        const val SEED_HAIRS = 7

        /** Fraction of the bloom timeline spent staggering (centre first, outermost last). */
        const val BLOOM_STAGGER = 0.7f

        /** Overshoot term of each filament's unfurl (0.6 ≈ 5% past full length). */
        internal const val BLOOM_OVERSHOOT = 0.6f

        /** Height of the crown disc where filaments root, just under the top rim of the bulb. */
        const val CROWN_Y = 0.355f

        /** Half-width and depth (projected) of the crown disc. */
        const val CROWN_RX = 0.15f
        const val CROWN_RY = 0.04f

        /** Largest lean of a filament from vertical, in degrees. */
        const val CROWN_SPLAY = 38f

        /** Bulb (involucre) profile: an ellipse from [BULB_BOTTOM] to [BULB_TOP] with half-width [BULB_RADIUS]. */
        const val BULB_BOTTOM = -0.015f
        const val BULB_TOP = 0.365f
        const val BULB_RADIUS = 0.19f

        /** Where the lowest bract row sits and how much height the rows span. */
        internal const val BULB_BASE_Y = 0.015f
        internal const val BULB_ROW_SPAN = 0.29f

        private const val DEG = (PI / 180.0).toFloat()
        private const val TAU = (2.0 * PI).toFloat()
        private val GOLDEN_ANGLE = (PI * (3.0 - sqrt(5.0))).toFloat()

        /** Half-width of the bulb body at height [y] (unit space). */
        fun bulbRadius(y: Float): Float {
            val centre = (BULB_TOP + BULB_BOTTOM) / 2f
            val half = (BULB_TOP - BULB_BOTTOM) / 2f
            val k = ((y - centre) / half).coerceIn(-1f, 1f)
            return BULB_RADIUS * sqrt(1f - k * k)
        }
    }
}

private fun Random.nextFloat(from: Float, until: Float): Float = from + nextFloat() * (until - from)
