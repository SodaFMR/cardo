package io.github.sodafmr.cardo.ui.about

import android.content.res.AssetManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.ui.components.CardoScreen
import io.github.sodafmr.cardo.ui.components.SectionHeader
import io.github.sodafmr.cardo.ui.components.SectionNote
import io.github.sodafmr.cardo.ui.components.ScreenMargin
import io.github.sodafmr.cardo.ui.components.TileGap
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.components.tileShape
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * One bundled third-party component, a row of `assets/licenses/index.json`.
 *
 * @param license the SPDX identifier ("Apache-2.0").
 * @param file the name of its full licence text in `assets/licenses/`.
 */
data class LicenseEntry(val name: String, val license: String, val url: String, val file: String, val copyright: String?)

/** Where the licence list and the licence texts are bundled. */
internal const val LICENSES_DIR = "licenses"
internal const val LICENSES_INDEX = "$LICENSES_DIR/index.json"

/** Parses `index.json`: `{"components": [{"name", "license", "url", "file", "copyright"?}, ...]}`. */
internal fun parseLicenseIndex(json: String): List<LicenseEntry> {
    val components = JSONObject(json).getJSONArray("components")
    return List(components.length()) { i ->
        components.getJSONObject(i).let {
            LicenseEntry(
                name = it.getString("name"),
                license = it.getString("license"),
                url = it.getString("url"),
                file = it.getString("file"),
                copyright = it.optString("copyright").ifBlank { null },
            )
        }
    }
}

internal fun AssetManager.readLicenseText(file: String): String =
    open("$LICENSES_DIR/$file").bufferedReader().use { it.readText() }

/** The licence files break their lines at 80 columns. This joins the lines of each paragraph again, so that the screen decides where they end. */
internal fun reflow(text: String) = text.replace(RULE, "").replace(LINE_BREAK, " ").replace(INDENT, "").replace(GAP, "\n\n").trim()

private val RULE = Regex("(?m)^[ \\t]*[=-]{5,}[ \\t]*$")
private val LINE_BREAK = Regex("(?<=\\S)[ \\t]*\\r?\\n[ \\t]*(?=\\S)")
private val INDENT = Regex("(?m)^[ \\t]+")
private val GAP = Regex("\n{3,}")

internal object LicensesTags {
    const val LIST = "licenses_list"
    const val ERROR = "licenses_error"
    fun entry(name: String) = "license_$name"
    fun credit(url: String) = "credit_$url"
    fun text(name: String) = "license_text_$name"
}

/**
 * A source of the data Cardo answers with: its [name], the [terms] it is offered under, what Cardo takes from it
 * ([use]) and its address. Only GeoNames comes with the app; the others are asked over the internet.
 */
private class DataCredit(val name: String, val terms: String, val use: String, val url: String)

@Composable
private fun dataCredits(online: Boolean): List<DataCredit> = buildList {
    add(DataCredit("GeoNames", "CC BY 4.0", stringResource(R.string.credit_geonames_use), "geonames.org"))
    if (!online) return@buildList
    add(DataCredit("Open-Meteo", "CC BY 4.0", stringResource(R.string.credit_open_meteo_use), "open-meteo.com"))
    add(DataCredit("Wikipedia", "CC BY-SA 4.0", stringResource(R.string.credit_wikipedia_use), "wikipedia.org"))
    add(DataCredit("Wikidata", "CC0 1.0", stringResource(R.string.credit_wikidata_use), "wikidata.org"))
    add(DataCredit(stringResource(R.string.source_ecb), stringResource(R.string.credit_ecb_terms), stringResource(R.string.credit_ecb_use), "ecb.europa.eu"))
}

/**
 * Everything in Cardo that someone else made. First the data it answers with and the terms of each source, then
 * what is bundled inside the app (the font, the speech and language engines, models, the Android libraries), read
 * from `assets/licenses/index.json`. Tap a component to read its full licence text. Add new components to that
 * file; see its `_doc` entry.
 *
 * @param online this app can ask the online sources; an app without internet permission only lists the data it carries.
 */
@Composable
fun LicensesScreen(online: Boolean, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val assets = LocalContext.current.assets
    LicensesContent(
        online = online,
        load = { withContext(Dispatchers.IO) { runCatching { parseLicenseIndex(assets.open(LICENSES_INDEX).bufferedReader().use { it.readText() }) }.getOrNull() } },
        readText = { file -> withContext(Dispatchers.IO) { runCatching { assets.readLicenseText(file) }.getOrNull() } },
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
internal fun LicensesContent(
    online: Boolean,
    load: suspend () -> List<LicenseEntry>?,
    readText: suspend (String) -> String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initiallyOpen: Set<String> = emptySet(),
) {
    val loaded by produceState<Loaded>(Loaded.Loading) { value = load()?.let { Loaded.Entries(it) } ?: Loaded.Failed }
    var open by rememberSaveable { mutableStateOf(initiallyOpen.toList()) }
    val credits = dataCredits(online)
    CardoScreen(stringResource(R.string.licenses_title), onBack, modifier) {
        LazyColumn(
            Modifier.fillMaxSize().testTag(LicensesTags.LIST),
            contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, bottom = Space.Page),
            verticalArrangement = Arrangement.spacedBy(TileGap),
        ) {
            item(key = "intro") { SectionNote(stringResource(R.string.licenses_intro), Modifier.padding(top = Space.XS)) }
            item(key = "data") {
                SectionHeader(stringResource(R.string.licenses_data_title))
                if (online) SectionNote(stringResource(R.string.credit_online_note))
            }
            itemsIndexed(credits, key = { _, credit -> credit.url }) { index, credit -> CreditTile(credit, tileShape(index, credits.size)) }
            item(key = "software") {
                SectionHeader(stringResource(R.string.licenses_software_title))
                if (loaded is Loaded.Entries) SectionNote(stringResource(R.string.licenses_software_note))
            }
            when (val state = loaded) {
                Loaded.Loading -> Unit
                Loaded.Failed -> item(key = "error") {
                    Text(
                        stringResource(R.string.licenses_error),
                        style = CardoType.Body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Space.L).testTag(LicensesTags.ERROR),
                    )
                }
                is Loaded.Entries -> itemsIndexed(state.entries, key = { _, entry -> entry.name }) { index, entry ->
                    val expanded = entry.name in open
                    LicenseTile(
                        entry,
                        expanded,
                        tileShape(index, state.entries.size),
                        readText,
                        onToggle = { open = if (expanded) open - entry.name else open + entry.name },
                    )
                }
            }
        }
    }
}

/** A source of data: its name, its terms as the licences below, what Cardo takes from it, and its address. */
@Composable
private fun CreditTile(credit: DataCredit, shape: Shape) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .cardoTile(shape)
            .semantics(mergeDescendants = true) {}
            .testTag(LicensesTags.credit(credit.url))
            .padding(horizontal = Space.XL, vertical = Space.L),
    ) {
        Text(credit.name, style = CardoType.BodyStrong.copy(lineBreak = LineBreak.Heading), color = colors.onSurface)
        Text(credit.terms, style = CardoType.Small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = Space.Hair))
        Text(credit.use, style = CardoType.Body, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = Space.S))
        Text(credit.url, style = CardoType.Small, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = Space.XS))
    }
}

private sealed interface Loaded {
    data object Loading : Loaded
    data object Failed : Loaded
    data class Entries(val entries: List<LicenseEntry>) : Loaded
}

/** A component's name, licence and (when open) copyright, address and the full licence text. */
@Composable
private fun LicenseTile(
    entry: LicenseEntry,
    expanded: Boolean,
    shape: Shape,
    readText: suspend (String) -> String?,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val reduced = LocalReducedMotion.current
    val turn by animateFloatAsState(
        if (expanded) 90f else 0f,
        if (reduced) tween(300) else spring(stiffness = Spring.StiffnessMediumLow),
        label = "chevron",
    )
    val toggleLabel = stringResource(if (expanded) R.string.licenses_hide_text else R.string.licenses_show_text)
    Column(
        Modifier
            .fillMaxWidth()
            .cardoTile(shape)
            .animateContentSize(if (reduced) tween(300) else spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)),
    ) {
        // Only the header is the button; the licence text below it is plain, separately readable text.
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = toggleLabel, role = Role.Button, onClick = onToggle)
                .semantics(mergeDescendants = true) {}
                .testTag(LicensesTags.entry(entry.name))
                .heightIn(min = 72.dp)
                .padding(horizontal = Space.XL, vertical = Space.L),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(entry.name, style = CardoType.BodyStrong.copy(lineBreak = LineBreak.Heading), color = colors.onSurface)
                Spacer(Modifier.height(Space.Hair))
                Text(entry.license, style = CardoType.Small, color = colors.onSurfaceVariant)
            }
            Spacer(Modifier.width(Space.S))
            Icon(
                CardoIcons.ChevronForward,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(24.dp).graphicsLayer { rotationZ = turn },
            )
        }
        if (expanded) Column(Modifier.padding(start = Space.XL, end = Space.XL, bottom = Space.XL)) {
            entry.copyright?.let {
                Text(it, style = CardoType.Small, color = colors.onSurface)
                Spacer(Modifier.height(Space.Hair))
            }
            Text(entry.url, style = CardoType.Small, color = colors.onSurfaceVariant)
            HorizontalDivider(Modifier.padding(vertical = Space.M), color = colors.outlineVariant)
            val text by produceState<String?>(null, entry.file) { value = readText(entry.file)?.let(::reflow) }
            Text(
                text ?: "",
                style = CardoType.Caption,
                color = colors.onSurfaceVariant,
                modifier = Modifier.testTag(LicensesTags.text(entry.name)),
            )
        }
    }
}
