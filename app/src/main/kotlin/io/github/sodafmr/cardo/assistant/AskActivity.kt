package io.github.sodafmr.cardo.assistant

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.system.PermissionAsker

/**
 * What only an activity may ask Android for, on behalf of the voice panel: the unlock, or a permission after it. It
 * shows nothing of its own and is not for other apps.
 */
class AskActivity : ComponentActivity() {
    private val asker = PermissionAsker(this, ::finish)
    private var asked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return finish()
        val permission = intent.getStringExtra(PERMISSION)?.let { name -> CardoPermission.entries.firstOrNull { it.name == name } }
        unlocked {
            if (permission == null) {
                (application as CardoApp).conversation.unlocked()
                finish()
            } else {
                asked = true
                asker.ask(permission)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // A settings screen took over. The system's own question leaves this one visible.
        if (asked) finish()
    }

    /** Runs [then] once the phone is unlocked, and only on the word of the phone. */
    private fun unlocked(then: () -> Unit) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) return then()
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = then()

                override fun onDismissCancelled() = finish()

                override fun onDismissError() = finish()
            },
        )
    }

    companion object {
        private const val PERMISSION = "permission"

        fun forUnlock(context: Context): Intent = Intent(context, AskActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)

        fun forPermission(context: Context, permission: CardoPermission): Intent = forUnlock(context).putExtra(PERMISSION, permission.name)
    }
}
