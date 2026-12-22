package io.github.sodafmr.cardo.ui.panel.cards

import android.content.res.Configuration
import android.content.res.Resources
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.NumberLabel
import io.github.sodafmr.cardo.ui.theme.CardoColors
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.Corners
import kotlinx.coroutines.delay
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import io.github.sodafmr.cardo.ui.theme.Space

/**
 * The time source for every time-relative thing the panel shows: the timer countdown, "Today", "in 2 h".
 * Defaults to the system clock; tests and goldens provide a fixed one.
 */
val LocalPanelClock: ProvidableCompositionLocal<Clock> = staticCompositionLocalOf { Clock.systemDefaultZone() }

/**
 * Panel colours, all on the always-dark sheet. Contrast is measured against the sheet over a white app: text
 * ≥ 4.5:1, large numerals ≥ 3:1. Greys throughout; thistle only marks what is running or chosen.
 */
internal object PanelPalette {
    val Transcript = Color(0xFFB4BCC4)

    /** Cardo's voice. */
    val Reply = CardoColors.Chalk

    /** Status lines ("Listening…"). */
    val Hint = Color(0xFFB4BCC4)

    /** The type field, which sits straight on the app. */
    val FieldFill = Color(0xFF1D1F22).copy(alpha = 0.96f)

    /** The edge of the sheet over a dark app. */
    val CardBorder = Color.White.copy(alpha = 0.10f)
    val Hairline = Color.White.copy(alpha = 0.09f)

    val Text = CardoColors.Chalk
    val Secondary = Color(0xFFABB4BD)

    /** What is running or chosen, and the rule beside an event. */
    val Accent = CardoColors.ThistlePale

    /** Missed calls: a soft rose that keeps 7:1 on the card (the error red of the scheme reads as alarming). */
    val Missed = Color(0xFFFF9DB2)

    /** The outgoing bubble and the chosen days. */
    val Primary = CardoColors.ThistleLit
    val OnPrimary = Color.White

    /** Discs, tracks and other quiet fills on a card. */
    val ControlFill = Color(0xFF33373C)
}

/** The steps of [CardoType] the cards use, under the names the cards know them by. */
internal object PanelType {
    val Header = CardoType.Label
    val Title = CardoType.Subtitle
    val TitleSmall = CardoType.BodyStrong
    val Body = CardoType.Body
    val BodySmall = CardoType.Small
    val Caption = CardoType.Caption
    val Label = CardoType.Label
    val Button = CardoType.BodyStrong
    val Huge = CardoType.Display
    val Big = CardoType.Numeral
}

internal val CardShape = RoundedCornerShape(Corners.Card)
/** One result on the sheet: a hairline under what was said and the content below it, in line with the words above. */
@Composable
internal fun PanelCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.M)) {
        Hairline(Modifier.padding(bottom = Space.XS))
        content()
    }
}

/** A small glyph, the card's title and an optional trailing note. */
@Composable
internal fun CardHeader(icon: ImageVector, title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = PanelPalette.Secondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Space.S))
        Text(
            title,
            style = PanelType.Header,
            color = PanelPalette.Secondary,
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

/** Initials on a quiet disc: contacts, senders, apps. */
@Composable
internal fun Monogram(name: String, size: Dp, modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = CircleShape) {
    Box(
        // Decorative: the name is always written next to it.
        modifier.size(size).clip(shape).background(PanelPalette.ControlFill).clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initials(name),
            style = if (size >= 56.dp) CardoType.Subtitle else CardoType.BodyStrong,
            color = PanelPalette.Text,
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
        color = PanelPalette.Secondary,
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
            if (i > 0) Hairline(Modifier.padding(vertical = Space.M))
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

    /** [day] inside a sentence: "yesterday", "Fri, Nov 6". */
    fun dayInSentence(d: LocalDate): String = if (ChronoUnit.DAYS.between(today, d) in -1L..1L) day(d).lowercase(locale) else day(d)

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

    /** "18°": the unit is the one of the country, and the spoken answer names it. */
    fun degrees(value: Int): String = res.getString(R.string.degrees, value)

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
        MessagingApp.EMAIL -> res.getString(R.string.app_email)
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
