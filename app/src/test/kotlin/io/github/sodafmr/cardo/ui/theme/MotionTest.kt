package io.github.sodafmr.cardo.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MotionTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun setScales(animator: Float, transition: Float) {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, animator)
        Settings.Global.putFloat(context.contentResolver, Settings.Global.TRANSITION_ANIMATION_SCALE, transition)
    }

    @Test
    fun bloomSpringIsExact() {
        assertEquals(0.72f, Motion.bloomSpring.dampingRatio, 0f)
        assertEquals(380f, Motion.bloomSpring.stiffness, 0f)
    }

    @Test
    fun phaseDurationsAreExact() {
        assertEquals(listOf(250, 450, 220, 900, 400),
            listOf(Motion.BRACTS_MS, Motion.BLOOM_MS, Motion.RETRACT_MS, Motion.SEEDS_MS, Motion.ERROR_MS))
    }

    @Test
    fun animationsOnByDefault() {
        setScales(1f, 1f)
        assertFalse(context.isReducedMotion())
    }

    @Test
    fun animatorScaleZeroIsReduced() {
        setScales(0f, 1f)
        assertTrue(context.isReducedMotion())
    }

    @Test
    fun removeAnimationsSettingIsReduced() {
        setScales(0f, 0f)
        assertTrue(context.isReducedMotion())
    }

    @Test
    fun fractionalScaleIsNotReduced() {
        setScales(0.5f, 0.5f)
        assertFalse(context.isReducedMotion())
    }
}
