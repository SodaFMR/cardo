package io.github.sodafmr.cardo.actions.apps

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore
import android.provider.Settings
import io.github.sodafmr.cardo.actions.ActionEnv
import io.github.sodafmr.cardo.actions.appLabel
import io.github.sodafmr.cardo.actions.fail
import io.github.sodafmr.cardo.actions.open
import io.github.sodafmr.cardo.actions.people.SURE
import io.github.sodafmr.cardo.actions.shownName
import io.github.sodafmr.cardo.actions.stop
import io.github.sodafmr.cardo.brain.match.Candidate
import io.github.sodafmr.cardo.brain.match.EntityMatcher
import io.github.sodafmr.cardo.brain.schema.ActionResult
import io.github.sodafmr.cardo.brain.schema.ActionResult.Done
import io.github.sodafmr.cardo.brain.schema.CameraMode
import io.github.sodafmr.cardo.brain.schema.Choice
import io.github.sodafmr.cardo.brain.schema.FailReason
import io.github.sodafmr.cardo.brain.schema.OpenApp
import io.github.sodafmr.cardo.brain.schema.OpenCamera
import io.github.sodafmr.cardo.brain.schema.Outcome
import io.github.sodafmr.cardo.brain.text.Fold
import java.util.concurrent.ConcurrentHashMap

internal class InstalledApp(val packageName: String, val label: String)

internal class Apps(private val env: ActionEnv) {
    private val packages: PackageManager get() = env.context.packageManager

    fun open(command: OpenApp, chosen: Choice?): ActionResult {
        val name = command.name ?: stop(ActionResult.NeedsSlot("app_name"))
        val app = chosen?.let { byPackage(it.id) } ?: called(name) ?: return openKind(name) ?: notFound(name)
        val start = packages.getLaunchIntentForPackage(app.packageName) ?: notFound(name)
        return if (env.launcher.start(start)) Done(Outcome.AppOpened(app.label)) else ActionResult.Failed(FailReason.ERROR)
    }

    /** The one app called [name]; null when there is none, and a question when there are several. */
    fun called(name: String): InstalledApp? {
        val scored = EntityMatcher(installed().map { Candidate(it, listOf(it.label)) }, env.lang()).match(name, limit = MAX_CHOICES)
        // "Drive" is the app called Drive, when there is one, and not also Drive for work.
        val bar = if (scored.firstOrNull()?.score == 1f) 1f else SURE
        val fitting = scored.filter { it.score >= bar }.map { it.item }
        if (fitting.size > 1) stop(ActionResult.NeedsChoice("app_name", fitting.map { Choice(it.packageName, it.label, null) }))
        return fitting.singleOrNull()
    }

    /** Null for a choice that is not an app, such as the city that answered another question. */
    fun byPackage(packageName: String): InstalledApp? = packages.getLaunchIntentForPackage(packageName)?.let { InstalledApp(packageName, env.context.appLabel(packageName)) }

    fun camera(command: OpenCamera): ActionResult {
        val locked = env.isLocked()
        val still = Intent(if (locked) MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        val intents = when (command.mode) {
            CameraMode.PHOTO -> listOf(still)
            // There is no public way to ask for the front camera. Some camera apps read these extras and the rest open as usual.
            CameraMode.SELFIE -> listOf(still.putExtra("android.intent.extra.USE_FRONT_CAMERA", true).putExtra("android.intent.extras.CAMERA_FACING", 1).putExtra("android.intent.extras.LENS_FACING_FRONT", 1))
            CameraMode.VIDEO -> listOfNotNull(Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA).takeIf { !locked }, still)
        }
        intents.firstNotNullOfOrNull { env.open(it) } ?: fail(FailReason.NO_HANDLER_APP, "camera")
        return Done(Outcome.Screen)
    }

    /** Reading a name opens the package of its app, and a hundred of them take too long while somebody waits. An update changes the path. */
    private val names = ConcurrentHashMap<List<Any?>, String>()

    fun installed(): List<InstalledApp> {
        val languages = env.context.resources.configuration.locales
        return packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map {
                val name = names.getOrPut(listOf(languages, it.activityInfo.applicationInfo?.sourceDir, it.activityInfo.packageName, it.activityInfo.name)) { shownName(it.loadLabel(packages).toString()) }
                InstalledApp(it.activityInfo.packageName, name)
            }
            .distinctBy { it.packageName }
    }

    /** "The calendar", "my email": what the app is for, when none is called that. */
    private fun openKind(name: String): ActionResult? {
        val words = Fold.key(name).split(' ').filter { it !in ARTICLES }.joinToString(" ")
        val intent = KINDS.entries.firstOrNull { words in it.key }?.value ?: return null
        val open = if (intent == Settings.ACTION_SETTINGS) Intent(intent) else Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, intent)
        // A selector does not say which app it opens, so ask first.
        val app = packages.resolveActivity(open, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName ?: return null
        return if (env.launcher.start(open)) Done(Outcome.AppOpened(if (app == "android") name else env.context.appLabel(app))) else null
    }

    private fun notFound(name: String): Nothing = fail(FailReason.NOT_FOUND_APP, name)

    private companion object {
        const val MAX_CHOICES = 5
        val ARTICLES = setOf("the", "my", "el", "la", "los", "las", "mi", "mis", "app", "aplicacion", "de")
        val KINDS = mapOf(
            setOf("settings", "phone settings", "ajustes", "configuracion", "ajustes telefono") to Settings.ACTION_SETTINGS,
            setOf("calendar", "calendario", "agenda") to Intent.CATEGORY_APP_CALENDAR,
            setOf("email", "mail", "correo", "correo electronico") to Intent.CATEGORY_APP_EMAIL,
            setOf("browser", "web browser", "internet", "navegador") to Intent.CATEGORY_APP_BROWSER,
            setOf("maps", "map", "mapas", "mapa") to Intent.CATEGORY_APP_MAPS,
            setOf("music", "music player", "musica", "reproductor") to Intent.CATEGORY_APP_MUSIC,
            setOf("gallery", "photos", "pictures", "galeria", "fotos", "imagenes") to Intent.CATEGORY_APP_GALLERY,
            setOf("contacts", "contactos") to Intent.CATEGORY_APP_CONTACTS,
            setOf("calculator", "calculadora") to Intent.CATEGORY_APP_CALCULATOR,
            setOf("messages", "messaging", "mensajes") to Intent.CATEGORY_APP_MESSAGING,
            setOf("files", "file manager", "archivos", "ficheros", "gestor archivos") to Intent.CATEGORY_APP_FILES,
            setOf("app store", "play store", "store", "tienda", "tienda aplicaciones") to Intent.CATEGORY_APP_MARKET,
        )
    }
}
