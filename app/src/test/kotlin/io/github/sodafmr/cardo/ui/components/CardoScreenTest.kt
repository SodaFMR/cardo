package io.github.sodafmr.cardo.ui.components

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.themed
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class CardoScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    /** A window without bars, as in the screenshots, does not show this: under the clock the system takes the taps. */
    @Test
    fun `the back key and the title are clear of the status bar`() {
        rule.themed(false) { CardoScreen("Mode", onBack = {}) { Text("The rest") } }
        val before = top("The rest")
        rule.runOnUiThread {
            val content = rule.activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            ViewCompat.dispatchApplyWindowInsets(content, WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, BAR, 0, 0)).build())
        }
        rule.waitForIdle()
        val key = rule.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot
        assertTrue("the key begins at ${key.top}", key.top >= BAR)
        assertTrue(top("Mode") >= key.bottom)
        assertTrue("the content moves down by the bar and not twice", top("The rest") == before + BAR)
    }

    private fun top(text: String) = rule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    private companion object {
        const val BAR = 100
    }
}
