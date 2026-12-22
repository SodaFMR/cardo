package io.github.sodafmr.cardo.ai

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.settings.AppLanguage
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What only an activity can do with the work of the AI: ask the user where a document goes, and open a creation from
 * its notification. It shows nothing of its own and is not for other apps.
 */
class WorkActivity : ComponentActivity() {
    private val app get() = application as CardoApp
    private val ai get() = app.yourAi as? CardoAi
    private val place = registerForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri -> if (uri == null) finish() else write(uri) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val creation = intent.getStringExtra(CREATION)
        when {
            creation != null -> {
                app.creations?.open(this, creation)
                finish()
            }
            // After the app was closed by Android there is nothing left to save.
            else -> ai?.document?.let { choosePlace(it.title) } ?: finish()
        }
    }

    private fun choosePlace(title: String) = try {
        place.launch(fileName(title))
    } catch (_: ActivityNotFoundException) {
        tell(saved = false)
    }

    private fun tell(saved: Boolean) {
        Toast.makeText(app, AppLanguage.words(app, app.prefs.value?.lang ?: Lang.EN).getString(if (saved) R.string.ai_saved else R.string.ai_not_saved), Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun write(uri: Uri) {
        val text = ai?.document?.text
        app.scope.launch {
            val done = text != null && withContext(Dispatchers.IO) {
                try {
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
                } catch (_: IOException) {
                    false
                } catch (_: SecurityException) {
                    false
                }
            }
            if (done) ai?.document = null
            withContext(Dispatchers.Main) { tell(done) }
        }
    }

    companion object {
        private const val CREATION = "creation"

        fun toSave(context: Context): Intent = Intent(context, WorkActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)

        fun toOpen(context: Context, creation: String): Intent = toSave(context).putExtra(CREATION, creation)

        /** The [title] as the name of a file: without what a folder or a system reads as something else. */
        internal fun fileName(title: String) = title.replace(Regex("[^\\p{L}\\p{N} _-]"), " ").replace(Regex("\\s+"), " ").trim().take(60).ifEmpty { "Cardo" } + ".md"
    }
}
