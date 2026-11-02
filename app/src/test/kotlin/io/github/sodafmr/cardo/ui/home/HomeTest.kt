package io.github.sodafmr.cardo.ui.home

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.settings.ListeningMode
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.CardoDarkColorScheme
import io.github.sodafmr.cardo.ui.theme.CardoLightColorScheme
import io.github.sodafmr.cardo.ui.theme.CardoTheme
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale
import kotlin.math.pow

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = HOME_PHONE)
class HomeTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val calls = mutableListOf<String>()
    private var state by mutableStateOf(ListeningHome)

    private fun show(initial: HomeUiState = ListeningHome, reducedMotion: Boolean = false, lifecycleOwner: LifecycleOwner? = null) {
        state = initial
        rule.setContent {
            CardoTheme(darkTheme = false) {
                CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
                    val content = @androidx.compose.runtime.Composable {
                        HomeScreenContent(
                            state,
                            level = { 0f },
                            onToggleListening = { calls += "toggle:$it" },
                            onOpenReminders = { calls += "reminders" },
                            onOpenNotes = { calls += "notes" },
                            onOpenSettings = { calls += "settings" },
                            onOpenPrivacy = { calls += "privacy" },
                            onFixAssistant = { calls += "fixAssistant" },
                            flowerFrame = HomeFlowerFrame,
                        )
                    }
                    if (lifecycleOwner != null) {
                        CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { content() }
                    } else {
                        content()
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    // --- listening switch ----------------------------------------------------------------------------

    @Test
    fun switchTurnsListeningOff() {
        show()
        rule.onNodeWithTag(HomeTags.LISTENING)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertIsOn()
            .performClick()
        assertEquals(listOf("toggle:false"), calls)
    }

    @Test
    fun switchTurnsListeningBackOn() {
        show(ListeningHome.copy(listening = false, listeningMode = ListeningMode.OFF))
        rule.onNodeWithTag(HomeTags.LISTENING).assertIsOff().performClick()
        assertEquals(listOf("toggle:true"), calls)
        rule.onNodeWithText("Listening is off", substring = true).assertIsDisplayed()
    }

    @Test
    fun alwaysModeSaysItListensAnyTime() {
        show()
        rule.onNodeWithText("Listening for “Cardo”").assertIsDisplayed()
        rule.onNodeWithText("Any time, only on this phone").assertIsDisplayed()
    }

    @Test
    fun otherModesAreSpelledOutUnderTheStatus() {
        show(ListeningHome.copy(listeningMode = ListeningMode.CHARGING_ONLY))
        rule.onNodeWithText("Only while charging").assertIsDisplayed()
        state = state.copy(listeningMode = ListeningMode.SCREEN_ON_OR_CHARGING)
        rule.waitForIdle()
        rule.onNodeWithText("While the screen is on or charging").assertIsDisplayed()
    }

    @Test
    fun pauseReasonReplacesTheMode() {
        show(ListeningHome.copy(listeningMode = ListeningMode.CHARGING_ONLY, pausedReason = "During a call"))
        rule.onNodeWithText("Listening paused").assertIsDisplayed()
        rule.onNodeWithText("During a call").assertIsDisplayed()
        rule.onNodeWithText("Only while charging").assertDoesNotExist()
        // The switch is still on: the user wants Cardo listening, it resumes on its own.
        rule.onNodeWithTag(HomeTags.LISTENING).assertIsOn()
    }

    @Test
    fun statusIsOneTalkBackStopWithTheSwitchState() {
        show(ListeningHome.copy(listeningMode = ListeningMode.CHARGING_ONLY))
        rule.onNodeWithTag(HomeTags.LISTENING, useUnmergedTree = false)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
            .assert(SemanticsMatcher("reads title and mode") { node ->
                val text = node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.joinToString { it.text }
                "Listening for “Cardo”" in text && "Only while charging" in text
            })
    }

    // --- assistant banner ----------------------------------------------------------------------------

    @Test
    fun bannerLeadsToTheAssistantSetting() {
        show(ListeningHome.copy(isDefaultAssistant = false))
        rule.onNodeWithTag(HomeTags.ASSISTANT_BANNER)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        assertEquals(listOf("fixAssistant"), calls)
    }

    @Test
    fun bannerIsHiddenOnceCardoIsTheAssistant() {
        show(ListeningHome.copy(isDefaultAssistant = false))
        rule.onNodeWithTag(HomeTags.ASSISTANT_BANNER).assertExists()
        state = state.copy(isDefaultAssistant = true)
        rule.mainClock.advanceTimeBy(2_000)
        rule.onNodeWithTag(HomeTags.ASSISTANT_BANNER).assertDoesNotExist()
    }

    // --- shortcuts and privacy ------------------------------------------------------------------------

    @Test
    fun tilesOpenTheirScreens() {
        show()
        rule.onNodeWithTag(HomeTags.TILE_REMINDERS).performScrollTo().performClick()
        rule.onNodeWithTag(HomeTags.TILE_NOTES).performScrollTo().performClick()
        rule.onNodeWithTag(HomeTags.TILE_SETTINGS).performScrollTo().performClick()
        assertEquals(listOf("reminders", "notes", "settings"), calls)
    }

    @Test
    fun tilesAreLabelledButtonsAtLeast48dpTall() {
        show()
        mapOf(
            HomeTags.TILE_REMINDERS to "Reminders",
            HomeTags.TILE_NOTES to "Notes",
            HomeTags.TILE_SETTINGS to "Settings",
        ).forEach { (tag, label) ->
            val node = rule.onNodeWithTag(tag).performScrollTo()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .assert(SemanticsMatcher("reads $label") { n ->
                    n.config.getOrElse(SemanticsProperties.Text) { emptyList() }.any { it.text == label }
                })
            val bounds = node.getUnclippedBoundsInRoot()
            assertTrue("$tag is ${bounds.height} tall", bounds.height >= 48.dp)
        }
    }

    @Test
    fun remindersTileCountsUpcomingReminders() {
        show(ListeningHome.copy(upcomingReminders = 3))
        rule.onNodeWithText("3 upcoming").assertExists()
        state = state.copy(upcomingReminders = 1)
        rule.waitForIdle()
        rule.onNodeWithText("1 upcoming").assertExists()
        state = state.copy(upcomingReminders = 0)
        rule.waitForIdle()
        rule.onNodeWithText("Nothing coming up").assertExists()
    }

    @Test
    @Config(qualifiers = HOME_ES)
    fun remindersCountIsPluralizedInSpanish() {
        show(ListeningHome.copy(upcomingReminders = 1))
        rule.onNodeWithText("1 próximo").assertExists()
        state = state.copy(upcomingReminders = 4)
        rule.waitForIdle()
        rule.onNodeWithText("4 próximos").assertExists()
        rule.onNodeWithText("Escuchando «Cardo»").assertExists()
    }

    @Test
    fun privacyBadgeOpensPrivacySettings() {
        show()
        val badge = rule.onNodeWithTag(HomeTags.PRIVACY)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        // The pill is 36 dp; its touch target is the full 48 dp.
        val touchHeight = with(rule.density) { badge.fetchSemanticsNode().touchBoundsInRoot.height.toDp() }
        assertTrue("badge touch target is $touchHeight tall", touchHeight >= 48.dp)
        badge.performClick()
        assertEquals(listOf("privacy"), calls)
    }

    @Test
    @Config(qualifiers = HOME_ES, fontScale = 2f)
    fun everythingIsReachableAtFontScale200() {
        show(ListeningHome.copy(isDefaultAssistant = false))
        listOf(HomeTags.PRIVACY, HomeTags.LISTENING, HomeTags.ASSISTANT_BANNER, HomeTags.TRY_SAYING, HomeTags.TILE_SETTINGS).forEach {
            rule.onNodeWithTag(it).performScrollTo().assertIsDisplayed()
        }
        rule.onNodeWithTag(HomeTags.TILE_SETTINGS).performClick()
        assertEquals(listOf("settings"), calls)
    }

    // --- try saying -----------------------------------------------------------------------------------

    @Test
    fun trySayingAdvancesEveryThreeAndAHalfSeconds() {
        rule.mainClock.autoAdvance = false
        show()
        rule.mainClock.advanceTimeByFrame()
        val examples = examples(Locale.ENGLISH)
        rule.onNodeWithText("“${examples[0]}”").assertExists()
        rule.mainClock.advanceTimeBy(TRY_SAYING_INTERVAL_MS - 200)
        rule.onNodeWithText("“${examples[1]}”").assertDoesNotExist()
        rule.mainClock.advanceTimeBy(1_500)
        rule.onNodeWithText("“${examples[1]}”").assertExists()
        rule.onNodeWithText("“${examples[0]}”").assertDoesNotExist()
        rule.mainClock.advanceTimeBy(TRY_SAYING_INTERVAL_MS)
        rule.onNodeWithText("“${examples[2]}”").assertExists()
    }

    @Test
    fun trySayingStaysStillUnderReducedMotionButTapShowsTheNext() {
        rule.mainClock.autoAdvance = false
        show(reducedMotion = true)
        rule.mainClock.advanceTimeByFrame()
        val examples = examples(Locale.ENGLISH)
        rule.mainClock.advanceTimeBy(TRY_SAYING_INTERVAL_MS * 4)
        rule.onNodeWithText("“${examples[0]}”").assertExists()
        rule.onNodeWithTag(HomeTags.TRY_SAYING).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("“${examples[1]}”").assertExists()
    }

    @Test
    fun trySayingPausesWhileTheAppIsInTheBackground() {
        rule.mainClock.autoAdvance = false
        val owner = TestLifecycleOwner()
        show(lifecycleOwner = owner)
        rule.mainClock.advanceTimeByFrame()
        val examples = examples(Locale.ENGLISH)
        rule.runOnIdle { owner.registry.currentState = Lifecycle.State.CREATED }
        rule.mainClock.advanceTimeBy(TRY_SAYING_INTERVAL_MS * 4)
        rule.onNodeWithText("“${examples[0]}”").assertExists()
        rule.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        rule.mainClock.advanceTimeBy(TRY_SAYING_INTERVAL_MS + 1_500)
        rule.onNodeWithText("“${examples[1]}”").assertExists()
    }

    @Test
    fun trySayingHasAtLeastTwentyExamplesInEachLanguage() {
        val en = examples(Locale.ENGLISH)
        val es = examples(Locale.forLanguageTag("es-ES"))
        assertTrue("${en.size} English examples", en.size >= 20)
        assertTrue("${es.size} Spanish examples", es.size >= 20)
        assertEquals(en.size, es.size)
        assertTrue("Spanish is translated", en.zip(es).count { (a, b) -> a != b } >= en.size - 1)
        (en + es).forEach { assertTrue("\"$it\" is short enough for the card", it.length <= 44) }
    }

    // --- contrast: the text colours Home adds, on the surfaces they sit on ---------------------------

    @Test
    fun textContrastInBothThemes() {
        val light = CardoLightColorScheme
        val dark = CardoDarkColorScheme
        val pairs = listOf(
            // try saying: label (primary) and example (onSurface) on both ends of the wash
            "label light a" to (light.primary to TryCardLight[0]), "label light b" to (light.primary to TryCardLight[1]),
            "label dark a" to (dark.primary to TryCardDark[0]), "label dark b" to (dark.primary to TryCardDark[1]),
            "example light" to (light.onSurface to TryCardLight[1]), "example dark" to (dark.onSurface to TryCardDark[1]),
            // the banner's "Set up" pill: white on both ends of the violet gradient
            "pill a" to (PanelPalette.OnPrimary to CardoColors.ThistleViolet), "pill b" to (PanelPalette.OnPrimary to Color(0xFF9A3FA6)),
            // tile and status secondary lines on the card fills
            "detail light" to (light.onSurfaceVariant to light.surfaceContainerLowest), "detail dark" to (dark.onSurfaceVariant to dark.surfaceContainer),
        )
        pairs.forEach { (name, colors) ->
            val ratio = contrast(colors.first, colors.second)
            assertTrue("$name contrast $ratio", ratio >= 4.5)
        }
    }

    private fun contrast(a: Color, b: Color): Double {
        fun lin(v: Float) = v.toDouble().let { if (it <= 0.03928) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        fun lum(c: Color) = 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
        val (hi, lo) = listOf(lum(a) + 0.05, lum(b) + 0.05).sortedDescending()
        return hi / lo
    }

    private fun examples(locale: Locale): List<String> {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return context.createConfigurationContext(config).resources.getStringArray(R.array.try_saying).toList()
    }
}

private class TestLifecycleOwner : LifecycleOwner {
    val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    override val lifecycle: Lifecycle get() = registry
}
