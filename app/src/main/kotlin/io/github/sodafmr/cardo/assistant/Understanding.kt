package io.github.sodafmr.cardo.assistant

import android.content.Context
import android.os.SystemClock
import io.github.sodafmr.cardo.actions.clock.PhoneClock
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.nlu.CommandBuilder
import io.github.sodafmr.cardo.brain.nlu.KeywordUnderstanding
import io.github.sodafmr.cardo.brain.nlu.ModelUnderstanding
import io.github.sodafmr.cardo.brain.nlu.NluLabels
import io.github.sodafmr.cardo.brain.nlu.OrtIntentModel
import io.github.sodafmr.cardo.brain.nlu.Understanding
import io.github.sodafmr.cardo.brain.nlu.UnigramTokenizer
import io.github.sodafmr.cardo.system.CardoLog

/** The understanding model of the app, for both languages. If it cannot run, Cardo still understands the plainest requests. */
internal fun loadUnderstanding(context: Context): Understanding {
    val from = SystemClock.elapsedRealtime()
    val builder = CommandBuilder(PhoneClock)
    return try {
        fun file(name: String) = context.assets.open("nlu/$name").use { it.readBytes() }
        val model = OrtIntentModel(file("model.onnx"))
        ModelUnderstanding(model, UnigramTokenizer.fromTsv(file("vocab.tsv").decodeToString()), NluLabels.fromJson(file("labels.json").decodeToString()), builder) {
            CardoLog.event(CardoLog.Event.UNDERSTANDING_FAILED)
        }.also {
            // The first run is the slow one.
            it.interpret("what time is it", Lang.EN)
            CardoLog.event(CardoLog.Event.UNDERSTANDING_LOADED, SystemClock.elapsedRealtime() - from)
        }
    } catch (_: Exception) {
        CardoLog.event(CardoLog.Event.UNDERSTANDING_FAILED)
        KeywordUnderstanding(builder)
    }
}
