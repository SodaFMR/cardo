package io.github.sodafmr.cardo.brain.nlu

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.rules.DateTimeParser
import io.github.sodafmr.cardo.brain.rules.DateTimeValue
import io.github.sodafmr.cardo.brain.rules.DurationParser
import io.github.sodafmr.cardo.brain.rules.NumberParser
import io.github.sodafmr.cardo.brain.rules.PhoneNumberParser
import io.github.sodafmr.cardo.brain.rules.TimeContext
import io.github.sodafmr.cardo.brain.schema.BatteryLevel
import io.github.sodafmr.cardo.brain.schema.Brightness
import io.github.sodafmr.cardo.brain.schema.Calculate
import io.github.sodafmr.cardo.brain.schema.CallContact
import io.github.sodafmr.cardo.brain.schema.CallHistory
import io.github.sodafmr.cardo.brain.schema.CallLast
import io.github.sodafmr.cardo.brain.schema.CallLastKind
import io.github.sodafmr.cardo.brain.schema.CallNumber
import io.github.sodafmr.cardo.brain.schema.CameraMode
import io.github.sodafmr.cardo.brain.schema.Cancel
import io.github.sodafmr.cardo.brain.schema.CancelReminder
import io.github.sodafmr.cardo.brain.schema.Command
import io.github.sodafmr.cardo.brain.schema.ComposeEmail
import io.github.sodafmr.cardo.brain.schema.ControlMedia
import io.github.sodafmr.cardo.brain.schema.ConvertUnits
import io.github.sodafmr.cardo.brain.schema.CreateEvent
import io.github.sodafmr.cardo.brain.schema.CreateNote
import io.github.sodafmr.cardo.brain.schema.CreateReminder
import io.github.sodafmr.cardo.brain.schema.DateRange
import io.github.sodafmr.cardo.brain.schema.Directions
import io.github.sodafmr.cardo.brain.schema.DoNotDisturb
import io.github.sodafmr.cardo.brain.schema.Flashlight
import io.github.sodafmr.cardo.brain.schema.Greeting
import io.github.sodafmr.cardo.brain.schema.Help
import io.github.sodafmr.cardo.brain.schema.Identity
import io.github.sodafmr.cardo.brain.schema.LevelAction
import io.github.sodafmr.cardo.brain.schema.ListReminders
import io.github.sodafmr.cardo.brain.schema.MapsSearch
import io.github.sodafmr.cardo.brain.schema.MediaAction
import io.github.sodafmr.cardo.brain.schema.MessagingApp
import io.github.sodafmr.cardo.brain.schema.NextAlarm
import io.github.sodafmr.cardo.brain.schema.No
import io.github.sodafmr.cardo.brain.schema.NumberLabel
import io.github.sodafmr.cardo.brain.schema.OpenApp
import io.github.sodafmr.cardo.brain.schema.OpenCamera
import io.github.sodafmr.cardo.brain.schema.OpenPanel
import io.github.sodafmr.cardo.brain.schema.OutOfScope
import io.github.sodafmr.cardo.brain.schema.PlayMedia
import io.github.sodafmr.cardo.brain.schema.QueryCalendar
import io.github.sodafmr.cardo.brain.schema.ReadMessages
import io.github.sodafmr.cardo.brain.schema.Recipient
import io.github.sodafmr.cardo.brain.schema.Recurrence
import io.github.sodafmr.cardo.brain.schema.Repeat
import io.github.sodafmr.cardo.brain.schema.ReplyMessage
import io.github.sodafmr.cardo.brain.schema.Ringer
import io.github.sodafmr.cardo.brain.schema.RingerMode
import io.github.sodafmr.cardo.brain.schema.SendMessage
import io.github.sodafmr.cardo.brain.schema.SetAlarm
import io.github.sodafmr.cardo.brain.schema.SetTimer
import io.github.sodafmr.cardo.brain.schema.SettingPanel
import io.github.sodafmr.cardo.brain.schema.ShowAlarms
import io.github.sodafmr.cardo.brain.schema.ShowNotes
import io.github.sodafmr.cardo.brain.schema.ShowTimers
import io.github.sodafmr.cardo.brain.schema.StartStopwatch
import io.github.sodafmr.cardo.brain.schema.StopStopwatch
import io.github.sodafmr.cardo.brain.schema.TellDate
import io.github.sodafmr.cardo.brain.schema.TellTime
import io.github.sodafmr.cardo.brain.schema.Thanks
import io.github.sodafmr.cardo.brain.schema.Toggle
import io.github.sodafmr.cardo.brain.schema.TravelMode
import io.github.sodafmr.cardo.brain.schema.Volume
import io.github.sodafmr.cardo.brain.schema.VolumeAction
import io.github.sodafmr.cardo.brain.schema.VolumeStream
import io.github.sodafmr.cardo.brain.schema.Weather
import io.github.sodafmr.cardo.brain.schema.WebSearch
import io.github.sodafmr.cardo.brain.schema.Yes
import io.github.sodafmr.cardo.brain.text.Fold
import java.time.Clock
import java.time.LocalDateTime

/**
 * Turns an intent id plus tagged slot spans into a typed [Command]. Shared by [KeywordUnderstanding]
 * and the model understanding. Never throws: an unknown intent is null, a slot that does not parse
 * leaves its nullable field null, and a non-nullable field with no sensible default (a ringer without a
 * mode, a panel without a setting, media control, volume or brightness without an action) makes the
 * whole command null.
 *
 * Free-text slots are used as spanned, trimmed. Enum-like values (app, label, stream, toggle,
 * travel mode...) are looked up in their slot first and then in the "context": [normalizedText] with
 * every slot span blanked out, so a word inside a contact name or a message body never counts
 * ("llama a casa pepe" is not the HOME number, "text ana check telegram" is still an SMS). Word lookups
 * are accent-insensitive whole-word phrase matches.
 */
class CommandBuilder(private val clock: Clock) {
    private val dates = DateTimeParser(clock)

    fun build(intent: String, slots: List<SlotSpan>, lang: Lang, normalizedText: String): Command? = try {
        Builder(Slots(slots, normalizedText), lang).build(intent)
    } catch (_: RuntimeException) {
        null // the parsers never throw; this only guards the "never throws" contract
    }

    private inner class Builder(private val s: Slots, private val lang: Lang) {
        fun build(intent: String): Command? = when (intent) {
            "call.contact" -> CallContact(s.text("contact"), s.pick("number_label", NUMBER_LABELS), speaker())
            "call.number" -> CallNumber(phone(), speaker())
            "call.last" -> CallLast(if (s.contextHas(REDIAL)) CallLastKind.REDIAL else CallLastKind.CALL_BACK)
            "call.history" -> CallHistory(s.contextHas(MISSED))
            "message.send" -> SendMessage(recipient(), s.text("message_body"), s.pick("messaging_app", MESSAGING_APPS) ?: MessagingApp.SMS)
            "message.read" -> ReadMessages(s.text("contact"), s.pick("messaging_app", MESSAGING_APPS) ?: MessagingApp.ANY)
            "message.reply" -> ReplyMessage(s.text("message_body"))
            "email.compose" -> ComposeEmail(s.text("contact"), s.text("email_subject"), s.text("message_body"))
            "alarm.set" -> alarm()
            "alarm.show" -> ShowAlarms
            "alarm.next" -> NextAlarm
            "timer.set" -> SetTimer(s.text("duration")?.let { DurationParser.parse(it, lang) }, s.text("label"))
            "timer.show" -> ShowTimers
            "stopwatch.start" -> StartStopwatch
            "stopwatch.stop" -> StopStopwatch
            "reminder.create" -> reminder()
            "reminder.list" -> ListReminders(range())
            "reminder.cancel" -> CancelReminder(s.text("task"))
            "note.create" -> CreateNote(s.text("note_text"))
            "note.show" -> ShowNotes
            "calendar.create" -> event()
            "calendar.query" -> QueryCalendar(range(), s.contextHas(NEXT))
            "app.open" -> OpenApp(s.text("app_name"))
            "camera.open" -> OpenCamera(s.pick("camera_mode", CAMERA_MODES) ?: CameraMode.PHOTO)
            "device.flashlight" -> Flashlight(toggle() ?: Toggle.TOGGLE)
            "device.volume" -> volume()
            "device.ringer" -> s.pick("ringer_mode", RINGER_MODES)?.let { Ringer(it) }
            "device.dnd" -> dnd()
            "device.brightness" -> brightness()
            "device.panel" -> s.pick("setting", SETTINGS)?.let { OpenPanel(it, toggle()) }
            "device.battery" -> BatteryLevel
            "media.control" -> s.pick("media_action", MEDIA_ACTIONS)?.let { ControlMedia(it) }
            "media.play" -> PlayMedia(s.text("media_query"), s.text("app_name"))
            "info.time" -> TellTime(s.text("place"))
            "info.date" -> TellDate(datetime(TimeContext.QUERY)?.date)
            "calc.evaluate" -> Calculate(s.text("expression"))
            "convert.units" -> ConvertUnits(quantity(), s.text("unit_from"), s.text("unit_to"))
            "web.search" -> WebSearch(s.text("search_query"))
            "weather.query" -> Weather(s.text("place"), datetime(TimeContext.QUERY)?.date ?: range()?.start)
            "maps.search" -> MapsSearch(s.text("search_query"))
            "maps.directions" -> Directions(s.text("destination"), s.pick("travel_mode", TRAVEL_MODES) ?: TravelMode.DRIVING)
            "cardo.help" -> Help
            "cardo.cancel" -> Cancel
            "cardo.yes" -> Yes
            "cardo.no" -> No
            "cardo.repeat" -> Repeat
            "chitchat.greeting" -> Greeting
            "chitchat.thanks" -> Thanks
            "chitchat.identity" -> Identity
            "out_of_scope" -> OutOfScope(s.normalized)
            else -> null
        }

        private fun speaker() = s.contextHas(SPEAKER)

        private fun phone(): String? = s.text("phone_number")?.let { PhoneNumberParser.parse(it, lang) }

        /** A parsed phone number wins; otherwise the contact name. */
        private fun recipient(): Recipient? =
            phone()?.let { Recipient.Number(it) } ?: s.text("contact")?.let { Recipient.Contact(it) }

        private fun toggle(): Toggle? = s.pick("on_off", TOGGLES)

        /** Every `datetime` span (in text order) plus any `recurrence` span, read as one phrase. */
        private fun datetime(context: TimeContext, strip: List<String> = emptyList()): DateTimeValue? {
            val whenText = s.joined("datetime")?.let { removePhrases(it, strip) }
            val recurrence = s.joined("recurrence")
            if (whenText.isNullOrBlank() && recurrence == null) return null
            val together = listOfNotNull(whenText?.takeIf { it.isNotBlank() }, recurrence).joinToString(" ")
            dates.parse(together, lang, context)?.let { return it }
            // The two phrases may not combine into one sentence; read them apart and merge the days.
            val main = whenText?.takeIf { it.isNotBlank() }?.let { dates.parse(it, lang, context) }
            val days = recurrence?.let { dates.parse(it, lang, context) }?.repeat?.days.orEmpty()
            if (main == null) return days.takeIf { it.isNotEmpty() }?.let { DateTimeValue(null, null, Recurrence(it), false) }
            if (days.isEmpty()) return main
            return main.copy(date = null, repeat = Recurrence(main.repeat.days + days))
        }

        private fun range(): DateRange? = s.joined("datetime")?.let { dates.parseRange(it, lang) }

        private fun alarm(): SetAlarm {
            val dt = datetime(TimeContext.ALARM)
            return SetAlarm(dt?.time, dt?.date, dt?.repeat ?: ONE_OFF, s.text("label"))
        }

        private fun reminder(): CreateReminder {
            val dt = datetime(TimeContext.REMINDER)
            return CreateReminder(s.text("task"), dt?.let { firstOccurrence(it) }, dt?.repeat ?: ONE_OFF)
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

        private fun event(): CreateEvent {
            val allDay = s.contextHas(ALL_DAY) || s.joined("datetime")?.let { hasPhrase(Fold.key(it), ALL_DAY) } == true
            val dt = datetime(TimeContext.EVENT, strip = if (allDay) ALL_DAY else emptyList())
            val start = when {
                dt == null -> null
                allDay -> dt.date?.atStartOfDay()
                else -> firstOccurrence(dt)
            }
            val duration = s.text("duration")?.let { DurationParser.parse(it, lang) }
            return CreateEvent(s.text("event_title"), start, duration, allDay, s.text("location"))
        }

        private fun dnd(): DoNotDisturb {
            val duration = s.text("duration")?.let { DurationParser.parse(it, lang) }
            val state = toggle() ?: if (duration != null) Toggle.ON else Toggle.TOGGLE
            return DoNotDisturb(state, duration)
        }

        private fun volume(): Volume? {
            val stream = s.pick("volume_stream", VOLUME_STREAMS) ?: VolumeStream.MEDIA
            val level = s.text("level")
            if (level != null && hasPhrase(Fold.key(level), MAX_WORDS)) return Volume(stream, VolumeAction.MAX, null)
            percent(level)?.let { return Volume(stream, VolumeAction.SET, it) }
            val action = s.pick("level", VOLUME_ACTIONS) ?: return null
            return Volume(stream, action, null)
        }

        private fun brightness(): Brightness? {
            val level = s.text("level")
            if (level != null) {
                val folded = Fold.key(level)
                if (hasPhrase(folded, MAX_WORDS)) return Brightness(LevelAction.MAX, null)
                if (hasPhrase(folded, MIN_WORDS)) return Brightness(LevelAction.MIN, null)
            }
            percent(level)?.let { return Brightness(LevelAction.SET, it) }
            val action = s.pick("level", LEVEL_ACTIONS) ?: return null
            return Brightness(action, null)
        }

        /** "50", "50%", "fifty percent", "30 por ciento", "half", "la mitad" -> 0..100, else null. */
        private fun percent(level: String?): Int? {
            if (level == null) return null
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

        /** All texts of [type], trimmed, in text order. */
        fun all(type: String): List<String> = spans.filter { it.type == type }.map { it.text.trim() }.filter { it.isNotEmpty() }

        fun text(type: String): String? = all(type).firstOrNull()

        fun joined(type: String): String? = all(type).ifEmpty { null }?.joinToString(" ")

        val context: String by lazy {
            val chars = normalized.toCharArray()
            for (span in spans) {
                val text = span.text.trim()
                if (text.isEmpty()) continue
                val inRange = span.start in 0..span.end && span.end <= chars.size
                val at = if (inRange && normalized.substring(span.start, span.end).contains(text)) {
                    normalized.indexOf(text, span.start)
                } else {
                    normalized.indexOf(text)
                }
                if (at >= 0) for (i in at until at + text.length) chars[i] = ' '
            }
            Fold.key(String(chars))
        }

        fun contextHas(phrases: List<String>): Boolean = hasPhrase(context, phrases)

        /** The value of the first phrase found in the [type] slot, else in the context. */
        fun <T> pick(type: String, table: List<Pair<String, T>>): T? {
            for (text in all(type)) lookup(Fold.key(text), table)?.let { return it }
            return lookup(context, table)
        }
    }

    private companion object {
        val ONE_OFF = Recurrence(emptySet())

        /** Longest phrases first, so "zona wifi" beats "wifi" and "all the way up" beats "up". */
        fun <T> table(vararg groups: Pair<T, String>): List<Pair<String, T>> =
            groups.flatMap { (value, phrases) -> phrases.split(',').map { it.trim() to value } }
                .sortedByDescending { it.first.count { c -> c == ' ' } }

        fun <T> lookup(folded: String, table: List<Pair<String, T>>): T? =
            table.firstOrNull { (phrase, _) -> hasPhrase(folded, listOf(phrase)) }?.second

        fun hasPhrase(folded: String, phrases: List<String>): Boolean {
            val padded = " $folded "
            return phrases.any { padded.contains(" $it ") }
        }

        fun removePhrases(text: String, phrases: List<String>): String {
            if (phrases.isEmpty()) return text
            var padded = " ${Fold.key(text)} "
            for (p in phrases) padded = padded.replace(" $p ", " ")
            return padded.trim()
        }

        val SPEAKER = listOf("speaker", "speakerphone", "loudspeaker", "altavoz", "manos libres")
        val REDIAL = listOf(
            "redial", "call again", "call them again", "call it again", "call that number again", "last number",
            "vuelve a llamar", "volver a llamar", "rellamar", "rellama", "remarca", "ultimo numero", "llama otra vez", "llama de nuevo",
        )
        val MISSED = listOf("missed", "perdidas", "perdida", "perdido")
        val NEXT = listOf("next", "proxima", "proximo", "siguiente")
        val ALL_DAY = listOf("all day", "allday", "todo el dia")
        val MAX_WORDS = listOf("max", "maximum", "full", "maximo", "tope", "al maximo", "a tope")
        val MIN_WORDS = listOf("min", "minimum", "lowest", "minimo", "al minimo")
        val PERCENT_NOISE = setOf("percent", "per", "cent", "por", "ciento", "porciento", "to", "at", "the", "al", "a", "el", "en", "level", "nivel")
        val HALF_WORDS = setOf("half", "mitad", "la mitad", "medio")
        val ONE_WORDS = setOf("a", "an", "one", "un", "una", "uno")

        val NUMBER_LABELS = table(
            NumberLabel.MOBILE to "mobile, cell, cellphone, cell phone, movil, celular",
            NumberLabel.HOME to "home, landline, casa, fijo, telefono de casa, numero de casa",
            NumberLabel.WORK to "work, office, trabajo, oficina",
        )
        val MESSAGING_APPS = table(
            MessagingApp.WHATSAPP to "whatsapp, whats app, wasap, wasa, guasap",
            MessagingApp.TELEGRAM to "telegram",
            MessagingApp.SIGNAL to "signal",
            MessagingApp.SMS to "sms",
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
                "mas alto, mas fuerte, mas volumen, arriba",
            VolumeAction.DOWN to "down, lower, quieter, softer, decrease, reduce, baja, bajar, bajale, bajalo, bajame, disminuye, " +
                "disminuir, reducir, mas bajo, mas flojo, menos volumen, menos, abajo",
        )
        val LEVEL_ACTIONS = table(
            LevelAction.MAX to "max, maximum, max out, maximize, full, brightest, all the way up, maximo, al maximo, a tope, tope",
            LevelAction.MIN to "min, minimum, minimize, lowest, dimmest, all the way down, minimo, al minimo",
            LevelAction.DOWN to "down, darker, dimmer, dim, lower, decrease, reduce, baja, bajar, bajame, disminuye, disminuir, reducir, " +
                "menos, mas oscura, mas oscuro, abajo",
            LevelAction.UP to "up, brighter, brighten, lighter, increase, raise, boost, higher, sube, subir, subeme, aumenta, aumentar, " +
                "mas, mas clara, mas claro, mas brillante, arriba",
        )
        val RINGER_MODES = table(
            RingerMode.NORMAL to "normal, sound, ring, loud, unmute, unsilence, sonido, timbre, quita el silencio",
            RingerMode.SILENT to "silent, silence, mute, muted, silencio, silencia, silenciar, silenciado, sin sonido",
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
        val MEDIA_ACTIONS = table(
            MediaAction.RESUME to "resume, continue, unpause, keep playing, reanuda, reanudar, continua, continuar, sigue",
            MediaAction.PAUSE to "pause, pausa, pausar",
            MediaAction.STOP to "stop, para, parar, deten, detener, detente, quita",
            MediaAction.NEXT to "next, skip, siguiente, salta, saltar, pasa, pasar, cambia, adelante",
            MediaAction.PREVIOUS to "previous, back, go back, last, anterior, atras",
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
