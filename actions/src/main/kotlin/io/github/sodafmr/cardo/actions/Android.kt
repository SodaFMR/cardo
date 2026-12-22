package io.github.sodafmr.cardo.actions

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri

/** Every row of a query, read one by one. A provider that does not answer is a fault, not an empty list. */
internal inline fun <T> ContentResolver.rows(uri: Uri, columns: Array<String>, where: String? = null, args: Array<String>? = null, order: String? = null, read: (Cursor) -> T): List<T> {
    val cursor = query(uri, columns, where, args, order) ?: error("no answer from ${uri.authority}")
    return cursor.use { buildList { while (it.moveToNext()) add(read(it)) } }
}

internal fun Cursor.text(column: Int): String? = getString(column)?.trim()?.ifEmpty { null }

internal fun Context.isInstalled(packageName: String): Boolean =
    try {
        packageManager.getApplicationInfo(packageName, 0).enabled
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

internal fun Context.appLabel(packageName: String): String =
    try {
        packageManager.getApplicationInfo(packageName, 0).loadLabel(packageManager).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        packageName
    }

/**
 * The app to open [intent] with, or null when none can. When several can and the user has no default, it is the first of
 * [preferred] that is installed: a list to choose from is no use to someone who is not looking at the screen.
 */
internal fun Context.appFor(intent: Intent, vararg preferred: String): String? {
    intent.`package`?.let { return it.takeIf(::isInstalled) }
    val able = packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }.distinct()
    val default = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    return default?.takeIf { it in able } ?: preferred.firstOrNull { it in able } ?: able.firstOrNull()
}

/** Opens [intent] and returns the name of the app that shows it, or null when none can. */
internal fun ActionEnv.open(intent: Intent, vararg preferred: String): String? {
    val target = context.appFor(intent, *preferred) ?: return null
    return if (launcher.start(intent.setPackage(target))) context.appLabel(target) else null
}
