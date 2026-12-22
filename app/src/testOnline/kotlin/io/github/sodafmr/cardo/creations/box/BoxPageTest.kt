package io.github.sodafmr.cardo.creations.box

import android.app.Application
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class BoxPageTest {
    private var saved: String? = null
    private val page = BoxPage(RuntimeEnvironment.getApplication(), "dice", "<p>hello</p>", { saved }, "es", 1.3f)

    private fun get(address: String, method: String = "GET") = page.answer(method, Uri.parse(address))

    private fun text(address: String) = get(address).data.readBytes().decodeToString()

    @Test
    fun `it answers for the page and its three files and refuses the rest`() {
        assertTrue(text(page.address).endsWith("<p>hello</p>"))
        assertTrue(text(page.address + "cardo.css").startsWith(":root{--text:1.3}"))
        assertEquals(200, get(page.address + "cardo.ttf").statusCode)
        val refused = listOf(
            "https://example.com/", "http://other.cardo.invalid/", "http://dice.cardo.invalid/data.json", "http://dice.cardo.invalid/cardo.js?x", "http://dice.cardo.invalid/../",
            "https://dice.cardo.invalid/", "http://dice.cardo.invalid:8080/", "http://user@dice.cardo.invalid/", "file:///data/data/x", "content://x/y", "http://dice.cardo.invalid/favicon.ico",
            "file:///android_asset/creations/cardo.js", "about:blank", "",
        )
        for (address in refused) {
            val answer = get(address)
            assertEquals(address, 403, answer.statusCode)
            assertEquals(address, 0, answer.data.readBytes().size)
        }
        assertEquals(403, get(page.address, "POST").statusCode)
    }

    @Test
    fun `every answer carries the policy, a refusal too`() {
        for (address in listOf(page.address, page.address + "cardo.js", "https://example.com/")) {
            val headers = get(address).responseHeaders
            val policy = headers.getValue("Content-Security-Policy")
            assertTrue("default-src 'none'" in policy)
            assertTrue("sandbox allow-scripts allow-forms" in policy)
            assertTrue("form-action 'none'" in policy)
            assertFalse("SELF" in policy)
            assertEquals("off", headers.getValue("X-DNS-Prefetch-Control"))
        }
    }

    @Test
    fun `what was saved goes in as a string that cannot leave its quotes`() {
        assertTrue("let saved = null;" in text(page.address + "cardo.js"))
        saved = "{\"a\":\"</script>\\\"; stop() //\u2028ñ\"}"
        val script = text(page.address + "cardo.js")
        assertTrue("let saved = \"{\\u0022a\\u0022:\\u0022\\u003c\\u002fscript\\u003e\\u005c\\u0022; stop() \\u002f\\u002f\\u2028\\u00f1\\u0022}\";" in script)
        assertTrue("lang: \"es\"" in script)
        assertFalse("SAVED" in script)
        saved = "\"LANGUAGE LIMIT SAVED \$1 \\\\\""
        assertTrue("LANGUAGE LIMIT SAVED \\u00241" in text(page.address + "cardo.js"))
    }
}
