package io.github.sodafmr.cardo.ui.about

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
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
import io.github.sodafmr.cardo.ui.home.HOME_ES
import io.github.sodafmr.cardo.ui.home.HOME_PHONE
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = HOME_PHONE)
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
    @Config(qualifiers = HOME_ES)
    fun spanishAbout() {
        showAbout()
        rule.onNodeWithTag(AboutTags.VERSION).assert(hasText("Versión 0.1.0"))
        rule.onNodeWithText("Libre y de código abierto").assertIsDisplayed()
    }

    // --- licenses -------------------------------------------------------------------------------------

    private fun showLicenses(open: Set<String> = emptySet()) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.setContent {
            CardoTheme(darkTheme = false) {
                LicensesContent(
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
        listOf("Figtree", "sherpa-onnx", "ONNX Runtime", "AndroidX and Jetpack Compose", "Kotlin standard library and coroutines", "Material Icons")
            .forEach { assertTrue("$it is missing from licenses/index.json", it in byName) }
        assertEquals("OFL-1.1", byName.getValue("Figtree").license)
        assertEquals("Apache-2.0", byName.getValue("sherpa-onnx").license)
        assertEquals("MIT", byName.getValue("ONNX Runtime").license)
        entries.forEach {
            assertTrue("${it.name} has no url", it.url.startsWith("https://"))
            val text = context.assets.readLicenseText(it.file)
            assertTrue("${it.file} is empty", text.length > 500)
        }
        assertTrue(context.assets.readLicenseText("apache-2.0.txt").contains("Apache License"))
        assertTrue(context.assets.readLicenseText("mit-onnxruntime.txt").contains("Copyright (c) Microsoft Corporation"))
        assertTrue(context.assets.readLicenseText("figtree-OFL.txt").contains("SIL OPEN FONT LICENSE Version 1.1"))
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
        showLicenses(open = setOf("Figtree"))
        rule.onNodeWithText("Copyright 2022 The Figtree Project Authors").assertIsDisplayed()
        rule.onNodeWithText("https://github.com/erikdkennedy/figtree").assertIsDisplayed()
        rule.onNodeWithTag(LicensesTags.text("Figtree")).assert(hasText("SIL OPEN FONT LICENSE", substring = true))
    }

    @Test
    fun anUnreadableIndexShowsAnErrorInsteadOfCrashing() {
        rule.setContent {
            CardoTheme(darkTheme = false) { LicensesContent(load = { null }, readText = { null }, onBack = {}) }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(LicensesTags.ERROR).assertIsDisplayed().assert(hasText("The licenses could not be read."))
    }

    @Test
    @Config(qualifiers = HOME_ES)
    fun spanishLicensesTitle() {
        showLicenses()
        rule.onNodeWithText("Licencias de código abierto").assertIsDisplayed()
        rule.onNodeWithText("Cardo se apoya en el trabajo de otros. Toca uno para leer su licencia.").assertIsDisplayed()
    }

    private fun hasTestTagFor(entry: LicenseEntry) = androidx.compose.ui.test.hasTestTag(LicensesTags.entry(entry.name))
}
