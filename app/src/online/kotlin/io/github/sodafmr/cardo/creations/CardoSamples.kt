package io.github.sodafmr.cardo.creations

import android.content.Context
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.settings.AppLanguage

/** The five creations that come with Cardo, each one a page in `assets/creations/samples`. */
internal enum class Sample(val title: Int, val body: Int, val icon: String) {
    TIP(R.string.sample_tip, R.string.sample_tip_body, "receipt"),
    SHOPPING(R.string.sample_shopping, R.string.sample_shopping_body, "cart"),
    WORKOUT(R.string.sample_workout, R.string.sample_workout_body, "dumbbell"),
    HABITS(R.string.sample_habits, R.string.sample_habits_body, "calendar"),
    QUIZ(R.string.sample_quiz, R.string.sample_quiz_body, "quiz"),
    ;

    val id = name.lowercase()

    companion object {
        fun of(id: String): Sample? = entries.firstOrNull { it.id == id }
    }
}

/** [Sample] for the store, with its titles in the language of Cardo at that moment. */
internal class CardoSamples(private val context: Context, private val language: () -> Lang) : Samples {
    override val ids = Sample.entries.map { it.id }

    override fun title(id: String): String = AppLanguage.words(context, language()).getString(sample(id).title)

    override fun icon(id: String): String = sample(id).icon

    override fun html(id: String): String = context.assets.open("creations/samples/$id.html").use { it.readBytes().decodeToString() }

    private fun sample(id: String) = checkNotNull(Sample.of(id))
}
