package io.github.sodafmr.cardo.creations.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.creations.Creations
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.themed
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class CreationsScreenTest {
    @get:Rule
    val rule = createComposeRule()
    private val host = RecordingCreations()
    private var shelf by mutableStateOf(Shelf.own(false) + Shelf.samples())
    private var incoming by mutableStateOf<Creations.Incoming?>(null)

    private fun show(missing: Boolean = false, canPin: Boolean = true) =
        rule.themed(reduced = true) { CreationsScreen(shelf, missing, canPin, incoming, false, host, {}, clock = ScreenSamples.clock) }

    private fun options(id: String) = rule.onNodeWithTag(CreationsTags.more(id)).performClick()

    private fun press(tag: String) = rule.onNodeWithTag(tag).performClick()

    @Test
    fun `a key opens its creation and its dots do not`() {
        show()
        rule.onNodeWithTag(CreationsTags.key("a")).assertHasClickAction().performClick()
        assertEquals(listOf("open a"), host.calls)
        options("a")
        assertEquals(1, host.calls.size)
        rule.onNodeWithTag(CreationsTags.RENAME).assertExists()
    }

    @Test
    fun `deleting can be undone until the notice goes`() {
        show()
        options("b")
        press(CreationsTags.DELETE)
        rule.waitForIdle()
        rule.onNodeWithTag(CreationsTags.key("b")).assertDoesNotExist()
        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(CreationsTags.key("b")).assertExists()
        rule.mainClock.advanceTimeBy(20_000)
        assertEquals(emptyList<Any>(), host.calls)

        options("b")
        press(CreationsTags.DELETE)
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(20_000)
        rule.waitForIdle()
        assertEquals(listOf("delete b"), host.calls)
    }

    @Test
    fun `another version is chosen in the sheet`() {
        show()
        options("a")
        press(CreationsTags.VERSIONS)
        rule.onNodeWithTag(CreationsTags.version(4)).assertIsSelected()
        press(CreationsTags.version(2))
        assertEquals(listOf("use a 2"), host.calls)
    }

    @Test
    fun `a creation with one version has nothing to go back to`() {
        show()
        options("c")
        rule.onNodeWithTag(CreationsTags.VERSIONS).assertDoesNotExist()
    }

    @Test
    fun `a new name is kept and an empty one is not`() {
        show()
        options("a")
        press(CreationsTags.RENAME)
        rule.onNodeWithTag(CreationsTags.NAME).performTextReplacement("  ")
        press(CreationsTags.SAVE)
        assertEquals(emptyList<Any>(), host.calls)
        rule.onNodeWithTag(CreationsTags.NAME).performTextReplacement(" Rota ")
        press(CreationsTags.SAVE)
        rule.waitForIdle()
        assertEquals(listOf("rename a Rota"), host.calls)
    }

    @Test
    fun `the ways out of the phone`() {
        show()
        for ((tag, call) in listOf(CreationsTags.PIN to "pin a", CreationsTags.SHARE to "share a", CreationsTags.EXPORT to "export a Cleaning rota")) {
            options("a")
            press(tag)
            rule.waitForIdle()
            assertEquals(call, host.calls.last())
        }
    }

    @Test
    fun `without a home screen that takes them there is no pin`() {
        show(canPin = false)
        options("a")
        rule.onNodeWithTag(CreationsTags.PIN).assertDoesNotExist()
    }

    @Test
    fun `a file is only added after the warning`() {
        show()
        rule.onNodeWithTag(CreationsTags.LIST).performScrollToNode(hasTestTag(CreationsTags.OPEN_FILE))
        press(CreationsTags.OPEN_FILE)
        assertEquals(listOf("choose"), host.calls)
        incoming = Creations.Incoming.Ready("Dice", "<p>x</p>")
        rule.waitForIdle()
        rule.onNodeWithText("Do not write passwords", substring = true).assertExists()
        assertEquals(1, host.calls.size)
        press(CreationsTags.ADD)
        assertEquals("add Dice", host.calls.last())
    }

    @Test
    fun `deleted samples can come back`() {
        shelf = shelf.filterNot { it.creation.id == "tip" }
        show(missing = true)
        rule.onNodeWithTag(CreationsTags.LIST).performScrollToNode(hasTestTag(CreationsTags.RESTORE))
        press(CreationsTags.RESTORE)
        assertEquals(listOf("restore"), host.calls)
    }
}
