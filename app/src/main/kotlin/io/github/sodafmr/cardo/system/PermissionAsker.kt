package io.github.sodafmr.cardo.system

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import io.github.sodafmr.cardo.brain.schema.CardoPermission

/**
 * Asks Android for what a [CardoPermission] stands for: the system's question for the ones it asks about, and the
 * right settings screen for the ones that are switched on there. Create it before the activity starts.
 *
 * @param onAnswer the user answered a question; what is granted may have changed.
 */
internal class PermissionAsker(private val activity: ComponentActivity, private val onAnswer: () -> Unit) {
    // Whether Android would explain the permission, read before asking: it tells a first refusal from a final one.
    private var explained = false

    private val question = activity.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        val refused = answers.filterValues { !it }.keys
        // After two refusals Android answers for the user without asking. Only the app's settings page is left.
        if (refused.isNotEmpty() && !explained && refused.none(activity::shouldShowRequestPermissionRationale)) openAppSettings()
        onAnswer()
    }

    fun ask(permission: CardoPermission) {
        val asked = runtime(permission)
        if (asked != null) {
            explained = asked.any(activity::shouldShowRequestPermissionRationale)
            question.launch(asked)
        } else {
            open(screen(permission))
        }
    }

    /** The screen where the digital assistant app is chosen. */
    fun openAssistantSettings() = open(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS), Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))

    /** The list of apps that are exempt from battery optimisation. */
    fun openBatterySettings() = open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

    fun openAppSettings() = open()

    /** The first of [screens] this phone has, and the app's own settings page when it has none of them. */
    private fun open(vararg screens: Intent?) {
        for (screen in screens.filterNotNull() + Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, own)) {
            try {
                activity.startActivity(screen)
                return
            } catch (_: ActivityNotFoundException) {
                // Some manufacturers leave a screen out; the next one is tried.
            } catch (_: SecurityException) {
                // The screen exists and this app may not open it.
            }
        }
    }

    private val own: Uri get() = Uri.fromParts("package", activity.packageName, null)

    private fun runtime(permission: CardoPermission): Array<String>? = when (permission) {
        CardoPermission.MICROPHONE -> arrayOf(Manifest.permission.RECORD_AUDIO)
        CardoPermission.CONTACTS -> arrayOf(Manifest.permission.READ_CONTACTS)
        CardoPermission.CALL_PHONE -> arrayOf(Manifest.permission.CALL_PHONE)
        CardoPermission.CALL_LOG -> arrayOf(Manifest.permission.READ_CALL_LOG)
        CardoPermission.ANSWER_CALLS -> arrayOf(Manifest.permission.ANSWER_PHONE_CALLS)
        CardoPermission.SMS -> arrayOf(Manifest.permission.SEND_SMS)
        CardoPermission.CAR -> arrayOf(Manifest.permission.BLUETOOTH_CONNECT)
        CardoPermission.CALENDAR -> arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        CardoPermission.NOTIFICATIONS_POST -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else null
        else -> null
    }

    private fun screen(permission: CardoPermission): Intent? = when (permission) {
        CardoPermission.NOTIFICATIONS_POST -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
        CardoPermission.NOTIFICATION_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        CardoPermission.DND_ACCESS -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        CardoPermission.WRITE_SETTINGS -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, own)
        CardoPermission.EXACT_ALARMS -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, own)
        CardoPermission.FULL_SCREEN_ALARMS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, own) else null
        else -> null
    }
}
