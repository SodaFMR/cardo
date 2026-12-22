package io.github.sodafmr.cardo.actions

import android.content.Intent
import android.content.IntentFilter
import android.provider.MediaStore
import android.provider.Settings
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.Calculate
import io.github.sodafmr.cardo.brain.schema.CameraMode
import io.github.sodafmr.cardo.brain.schema.CardoPage
import io.github.sodafmr.cardo.brain.schema.ConvertUnits
import io.github.sodafmr.cardo.brain.schema.Directions
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.MapsSearch
import io.github.sodafmr.cardo.brain.schema.OpenApp
import io.github.sodafmr.cardo.brain.schema.OpenCamera
import io.github.sodafmr.cardo.brain.schema.OpenCardoSettings
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.schema.PickRandom
import io.github.sodafmr.cardo.brain.schema.RandomKind
import io.github.sodafmr.cardo.brain.schema.TellDate
import io.github.sodafmr.cardo.brain.schema.TellTime
import io.github.sodafmr.cardo.brain.schema.Translate
import io.github.sodafmr.cardo.brain.schema.TravelMode
import io.github.sodafmr.cardo.brain.schema.WebSearch
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf

class AppsAndHandOffsTest : ActionsTest() {
    // ---- apps ------------------------------------------------------------------------------------------------------

    @Test
    fun `opens an app by name`() {
        install("com.drive", "Drive")
        install("com.drive.work", "Drive Work")
        assertEquals(Outcome.AppOpened("Drive"), done<Outcome.AppOpened>(OpenApp("drive")))
        assertEquals("com.drive", started.single().component?.packageName)
        assertEquals(ActionResult.Failed(FailReason.NOT_FOUND_APP, "Fortnite"), run(OpenApp("Fortnite")))
    }

    @Test
    fun `asks between apps called the same`() {
        install("com.bank.one", "Mi Banco")
        install("com.bank.two", "Mi Banco")
        val question = run(OpenApp("mi banco")) as ActionResult.NeedsChoice
        assertEquals("app_name" to setOf("com.bank.one", "com.bank.two"), question.slot to question.options.map { it.id }.toSet())
        done<Outcome.AppOpened>(OpenApp("mi banco"), chosen = question.options.single { it.id == "com.bank.two" })
        assertEquals("com.bank.two", started.single().component?.packageName)
    }

    @Test
    fun `the name of an app is read once for each version of it`() {
        install("com.notes", "Jotter")
        runBlocking { actions.warmUp() }
        shadowOf(context.packageManager).getInternalMutablePackageInfo("com.notes").activities!!.single().nonLocalizedLabel = "Scribbler"
        done<Outcome.AppOpened>(OpenApp("Jotter"))
        install("com.notes", "Scribbler")
        done<Outcome.AppOpened>(OpenApp("Scribbler"))
    }

    @Test
    fun `opens the settings and the calendar by what they are`() {
        install("com.android.settings", "Android settings screen", accepts(Settings.ACTION_SETTINGS))
        assertEquals("Android settings screen", done<Outcome.AppOpened>(OpenApp("los ajustes")).label)
        assertEquals(Settings.ACTION_SETTINGS, started.single().action)
    }

    @Test
    fun `the camera of a locked phone does not open the gallery`() {
        assertEquals(ActionResult.Failed(FailReason.NO_HANDLER_APP, "camera"), run(OpenCamera(CameraMode.PHOTO)))
        install("com.camera", "Camera", accepts(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), accepts(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE), accepts(MediaStore.INTENT_ACTION_VIDEO_CAMERA))
        done<Outcome.Screen>(OpenCamera(CameraMode.VIDEO))
        locked = true
        done<Outcome.Screen>(OpenCamera(CameraMode.PHOTO))
        assertEquals(listOf(MediaStore.INTENT_ACTION_VIDEO_CAMERA, MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE), started.map { it.action })
    }

    @Test
    fun `Cardo's own screens never go to the other Cardo`() {
        done<Outcome.Screen>(OpenCardoSettings(CardoPage.MODE))
        assertEquals(listOf(AppScreens.SHOW_SETTINGS, context.packageName, "MODE"), started.single().let { listOf(it.action, it.component?.packageName, it.getStringExtra(AppScreens.EXTRA_PAGE)) })
    }

    // ---- web, translation and maps ---------------------------------------------------------------------------------

    private fun browser() = install("com.browser", "Browser", accepts(Intent.ACTION_VIEW, scheme = "https", category = Intent.CATEGORY_BROWSABLE))

    @Test
    fun `searches in the browser with the chosen engine`() {
        assertEquals(ActionResult.Failed(FailReason.NO_HANDLER_APP, "browser"), run(WebSearch("x")))
        browser()
        assertEquals(Outcome.HandedOff("Browser", "tacos & más"), done<Outcome.HandedOff>(WebSearch("tacos & más")))
        settings.searchEngine = SearchEngine.STARTPAGE
        done<Outcome.HandedOff>(WebSearch("a b"))
        assertEquals(listOf("https://duckduckgo.com/?q=tacos%20%26%20m%C3%A1s", "https://www.startpage.com/do/search?query=a%20b"), started.map { it.dataString })
    }

    @Test
    fun `with several browsers and none chosen, Android asks`() {
        browser()
        install("com.other", "Other", accepts(Intent.ACTION_VIEW, scheme = "https", category = Intent.CATEGORY_BROWSABLE))
        shadowOf(context.packageManager).setShouldShowActivityChooser(true)
        assertEquals("the app you choose", done<Outcome.HandedOff>(WebSearch("x")).appLabel)
        assertNull("it goes to nobody in particular", started.single().`package`)
        lang = Lang.ES
        assertEquals("la aplicación que elijas", done<Outcome.HandedOff>(WebSearch("x")).appLabel)
    }

    @Test
    fun `an app cannot write its label over the sentence`() {
        install("com.long", "\u202EWhats App\n" + "x".repeat(700))
        assertEquals("Whats App " + "x".repeat(50), context.appLabel("com.long"))
    }

    @Test
    fun `translates in an app that can, or says that it cannot yet`() {
        assertFails(FailReason.NOT_SUPPORTED, Translate("good morning", "German"))
        install("com.translate", "Translator", IntentFilter(Intent.ACTION_TRANSLATE).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        assertEquals("Translator", done<Outcome.HandedOff>(Translate("good morning", "German")).appLabel)
        assertEquals("good morning", started.single().getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `gives the maps app the words and never a position`() {
        assertEquals(ActionResult.Failed(FailReason.NO_HANDLER_APP, "maps"), run(MapsSearch("pharmacy")))
        install("com.osm", "Other Maps", accepts(Intent.ACTION_VIEW, scheme = "geo"))
        assertEquals(Outcome.HandedOff("Other Maps", "pharmacy"), done<Outcome.HandedOff>(MapsSearch("pharmacy")))
        // It does not know how to start a route from outside, so it shows the place.
        done<Outcome.HandedOff>(Directions("Cádiz", TravelMode.WALKING))
        assertEquals(listOf("geo:0,0?q=pharmacy", "geo:0,0?q=C%C3%A1diz"), started.map { it.dataString })
    }

    @Test
    fun `home and work are the addresses the user gave`() {
        install(GOOGLE_MAPS, "Maps", accepts(Intent.ACTION_VIEW, scheme = "geo"), accepts(Intent.ACTION_VIEW, scheme = "google.navigation"), accepts(Intent.ACTION_VIEW, scheme = "https"))
        browser()
        settings.workAddress = "Calle Real 1"
        assertEquals("the answer does not say the address", "mi casa", done<Outcome.HandedOff>(Directions("mi casa", TravelMode.DRIVING)).query)
        done<Outcome.HandedOff>(Directions("work", TravelMode.CYCLING))
        done<Outcome.HandedOff>(Directions("Sevilla", TravelMode.TRANSIT))
        assertEquals(
            listOf("google.navigation:q=Calle%20Luna%205%2C%20C%C3%A1diz&mode=d", "google.navigation:q=Calle%20Real%201&mode=b", "https://www.google.com/maps/dir/?api=1&travelmode=transit&destination=Sevilla"),
            started.map { it.dataString },
        )
        assertEquals(setOf(GOOGLE_MAPS), started.map { it.`package` }.toSet())
    }

    // ---- what the phone knows by itself ----------------------------------------------------------------------------

    @Test
    fun `tells the time here and there`() {
        assertEquals(LocalTime.of(10, 0) to null, done<Outcome.TimeIs>(TellTime(null)).let { it.time.toLocalTime() to it.place })
        assertEquals(LocalTime.of(18, 0) to "Tokyo", done<Outcome.TimeIs>(TellTime("Tokyo")).let { it.time.toLocalTime() to it.place })
        assertFails(FailReason.NOT_FOUND, TellTime("Narnia"))
    }

    @Test
    fun `counts days`() {
        assertEquals(3L, done<Outcome.DaysUntil>(TellDate(LocalDate.of(2026, 12, 25), countdown = true)).days)
        assertEquals(-1L, done<Outcome.DaysUntil>(TellDate(LocalDate.of(2026, 12, 21), countdown = true)).days)
        assertEquals(LocalDate.of(2026, 12, 22), done<Outcome.DateIs>(TellDate(null)).date)
    }

    @Test
    fun `calculates and converts in both languages`() {
        assertEquals(37.5, done<Outcome.Computed>(Calculate("15% of 250")).result, 1e-9)
        assertFails(FailReason.INVALID_VALUE, Calculate("one divided by zero"))
        assertEquals(3.106855961, done<Outcome.Converted>(ConvertUnits(5.0, "kilometers", "miles")).result, 1e-6)
        lang = Lang.ES
        assertEquals("pound" to "kilogram", done<Outcome.Converted>(ConvertUnits(3.0, "libras", "kilos")).let { it.from to it.to })
        assertFails(FailReason.INVALID_VALUE, ConvertUnits(3.0, "kilos", "metros"))
        assertEquals(emptyList<Any>(), net.asked)
    }

    @Test
    fun `chance stays inside its limits and reaches both ends`() {
        fun thrown(kind: RandomKind, max: Int? = null) = (1..300).map { done<Outcome.RandomPicked>(PickRandom(kind, max)).value }.toSet()
        assertEquals(setOf(1, 2), thrown(RandomKind.COIN))
        assertEquals((1..6).toSet(), thrown(RandomKind.DICE))
        assertEquals((1..3).toSet(), thrown(RandomKind.NUMBER, 3))
        assertTrue(thrown(RandomKind.NUMBER).all { it in 1..100 })
        assertFails(FailReason.INVALID_VALUE, PickRandom(RandomKind.NUMBER, 0))
    }

    private companion object {
        const val GOOGLE_MAPS = "com.google.android.apps.maps"
    }
}
