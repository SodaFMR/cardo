package io.github.sodafmr.cardo.settings

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import io.github.sodafmr.cardo.actions.clock.ClockCore
import io.github.sodafmr.cardo.brain.Lang
import java.util.Locale

/**
 * Carries the one language of Cardo to what is outside its screens: the system's own language setting for the app
 * (Android 13 and later) and the alarm, timer and reminder notices. The screens follow [CardoPrefs.lang] themselves.
 */
object AppLanguage {
    fun tag(lang: Lang): String = lang.name.lowercase(Locale.ROOT)

    fun of(locale: Locale): Lang = if (locale.language == "es") Lang.ES else Lang.EN

    fun apply(context: Context, lang: Lang) {
        ClockCore.get(context).language = lang
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val manager = context.getSystemService(LocaleManager::class.java) ?: return
        // The region is always the one of the phone, because degrees, miles and money go by it.
        val phone = manager.systemLocales.takeIf { !it.isEmpty }?.get(0)
        val wanted = when (phone?.language) {
            tag(lang) -> LocaleList.getEmptyLocaleList()
            else -> LocaleList(Locale.Builder().setLanguage(tag(lang)).setRegion(phone?.country).build())
        }
        if (manager.applicationLocales != wanted) manager.applicationLocales = wanted
    }

    /** [context] with the texts in [lang], for what is shown outside the screens. */
    fun words(context: Context, lang: Lang): Context =
        context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag(lang))) })

    /** The language picked for Cardo in the system's settings, or null when none was picked there. */
    fun pickedInSystem(context: Context): Lang? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val picked = context.getSystemService(LocaleManager::class.java)?.applicationLocales ?: return null
        return if (picked.isEmpty) null else of(picked[0])
    }
}
