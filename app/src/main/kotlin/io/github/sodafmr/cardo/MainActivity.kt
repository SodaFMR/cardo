package io.github.sodafmr.cardo

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.sodafmr.cardo.actions.AppScreens
import io.github.sodafmr.cardo.actions.appLabel
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.settings.AppLanguage
import io.github.sodafmr.cardo.system.PermissionAsker
import io.github.sodafmr.cardo.ui.CardoScreens
import io.github.sodafmr.cardo.ui.Doors
import io.github.sodafmr.cardo.ui.PhoneState
import io.github.sodafmr.cardo.ui.Routes
import io.github.sodafmr.cardo.ui.settings.AppOption
import io.github.sodafmr.cardo.ui.settings.SettingsPage
import io.github.sodafmr.cardo.ui.settings.SettingsRoutes

/**
 * The window of the app. It shows the screens, reads from the phone what they need to know, and takes them to the
 * system's questions and settings. A request from another part of Cardo to show a screen arrives as an intent.
 */
class MainActivity : ComponentActivity() {
    private val app get() = application as CardoApp
    private var phone by mutableStateOf(PhoneState())
    private var route by mutableStateOf<String?>(null)
    private val asker = PermissionAsker(this, ::refresh)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) route = routeOf(intent)
        setContent {
            val prefs = app.prefs.collectAsState().value ?: return@setContent
            CardoScreens(app, prefs, phone, Doors(asker, ::talk, ::openLink, ::chooseCarButton, ::refresh), route) { route = null }
        }
        // The starting window stays until the settings have been read, so the first frame is already the right screen.
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (app.prefs.value == null) return false
                    content.viewTreeObserver.removeOnPreDrawListener(this)
                    return true
                }
            },
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        routeOf(intent)?.let { route = it }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        // A language picked for Cardo in the system's settings is Cardo's language from then on.
        AppLanguage.pickedInSystem(this)?.let { picked -> if (app.prefs.value?.lang != picked) app.update { it.copy(lang = picked) } }
    }

    private fun refresh() {
        phone = PhoneState(
            permissions = CardoPermission.entries.associateWith(app.permissions::has),
            isDefaultAssistant = getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT),
            batteryUnrestricted = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
            mode = app.choices.mode,
            carButton = carButton(),
        )
        app.listener.look()
        app.car.prepare()
    }

    /** Shows the phone's assistant over this window, the way its assistant button does. */
    private fun talk() {
        showAssist(null)
    }

    /** A phone without a browser has nowhere to show an address. */
    private fun openLink(url: String) = open(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    /** The app that the button of a car opens. While none is chosen Android answers with its own chooser. */
    private fun carButton(): AppOption? =
        packageManager.resolveActivity(Intent(Intent.ACTION_VOICE_COMMAND), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.takeIf { it != "android" }?.let { AppOption(it, appLabel(it)) }

    /** Android asks which app to use when none is chosen. An app chosen before can only be cleared on its own page. */
    private fun chooseCarButton() {
        val other = carButton()?.id?.takeIf { it != packageName }
        open(if (other == null) Intent(Intent.ACTION_VOICE_COMMAND) else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", other, null)))
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // Nothing on this phone can show it.
        }
    }

    /**
     * The screen an intent of [AppScreens] asks for. Null for any other intent, also for one that names the same screen
     * but came in by the launcher's door, which every app can use. What comes with it is only used to look things up.
     */
    private fun routeOf(intent: Intent?): String? = when (intent?.action.takeIf { intent?.component?.className == AppScreens.DOOR }) {
        AppScreens.SHOW_ALARMS -> Routes.CLOCK
        AppScreens.SHOW_REMINDERS -> Routes.REMINDERS
        AppScreens.SHOW_NOTES -> Routes.notes(intent?.getStringExtra(AppScreens.EXTRA_QUERY)?.take(MAX_QUERY))
        AppScreens.SHOW_SETTINGS -> intent?.getStringExtra(AppScreens.EXTRA_PAGE).let { page -> if (page == SettingsRoutes.YOUR_AI) page else SettingsPage.named(page)?.let(Routes::settings) ?: Routes.SETTINGS }
        else -> null
    }

    private companion object {
        /** More than anyone says in one breath; a longer text did not come from a request to Cardo. */
        const val MAX_QUERY = 200
    }
}
