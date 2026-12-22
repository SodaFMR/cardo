package io.github.sodafmr.cardo.creations.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.creations.Creations
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.ScreenSamples
import io.github.sodafmr.cardo.testing.SheetFrame
import io.github.sodafmr.cardo.testing.record
import io.github.sodafmr.cardo.testing.themed
import io.github.sodafmr.cardo.ui.panel.cards.rememberPanelFormats
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Goldens of the list of creations and of its sheets, "now" pinned to Tuesday 3 November 2026, 10:15. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE)
class CreationsScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private fun list(variant: String, own: List<Creations.Shown>, dark: Boolean = false, missing: Boolean = false, act: () -> Unit = {}) {
        rule.themed(dark) { CreationsScreen(own + Shelf.samples(), missing, true, null, false, RecordingCreations(), {}, clock = ScreenSamples.clock) }
        act()
        rule.record("creations", "Creations", variant)
    }

    private fun sheet(subject: String, variant: String, dark: Boolean = false, content: @Composable () -> Unit) {
        rule.themed(dark) { SheetFrame(content) }
        rule.record("creations", subject, variant)
    }

    @Composable
    private fun options(one: Creations.Shown) = CreationSheet(one, rememberPanelFormats(ScreenSamples.clock), true, RecordingCreations(), {}, {})

    @Test fun listEnLight() = list("en_light", Shelf.own(false))
    @Test fun listEnDark() = list("en_dark", Shelf.own(false), dark = true)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun listEsLight() = list("es_light", Shelf.own(true))
    @Config(qualifiers = Devices.PHONE_ES) @Test fun listEsDark() = list("es_dark", Shelf.own(true), dark = true)
    @Test fun noneEnLight() = list("none_en_light", emptyList(), missing = true)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun noneEsDark() = list("none_es_dark", emptyList(), dark = true)
    @Test fun endEnLight() = list("end_en_light", Shelf.own(false), missing = true) {
        rule.onNodeWithTag(CreationsTags.LIST).performScrollToNode(hasTestTag(CreationsTags.OPEN_FILE))
    }

    @Config(qualifiers = Devices.PHONE, fontScale = 2f) @Test fun font200En() = list("font200_en_light", Shelf.own(false))
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200Es() = list("font200_es_dark", Shelf.own(true), dark = true)
    @Config(qualifiers = Devices.TABLET) @Test fun tabletEn() = list("tablet_en_light", Shelf.own(false))
    @Config(qualifiers = Devices.TABLET_ES) @Test fun tabletEs() = list("tablet_es_dark", Shelf.own(true), dark = true)
    @Config(qualifiers = Devices.LANDSCAPE_ES) @Test fun landscapeEs() = list("landscape_es_light", Shelf.own(true))

    @Test fun deletedEnDark() = list("deleted_en_dark", Shelf.own(false), dark = true) {
        rule.onNodeWithTag(CreationsTags.more("b"), useUnmergedTree = true).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(CreationsTags.DELETE).performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    @Test fun optionsEnLight() = sheet("CreationOptions", "en_light") { options(Shelf.own(false).first()) }
    @Config(qualifiers = Devices.PHONE_ES) @Test fun optionsEsDark() = sheet("CreationOptions", "es_dark", dark = true) { options(Shelf.own(true).first()) }
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun optionsFont200() = sheet("CreationOptions", "font200_es_light") { options(Shelf.own(true)[1]) }
    @Config(qualifiers = Devices.TABLET) @Test fun optionsTablet() = sheet("CreationOptions", "tablet_en_dark", dark = true) { options(Shelf.own(false).first()) }

    @Test fun versionsEnLight() = page("CreationVersions", "en_light", CreationsTags.VERSIONS, Shelf.own(false).first())
    @Config(qualifiers = Devices.PHONE_ES) @Test fun versionsEsDark() = page("CreationVersions", "es_dark", CreationsTags.VERSIONS, Shelf.own(true).first(), dark = true)
    @Test fun renameEnDark() = page("CreationName", "en_dark", CreationsTags.RENAME, Shelf.own(false).first(), dark = true)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun renameEsLight() = page("CreationName", "es_light", CreationsTags.RENAME, Shelf.own(true).first())

    private fun page(subject: String, variant: String, tag: String, one: Creations.Shown, dark: Boolean = false) {
        rule.themed(dark) { SheetFrame { options(one) } }
        rule.onNodeWithTag(tag).performClick()
        rule.record("creations", subject, variant)
    }

    private fun incoming(variant: String, incoming: Creations.Incoming, dark: Boolean = false) = sheet("CreationIncoming", variant, dark) { IncomingSheet(incoming, RecordingCreations(), {}) }

    @Test fun incomingEnLight() = incoming("en_light", Creations.Incoming.Ready("Dice", "<p>x</p>"))
    @Config(qualifiers = Devices.PHONE_ES) @Test fun incomingEsDark() = incoming("es_dark", Creations.Incoming.Ready("Dados", "<p>x</p>"), dark = true)
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun incomingFont200() = incoming("font200_es_light", Creations.Incoming.Ready("Dados", "<p>x</p>"))
    @Test fun refusedEnDark() = incoming("refused_en_dark", Creations.Incoming.Refused(Creations.Reason.NEEDS_MORE), dark = true)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun refusedEsLight() = incoming("refused_es_light", Creations.Incoming.Refused(Creations.Reason.NEEDS_MORE))
}
