package io.github.sodafmr.cardo.ui.panel.cards

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceLinkTest {
    @Test
    fun theSourcesCardoNamesCanBeOpened() {
        for (url in listOf(
            "https://en.wikipedia.org/wiki/Thistle",
            "https://es.m.wikipedia.org/wiki/Cardo",
            "https://www.wikidata.org/wiki/Q42",
            "https://open-meteo.com/",
            "https://www.ecb.europa.eu/stats/eurofxref/",
            "https://www.geonames.org/",
        )) assertTrue(url, isSourceLink(url))
    }

    @Test
    fun anythingElseIsShownAsTextOnly() {
        for (url in listOf(
            "http://en.wikipedia.org/wiki/Thistle",
            "https://wikipedia.org.example.com/wiki/Thistle",
            "https://evilwikipedia.org/",
            "https://en.wikipedia.org@example.com/",
            "https://user:pass@en.wikipedia.org/",
            "javascript:alert(1)",
            "intent://en.wikipedia.org/#Intent;end",
            "file:///sdcard/x",
            "not a link",
            "",
        )) assertFalse(url, isSourceLink(url))
    }
}
