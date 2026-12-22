package io.github.sodafmr.cardo.ui.clock

import android.app.Activity
import android.os.Looper
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.actions.clock.RingingLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class RingingBloomTest {
    /** The ringing screen is a plain activity: the bloom has to run in one that gives Compose nothing. */
    @Test
    fun theBloomRunsInAPlainActivityAndStopsWhenItLeaves() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val bloom = RingingBloom(activity)
        activity.setContentView(bloom)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Lifecycle.State.RESUMED, bloom.lifecycle.currentState)
        assertTrue((bloom.getChildAt(0) as ComposeView).hasComposition)
        activity.setContentView(android.view.View(activity))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(Lifecycle.State.DESTROYED, bloom.lifecycle.currentState)
    }

    @Test
    fun theAppGivesTheRingingScreenItsBloomAndItsTypeface() {
        assertNotNull(RingingLook.typeface)
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertTrue(RingingLook.bloom?.invoke(activity) is RingingBloom)
    }
}
