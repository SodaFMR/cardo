package io.github.sodafmr.cardo

import android.app.Application
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The ways into Cardo and out of it that other apps could use. A new one has to be added here on purpose. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class DoorsTest {
    @Test
    fun otherAppsCanOpenOnlyTheseComponents() {
        val context = RuntimeEnvironment.getApplication()
        val all = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(all.toLong()))
        val exported = listOf(info.activities, info.services, info.receivers, info.providers).flatMap { it.orEmpty().asList() }
            .filter { it.exported && it.name.startsWith(CARDO) }
            .associate { it.name.removePrefix(CARDO) to ((it as? ServiceInfo)?.permission ?: (it as? ActivityInfo)?.permission) }
        val doors = mapOf(
            "MainActivity" to null,
            "assistant.VoiceCommandActivity" to null,
            // Answers everybody with an error.
            "assistant.CardoRecognitionService" to null,
            // Only Android holds these permissions.
            "assistant.CardoVoiceInteractionService" to "android.permission.BIND_VOICE_INTERACTION",
            "assistant.CardoSessionService" to "android.permission.BIND_VOICE_INTERACTION",
            "actions.messages.MessageListenerService" to "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE",
        )
        assertEquals(doors, exported - DEBUG_ONLY)
    }

    /** The one that asks for the unlock is not here: Android takes the PIN away when a window begins to cover the lock screen. */
    @Test
    fun onlyTheseScreensCoverTheLockScreen() {
        val context = RuntimeEnvironment.getApplication()
        val screens = context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_ACTIVITIES.toLong())).activities.orEmpty()
        val covering = screens.filter { it.flags and SHOW_WHEN_LOCKED != 0 }.map { it.name.removePrefix(CARDO) }.toSet()
        assertEquals(setOf("assistant.VoiceCommandActivity", "actions.clock.RingingActivity"), covering - DEBUG_ONLY)
    }

    /** What goes to the log is a name of a list and numbers, so nothing the user said can be in it. */
    @Test
    fun onlyOneFileWritesToTheLog() {
        val sources = File("src/main/kotlin").takeIf(File::isDirectory) ?: File("app/src/main/kotlin")
        val writers = sources.walk().filter { it.extension == "kt" }.filter { file -> LOG.containsMatchIn(file.readText()) }.map { it.name }.toList()
        assertEquals(listOf("CardoLog.kt"), writers)
    }

    private companion object {
        const val CARDO = "io.github.sodafmr.cardo."

        /** `ActivityInfo.FLAG_SHOW_WHEN_LOCKED`, which is not public. */
        const val SHOW_WHEN_LOCKED = 0x800000
        val DEBUG_ONLY = setOf("e2e.E2eReceiver", "ui.panel.PanelDemoActivity")
        val LOG = Regex("""android\.util\.Log|\bprintln\(|printStackTrace""")
    }
}
