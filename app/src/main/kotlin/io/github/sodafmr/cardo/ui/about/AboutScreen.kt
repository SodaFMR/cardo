package io.github.sodafmr.cardo.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.ui.components.ActionTile
import io.github.sodafmr.cardo.ui.components.CardShape
import io.github.sodafmr.cardo.ui.components.CardoScreen
import io.github.sodafmr.cardo.ui.components.HeroFlower
import io.github.sodafmr.cardo.ui.components.RestingFlowerFrame
import io.github.sodafmr.cardo.ui.components.ScreenMargin
import io.github.sodafmr.cardo.ui.components.TileGroup
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.flower.FlowerState
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.panel.cards.PanelPalette
import io.github.sodafmr.cardo.ui.theme.Space

/** Where the source lives; the About screen shows it as "github.com/SodaFMR/cardo" and opens it through `onOpenLink`. */
const val SOURCE_URL = "https://github.com/SodaFMR/cardo"

internal object AboutTags {
    const val VERSION = "about_version"
    const val SOURCE = "about_source"
    const val LICENSES = "about_licenses"
}

/**
 * The flower, the version, why Cardo is open source, and the way to the code and the licenses of everything it is
 * built from. Stateless.
 *
 * @param versionName the app's version name, shown as "Version 0.1.0".
 * @param onOpenLink opens a web address in the user's browser (the app itself never goes online); called with [SOURCE_URL].
 * @param onOpenLicenses opens the licenses screen.
 */
@Composable
fun AboutScreen(
    versionName: String,
    onOpenLink: (String) -> Unit,
    onOpenLicenses: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val large = LocalDensity.current.fontScale >= 1.5f
    CardoScreen(stringResource(R.string.about_title), onBack, modifier) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = ScreenMargin, end = ScreenMargin, bottom = Space.Page),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            HeroFlower(FlowerState.Listening, level = { 0f }, frame = RestingFlowerFrame, size = if (large) 120.dp else 184.dp)
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, color = colors.onBackground)
            Text(
                stringResource(R.string.about_version, versionName),
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = Space.Hair).testTag(AboutTags.VERSION),
            )
            Text(
                stringResource(R.string.about_tagline),
                style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Paragraph),
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Space.M, start = Space.M, end = Space.M),
            )
            Spacer(Modifier.height(Space.XXL))
            OpenSourceCard()
            Spacer(Modifier.height(Space.M))
            TileGroup {
                tile { shape ->
                    ActionTile(
                        CardoIcons.Code,
                        stringResource(R.string.about_source_code),
                        stringResource(R.string.about_source_url),
                        shape,
                        { onOpenLink(SOURCE_URL) },
                        Modifier.testTag(AboutTags.SOURCE),
                        trailing = CardoIcons.OpenInNew,
                    )
                }
                tile { shape ->
                    ActionTile(
                        CardoIcons.Description,
                        stringResource(R.string.settings_licenses),
                        stringResource(R.string.settings_licenses_body),
                        shape,
                        onOpenLicenses,
                        Modifier.testTag(AboutTags.LICENSES),
                    )
                }
            }
        }
    }
}

/** "Free and open source" with the Apache-2.0 pill and a sentence of why it matters. */
@Composable
private fun OpenSourceCard() {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().cardoTile(CardShape).padding(Space.XL)) {
        Box(Modifier.clip(CircleShape).background(PanelPalette.PrimaryGradient).padding(horizontal = Space.M, vertical = Space.XS)) {
            Text(stringResource(R.string.about_license_badge), style = MaterialTheme.typography.labelLarge, color = PanelPalette.OnPrimary)
        }
        Spacer(Modifier.height(Space.M))
        Text(stringResource(R.string.about_open_title), style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
        Spacer(Modifier.height(Space.XS))
        Text(stringResource(R.string.about_open_body), style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
    }
}
