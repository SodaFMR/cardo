package io.github.sodafmr.cardo.ui.about

import io.github.sodafmr.cardo.testing.Devices
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.testing.text
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class AboutTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()

    private fun showAbout() {
        rule.setContent {
            CardoTheme(darkTheme = false) {
                AboutScreen("0.1.0", onOpenLink = { calls += "link:$it" }, onOpenLicenses = { calls += "licenses" }, onBack = { calls += "back" })
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun showsVersionAndTheOpenSourcePitch() {
        showAbout()
        rule.onNodeWithTag(AboutTags.VERSION).assert(hasText("Version 0.1.0"))
        rule.onNodeWithText("Apache-2.0").assertIsDisplayed()
        rule.onNodeWithText("Free and open source").assertIsDisplayed()
        rule.onNodeWithText("github.com/SodaFMR/cardo", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun sourceCodeOpensTheRepositoryAndLicensesOpenTheList() {
        showAbout()
        rule.onNodeWithTag(AboutTags.SOURCE).performScrollTo().performClick()
        rule.onNodeWithTag(AboutTags.LICENSES).performScrollTo().performClick()
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(listOf("link:https://github.com/SodaFMR/cardo", "licenses", "back"), calls)
    }

    @Test
    @Config(qualifiers = Devices.PHONE_ES)
    fun spanishAbout() {
        showAbout()
        rule.onNodeWithTag(AboutTags.VERSION).assert(hasText("Versión 0.1.0"))
        rule.onNodeWithText("Libre y de código abierto").assertIsDisplayed()
    }

    // --- licenses -------------------------------------------------------------------------------------

    private fun showLicenses(open: Set<String> = emptySet(), online: Boolean = true) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.setContent {
            CardoTheme(darkTheme = false) {
                LicensesContent(
                    online = online,
                    load = { parseLicenseIndex(context.assets.open(LICENSES_INDEX).bufferedReader().use { it.readText() }) },
                    readText = { context.assets.readLicenseText(it) },
                    onBack = { calls += "back" },
                    initiallyOpen = open,
                )
            }
        }
        rule.waitForIdle()
    }

    private val entries: List<LicenseEntry>
        get() = parseLicenseIndex(ApplicationProvider.getApplicationContext<Context>().assets.open(LICENSES_INDEX).bufferedReader().use { it.readText() })

    @Test
    fun indexListsEveryBundledThirdPartyComponentWithItsLicenseFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val byName = entries.associateBy { it.name }
        listOf("Plus Jakarta Sans", "sherpa-onnx", "ONNX Runtime", "AndroidX and Jetpack Compose", "Kotlin standard library and coroutines", "Material Icons",
            "multilingual-e5-small", "Parakeet TDT-CTC 110M", "FastConformer Hybrid Large (es)", "Silero VAD", "speech_embedding", "3D-Speaker CAM++",
            "Pocket TTS", "VCTK Corpus", "Piper voice es_ES-carlfm")
            .forEach { assertTrue("$it is missing from licenses/index.json", it in byName) }
        assertEquals("OFL-1.1", byName.getValue("Plus Jakarta Sans").license)
        assertEquals("Apache-2.0", byName.getValue("sherpa-onnx").license)
        assertEquals("MIT", byName.getValue("ONNX Runtime").license)
        entries.forEach {
            assertTrue("${it.name} has no url", it.url.startsWith("https://"))
            val text = context.assets.readLicenseText(it.file)
            assertTrue("${it.file} is empty", text.length > 500)
        }
        assertTrue(context.assets.readLicenseText("apache-2.0.txt").contains("Apache License"))
        assertTrue(context.assets.readLicenseText("mit-onnxruntime.txt").contains("Copyright (c) Microsoft Corporation"))
        assertTrue(context.assets.readLicenseText("plus-jakarta-sans-OFL.txt").contains("SIL OPEN FONT LICENSE Version 1.1"))
    }

    private fun credit(url: String) = rule.onNodeWithTag(LicensesTags.LIST).performScrollToNode(hasTestTag(LicensesTags.credit(url))).let { rule.onNodeWithTag(LicensesTags.credit(url)) }

    @Test
    fun everySourceOfDataIsCreditedWithItsTermsAndWhatCardoTakesFromIt() {
        showLicenses()
        credit("geonames.org").assertIsDisplayed().assert(hasText("GeoNames")).assert(hasText("CC BY 4.0")).assert(hasText("They come with the app", substring = true))
        credit("open-meteo.com").assertIsDisplayed().assert(hasText("Open-Meteo")).assert(hasText("CC BY 4.0"))
        credit("wikipedia.org").assertIsDisplayed().assert(hasText("Wikipedia")).assert(hasText("CC BY-SA 4.0"))
        credit("wikidata.org").assertIsDisplayed().assert(hasText("Wikidata")).assert(hasText("CC0 1.0"))
        credit("ecb.europa.eu").assertIsDisplayed().assert(hasText("European Central Bank")).assert(hasText("Free to use with the source named"))
    }

    @Test
    fun anAppWithoutInternetPermissionCreditsOnlyTheDataItCarries() {
        showLicenses(online = false)
        credit("geonames.org").assertIsDisplayed()
        for (url in listOf("open-meteo.com", "wikipedia.org", "wikidata.org", "ecb.europa.eu")) rule.onNodeWithTag(LicensesTags.credit(url)).assertDoesNotExist()
        rule.onNodeWithText(text(R.string.credit_online_note)).assertDoesNotExist()
        // The software is the same in both apps.
        rule.onNodeWithTag(LicensesTags.LIST).performScrollToNode(hasTestTag(LicensesTags.entry("Plus Jakarta Sans")))
        rule.onNodeWithTag(LicensesTags.entry("Plus Jakarta Sans")).assertIsDisplayed()
    }

    @Test
    fun everyEntryIsListedWithItsLicenseAndTappingShowsTheFullText() {
        showLicenses()
        entries.forEachIndexed { i, entry ->
            rule.onNodeWithTag(LicensesTags.LIST).performScrollToNode(hasTestTagFor(entry))
            rule.onNodeWithTag(LicensesTags.entry(entry.name)).assertIsDisplayed().assert(hasText(entry.license, substring = true))
        }
        val onnx = entries.first { it.name == "ONNX Runtime" }
        rule.onNodeWithTag(LicensesTags.LIST).performScrollToNode(hasTestTagFor(onnx))
        rule.onNodeWithTag(LicensesTags.entry(onnx.name)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(LicensesTags.text(onnx.name)).assert(hasText("Permission is hereby granted, free of charge", substring = true))
        // Tapping again folds it away.
        rule.onNodeWithTag(LicensesTags.entry(onnx.name)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(LicensesTags.text(onnx.name)).assertDoesNotExist()
    }

    @Test
    fun anOpenEntryShowsCopyrightAddressAndText() {
        showLicenses(open = setOf("Plus Jakarta Sans"))
        rule.onNodeWithTag(LicensesTags.LIST).performScrollToNode(hasTestTag(LicensesTags.entry("Plus Jakarta Sans")))
        rule.onNodeWithText("Copyright 2020 The Plus Jakarta Sans Project Authors").assertIsDisplayed()
        rule.onNodeWithText("https://github.com/tokotype/PlusJakartaSans").assertIsDisplayed()
        rule.onNodeWithTag(LicensesTags.text("Plus Jakarta Sans")).assert(hasText("SIL OPEN FONT LICENSE", substring = true))
    }

    @Test
    fun theLinesOfALicenseAreJoinedAndItsParagraphsKept() {
        assertEquals(
            "TITLE 1.0\n\nFirst line and second line.\n\n1. An item that goes on.",
            reflow("  TITLE 1.0\n=======\n\nFirst line \nand second line.\n\n   1. An item\n      that goes on.\n"),
        )
    }

    @Test
    fun anUnreadableIndexShowsAnErrorInsteadOfCrashing() {
        rule.setContent {
            CardoTheme(darkTheme = false) { LicensesContent(online = false, load = { null }, readText = { null }, onBack = {}) }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(LicensesTags.ERROR).assertIsDisplayed().assert(hasText("The licenses could not be read."))
        // The credits do not depend on the file that could not be read.
        rule.onNodeWithTag(LicensesTags.credit("geonames.org")).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = Devices.PHONE_ES)
    fun spanishLicensesTitle() {
        showLicenses()
        rule.onNodeWithText("Licencias y créditos").assertIsDisplayed()
        rule.onNodeWithText("Cardo se apoya en el trabajo de otros.").assertIsDisplayed()
        credit("ecb.europa.eu").assert(hasText("Banco Central Europeo")).assert(hasText("Uso libre si se cita la fuente"))
    }

    private fun hasTestTagFor(entry: LicenseEntry) = hasTestTag(LicensesTags.entry(entry.name))
}
