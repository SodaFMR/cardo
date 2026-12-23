package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.rules.Currencies
import io.github.sodafmr.cardo.brain.rules.DateTimeParser
import io.github.sodafmr.cardo.brain.rules.DateTimeValue
import io.github.sodafmr.cardo.brain.rules.DurationParser
import io.github.sodafmr.cardo.brain.rules.NumberParser
import io.github.sodafmr.cardo.brain.rules.PhoneNumberParser
import io.github.sodafmr.cardo.brain.rules.TimeContext
import io.github.sodafmr.cardo.brain.schema.*
import io.github.sodafmr.cardo.brain.text.Emoji
import io.github.sodafmr.cardo.brain.text.Fold
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

/**
 * Turns an intent id plus tagged slot spans into a typed [Command]. Shared by [KeywordUnderstanding]
 * and the model understanding. Never throws: an unknown intent is null, a slot that does not parse
 * leaves its nullable field null, and a non-nullable field with no sensible default (a ringer without a
 * mode, a panel without a setting, media, call, alarm, timer or event control, volume or brightness
 * without an action) makes the whole command null.
 *
 * Free-text slots are used as spanned, trimmed. Enum-like values (app, label, stream, toggle,
 * travel mode...) are looked up in their slot first and then in the "context": the normalized text with
 * every slot span blanked out, so a word inside a contact name or a message body never counts
 * ("llama a casa pepe" is not the HOME number, "text ana check telegram" is still an SMS). Actions and
 * aspects have no slot and come from the context alone. Word lookups are accent-insensitive whole-word
 * phrase matches.
 *
 * [homeCurrency] is the ISO code to convert to when the user names only one currency.
 */
class CommandBuilder(private val clock: Clock, private val homeCurrency: () -> String? = ::phoneCurrency) {
    private val dates = DateTimeParser(clock)

    fun build(intent: String, slots: List<SlotSpan>, lang: Lang, normalizedText: String): Command? = try {
        Builder(Slots(slots, normalizedText), lang).build(intent)
    } catch (_: RuntimeException) {
        null // the parsers never throw; this only guards the "never throws" contract
    }

    /** True when the time of the command [build] gives for the same arguments was a guess (see [DateTimeValue.inferred]). */
    fun guessedTime(slots: List<SlotSpan>, lang: Lang, normalizedText: String): Boolean =
        Builder(Slots(slots, normalizedText), lang).datetime(TimeContext.EVENT)?.inferred == true

    /**
     * Whether the sentence has a word, outside its slots, that asks for a call or for something to go. Without one, the
     * intent alone is not enough to do either: what it cannot undo has to have been said.
     */
    fun supported(intent: String, slots: List<SlotSpan>, normalizedText: String): Boolean {
        val context = Slots(slots, normalizedText).context
        return when (intent) {
            "call.contact", "call.last" -> CALLING.containsMatchIn(context)
            "reminder.cancel" -> hasPhrase(context, REMOVING) || hasPhrase(context, DONE)
            else -> true // The rest have no action without their word, or are read back.
        }
    }

    /** Whether [text] is a new time for something, or how much to move it by. */
    fun isNewTime(text: String, lang: Lang, context: TimeContext): Boolean =
        dates.parse(text, lang, context) != null || DurationParser.parse(text.replace(DIRECTION, "").trim(), lang) != null

    private inner class Builder(private val s: Slots, private val lang: Lang) {
        fun build(intent: String): Command? = when (intent) {
            "call.contact" -> CallContact(contact(), s.pick("number_label", NUMBER_LABELS), speaker(), s.pick("messaging_app", CALLING_APPS))
            "call.number" -> CallNumber(phone(), speaker())
            "call.last" -> CallLast(if (s.contextHas(REDIAL)) CallLastKind.REDIAL else CallLastKind.CALL_BACK)
            "call.history" -> CallHistory(s.contextHas(MISSED), contact())
            "call.control" -> s.find(CALL_ACTIONS)?.let { ControlCall(it) }
            "message.send" -> SendMessage(recipient(), body(), s.pick("messaging_app", MESSAGING_APPS) ?: MessagingApp.SMS)
            "message.read" -> ReadMessages(contact(), s.pick("messaging_app", INBOXES) ?: MessagingApp.ANY)
            "message.reply" -> ReplyMessage(body())
            "email.compose" -> ComposeEmail(contact(), s.said("email_subject"), body())
            "alarm.set" -> alarm()
            // "Edit my alarm" shows them when there is nothing to change it to.
            "alarm.show" -> if (s.contextHas(EDIT) && s.text("new_datetime") != null) alarmControl() else ShowAlarms
            "alarm.next" -> NextAlarm
            "alarm.control" -> alarmControl()
            "timer.set" -> SetTimer(duration(), s.text("label"))
            "timer.show" -> ShowTimers(s.text("label"), duration())
            "timer.control" -> timerControl()
            "stopwatch.start" -> StartStopwatch
            "stopwatch.stop" -> StopStopwatch
            "reminder.create" -> reminder()
            "reminder.list" -> ListReminders(range(), listName())
            "reminder.cancel" -> cancelReminder()
            "note.create" -> CreateNote(s.said("note_text"))
            "note.show" -> ShowNotes(s.text("search_query"))
            "calendar.create" -> event()
            "calendar.query" -> QueryCalendar(range(), s.contextHas(NEXT), s.text("event_title"), datetime(TimeContext.EVENT)?.takeIf { !it.partOfDay }?.time)
            "calendar.control" -> eventControl()
            "contact.query" -> ShowContact(contact(), s.find(CONTACT_FIELDS))
            "app.open" -> OpenApp(s.text("app_name"))
            "camera.open" -> OpenCamera(s.pick("camera_mode", CAMERA_MODES) ?: CameraMode.PHOTO)
            "device.flashlight" -> Flashlight(toggle() ?: Toggle.TOGGLE)
            "device.volume" -> volume()
            "device.ringer" -> ringer()
            "device.dnd" -> dnd()
            "device.brightness" -> brightness()
            "device.panel" -> s.pick("setting", SETTINGS)?.let { OpenPanel(it, toggle()) }
            "device.battery" -> BatteryLevel
            "media.control" -> mediaControl()
            "media.play" -> PlayMedia(s.text("media_query"), s.text("app_name"))
            "media.now" -> NowPlaying
            "info.time" -> TellTime(s.text("place"))
            "info.date" -> TellDate(datetime(TimeContext.QUERY)?.date ?: missedDay()?.start, s.contextHas(COUNTDOWN))
            "info.briefing" -> Briefing
            "calc.evaluate" -> Calculate(s.text("expression"))
            "convert.units" -> conversion()
            "web.search" -> WebSearch(s.text("search_query"))
            "knowledge.query" -> AskFact(s.text("search_query"), s.find(FACT_ASPECTS) ?: FactAspect.SUMMARY, s.normalized)
            "translate.text" -> Translate(s.text("search_query"), s.text("language"))
            // A whole sentence taken for a place is not one, and must not be looked up.
            "weather.query" -> Weather(s.text("place")?.takeIf { it != s.normalized }, range(), s.find(WEATHER_ASPECTS) ?: WeatherAspect.GENERAL)
            "maps.search" -> MapsSearch(s.text("search_query"))
            "maps.directions" -> Directions(s.text("destination"), s.pick("travel_mode", TRAVEL_MODES) ?: TravelMode.DRIVING)
            "maps.parking" -> Parking(s.find(PARKING_ACTIONS) ?: ParkingAction.FIND)
            "cardo.help" -> Help
            "cardo.cancel" -> Cancel
            "cardo.yes" -> Yes
            "cardo.no" -> No
            "cardo.repeat" -> Repeat
            "cardo.settings" -> OpenCardoSettings(s.find(CARDO_PAGES))
            "chitchat.greeting" -> Greeting
            "chitchat.thanks" -> Thanks
            "chitchat.identity" -> Identity
            "chitchat.joke" -> Joke
            "chitchat.random" -> random()
            "out_of_scope" -> OutOfScope(s.normalized)
            else -> null
        }

        private fun speaker() = s.contextHas(SPEAKER)

        private fun phone(): String? = s.text("phone_number")?.let { PhoneNumberParser.parse(it, lang) }

        /** "Ella's address" is about Ella. */
        private fun contact(): String? = s.text("contact")?.let { if (lang == Lang.EN) it.replace(OWNER, "") else it }

        /** A parsed phone number wins; otherwise the contact name. */
        private fun recipient(): Recipient? =
            phone()?.let { Recipient.Number(it) } ?: contact()?.let { Recipient.Contact(it) }

        private fun body(): String? = s.said("message_body")?.let { Emoji.insert(it, lang) }

        private fun toggle(): Toggle? = s.pick("on_off", TOGGLES)

        /** "Two more minutes" and "another minute" are plain lengths; "an hour timer" tags just "hour". */
        private fun duration(): Duration? {
            val text = s.text("duration")?.replace(MORE, "")?.replace(ANOTHER, "a")?.replace(OTRO, "un") ?: return null
            return DurationParser.parse(text, lang) ?: DurationParser.parse((if (lang == Lang.EN) "a " else "un ") + text, lang)
        }

        // ---- times ---------------------------------------------------------------------------------------------------

        /** Every `datetime` span (in text order) plus any `recurrence` span, read as one phrase. */
        fun datetime(context: TimeContext, strip: List<String> = emptyList()): DateTimeValue? {
            val whenText = s.joined("datetime")?.replace(POSSESSIVE, "$1")?.let { removePhrases(it, strip) }?.ifBlank { null }
            val recurrence = s.joined("recurrence")
            val together = listOfNotNull(whenText, recurrence).joinToString(" ").let { if (it == "la mañana" || it == "la manana") "por la mañana" else it }
            if (together.isEmpty()) return null
            dates.parse(together, lang, context)?.let { return it }
            // The two phrases may not combine into one sentence; read them apart and merge the days.
            val main = whenText?.let { dates.parse(it, lang, context) }
            val days = recurrence?.let { dates.parse(it, lang, context) }?.repeat?.days.orEmpty()
            if (main == null) return days.takeIf { it.isNotEmpty() }?.let { DateTimeValue(null, null, Recurrence(it), false) }
            if (days.isEmpty()) return main
            return main.copy(date = null, repeat = Recurrence(main.repeat.days + days))
        }

        /** The day the user named; null when only a time was said. */
        private fun statedDate(value: DateTimeValue?) = value?.takeIf { !it.assumedDate }?.date

        /** "This week" and the like, or the one day a phrase with a time falls on ("tomorrow morning"). */
        private fun range(): DateRange? {
            val text = s.joined("datetime") ?: return missedDay()
            return dates.parseRange(text, lang) ?: datetime(TimeContext.QUERY).let { if (it == null) missedDay() else it.date?.let { day -> DateRange(day, day) } }
        }

        /**
         * The longest words that name a day, outside the other slots. The model sometimes passes over "mañana" in "qué tiempo
         * hará mañana en Madrid", or takes "tomorrow in" for the day. Of "between monday and wednesday" one day is not enough.
         */
        private fun missedDay(): DateRange? {
            val words = s.without("datetime").context.trim().split(' ')
            val said = s.joined("datetime")?.let(Fold::key)?.split(' ').orEmpty() - LINKS
            for (length in minOf(5, words.size) downTo 1) {
                for (from in 0..words.size - length) {
                    val phrase = words.subList(from, from + length)
                    // "Esta mañana" and "last friday" are not tomorrow and the next one. "Sun" is hardly ever Sunday here.
                    if (words.getOrNull(from - 1) in OTHER_DAY || phrase.none { it.length > 3 || it == "hoy" } || !phrase.containsAll(said)) continue
                    dates.parseRange(phrase.joinToString(" "), lang)?.let { return it }
                }
            }
            return null
        }

        /** Only a resolved time gives a moment; a date alone stays null (the dialog asks for the time). */
        private fun firstOccurrence(dt: DateTimeValue): LocalDateTime? {
            val time = dt.time ?: return null
            dt.date?.let { return LocalDateTime.of(it, time) }
            val days = dt.repeat.days
            if (days.isEmpty()) return null
            val now = LocalDateTime.now(clock)
            return (0L..7L).asSequence()
                .map { LocalDateTime.of(now.toLocalDate().plusDays(it), time) }
                .first { it.dayOfWeek in days && it.isAfter(now) }
        }

        private fun alarm(): SetAlarm {
            val dt = datetime(TimeContext.ALARM)?.let { if (s.contextHas(WAKE)) morning(it, s.joined("datetime")) else it }
            return SetAlarm(dt?.time, dt?.date, dt?.repeat ?: ONE_OFF, s.text("label"))
        }

        /** "Wake me up at 7" is in the morning, whatever time it is now. A part of the day alone ("tonight") stays. */
        private fun morning(guess: DateTimeValue, text: String?): DateTimeValue {
            val time = guess.time ?: return guess
            if (!guess.inferred || time.hour == 0 || time.hour == 12) return guess
            val morning = dates.parse(text + if (lang == Lang.EN) " am" else " de la mañana", lang, TimeContext.ALARM) ?: return guess
            val past = morning.date != null && morning.time != null && !morning.date.atTime(morning.time).isAfter(LocalDateTime.now(clock))
            return if (past) guess else guess.copy(date = morning.date, time = morning.time)
        }

        /** The time to move something to. An hour without am/pm is the one closest to the [old] time ("my 11 o'clock to 1"). */
        private fun newTime(value: DateTimeValue?, old: LocalTime?): LocalTime? {
            val time = value?.time ?: return null
            if (!value.inferred || value.partOfDay || old == null) return time
            return listOf(time, time.plusHours(12)).minBy { abs(it.toSecondOfDay() - old.toSecondOfDay()) }
        }

        /** "Cancel my alarms" is all of them, like "cancel all my alarms". */
        private fun several() = s.contextHas(ALL) || s.contextHas(PLURALS)

        /** What identifies an alarm or a reminder was said and cannot be read: any other one would be the wrong one. */
        private fun unread(type: String, value: Any?) = value == null && s.text(type) != null

        private fun alarmControl(): ControlAlarm? {
            val text = newTimeText()
            // A new time says it all: "set my 7:30 alarm to go off at 8", "make it half an hour earlier".
            val action = s.find(ALARM_ACTIONS).let { if (text == null || it == AlarmAction.SNOOZE) it else AlarmAction.MOVE } ?: return null
            // Alarms are mostly for the morning, so an hour without am/pm names that one.
            val which = datetime(TimeContext.ALARM)?.let { morning(it, s.joined("datetime")) }
            val days = daysOf(which)
            if (which == null && unread("datetime", days)) return null
            val shift = text?.let { shift(it) }
            val target = text?.takeIf { shift == null }?.let { dates.parse(it, lang, TimeContext.ALARM)?.let { at -> if (which?.time == null) morning(at, it) else at } }
            return ControlAlarm(action, which?.time, days?.start, s.text("label"), newTime(target, which?.time), several(), last(days), which?.partOfDay == true, shift)
        }

        /** "Al viernes" and "a mañana" are Friday and tomorrow. */
        private fun newTimeText(): String? = s.text("new_datetime")?.replace(TO_THE, "el ")?.replace(TO_DAY, "")

        /** "An hour later", "media hora antes", or a length alone, which goes the way the verb says. Never a time on the clock. */
        private fun shift(text: String): Duration? {
            if (CLOCK_TIME.containsMatchIn(text)) return null
            val length = DurationParser.parse(text.replace(DIRECTION, "").trim(), lang) ?: return null
            return if (hasPhrase(padded(text), EARLIER) || s.contextHas(EARLIER)) length.negated() else length
        }

        /** The day or days [which] is on, or the ones of a phrase that is only about days ("the weekend"). */
        private fun daysOf(which: DateTimeValue?): DateRange? =
            if (which != null) statedDate(which)?.let { DateRange(it, it) } else s.joined("datetime")?.let { dates.parseRange(it, lang) }

        private fun last(days: DateRange?) = days?.endInclusive?.takeIf { it != days.start }

        private fun timerControl(): ControlTimer? {
            val length = duration()
            if (unread("duration", length)) return null
            // "Take five minutes off" and "make it five minutes longer" change the time; they do not stop or set it.
            val by = length?.let { if (s.contextHas(LESS_TIME) || TAKE_OFF.containsMatchIn(s.context)) it.negated() else if (s.contextHas(MORE_TIME)) it else null }
            if (by != null) return ControlTimer(TimerAction.ADD, s.text("label"), by, several())
            return s.find(TIMER_ACTIONS)?.let { ControlTimer(it, s.text("label"), length, several()) }
        }

        private fun cancelReminder(): CancelReminder? {
            val which = datetime(TimeContext.REMINDER)
            val days = daysOf(which)
            if (which == null && unread("datetime", days)) return null
            return CancelReminder(s.text("task"), days?.start, which?.time, listName(), s.contextHas(DONE), several(), last(days), which?.partOfDay == true)
        }

        private fun eventControl(): ControlEvent? {
            val text = newTimeText()
            val action = if (text != null) EventAction.MOVE else s.find(EVENT_ACTIONS) ?: return null
            val which = datetime(TimeContext.EVENT)
            val shift = text?.let { shift(it) }
            var target = text?.takeIf { shift == null }?.let { dates.parse(it, lang, TimeContext.EVENT) }
            // "Move it to 5" says nothing about the day, so the hour reads as on any other day and not as the next one from now.
            if (target != null && target.assumedDate) target = dates.parse((if (lang == Lang.EN) "tomorrow " else "mañana ") + text, lang, TimeContext.EVENT)?.copy(date = null)
            return ControlEvent(action, s.text("event_title")?.let { if (lang == Lang.EN) it.replace(OWNER, "") else it }, statedDate(which), which?.takeIf { !it.partOfDay }?.time, target?.date, newTime(target, which?.time), shift)
        }

        // ---- reminders and events ------------------------------------------------------------------------------------

        private fun reminder(): CreateReminder {
            val dt = datetime(TimeContext.REMINDER)
            val trigger = s.text("trigger")?.let { lookup(padded(it), TRIGGERS) }
            return CreateReminder(s.said("task"), dt?.let { firstOccurrence(it) }, dt?.repeat ?: ONE_OFF, listName(), trigger)
        }

        /** The list's own name: "my shopping list" and "la lista de la compra" are "shopping" and "compra". */
        private fun listName(): String? = s.text("list_name")?.let { LIST_WORDS.replace(it, "").trim() }?.ifEmpty { null }

        private fun event(): CreateEvent {
            val allDay = s.contextHas(ALL_DAY) || s.joined("datetime")?.let { hasPhrase(padded(it), ALL_DAY) } == true
            val dt = datetime(TimeContext.EVENT, strip = if (allDay) ALL_DAY else emptyList())
            val start = when {
                dt == null -> null
                allDay -> dt.date?.atStartOfDay()
                else -> firstOccurrence(dt)
            }
            return CreateEvent(s.said("event_title"), start, duration(), allDay, s.text("location"))
        }

        // ---- device, media and the rest ------------------------------------------------------------------------------

        private fun dnd(): DoNotDisturb {
            val length = duration() ?: untilThen()
            val state = toggle() ?: if (length != null) Toggle.ON else Toggle.TOGGLE
            return DoNotDisturb(state, length)
        }

        /** How long from now "until 8" is; "until tomorrow" ends at eight in the morning. */
        private fun untilThen(): Duration? {
            val end = datetime(TimeContext.QUERY, strip = UNTIL) ?: return null
            val now = LocalDateTime.now(clock)
            return end.date?.let { Duration.between(now, it.atTime(end.time ?: MORNING)) }?.takeIf { it > Duration.ZERO }
        }

        /** "Turn off silent mode" is the sound back on. */
        private fun ringer(): Ringer? {
            val mode = s.pick("ringer_mode", RINGER_MODES) ?: return null
            return Ringer(if (s.text("ringer_mode") != null && s.find(TOGGLES) == Toggle.OFF) RingerMode.NORMAL else mode)
        }

        private fun mediaControl(): ControlMedia? {
            val amount = duration()
            lookup(padded(s.normalized), PLAY_AGAIN)?.let { return ControlMedia(it, null) }
            val action = s.pick("media_action", MEDIA_ACTIONS) ?: return null
            // "Skip 30 seconds" and "go back 15 seconds" move inside the song, not between songs.
            return when {
                amount != null && action == MediaAction.NEXT -> ControlMedia(MediaAction.FORWARD, amount)
                amount != null && action == MediaAction.PREVIOUS -> ControlMedia(MediaAction.BACK, amount)
                else -> ControlMedia(action, amount)
            }
        }

        private fun conversion(): ConvertUnits {
            val from = s.text("unit_from")
            val to = s.text("unit_to")
            val currency = from?.let { Currencies.resolve(it) }
            if (currency == null || (to != null && Currencies.resolve(to) == null)) return ConvertUnits(quantity(), from, to)
            // Only one currency named: one unit of it, in the phone's own currency.
            val home = homeCurrency()?.takeIf { it != currency } ?: if (currency == "EUR") "USD" else "EUR"
            return ConvertUnits(if (s.text("quantity") == null) 1.0 else quantity(), from, to ?: home)
        }

        private fun random(): PickRandom {
            val kind = s.find(RANDOM_KINDS) ?: RandomKind.NUMBER
            val words = s.context.trim().split(' ')
            val limited = kind == RandomKind.NUMBER || (kind == RandomKind.DICE && s.contextHas(SIDES))
            val max = if (limited) largestNumber(words) else null
            return PickRandom(kind, max?.takeIf { it > 1 })
        }

        /** The largest number in [words], of up to four words each ("between one and two hundred" is 200). */
        private fun largestNumber(words: List<String>): Int? =
            words.indices.flatMap { from -> (from + 1..minOf(from + 4, words.size)).map { words.subList(from, it).joinToString(" ") } }
                .mapNotNull { NumberParser.parseInt(it, lang) }.maxOrNull()

        private fun volume(): Volume? {
            val stream = s.pick("volume_stream", VOLUME_STREAMS) ?: VolumeStream.MEDIA
            val level = s.text("level")
            if (level != null && hasPhrase(padded(level), MAX_WORDS)) return Volume(stream, VolumeAction.MAX, null)
            (percent(level) ?: contextLevel())?.let { return Volume(stream, VolumeAction.SET, it) }
            val action = s.pick("level", VOLUME_ACTIONS) ?: return null
            return Volume(stream, action, null)
        }

        private fun brightness(): Brightness? {
            val level = s.text("level")
            if (level != null) {
                val folded = padded(level)
                if (hasPhrase(folded, MAX_WORDS)) return Brightness(LevelAction.MAX, null)
                if (hasPhrase(folded, MIN_WORDS)) return Brightness(LevelAction.MIN, null)
            }
            (percent(level) ?: contextLevel()?.takeIf { it > LOWEST })?.let { return Brightness(LevelAction.SET, it) }
            val action = s.pick("level", LEVEL_ACTIONS) ?: return null
            return Brightness(action, null)
        }

        /** "Volume to half" and "minimum volume" have no level of their own. The lowest one can still be heard. */
        private fun contextLevel(): Int? = if (s.text("level") != null) null else if (s.contextHas(HALF)) 50 else if (s.contextHas(MIN_WORDS)) LOWEST else null

        /** "50", "50%", "fifty percent", "30 por ciento", "half", "la mitad", "5 out of 10" -> 0..100, else null. */
        private fun percent(level: String?): Int? {
            if (level == null) return null
            val part = OUT_OF.find(level)?.let { level.substring(0, it.range.first) to level.substring(it.range.last + 1) }
            if (part != null) {
                val most = NumberParser.parseInt(part.second, lang)?.takeIf { it > 0 } ?: return null
                return percent(part.first)?.takeIf { it <= most }?.let { it * 100 / most }
            }
            val words = Fold.key(level.replace("%", " ")).split(' ').filter { it.isNotEmpty() && it !in PERCENT_NOISE }
            if (words.isEmpty()) return null
            if (words.joinToString(" ") in HALF_WORDS) return 50
            return NumberParser.parseInt(words.joinToString(" "), lang)?.takeIf { it in 0..100 }
        }

        private fun quantity(): Double? {
            val text = s.text("quantity") ?: return null
            if (Fold.key(text) in ONE_WORDS) return 1.0
            return NumberParser.parse(text, lang)
        }
    }

    /** The spans of one build call; see the class KDoc for how [context] is formed. */
    private class Slots(spans: List<SlotSpan>, val normalized: String) {
        private val spans = spans.sortedBy { it.start }

        fun without(type: String) = Slots(spans.filter { it.type != type }, normalized)

        /** The trimmed text of the first [type] span. */
        fun text(type: String): String? = spans.firstOrNull { it.type == type && it.text.isNotBlank() }?.text?.trim()

        /** Like [text], with the capitals and punctuation it was said with. */
        fun said(type: String): String? = spans.firstOrNull { it.type == type && it.text.isNotBlank() }?.said?.trim()

        /** Every [type] span, in text order, as one phrase. */
        fun joined(type: String): String? = spans.filter { it.type == type && it.text.isNotBlank() }.ifEmpty { null }?.joinToString(" ") { it.text.trim() }

        /** Folded and with a space at both ends. */
        val context: String by lazy {
            val chars = normalized.toCharArray()
            for (span in spans) {
                val text = span.text.trim()
                if (text.isEmpty()) continue
                val inRange = span.start in 0..span.end && span.end <= chars.size
                if (span.type == "task" && inRange) {
                    // What to remember can have its day in the middle, and then it is not there as one text.
                    for (i in span.start until span.end) chars[i] = ' '
                    continue
                }
                val at = if (inRange && normalized.substring(span.start, span.end).contains(text)) {
                    normalized.indexOf(text, span.start)
                } else {
                    normalized.indexOf(text)
                }
                if (at >= 0) for (i in at until at + text.length) chars[i] = ' '
            }
            padded(String(chars))
        }

        fun contextHas(phrases: List<String>): Boolean = hasPhrase(context, phrases)

        /** The value of the first phrase of [table] found in the context. */
        fun <T> find(table: List<Pair<String, T>>): T? = lookup(context, table)

        /** The value of the first phrase found in the [type] slot, else in the context. */
        fun <T> pick(type: String, table: List<Pair<String, T>>): T? {
            for (span in spans) if (span.type == type) lookup(padded(span.text), table)?.let { return it }
            return find(table)
        }
    }

    internal companion object {
        /** The slots whose own words are kept: they are sent, saved or shown as they were said. */
        val DICTATED = setOf("message_body", "note_text", "task", "event_title", "email_subject")

        val ONE_OFF = Recurrence(emptySet())
        val MORNING: LocalTime = LocalTime.of(8, 0)
        val LIST_WORDS = Regex("^(?:(?:my|the|our|mi|la|nuestra)(?: |$))?(?:lista (?:de |del )?(?:(?:la|el|las|los) )?)?|(?: list)$")

        val MORE = Regex(" (?:more|extra|más|mas)\\b")
        val ANOTHER = Regex("\\b(?:another|other)\\b")
        val OTRO = Regex("\\botr[oa]\\b")
        val OWNER = Regex("(?<=s)'$|'s$")
        val TO_THE = Regex("^al ")
        val OTHER_DAY = setOf("la", "esta", "este", "this", "last", "past", "next", "every", "each", "cada", "pasado", "pasada", "proximo", "proxima")
        val LINKS = setOf("in", "on", "at", "for", "from", "of", "the", "en", "a", "de", "del", "desde", "para", "el", "la")
        val TO_DAY = Regex("^a (?=ma[ñn]ana|pasado ma[ñn]ana|hoy|la semana|el )")
        val CLOCK_TIME = Regex("\\d:\\d")
        val DIRECTION = Regex("(?:^(?:by|to|for|back|forward|otr[oa]|en) )|(?: (?:later|earlier|sooner|before|after|back|forward|más tarde|mas tarde|más temprano|más pronto|antes|después|despues|más|mas))")
        val POSSESSIVE = Regex("\\b(today|tonight|tomorrow|[a-z]+day)'s\\b")

        /** Folded text with a space at both ends, so that finding a padded phrase in it is a whole-word match. */
        fun padded(text: String): String = " ${Fold.key(text)} "

        /** Comma-separated phrases, each with a space at both ends. */
        fun phrases(text: String): List<String> = text.split(',').map { " ${it.trim()} " }

        /** Longest phrases first, so "zona wifi" beats "wifi" and "all the way up" beats "up". */
        fun <T> table(vararg groups: Pair<T, String>): List<Pair<String, T>> =
            groups.flatMap { (value, text) -> phrases(text).map { it to value } }.sortedByDescending { it.first.count { c -> c == ' ' } }

        /** Spanish verbs with what they carry behind: "borra" is also "bórrala" and "bórramelo". */
        fun forms(verbs: String): String =
            verbs.split(',').map { it.trim() }.flatMap { verb -> listOf("", "la", "lo", "las", "los", "le", "me", "mela", "melo").map { verb + it } }.joinToString()

        fun <T> lookup(padded: String, table: List<Pair<String, T>>): T? = table.firstOrNull { it.first in padded }?.second

        fun hasPhrase(padded: String, phrases: List<String>): Boolean = phrases.any { it in padded }

        fun removePhrases(text: String, phrases: List<String>): String {
            if (phrases.isEmpty()) return text
            var rest = padded(text)
            for (p in phrases) rest = rest.replace(p, " ")
            return rest.trim()
        }

        val EDIT = phrases("edit, change, modify, adjust, edita, editar, cambia, cambiar, modifica, modificar, ajusta")
        val EARLIER = phrases("earlier, sooner, forward, bring, before, antes, mas temprano, mas pronto, adelanta, adelantar, adelantame, adelantala, adelantalo")
        val LESS_TIME = phrases("subtract, shorten, shorter, reduce, less, quitale, restale, resta, restar, acorta, recorta, menos")
        val MORE_TIME = phrases("longer, lengthen, extend, increase, bump, knock, on, onto, sube, subele, sumale, anadele, ponle, dale, alarga, amplia")
        val TAKE_OFF = Regex(" (?:take|knock|shave|cut) .*\\boff ")
        val CALLING = Regex(
            " (?:(?:call|video|phone|telephone|ring|dial|redial|buzz|speak|talk|contact|connect|reach)\\w*|bell|line|through|number|" +
                "(?:llam|rellam|videollam|marca|marque|telef|habl|comunic|contact|conect|devuelv|devolv)\\w*|toque|timbrazo|ponme con|pasame con|numero) ",
        )
        val REMOVING = phrases(
            "delete, remove, cancel, clear, erase, drop, scrap, scratch, rid, dismiss, forget, never mind, dont, do not, no longer, off, stop, strike, wipe, empty, undo, " +
                forms("borra, elimina, quita, cancela, anula, suprime, descarta, tacha, saca, vacia, olvida, limpia, desactiva") +
                ", borrar, eliminar, quitar, cancelar, anular, tachar, sacar, olvidar, olvidate, deja de, no me, no hace, no necesito, fuera, deshaz",
        )
        val WAKE = phrases("wake, despiertame, despertarme, despertador")
        val SPEAKER = phrases("speaker, speakerphone, loudspeaker, altavoz, manos libres")
        val REDIAL = phrases("redial, call again, call them again, call it again, call that number again, last number, vuelve a llamar, volver a llamar, vuelve a marcar, rellamar, rellama, remarca, ultimo numero, llama otra vez, llama de nuevo")
        val MISSED = phrases("missed, perdidas, perdida, perdido")
        val NEXT = phrases("next, proxima, proximo, siguiente")
        val ALL_DAY = phrases("all day, allday, todo el dia")
        val MAX_WORDS = phrases("max, maximum, full, maximo, tope, al maximo, a tope")
        val MIN_WORDS = phrases("min, minimum, lowest, minimo, al minimo")
        val ALL = phrases("all, every, both, todas, todos, ambas, ambos")
        val PLURALS = phrases("alarms, timers, reminders, alarmas, despertadores, temporizadores, recordatorios")
        val DONE = phrases("done, complete, completed, finished, tick, tick off, check off, cross off, hecho, hecha, completa, completado, completada, terminado, terminada, tacha, ya he")
        val UNTIL = phrases("until, till, hasta")
        val COUNTDOWN = phrases("how many days, how long, how many weeks, days until, days till, days left, days to, cuantos dias, cuanto falta, cuanto queda, cuantas semanas")
        val SIDES = phrases("sided, side, sides, caras, lados")
        val HALF = phrases("half, half way, halfway, mitad, a la mitad")
        val OUT_OF = Regex(" (?:out of|of|sobre|de) ")
        const val LOWEST = 10
        val PERCENT_NOISE = setOf("percent", "per", "cent", "por", "ciento", "porciento", "to", "at", "the", "al", "a", "el", "en", "level", "nivel")
        val HALF_WORDS = setOf("half", "mitad", "la mitad", "medio")
        val ONE_WORDS = setOf("a", "an", "one", "un", "una", "uno")

        val NUMBER_LABELS = table(
            NumberLabel.MOBILE to "mobile, cell, cellphone, cell phone, movil, celular",
            NumberLabel.HOME to "home, landline, casa, fijo, telefono de casa, numero de casa",
            NumberLabel.WORK to "work, office, trabajo, oficina",
        )
        val CALLING_APPS = table(
            MessagingApp.WHATSAPP to "whatsapp, whats app, wasap, wasa, guasap",
            MessagingApp.TELEGRAM to "telegram",
            MessagingApp.SIGNAL to "signal",
        )
        val MESSAGING_APPS = CALLING_APPS + table(MessagingApp.SMS to "sms")
        val INBOXES = MESSAGING_APPS + table(MessagingApp.EMAIL to "email, emails, e mail, mail, mails, inbox, correo, correos, bandeja de entrada")
        val CALL_ACTIONS = table(
            CallAction.HANG_UP to "hang up, end, finish, disconnect, terminate, cut, stop, drop, put the phone down, " + forms("cuelga, termina, finaliza, corta, acaba") + ", colgar, cortar, acabar, pon fin",
            CallAction.REJECT to "reject, decline, refuse, ignore, dont answer, do not answer, dont pick up, voicemail, " + forms("rechaza, ignora, deniega") + ", rechazar, no contestes, " +
                "no lo cojas, no la cojas, no le cojas, no cojas, no quiero coger, no puedo coger, no quiero contestar, no puedo contestar, no quiero hablar, no puedo hablar, " +
                "no respondas, no atiendas, buzon, contestador",
            CallAction.ANSWER to "answer, pick up, accept, take, get, " + forms("contesta, coge, descuelga, responde, acepta, atiende") + ", contestar, coger, descolgar, aceptar, atender",
        )
        val ALARM_ACTIONS = table(
            AlarmAction.SNOOZE to "snooze, more minutes, let me sleep, sleep in, pospon, posponer, posponla, aplaza, aplazala, minutos mas, dejame dormir, minutitos mas",
            AlarmAction.MOVE to "move, change, reschedule, push, shift, bring forward, delay, postpone, modify, adjust, edit, " + forms("mueve, cambia, pasa, retrasa, adelanta, atrasa, modifica, ajusta, edita") + ", mover, cambiar, retrasar, adelantar, atrasar, modificar",
            AlarmAction.STOP to "stop, silence, shut off, shut, para, parar, deten, detener, silencia, calla",
            AlarmAction.OFF to "off, turn off, switch off, disable, deactivate, dont need, do not need, no longer need, " + forms("apaga, desactiva, desconecta") + ", apagar, desactivar, no necesito",
            AlarmAction.DELETE to "delete, remove, cancel, clear, get rid of, erase, kill, scrap, fuera, " + forms("borra, elimina, quita, cancela, anula") + ", borrar, eliminar, quitar, cancelar, anular",
            AlarmAction.ON to "on, turn on, switch on, enable, activate, reactivate, " + forms("activa, enciende, reactiva") + ", activar, encender, reactivar",
        )
        val TIMER_ACTIONS = table(
            TimerAction.PAUSE to "pause, hold, freeze, pausa, pausar, congela, interrumpe",
            TimerAction.RESUME to "resume, continue, unpause, restart, carry on, reanuda, reanudar, continua, continuar, sigue, reactiva, en marcha",
            TimerAction.ADD to "add, more, extend, give, put, anade, anadir, suma, sumale, agrega, alarga, amplia, dale, mas",
            TimerAction.SET to "change, reset, set, make, cambia, cambiar, ajusta, deja",
            TimerAction.CANCEL to "cancel, stop, delete, remove, end, clear, kill, off, turn off, dismiss, get rid of, scrap, dont need, do not need, no longer need, " +
                forms("cancela, para, deten, borra, elimina, quita, apaga, anula, termina, desactiva") +
                ", cancelar, parar, detener, borrar, eliminar, quitar, apagar, desactivar, no necesito, fuera",
        )
        val EVENT_ACTIONS = table(
            EventAction.MOVE to "move, reschedule, change, push, push back, postpone, delay, switch, shift, bring forward, " +
                forms("mueve, cambia, pasa, aplaza, retrasa, adelanta, atrasa, reprograma") + ", mover, cambiar, pasar, aplazar, retrasar, adelantar, reprogramar",
            EventAction.DELETE to "cancel, cancelled, canceled, delete, remove, clear, call off, scrap, get rid of, drop, unschedule, take, off, " +
                forms("cancela, borra, elimina, quita, anula, saca, vacia, desconvoca, suspende") + ", cancelar, borrar, eliminar, quitar, anular, sacar, suspendido, anulado, cancelado",
        )
        val CONTACT_FIELDS = table(
            ContactField.EMAIL to "email, email address, e mail, mail, correo, correo electronico",
            ContactField.ADDRESS to "address, live, lives, direccion, vive, senas",
            ContactField.BIRTHDAY to "birthday, birth date, date of birth, cumpleanos, cumple, fecha de nacimiento",
            ContactField.PHONE to "number, numbers, phone, telephone, mobile, cell, numero, telefono, movil, fijo",
        )
        val TRIGGERS = table(
            ReminderTrigger.LEAVE_CAR to "leave the car, leave my car, leaving the car, getting out of the car, bajar del coche, salir del coche, bajarme del coche, out of the car, out of my car, off the car, baje del coche, bajo del coche, salga del coche, deje el coche",
            ReminderTrigger.ENTER_CAR to "car, the car, coche, el coche",
            ReminderTrigger.LEAVE_HOME to "leave home, leave the house, leave my house, leave my place, leaving home, leaving the house, leaving my house, salir de casa, salga de casa, salgo de casa, vaya de casa, voy de casa",
            ReminderTrigger.ARRIVE_HOME to "home, the house, my place, casa, a casa",
            ReminderTrigger.LEAVE_WORK to "leave work, leave the office, leave my office, leaving work, leaving the office, finish work, finishing work, off work, out of work, salir del trabajo, salir de trabajar, salir de la oficina, salga del trabajo, salgo del trabajo, salga de trabajar, " +
                "salgo de trabajar, salga de la oficina, salgo de la oficina, vaya del trabajo",
            ReminderTrigger.ARRIVE_WORK to "work, the office, trabajo, trabajar, oficina",
        )
        val WEATHER_ASPECTS = table(
            WeatherAspect.RAIN to "rain, raining, rainy, snow, snowing, umbrella, llover, llueve, llovera, lloviendo, lluvia, paraguas, nevar, nieva, nevara, nevando, nieve",
            WeatherAspect.TEMPERATURE to "temperature, temperatures, how hot, how cold, how warm, hot, cold, warm, freezing, chilly, degrees, coat, jacket, " +
                "temperatura, temperaturas, frio, calor, grados, abrigo, chaqueta",
            WeatherAspect.WIND to "wind, windy, viento, ventoso",
            WeatherAspect.SUN to "sunrise, sunset, sun rise, sun set, sun come up, sun go down, sun up, sun down, get dark, get light, amanece, amanecer, amanecera, " +
                "anochece, anochecer, atardecer, puesta de sol, sale el sol, se pone el sol, saldra el sol, pondra el sol, se hace de noche, se hace de dia",
        )
        val FACT_ASPECTS = table(
            FactAspect.LIVE to "score, scores, result, results, match, game, won, win, winning, playing, play, plays, lose, lost, how did do, how did the do, standings, stock, stocks, stock price, share price, " +
                "shares, stock market, news, headlines, resultado, resultados, partido, partidos, gano, ganado, ganando, juega, jugo, ha quedado, han quedado, quedo, quedaron, perdio, perdido, marcador, clasificacion, " +
                "bolsa, acciones, cotiza, cotizacion, cotizan, noticias, titulares",
            FactAspect.CAPITAL to "capital",
            FactAspect.POPULATION to "population, how many people, inhabitants, poblacion, habitantes, cuanta gente",
            FactAspect.AREA to "area, how big, how large, surface, size, superficie, extension, como de grande, que tamano, tamano",
            FactAspect.HEIGHT to "how tall, how high, height, tall, altura, cuanto mide, mide, como de alto, como de alta, que altura",
            FactAspect.AGE to "how old, age, cuantos anos tiene, que edad, edad",
            FactAspect.BORN to "born, birth, birthday, nacio, nacido, nacida, nacimiento",
            FactAspect.DIED to "die, died, death, dead, murio, muerte, fallecio, muerto",
            FactAspect.FOUNDED to "founded, built, established, opened, fundo, fundado, fundada, fundacion, construyo, construido, construida, inauguro",
            FactAspect.AUTHOR to "wrote, written, author, writer, escribio, escrito, escrita, autor, autora",
            FactAspect.CREATOR to "painted, invented, created, made, composed, designed, creator, inventor, painter, pinto, invento, creo, compuso, diseno, creador, pintor",
            FactAspect.LEADER to "president, prime minister, king, queen, mayor, leader, chancellor, presidente, presidenta, primer ministro, primera ministra, rey, " +
                "reina, alcalde, alcaldesa, canciller",
        )
        val PARKING_ACTIONS = table(
            ParkingAction.SAVE to "remember, save, store, note, parked here, parking here, recuerda, guarda, apunta, anota, memoriza, aparcado aqui, aparco aqui, aqui",
            ParkingAction.FIND to "where, find, take me, donde, encuentra, busca, llevame",
        )
        val RANDOM_KINDS = table(
            RandomKind.COIN to "coin, heads or tails, heads, tails, moneda, cara o cruz",
            RandomKind.DICE to "die, dice, dado, dados",
            RandomKind.NUMBER to "number, numero",
        )
        val CARDO_PAGES = table(
            CardoPage.LANGUAGE to "language, english, spanish, idioma, idiomas, ingles, espanol, lengua",
            CardoPage.OWNER_VOICE to "my voice, my voice print, voice print, mi voz, huella de voz, huella vocal",
            CardoPage.WAKE_PHRASE to "wake word, wake phrase, wake words, activation phrase, palabra de activacion, frase de activacion, palabra magica",
            CardoPage.MODE to "online, offline, internet, the web, conexion, en linea, sin conexion, modo",
        )
        val CAMERA_MODES = table(
            CameraMode.SELFIE to "selfie, selfies, front, frontal, delantera",
            CameraMode.VIDEO to "video, videos, record, recording, film, grabar, graba, grabame, grabacion",
            CameraMode.PHOTO to "photo, picture, pic, foto, fotografia, fotos",
        )
        val TOGGLES = table(
            Toggle.OFF to "off, disable, deactivate, stop, end, kill, disconnect, disconnect from, apaga, apagar, apagada, apagado, " +
                "desactiva, desactivar, desactivado, desactivada, quita, quitar, desconecta, desconectar, desconectate",
            Toggle.ON to "on, enable, activate, start, connect, connect to, enciende, encender, encendida, encendido, prende, prender, " +
                "activa, activar, activado, activada, pon, ponme, conecta, conectar, conectate, conectame",
        )
        val VOLUME_STREAMS = table(
            VolumeStream.RING to "ring, ringer, ringtone, timbre, tono, tono de llamada",
            VolumeStream.ALARM to "alarm, alarms, alarma, alarmas",
            VolumeStream.CALL to "call, calls, in call, incall, llamada, llamadas",
            VolumeStream.MEDIA to "media, music, multimedia, musica",
        )
        val VOLUME_ACTIONS = table(
            VolumeAction.UNMUTE to "unmute, unsilence, quita el silencio, activa el sonido, reactiva el sonido, devuelve el sonido, con sonido",
            VolumeAction.MUTE to "mute, silence, silencia, silenciar, mutea, quita, quitale, quita el sonido, sin sonido",
            VolumeAction.MAX to "max, maximum, max out, full, all the way up, maximo, al maximo, a tope, tope",
            VolumeAction.UP to "up, louder, raise, increase, boost, higher, sube, subir, subele, subelo, subeme, aumenta, aumentar, " +
                "mas alto, mas fuerte, mas volumen, arriba, too quiet, too low, cant hear, cannot hear, muy bajo, demasiado bajo, no oigo, no se oye, no lo oigo",
            VolumeAction.DOWN to "down, lower, quieter, softer, decrease, reduce, baja, bajar, bajale, bajalo, bajame, disminuye, " +
                "disminuir, reducir, mas bajo, mas flojo, menos volumen, menos, abajo, too loud, muy alto, demasiado alto, muy fuerte, demasiado fuerte",
        )
        val LEVEL_ACTIONS = table(
            LevelAction.MAX to "max, maximum, max out, maximize, full, brightest, all the way up, maximo, al maximo, a tope, tope",
            LevelAction.MIN to "min, minimum, minimize, lowest, dimmest, all the way down, minimo, al minimo",
            LevelAction.DOWN to "down, darker, dimmer, dim, lower, decrease, reduce, baja, bajar, bajame, disminuye, disminuir, reducir, " +
                "menos, mas oscura, mas oscuro, abajo, less, darken, too bright, oscurece, oscurecer, brilla mucho, brilla demasiado, deslumbra, muy brillante, demasiado brillante, muy clara, demasiado clara",
            LevelAction.UP to "up, brighter, brighten, lighter, increase, raise, boost, higher, sube, subir, subeme, aumenta, aumentar, " +
                "mas, mas clara, mas claro, mas brillante, arriba, more, too dark, too dim, aclara, aclarar, muy oscura, muy oscuro, demasiado oscura, demasiado oscuro",
        )
        val RINGER_MODES = table(
            RingerMode.NORMAL to "normal, sound, ring, loud, unmute, unsilence, sonido, timbre, quita el silencio",
            RingerMode.SILENT to "silent, silence, mute, muted, silencio, silencioso, silenciosa, silencia, silenciar, silenciado, sin sonido",
            RingerMode.VIBRATE to "vibrate, vibration, vibracion, vibrar, vibra, vibre, vibrador",
        )
        val SETTINGS = table(
            SettingPanel.HOTSPOT to "hotspot, tethering, zona wifi, zona wi fi, punto de acceso, compartir internet, compartir datos, anclaje de red",
            SettingPanel.AIRPLANE to "airplane, aeroplane, flight mode, modo avion, avion",
            SettingPanel.MOBILE_DATA to "mobile data, cellular data, data, datos moviles, datos",
            SettingPanel.DARK_MODE to "dark mode, dark theme, night mode, modo oscuro, tema oscuro, modo noche",
            SettingPanel.BATTERY_SAVER to "battery saver, power saving, power saver, low power, battery saving, ahorro de bateria, " +
                "ahorro de energia, modo ahorro, ahorro",
            SettingPanel.LOCATION to "location, gps, ubicacion, localizacion",
            SettingPanel.NFC to "nfc",
            SettingPanel.WIFI to "wifi, wi fi, wireless",
            SettingPanel.BLUETOOTH to "bluetooth",
        )
        val PLAY_AGAIN = table(
            MediaAction.REPEAT_OR_SHUFFLE to "on repeat, repeat mode, loop, shuffle, bucle, modo repeticion, aleatorio, aleatoria",
            MediaAction.RESTART to "it again, song again, song over, track over, track again, this again, that again, start over, over again, restart, replay, repeat, from the start, from the beginning, from the top, " +
                "ponla otra vez, ponlo otra vez, cancion otra vez, tema otra vez, repite, repetir, repitela, repitelo, desde el principio, vuelve a poner, vuelve a ponerla, vuelve a ponerlo, " +
                "ponla de nuevo, ponlo de nuevo, vuelve a empezar",
        )
        val MEDIA_ACTIONS = table(
            MediaAction.FORWARD to "fast forward, forward, skip ahead, skip forward, jump ahead, jump forward, go forward, adelanta, adelantar, avanza, avanzar",
            MediaAction.BACK to "rewind, skip back, jump back, rebobina, rebobinar, retrocede, retroceder",
            MediaAction.RESUME to "resume, continue, unpause, keep playing, reanuda, reanudar, continua, continuar, sigue",
            MediaAction.PAUSE to "pause, pausa, pausar",
            MediaAction.STOP to "stop, para, parar, deten, detener, detente, quita",
            MediaAction.NEXT to "next, skip, siguiente, salta, saltar, pasa, pasar, cambia, adelante",
            MediaAction.PREVIOUS to "previous, back, go back, last, anterior, atras, vuelve, vuelve atras",
            MediaAction.PLAY to "play, reproduce, reproducir, pon, toca",
        )
        val TRAVEL_MODES = table(
            TravelMode.WALKING to "walk, walking, foot, on foot, andando, caminando, caminar, a pie, pie",
            TravelMode.TRANSIT to "transit, public transport, public transportation, bus, train, subway, metro, tram, " +
                "transporte publico, transporte, autobus, tren, tranvia",
            TravelMode.CYCLING to "bike, bicycle, cycling, cycle, biking, bici, bicicleta",
            TravelMode.DRIVING to "car, drive, driving, coche, carro, auto, conduciendo",
        )
    }
}

/** The currency of the phone's region, or null when its locale has no region. */
private fun phoneCurrency(): String? = try {
    Currency.getInstance(Locale.getDefault())?.currencyCode
} catch (_: IllegalArgumentException) {
    null
}
