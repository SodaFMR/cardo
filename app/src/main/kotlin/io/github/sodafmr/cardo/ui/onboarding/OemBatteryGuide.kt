package io.github.sodafmr.cardo.ui.onboarding

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import java.util.Locale

/** Phone makers whose battery savers need their own steps to keep Cardo listening. */
enum class BatteryOem { XIAOMI, SAMSUNG, PIXEL, OTHER }

/**
 * Picks the guide for `Build.MANUFACTURER`, ignoring case and stray spaces: Xiaomi, Redmi and POCO phones share
 * MIUI/HyperOS's Autostart and battery saver; Samsung has "Never sleeping apps"; Google is a Pixel.
 */
fun batteryOemFor(manufacturer: String): BatteryOem = when (manufacturer.trim().lowercase(Locale.ROOT)) {
    "xiaomi", "redmi", "poco" -> BatteryOem.XIAOMI
    "samsung" -> BatteryOem.SAMSUNG
    "google" -> BatteryOem.PIXEL
    else -> BatteryOem.OTHER
}

/** The brand as its maker writes it ("POCO", "Redmi", "Samsung"), whatever casing `Build.MANUFACTURER` uses; null for other phones. */
@StringRes
private fun brandFor(oem: BatteryOem, manufacturer: String): Int? = when (oem) {
    BatteryOem.XIAOMI -> when (manufacturer.trim().lowercase(Locale.ROOT)) {
        "redmi" -> R.string.brand_redmi
        "poco" -> R.string.brand_poco
        else -> R.string.brand_xiaomi
    }
    BatteryOem.SAMSUNG -> R.string.brand_samsung
    BatteryOem.PIXEL -> R.string.onboarding_battery_pixel
    BatteryOem.OTHER -> null
}

/** One numbered instruction: what to do, and where it lives in Settings. */
private class GuideStep(@param:StringRes val title: Int, @param:StringRes val path: Int)

private fun stepsFor(oem: BatteryOem): List<GuideStep> = when (oem) {
    BatteryOem.XIAOMI -> listOf(
        GuideStep(R.string.onboarding_battery_xiaomi_autostart, R.string.onboarding_battery_xiaomi_autostart_path),
        GuideStep(R.string.onboarding_battery_xiaomi_saver, R.string.onboarding_battery_xiaomi_saver_path),
    )
    BatteryOem.SAMSUNG -> listOf(
        GuideStep(R.string.onboarding_battery_samsung_unrestricted, R.string.onboarding_battery_samsung_unrestricted_path),
        GuideStep(R.string.onboarding_battery_samsung_never_sleeping, R.string.onboarding_battery_samsung_never_sleeping_path),
    )
    BatteryOem.PIXEL -> listOf(
        GuideStep(R.string.onboarding_battery_pixel_unrestricted, R.string.onboarding_battery_pixel_unrestricted_path),
    )
    BatteryOem.OTHER -> listOf(
        GuideStep(R.string.onboarding_battery_other_unrestricted, R.string.onboarding_battery_other_unrestricted_path),
        GuideStep(R.string.onboarding_battery_other_autostart, R.string.onboarding_battery_other_autostart_path),
    )
}

/**
 * Numbered steps for keeping Cardo awake on this maker's phone ("On your Samsung"), in an onboarding card.
 * TalkBack reads each step as one item ("Step 1, Turn on Autostart, Settings, Apps, …"): the path is spoken as a list
 * rather than naming each "›".
 */
@Composable
fun OemBatteryGuide(manufacturer: String, modifier: Modifier = Modifier) {
    val oem = batteryOemFor(manufacturer)
    val brand = brandFor(oem, manufacturer)
    val heading = if (brand != null) {
        stringResource(R.string.onboarding_battery_guide, stringResource(brand))
    } else {
        stringResource(R.string.onboarding_battery_guide_other)
    }
    OnboardingCard(modifier) {
        Text(
            heading,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            stepsFor(oem).forEachIndexed { i, step -> NumberedStep(i + 1, stringResource(step.title), stringResource(step.path)) }
        }
    }
}

@Composable
private fun NumberedStep(number: Int, title: String, path: String) {
    val colors = MaterialTheme.colorScheme
    val numberLabel = stringResource(R.string.onboarding_battery_step, number)
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Box(
            Modifier
                .padding(top = 1.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(colors.primaryContainer)
                .clearAndSetSemantics { contentDescription = numberLabel },
            contentAlignment = Alignment.Center,
        ) {
            Text(number.toString(), style = MaterialTheme.typography.labelLarge, color = colors.onPrimaryContainer)
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(
                path,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.semantics { contentDescription = spokenPath(path) },
            )
        }
    }
}

/** "Settings › Apps › Cardo" read aloud as a list ("Settings, Apps, Cardo") instead of naming each "›". */
internal fun spokenPath(path: String): String = path.replace(" › ", ", ")
