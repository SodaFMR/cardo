package io.github.sodafmr.cardo.ui.clock

import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.actions.clock.ClockCore
import io.github.sodafmr.cardo.actions.clock.ClockReceiver
import io.github.sodafmr.cardo.actions.clock.Kind
import io.github.sodafmr.cardo.actions.clock.RingingActivity
import io.github.sodafmr.cardo.actions.clock.RingingLook
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.screenshotPath
import io.github.sodafmr.cardo.ui.flower.FlowerFrame
import io.github.sodafmr.cardo.ui.flower.FlowerState
import java.time.Duration
import java.time.Instant
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/** The screen of a timer that is ringing, as the app dresses it: a real timer is set, comes due and is stopped. */
@RunWith(AndroidJUnit4::class)
class RingingScreenshotTest {
    private val app: CardoApp get() = ApplicationProvider.getApplicationContext()
    private val core get() = ClockCore.get(app)

    /** The alarms run on the real clock, so this waits in real time. The clock of the screen does not move meanwhile. */
    private fun until(what: String, done: () -> Boolean) {
        val limit = System.nanoTime() + 10_000_000_000
        while (!done()) {
            check(System.nanoTime() < limit) { what }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    private fun views(view: View): Sequence<View> = sequenceOf(view) + ((view as? ViewGroup)?.children?.flatMap(::views) ?: emptySequence())

    /** What Android sends the clock about the entry [id]. The clock does its work away from the main thread. */
    private fun tell(action: String, id: Long) =
        ClockReceiver().onReceive(app, Intent("io.github.sodafmr.cardo.clock.$action", Uri.fromParts("cardo-clock", "$id", null), app, ClockReceiver::class.java))

    private fun shot(variant: String, name: String, lang: Lang = Lang.EN) {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        val zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        val bloom = RingingLook.bloom
        // The live bloom never rests and needs OpenGL, so the picture holds it at one frame.
        RingingLook.bloom = { RingingBloom(it, FlowerFrame(FlowerState.Speaking, 0.5f, 0.6f)) }
        try {
            SystemClock.setCurrentTimeMillis(Instant.parse("2026-03-14T07:30:00Z").toEpochMilli())
            runBlocking { app.settings.update { it.copy(lang = lang) } }
            until("the language was not read") { app.prefs.value?.lang == lang }
            assertNull(runBlocking { app.actions.clock.startTimer(Duration.ofSeconds(1), name) })
            val id = core.entries.value.last { it.kind == Kind.TIMER }.id
            Thread.sleep(1_100)
            tell("DUE", id)
            until("the timer did not ring") { id in core.ringing.value }

            val screen = Robolectric.buildActivity(RingingActivity::class.java).setup()
            val root = screen.get().findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            until("the name did not show") { views(root).any { (it as? TextView)?.text?.toString() == name } }
            shadowOf(Looper.getMainLooper()).idle()
            root.captureRoboImage(screenshotPath("clock", "Ringing", variant))

            tell("STOP", id)
            until("the timer did not stop") { core.ringing.value.isEmpty() && core.entries.value.none { it.id == id } }
            until("the screen did not close") { screen.get().isFinishing }
            screen.pause().stop().destroy()
        } finally {
            RingingLook.bloom = bloom
            TimeZone.setDefault(zone)
        }
    }

    @Config(qualifiers = Devices.PHONE) @Test fun timerEn() = shot("timer_en", "Pasta")

    @Config(qualifiers = Devices.PHONE_ES) @Test fun timerEs() = shot("timer_es", "Arroz", Lang.ES)

    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200Es() = shot("font200_es", "Arroz con verduras", Lang.ES)

    @Config(qualifiers = Devices.LANDSCAPE) @Test fun landscapeEn() = shot("landscape_en", "Pasta")

    @Config(qualifiers = Devices.LANDSCAPE, fontScale = 2f) @Test fun landscapeFont200En() = shot("landscape_font200_en", "Pasta")

    @Config(qualifiers = Devices.TABLET_ES) @Test fun tabletEs() = shot("tablet_es", "Arroz", Lang.ES)
}
