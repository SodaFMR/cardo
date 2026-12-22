package io.github.sodafmr.cardo.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.ui.components.CardoField
import io.github.sodafmr.cardo.ui.components.CardoSwitch
import io.github.sodafmr.cardo.ui.components.ChoiceMark
import io.github.sodafmr.cardo.ui.components.KeyButton
import io.github.sodafmr.cardo.ui.components.PillButton
import io.github.sodafmr.cardo.ui.components.PillFace
import io.github.sodafmr.cardo.ui.components.PillLook
import io.github.sodafmr.cardo.ui.components.Segmented
import io.github.sodafmr.cardo.ui.components.Tone
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h1560dp-xxhdpi")
class ThemeScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun designSheetLight() = capture("light") { CardoTheme(darkTheme = false) { DesignSheet() } }

    @Test
    fun designSheetDark() = capture("dark") { CardoTheme(darkTheme = true) { DesignSheet() } }

    /** The panel stays dark even when the system theme is light. */
    @Test
    fun designSheetPanel() = capture("panel") { CardoTheme(darkTheme = false) { PanelTheme { DesignSheet() } } }

    private fun capture(variant: String, content: @Composable () -> Unit) {
        rule.setContent(content)
        rule.onRoot().captureRoboImage(screenshotPath("theme", "DesignSheet", variant))
    }
}

private fun Color.hex(): String = "#%06X".format(toArgb() and 0xFFFFFF)

@Composable
private fun DesignSheet() {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("Cardo", style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                "Plus Jakarta Sans 400 500 650 700 / Aa Bb Cc 0123456789",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Section("Brand")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(
                    "Thistle" to CardoColors.Thistle,
                    "Thistle lit" to CardoColors.ThistleLit,
                    "Thistle pale" to CardoColors.ThistlePale,
                ).forEach { (n, c) -> Swatch(n, c, Modifier.weight(1f)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(
                    "Ink" to CardoColors.Ink,
                    "Mist" to CardoColors.Mist,
                    "Fog" to CardoColors.Fog,
                ).forEach { (n, c) -> Swatch(n, c, Modifier.weight(1f)) }
            }

            Section("Raised, pressed, cut in")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                PillButton("Continue", {}, Modifier.weight(1f))
                PillFace("Pressed", { 1f }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                PillButton("Later", {}, Modifier.weight(1f), PillLook.Tonal)
                PillFace("Pressed", { 1f }, Modifier.weight(1f), PillLook.Tonal)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                PillButton("Delete", {}, Modifier.weight(1f), PillLook.Danger)
                PillButton("Disabled", {}, Modifier.weight(1f), PillLook.Disabled)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                KeyButton(CardoIcons.ArrowBack, "Back", {})
                KeyButton(CardoIcons.Add, "Add", {}, tone = Tone.Primary)
                CardoSwitch(true, {})
                CardoSwitch(false, {})
                ChoiceMark(true)
                ChoiceMark(false)
            }
            Segmented(listOf(1 to "Always", 2 to "Charging", 3 to "Never"), 2, {})
            CardoField("", {}, label = "Name", hint = "Pasta")

            Section("Roles")
            val s = MaterialTheme.colorScheme
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Role("primary", s.primary, s.onPrimary, Modifier.weight(1f))
                Role("secondary", s.secondary, s.onSecondary, Modifier.weight(1f))
                Role("tertiary", s.tertiary, s.onTertiary, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Role("primary container", s.primaryContainer, s.onPrimaryContainer, Modifier.weight(1f))
                Role("secondary container", s.secondaryContainer, s.onSecondaryContainer, Modifier.weight(1f))
                Role("error", s.errorContainer, s.onErrorContainer, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Role("surface", s.surface, s.onSurface, Modifier.weight(1f))
                Role("container", s.surfaceContainer, s.onSurface, Modifier.weight(1f))
                Role("highest", s.surfaceContainerHighest, s.onSurfaceVariant, Modifier.weight(1f))
            }

            Section("Panel text")
            Text("Call Mariana and say I am running late", style = CardoTextStyles.Transcript, color = s.onBackground)
            Text(
                "Calling Mariana now. I will tell her you are on the way.",
                style = CardoTextStyles.Reply,
                color = s.onSurfaceVariant,
            )

            Section("Type scale")
            val t = MaterialTheme.typography
            listOf(
                "Display 56" to t.displayLarge,
                "Display 44" to t.displayMedium,
                "Headline Large 32" to t.headlineLarge,
                "Headline Small 24" to t.headlineSmall,
                "Title Large 22" to t.titleLarge,
                "Title Medium 16" to t.titleMedium,
                "Body Large 16: Cardo listens on-device" to t.bodyLarge,
                "Body Medium 14: nothing leaves the phone" to t.bodyMedium,
                "Label Large 14" to t.labelLarge,
                "Label Small 11" to t.labelSmall,
            ).forEach { (label, style) -> Sample(label, style) }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Sample(label: String, style: TextStyle) {
    Text(label, style = style, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
}

@Composable
private fun Swatch(name: String, color: Color, modifier: Modifier = Modifier) {
    val onColor = if (color.luminance() > 0.35f) CardoColors.Ink else CardoColors.Chalk
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .height(96.dp)
            .background(color, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .padding(12.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Column {
            Text(name, style = MaterialTheme.typography.labelMedium, color = onColor, maxLines = 1)
            Text(color.hex(), style = MaterialTheme.typography.labelSmall, color = onColor)
        }
    }
}

@Composable
private fun Role(name: String, bg: Color, fg: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(72.dp)
            .background(bg, RoundedCornerShape(16.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(10.dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Column {
            Text(name, style = MaterialTheme.typography.labelLarge, color = fg)
            Text(bg.hex(), style = MaterialTheme.typography.labelSmall, color = fg)
        }
    }
}
