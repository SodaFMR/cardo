package io.github.sodafmr.cardo.ui.voice

import android.app.Application
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.settings.AppLanguage
import io.github.sodafmr.cardo.voice.VoiceLanguage
import io.github.sodafmr.cardo.voice.speaker.Enrollment
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class VoicePhrasesTest {
    /** A phrase on the screen that the voice step does not wait for could never be accepted. */
    @Test
    fun theScreenAsksForThePhrasesTheVoiceStepWaitsFor() {
        for ((lang, language) in listOf(Lang.EN to VoiceLanguage.EN, Lang.ES to VoiceLanguage.ES)) {
            val shown = AppLanguage.words(RuntimeEnvironment.getApplication(), lang).resources.getStringArray(R.array.voice_phrases)
            assertEquals(Enrollment.phrases(language), shown.map { it.replace('’', '\'') })
        }
    }
}
