package io.github.sodafmr.cardo.ui.panel.cards

import android.content.res.Configuration
import android.content.res.Resources
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.NumberLabel
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.Figtree
import kotlinx.coroutines.delay
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * The time source for every time-relative thing the panel shows: the timer countdown, "Today", "in 2 h".
 * Defaults to the system clock; tests and goldens provide a fixed one.
 */
val LocalPanelClock: ProvidableCompositionLocal<Clock> = staticCompositionLocalOf { Clock.systemDefaultZone() }

/**
 * Panel colours, all on the always-dark sheet. Contrast is measured against the card fill composited over the sheet
 * (about #1E1729): text ≥ 4.5:1, large numerals ≥ 3:1.
 */
internal object PanelPalette {
    val Transcript = CardoColors.PetalWhite

    /** Cardo's voice: a softer, lilac-tinted white (12:1 on Night). */
    val Reply = Color(0xFFDCD2F4)

    /** Status lines ("Listening…"): Lilac, 8.6:1 on Night. */
    val Hint = CardoColors.Lilac

    /** Nearly opaque: without a real blur behind, a see-through card shows the app's shapes through its text. */
    val CardFill = Color(0xFF241C31).copy(alpha = 0.95f)
    val CardBorder = Color.White.copy(alpha = 0.09f)
    val Hairline = Color.White.copy(alpha = 0.08f)

    val Text = CardoColors.PetalWhite

    /** Secondary card text: 7.6:1 on the card. */
    val Secondary = Color(0xFFB9AFCB)

    /** Card titles and accents: Lilac. */
    val Accent = CardoColors.Lilac
    val AccentContainer = CardoColors.Lilac.copy(alpha = 0.16f)

    /** Missed calls: a soft rose that keeps 7:1 on the card (the error red of the scheme reads as alarming). */
    val Missed = Color(0xFFFF9DB2)
    val MissedContainer = Color(0xFFFF9DB2).copy(alpha = 0.14f)

    /** Filled buttons and outgoing bubbles: Thistle Violet to a deep magenta, white text ≥ 5:1 across the gradient. */
    val Primary = CardoColors.ThistleViolet
    val PrimaryGradient = Brush.linearGradient(listOf(CardoColors.ThistleViolet, Color(0xFF9A3FA6)))
    val OnPrimary = Color.White

    /** Tonal buttons and the round controls: a lifted night violet, opaque so nothing shows through. */
    val Tonal = Color(0xFF342D40)
    val ControlFill = Color(0xFF2A2433)
    val ControlBorder = Color.White.copy(alpha = 0.16f)
}

/** Panel type: Figtree, sized for glanceability. Numerals use tabular figures so countdowns do not jitter. */
internal object PanelType {
    private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0, tabular: Boolean = false) = TextStyle(
        fontFamily = Figtree,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = tracking.sp,
        fontFeatureSettings = if (tabular) "tnum" else null,
    )

    val Header = style(14, 20, FontWeight.SemiBold, 0.1)
    val Title = style(20, 26, FontWeight.SemiBold)
    val TitleSmall = style(16, 22, FontWeight.SemiBold)
    val Body = style(17, 24, FontWeight.Normal)
    val BodySmall = style(15, 21, FontWeight.Normal)
    val Caption = style(13, 18, FontWeight.Medium, 0.1)
    val Label = style(14, 20, FontWeight.SemiBold, 0.1)
    val Button = style(16, 22, FontWeight.SemiBold, 0.1)
    val Huge = style(56, 60, FontWeight.SemiBold, -1.0, tabular = true)
    val Big = style(44, 50, FontWeight.SemiBold, -0.5, tabular = true)
    val Large = style(32, 38, FontWeight.SemiBold, -0.25, tabular = true)
}

internal val CardShape = RoundedCornerShape(24.dp)
internal val CardPadding = PaddingValues(20.dp)

/** The frosted card: semi-transparent night violet, a 1 dp hairline, 24 dp corners. */
@Composable
internal fun PanelCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = CardPadding,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(PanelPalette.CardFill)
            .border(1.dp, PanelPalette.CardBorder, CardShape)
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

/** A small lilac glyph in a tinted circle, the card's title and an optional trailing note. */
@Composable
internal fun CardHeader(icon: ImageVector, title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GlyphBadge(icon, size = 28.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            title,
            style = PanelType.Header,
            color = PanelPalette.Accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(trailing, style = PanelType.Caption, color = PanelPalette.Secondary, maxLines = 1)
        }
    }
}

@Composable
internal fun GlyphBadge(
    icon: ImageVector,
    size: Dp,
    modifier: Modifier = Modifier,
    tint: Color = PanelPalette.Accent,
    container: Color = PanelPalette.AccentContainer,
) {
    Box(modifier.size(size).clip(CircleShape).background(container), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.58f))
    }
}

/** Initials on the violet gradient: contacts, senders, apps. */
@Composable
internal fun Monogram(name: String, size: Dp, modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = CircleShape) {
    Box(
        // Decorative: the name is always written next to it.
        modifier.size(size).clip(shape).background(PanelPalette.PrimaryGradient).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initials(name),
            style = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.38f).sp),
            color = PanelPalette.OnPrimary,
            maxLines = 1,
        )
    }
}

/** Phone numbers never break across lines: their spaces become no-break spaces. */
internal fun unbreakable(number: String): String = number.replace(' ', '\u00A0')

internal fun initials(name: String): String {
    val words = name.split(' ', '-').filter { w -> w.firstOrNull()?.isLetterOrDigit() == true }
    val letters = when {
        words.isEmpty() -> name.take(1)
        words.size == 1 -> words[0].take(1)
        else -> words[0].take(1) + words[1].take(1)
    }
    return letters.uppercase()
}

/** "+N more", under a list that shows only its first items. */
@Composable
internal fun MoreLabel(count: Int, modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.card_more, count),
        style = PanelType.Label,
        color = PanelPalette.Accent,
        modifier = modifier,
    )
}

/** An empty list says so in a sentence. */
@Composable
internal fun EmptyLabel(text: String) {
    Text(text, style = PanelType.Body, color = PanelPalette.Secondary)
}

@Composable
internal fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(PanelPalette.Hairline))
}

/** A list of rows with hairlines between them; shows at most [max] and counts the rest. */
@Composable
internal fun <T> CardList(
    items: List<T>,
    max: Int,
    emptyText: String,
    row: @Composable (T) -> Unit,
) {
    if (items.isEmpty()) {
        EmptyLabel(emptyText)
        return
    }
    Column {
        items.take(max).forEachIndexed { i, item ->
            if (i > 0) Hairline(Modifier.padding(vertical = 10.dp))
            row(item)
        }
    }
    if (items.size > max) MoreLabel(items.size - max)
}

// --- language and formatting -----------------------------------------------------------------------

/**
 * Shows [content] in [lang] (resources, dates and times), keeping the phone's region; null keeps the phone's language.
 * Cardo answers in the language it was spoken to, so a Spanish answer gets Spanish buttons and dates even on an English
 * phone. The composition structure is the same either way, so switching language never resets what is inside.
 */
@Composable
internal fun InLanguage(lang: Lang?, content: @Composable () -> Unit) {
    val configuration = LocalConfiguration.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val current = configuration.locales[0]
    val language = lang?.name?.lowercase(Locale.ROOT)?.takeIf { it != current.language }
    val localized = remember(context, configuration, language) {
        language?.let {
            val locale = Locale.Builder().setLanguage(it).setRegion(current.country).build()
            val conf = Configuration(configuration).apply { setLocale(locale) }
            conf to context.createConfigurationContext(conf)
        }
    }
    CompositionLocalProvider(
        LocalConfiguration provides (localized?.first ?: configuration),
        LocalContext provides (localized?.second ?: context),
        LocalResources provides (localized?.second?.resources ?: resources),
        content = content,
    )
}

/**
 * Locale-aware dates, times and durations for the cards, relative to [now]. Times follow the user's 12/24-hour setting
 * (or the language's default when unset); day names and month order follow the locale.
 */
@Stable
internal class PanelFormats(private val res: Resources, val locale: Locale, val is24Hour: Boolean, val now: LocalDateTime) {
    private val timePattern = DateFormat.getBestDateTimePattern(locale, if (is24Hour) "Hm" else "hm")
    private val time = DateTimeFormatter.ofPattern(timePattern, locale)

    /** The time without its day period, for big numerals ("7:30" + a small "AM"). */
    private val clockOnly = DateTimeFormatter.ofPattern(timePattern.replace(DAY_PERIOD, "").trim(), locale)
    private val dayPeriod = DateTimeFormatter.ofPattern("a", locale)
    private val shortDay = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale)

    val today: LocalDate get() = now.toLocalDate()

    fun time(t: LocalTime): String = time.format(t)

    /** "7:30" and "AM" (null in 24-hour time), for a large clock face. */
    fun clockFace(t: LocalTime): Pair<String, String?> =
        if (is24Hour) time(t) to null else clockOnly.format(t) to dayPeriod.format(t)

    /** "Today", "Tomorrow", "Yesterday" or "Sat, Nov 7". */
    fun day(d: LocalDate): String = when (ChronoUnit.DAYS.between(today, d)) {
        0L -> res.getString(R.string.day_today)
        1L -> res.getString(R.string.day_tomorrow)
        -1L -> res.getString(R.string.day_yesterday)
        else -> shortDay.format(d)
    }

    /** "Tomorrow, 9:00 AM". */
    fun dayTime(at: LocalDateTime): String = res.getString(R.string.day_time, day(at.toLocalDate()), time(at.toLocalTime()))

    /** A time today, or the day for anything else: list rows ("9:41 AM", "Yesterday"). */
    fun timeOrDay(at: LocalDateTime): String = if (at.toLocalDate() == today) time(at.toLocalTime()) else day(at.toLocalDate())

    /** "45 s", "10 min", "2 h", "1 h 30 min". */
    fun duration(d: Duration): String {
        val seconds = d.seconds.coerceAtLeast(0)
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        return when {
            seconds < 60 -> res.getString(R.string.duration_s, seconds.toInt())
            hours == 0L -> res.getString(R.string.duration_min, minutes.toInt())
            minutes == 0L -> res.getString(R.string.duration_h, hours.toInt())
            else -> res.getString(R.string.duration_h_min, hours.toInt(), minutes.toInt())
        }
    }

    /** "in 2 h 15 min", "5 min ago" or "now", rounded to the minute. */
    fun relative(at: LocalDateTime): String {
        val d = Duration.between(now.truncatedTo(ChronoUnit.MINUTES), at.truncatedTo(ChronoUnit.MINUTES))
        return when {
            d.isZero -> res.getString(R.string.relative_now)
            d.isNegative -> res.getString(R.string.relative_ago, duration(d.negated()))
            else -> res.getString(R.string.relative_in, duration(d))
        }
    }

    fun numberLabel(label: NumberLabel): String = res.getString(
        when (label) {
            NumberLabel.MOBILE -> R.string.number_mobile
            NumberLabel.HOME -> R.string.number_home
            NumberLabel.WORK -> R.string.number_work
            NumberLabel.OTHER -> R.string.number_other
        },
    )

    fun appName(app: MessagingApp): String = when (app) {
        MessagingApp.SMS -> res.getString(R.string.app_sms)
        MessagingApp.WHATSAPP -> "WhatsApp"
        MessagingApp.TELEGRAM -> "Telegram"
        MessagingApp.SIGNAL -> "Signal"
        MessagingApp.ANY -> res.getString(R.string.app_any)
    }

    fun joined(vararg parts: String?): String = parts.filterNotNull().filter { it.isNotBlank() }.joinToString(res.getString(R.string.list_separator))

    private companion object {
        /** The day-period field and the spaces around it ("h:mm a", "a h:mm", "h:mm a" with a narrow no-break space). */
        val DAY_PERIOD = Regex("[\\s\\u202F\\u00A0]*a+[\\s\\u202F\\u00A0]*")
    }
}

/** [PanelFormats] for the current language, the user's 12/24-hour setting and [clock]'s now ([LocalPanelClock] by default). */
@Composable
internal fun rememberPanelFormats(clock: Clock = LocalPanelClock.current, ticking: Boolean = false): PanelFormats {
    val context = LocalContext.current
    val resources = LocalResources.current
    val locale = LocalConfiguration.current.locales[0]
    val is24 = DateFormat.is24HourFormat(context)
    // Screens that stay open (reminders, notes) pass ticking = true so "Today" moves on at midnight.
    var tick by remember(clock) { mutableIntStateOf(0) }
    if (ticking) {
        LaunchedEffect(clock) {
            while (true) {
                val n = LocalDateTime.now(clock)
                delay(Duration.between(n, n.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)).toMillis().coerceAtLeast(1))
                tick++
            }
        }
    }
    val now = remember(clock, tick) { LocalDateTime.now(clock) }
    return remember(resources, locale, is24, now) { PanelFormats(resources, locale, is24, now) }
}
