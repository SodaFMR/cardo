package io.github.sodafmr.cardo.voice.audio

import kotlin.math.log10

private const val FLOOR_DB = -60f
private const val CEILING_DB = -10f

/** Loudness of a block from 0 (-60 dBFS or less) to 1 (-10 dBFS or more). The bloom smooths it over time. */
fun levelOf(samples: FloatArray, from: Int = 0, n: Int = samples.size): Float {
    if (n <= 0) return 0f
    return ((dbfs(samples, from, n) - FLOOR_DB) / (CEILING_DB - FLOOR_DB)).coerceIn(0f, 1f)
}

/** Mean power of a block in decibels relative to full scale, -120 for digital silence. */
fun dbfs(samples: FloatArray, from: Int = 0, n: Int = samples.size): Float {
    var energy = 0.0
    for (i in from until from + n) energy += samples[i] * samples[i]
    return (10 * log10(energy / maxOf(n, 1) + 1e-12)).toFloat()
}
