package io.github.sodafmr.cardo.assistant

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test

/** Cardo has its own copy of what it tells Android about the assistant, because only it may look at the screen. */
class AssistantDeclarationTest {
    private fun declared(edition: String): Map<String, String> {
        val file = File("src/$edition/res/xml/cardo_voice_interaction.xml")
        val attributes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement.attributes
        return (0 until attributes.length).map(attributes::item).filter { it.nodeName.startsWith("android:") }.associate { it.nodeName to it.nodeValue }
    }

    @Test
    fun `it differs from the one of Cardo Offline only in the screen`() {
        val screen = mapOf("android:usesAssistData" to "true", "android:usesAssistScreenshots" to "true")
        assertEquals(declared("main") + screen, declared("online"))
    }
}
