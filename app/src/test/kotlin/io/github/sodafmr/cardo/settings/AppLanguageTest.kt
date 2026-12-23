package io.github.sodafmr.cardo.settings

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.actions.clock.ClockCore
import io.github.sodafmr.cardo.brain.Lang
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class AppLanguageTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val locales: LocaleManager get() = context.getSystemService(LocaleManager::class.java)

    @Test
    fun spanishOfAnyRegionIsSpanishAndEverythingElseEnglish() {
        assertEquals(Lang.ES, AppLanguage.of(Locale.forLanguageTag("es-ES")))
        assertEquals(Lang.ES, AppLanguage.of(Locale.forLanguageTag("es-MX")))
        assertEquals(Lang.EN, AppLanguage.of(Locale.UK))
        assertEquals(Lang.EN, AppLanguage.of(Locale.GERMANY))
        assertEquals("en", AppLanguage.tag(Lang.EN))
        assertEquals("es", AppLanguage.tag(Lang.ES))
    }

    @Config(qualifiers = "en-rUS")
    @Test
    fun theOtherLanguageBecomesTheLanguageOfTheAppAndOfWhatRingsLater() {
        assertNull(AppLanguage.pickedInSystem(context))
        AppLanguage.apply(context, Lang.ES)
        assertEquals("es-US", locales.applicationLocales.toLanguageTags())
        assertEquals(Lang.ES, AppLanguage.pickedInSystem(context))
        assertEquals(Lang.ES, ClockCore.get(context).language)
        AppLanguage.apply(context, Lang.EN)
        assertEquals(Lang.EN, ClockCore.get(context).language)
    }

    @Config(qualifiers = "es-rMX")
    @Test
    fun aPhoneAlreadyInThatLanguageKeepsItsOwnRegion() {
        locales.applicationLocales = LocaleList.forLanguageTags("en")
        AppLanguage.apply(context, Lang.ES)
        assertTrue(locales.applicationLocales.isEmpty)
        assertNull(AppLanguage.pickedInSystem(context))
    }
}
