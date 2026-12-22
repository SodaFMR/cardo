package io.github.sodafmr.cardo.creations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CreationCheckTest {
    private fun problems(html: String) = CreationCheck.problems(html)

    @Test
    fun `a page of its own passes`() {
        val page = """
            <title>Dice</title><meta name="icon" content="dice"><meta charset="utf-8">
            <style>.a { background: url(data:image/png;base64,AAAA) } .b { fill: url(#shade) }</style>
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 10 10"><use href="#one"/><path d="M0 0h1"/></svg>
            <img src="data:image/gif;base64,R0lGOD" alt=""><a href="#top">Top</a>
            <form id="f"><input name="n"><button>Go</button></form>
            <!-- <iframe src="https://example.com"></iframe> -->
            <script>
              const NS = 'http://www.w3.org/2000/svg';
              document.createElementNS(NS, 'svg');
              // See the rules of the game before changing this.
              const location = 'Zaragoza', important = 1, refetch = () => 1; refetch();
              state.location = 'home'; item.alert(1); if (location == 'x') cardo.save({ location });
              function confirm(text) { return text }
              cardo.share('Half // half');
            </script>
        """
        assertEquals(emptyList<Any>(), problems(page))
    }

    @Test
    fun `whatever the box would block is told in a sentence`() {
        val refused = mapOf(
            "<iframe src='data:text/html,x'></iframe>" to "<iframe>",
            "<IFRAME srcdoc='<p>'></IFRAME>" to "srcdoc",
            "<object data='x.swf'></object>" to "<object>",
            "<!--><embed src='x.swf'><!-- -->" to "<embed>",
            "<base href='https://example.com/'>" to "<base>",
            "<link rel=stylesheet href=https://example.com/a.css>" to "<link>",
            "<link rel='dns-prefetch' href='//example.com'>" to "<link>",
            "<script src='https://cdn.example.com/x.js'></script>" to "cdn.example.com",
            "<meta http-equiv=refresh content='0;url=https://example.com'>" to "http-equiv",
            "<form action='/send'></form>" to "<form>",
            "<form method=POST></form>" to "<form>",
            "<button formaction='https://example.com'>Go</button>" to "formaction",
            "<a href='https://example.com' ping='https://example.com/p'>Go</a>" to "ping",
            "<a href='tel:112'>Call</a>" to "tel:112",
            "<a href='intent://scan/#Intent;end'>Go</a>" to "intent:",
            "<img src='https://example.com/a.png'>" to "example.com/a.png",
            "<img src=//example.com/a.png>" to "example.com/a.png",
            "<img srcset='a.png 2x'>" to "a.png",
            "<video poster='https://example.com/p.jpg'></video>" to "p.jpg",
            "<svg><image xlink:href='https://example.com/a.svg'/></svg>" to "a.svg",
            "<style>@import 'x.css';</style>" to "@import",
            "<style>p { background: URL( \"https://example.com/b.png\" ) }</style>" to "b.png",
            "<p style='background:url(https://example.com/c.png)'>x</p>" to "c.png",
            "<script>fetch('/x')</script>" to "fetch()",
            "<script>window.fetch(a)</script>" to "fetch()",
            "<script>new XMLHttpRequest()</script>" to "XMLHttpRequest",
            "<script>new WebSocket(a)</script>" to "WebSocket",
            "<script>new RTCPeerConnection()</script>" to "RTCPeerConnection",
            "<script>navigator.sendBeacon(a)</script>" to "sendBeacon",
            "<script>localStorage.setItem('a', 1)</script>" to "cardo.save",
            "<script>document.cookie = 'a=1'</script>" to "cardo.save",
            "<script>new Worker(a)</script>" to "workers",
            "<script>import('./x.js')</script>" to "import",
            "<script type=module>\n  import { a } from './x.js'\n</script>" to "import",
            "<script>eval('1')</script>" to "eval()",
            "<script>if (confirm('Sure?')) go()</script>" to "confirm()",
            "<button onclick=\"alert('hi')\">Hi</button>" to "alert()",
            "<script>location.href = 'x'</script>" to "location",
            "<script>window.open('x')</script>" to "window.open()",
            "<script>navigator.geolocation.getCurrentPosition(f)</script>" to "location",
            "<script>const api = 'https://api.example.com/v1'</script>" to "api.example.com",
            "<script>const s = \"wss:\\/\\/example.com\"</script>" to "example.com",
        )
        for ((html, word) in refused) {
            val found = problems(html)
            assertTrue(html, found.isNotEmpty())
            assertTrue(html, word in found.joinToString(" "))
        }
    }

    @Test
    fun `an empty page and one that is too big are refused`() {
        assertEquals(listOf("The page is empty."), problems("  \n"))
        assertTrue("the limit is 512 KB" in problems("<p>" + "ñ".repeat(CreationCheck.MAX_HTML_BYTES / 2)).single())
    }

    @Test
    fun `a page made to be hard to read is read to its end`() {
        val pages = listOf(
            "<", "<a", "<a href", "<a href=", "<a href='", "<!--", "<script>", "<script", "</", "<p <p <p", "<a =b ='c' \"'>", "<\u0000script>",
            "<a ".repeat(50_000), "<!--".repeat(50_000), "'\"<x y=\"".repeat(30_000), "<style>@import".repeat(1_000),
        )
        for (page in pages) problems(page)
        assertTrue(problems("<a href='x".repeat(50_000)).size <= 12)
    }

    @Test
    fun `what a page writes in its addresses is shown short and in one line`() {
        val sentence = problems("<img src='https://example.com/\n\u202E${"a".repeat(500)}'>").single()
        assertFalse("\n" in sentence)
        assertFalse("\u202E" in sentence)
        assertTrue(sentence.length < 250)
    }

    @Test
    fun `a title is one clean line`() {
        assertEquals("Shopping list", CreationCheck.cleanTitle("  Shopping\n list "))
        assertEquals("evil", CreationCheck.cleanTitle("\u202Eevil\u200B"))
        assertNull(CreationCheck.cleanTitle(" \u200B\n "))
        assertTrue(CreationCheck.cleanTitle("🏋️".repeat(100))!!.let { it.codePointCount(0, it.length) } <= CreationCheck.MAX_TITLE)
    }
}
