package io.github.sodafmr.cardo.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring

/**
 * Motion tokens. Motion is spring-first: interactive elements never use linear tweens.
 * Durations below are the fixed phases of the flower choreography, not easing durations.
 */
object Motion {
    /** Flower bud rising from the bottom edge and sinking back: damping 0.72, stiffness 380 (lively, one soft overshoot). */
    val bloomSpring: SpringSpec<Float> = spring(dampingRatio = 0.72f, stiffness = 380f)

    /** Result cards springing up between the text and the flower: damping 0.8, stiffness 420 (quick, barely overshoots). */
    val cardSpring: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 420f)

    /** Panel scrim and keyboard/close controls: damping 0.9, stiffness [Spring.StiffnessMediumLow] (calm, no visible overshoot). */
    val panelSpring: SpringSpec<Float> = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)

    const val BRACTS_MS = 250
    const val BLOOM_MS = 450
    const val RETRACT_MS = 220
    const val SEEDS_MS = 900
    const val ERROR_MS = 400
}
