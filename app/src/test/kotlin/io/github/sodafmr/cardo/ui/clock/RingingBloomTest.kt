package io.github.sodafmr.cardo.ui.clock

import android.app.Activity
import android.os.Looper
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.actions.clock.RingingLook
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowChoreographer

@RunWith(AndroidJUnit4::class)
class RingingBloomTest {
    /** The ringing screen is a plain activity: the bloom has to run inside one that gives Compose nothing. */
    @Test
    fun theBloomRunsInAPlainActivityAndStopsWhenItLeaves() {
        // The bloom never rests, so frames come only when the clock moves.
        ShadowChoreographer.setPaused(true)
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val bloom = RingingBloom(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(bloom) })
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
        assertEquals(Lifecycle.State.RESUMED, checkNotNull(bloom.findViewTreeLifecycleOwner()).lifecycle.currentState)
        assertTrue((bloom.getChildAt(0) as ComposeView).hasComposition)
        activity.setContentView(android.view.View(activity))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
        assertEquals(Lifecycle.State.DESTROYED, checkNotNull(bloom.findViewTreeLifecycleOwner()).lifecycle.currentState)
    }

    @Test
    fun theAppGivesTheRingingScreenItsBloomAndItsTypeface() {
        assertNotNull(RingingLook.typeface)
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertTrue(RingingLook.bloom?.invoke(activity) is RingingBloom)
    }
}
