package io.github.sodafmr.cardo.actions

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/** The screens of the app that this module opens. The app declares an activity, not exported, for each of them. */
object AppScreens {
    const val SHOW_ALARMS = "io.github.sodafmr.cardo.action.SHOW_ALARMS"
    const val SHOW_REMINDERS = "io.github.sodafmr.cardo.action.SHOW_REMINDERS"

    /** With [EXTRA_QUERY], only the notes about that. */
    const val SHOW_NOTES = "io.github.sodafmr.cardo.action.SHOW_NOTES"

    /** With [EXTRA_PAGE], the name of a `CardoPage`. */
    const val SHOW_SETTINGS = "io.github.sodafmr.cardo.action.SHOW_SETTINGS"
    const val EXTRA_QUERY = "query"
    const val EXTRA_PAGE = "page"

    /** Always to this app: Cardo and Cardo Offline can be on the same phone. */
    fun intent(context: Context, action: String): Intent = Intent(action).setPackage(context.packageName).addCategory(Intent.CATEGORY_DEFAULT).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    internal fun open(context: Context, action: String): PendingIntent = PendingIntent.getActivity(context, 0, intent(context, action), PendingIntent.FLAG_IMMUTABLE)
}
