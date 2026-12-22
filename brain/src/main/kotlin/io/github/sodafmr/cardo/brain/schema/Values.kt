package io.github.sodafmr.cardo.brain.schema

import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToInt

// All time types are java.time; "now" always comes from an injected java.time.Clock.

enum class NumberLabel { MOBILE, HOME, WORK, OTHER }

/** REDIAL = last outgoing, CALL_BACK = last incoming or missed. */
enum class CallLastKind { REDIAL, CALL_BACK }

enum class CallAction { ANSWER, REJECT, HANG_UP }

/** ANY = whatever the user has; EMAIL is only for reading. */
enum class MessagingApp { SMS, WHATSAPP, TELEGRAM, SIGNAL, EMAIL, ANY }

sealed interface Recipient {
    data class Contact(val name: String) : Recipient

    data class Number(val digits: String) : Recipient
}

/** Empty = one-off; all 7 = daily. */
data class Recurrence(val days: Set<DayOfWeek>)

data class DateRange(val start: LocalDate, val endInclusive: LocalDate)

/** STOP silences the ringing alarm; OFF disables a set one and DELETE removes it. */
enum class AlarmAction { ON, OFF, DELETE, MOVE, STOP, SNOOZE }

/** SET replaces the time left; ADD adds to it. */
enum class TimerAction { CANCEL, PAUSE, RESUME, ADD, SET }

enum class EventAction { MOVE, DELETE }

enum class ReminderTrigger { ARRIVE_HOME, LEAVE_HOME, ARRIVE_WORK, LEAVE_WORK, ENTER_CAR, LEAVE_CAR }

enum class ContactField { PHONE, EMAIL, ADDRESS, BIRTHDAY }

enum class Toggle { ON, OFF, TOGGLE }

enum class CameraMode { PHOTO, SELFIE, VIDEO }

enum class VolumeStream { MEDIA, RING, ALARM, CALL }

enum class VolumeAction { UP, DOWN, SET, MUTE, UNMUTE, MAX }

enum class LevelAction { UP, DOWN, SET, MAX, MIN }

enum class DeviceSetting { FLASHLIGHT, VOLUME, RINGER, DND, BRIGHTNESS }

enum class RingerMode { SILENT, VIBRATE, NORMAL }

enum class SettingPanel { WIFI, BLUETOOTH, MOBILE_DATA, AIRPLANE, DARK_MODE, BATTERY_SAVER, LOCATION, NFC, HOTSPOT }

enum class MediaAction { PLAY, PAUSE, RESUME, NEXT, PREVIOUS, STOP, FORWARD, BACK, RESTART, REPEAT_OR_SHUFFLE }

enum class WeatherAspect { GENERAL, RAIN, TEMPERATURE, WIND, SUN }

/** What the weather is told in. */
enum class TemperatureUnit {
    CELSIUS, FAHRENHEIT;

    /** [celsius] in this unit, rounded to a whole degree. */
    fun from(celsius: Int): Int = if (this == FAHRENHEIT) (celsius * 9 / 5.0 + 32).roundToInt() else celsius

    companion object {
        private val FAHRENHEIT_COUNTRIES = setOf("US", "LR", "BS", "BZ", "KY", "PW", "FM", "MH")

        /** The one people use in [country] (ISO 3166): the one Cardo uses until the user picks. */
        fun of(country: String): TemperatureUnit = if (country in FAHRENHEIT_COUNTRIES) FAHRENHEIT else CELSIUS
    }
}

enum class Sky { CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, THUNDER }

/** LIVE = sports, markets, news: always handed off. */
enum class FactAspect { SUMMARY, CAPITAL, POPULATION, AREA, HEIGHT, BORN, DIED, AGE, FOUNDED, AUTHOR, CREATOR, LEADER, LIVE }

enum class TravelMode { DRIVING, WALKING, TRANSIT, CYCLING }

enum class ParkingAction { SAVE, FIND }

enum class RandomKind { COIN, DICE, NUMBER }

/** MODE = what may leave the phone. */
enum class CardoPage { LANGUAGE, OWNER_VOICE, WAKE_PHRASE, MODE }

/** Why an app was opened instead of answering: no connection, online answers switched off, or nothing found. */
enum class HandoffReason { OFFLINE, ONLINE_OFF, NO_ANSWER }

/** What is ringing when the session opens. */
enum class Ringing { ALARM, CALL }
