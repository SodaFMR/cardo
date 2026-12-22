package io.github.sodafmr.cardo.creations

import android.app.Application
import io.github.sodafmr.cardo.brain.Lang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CreationFileTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun `a file goes out and comes back the same`() {
        val html = "<title>Dice</title>\n<p>ñ</p>"
        val text = CreationFile.write(context, "Dice & <more>", html)
        assertTrue(text.startsWith("<!doctype html>"))
        assertFalse("cardo.ttf" in text)
        val read = CreationFile.read(text)
        assertEquals(html, read.html)
        assertEquals("Dice & <more>", read.title)
    }

    @Test
    fun `a page from anywhere is taken as it is`() {
        val read = CreationFile.read("\uFEFF<html><title>Clock</title><p>1</p></html>")
        assertEquals("Clock", read.title)
        assertTrue(read.html.startsWith("<html>"))
        assertNull(CreationFile.read("<p>x</p>").title)
    }

    @Test
    fun `the name of a file has nothing a system refuses`() {
        assertEquals("Bill 1 2   the end.html", CreationFile.name("Bill 1/2: \"the end\"?"))
        assertEquals("Cardo.html", CreationFile.name("..."))
    }

    @Test
    fun `the samples pass the check and say the sign the list shows`() {
        val samples = CardoSamples(context) { Lang.ES }
        for (sample in Sample.entries) {
            val html = samples.html(sample.id)
            assertEquals(sample.id, emptyList<Any>(), CreationCheck.problems(html))
            assertEquals(sample.id, sample.icon, Page.read(html).icon)
            assertTrue(sample.icon in CreationIcons.names)
        }
        assertEquals("Dividir la cuenta", samples.title("tip"))
    }

    @Test
    fun `the guide keeps its own rules and stays short`() {
        val guide = context.assets.open("creations/guide.txt").use { it.readBytes().decodeToString() }
        assertTrue(guide.length < 6_000)
        val example = guide.substringAfter("EXAMPLE\n")
        assertEquals(emptyList<Any>(), CreationCheck.problems(example))
        assertTrue(Page.read(example).icon in CreationIcons.names)
        // Every class it names is in the stylesheet.
        val style = context.assets.open("creations/cardo.css").use { it.readBytes().decodeToString() }
        for (name in Regex("""\.([a-z]+)(?= [(]| on|,)""").findAll(guide.substringAfter("THE LOOK").substringBefore("HOW TO")).map { it.groupValues[1] }) {
            assertTrue(name, ".$name" in style)
        }
    }
}
