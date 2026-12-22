package io.github.sodafmr.cardo.actions

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import io.github.sodafmr.cardo.actions.clock.speaking
import io.github.sodafmr.cardo.brain.schema.UntrustedText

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

/** The name of an app as it can be shown, or its package when it is not there. */
fun Context.appLabel(packageName: String): String =
    try {
        shownName(packageManager.getApplicationInfo(packageName, 0).loadLabel(packageManager).toString())
    } catch (_: PackageManager.NameNotFoundException) {
        packageName
    }

/** A name that somebody else wrote (an app, a contact, the call log), clean and short enough to say and to show. */
internal fun shownName(raw: String): String = UntrustedText(raw).shown.take(MAX_NAME).dropLastWhile(Char::isHighSurrogate).trimEnd()

private const val MAX_NAME = 60

/**
 * The app to open [intent] with: the user's default, the first of [preferred] that is installed, or the only one that
 * can. Null when none can, and also when several can and nothing says which.
 */
internal fun Context.appFor(intent: Intent, vararg preferred: String): String? {
    intent.`package`?.let { return it.takeIf(::isInstalled) }
    val able = packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }.distinct()
    val default = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    return default?.takeIf { it in able } ?: preferred.firstOrNull { it in able } ?: able.singleOrNull()
}

/**
 * Opens [intent] and returns the name of the app that shows it, or null when none can. When several can and none is the
 * user's, Android asks which: what goes with it can be private, and is not for the first app that offers itself.
 */
internal fun ActionEnv.open(intent: Intent, vararg preferred: String): String? {
    val target = context.appFor(intent, *preferred) ?: return appToChoose(intent)?.takeIf { launcher.start(intent) }
    return if (launcher.start(intent.setPackage(target))) context.appLabel(target) else null
}

/** What to call the app for [intent] while the user has not chosen it; null when there is none. */
internal fun ActionEnv.appToChoose(intent: Intent): String? =
    if (intent.`package` != null || context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY).isEmpty()) null
    else context.speaking(lang()).getString(R.string.app_to_choose)
