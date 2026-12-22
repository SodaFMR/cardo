package io.github.sodafmr.cardo.actions

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import io.github.sodafmr.cardo.actions.messages.MessageListenerService
import io.github.sodafmr.cardo.brain.schema.CardoPermission

/** Checked every time something is about to run. This module never asks for a permission; the app does. */
interface PermissionGate {
    fun has(permission: CardoPermission): Boolean
}

class AndroidPermissionGate(private val context: Context) : PermissionGate {
    override fun has(permission: CardoPermission): Boolean {
        val notifications = context.getSystemService(NotificationManager::class.java)
        return when (permission) {
            CardoPermission.MICROPHONE -> granted(Manifest.permission.RECORD_AUDIO)
            CardoPermission.CONTACTS -> granted(Manifest.permission.READ_CONTACTS)
            CardoPermission.CALL_PHONE -> granted(Manifest.permission.CALL_PHONE)
            CardoPermission.CALL_LOG -> granted(Manifest.permission.READ_CALL_LOG)
            CardoPermission.ANSWER_CALLS -> granted(Manifest.permission.ANSWER_PHONE_CALLS)
            CardoPermission.SMS -> granted(Manifest.permission.SEND_SMS)
            CardoPermission.CALENDAR -> granted(Manifest.permission.READ_CALENDAR) && granted(Manifest.permission.WRITE_CALENDAR)
            CardoPermission.NOTIFICATIONS_POST -> notifications.areNotificationsEnabled()
            CardoPermission.NOTIFICATION_ACCESS -> notifications.isNotificationListenerAccessGranted(ComponentName(context, MessageListenerService::class.java))
            CardoPermission.DND_ACCESS -> notifications.isNotificationPolicyAccessGranted
            CardoPermission.WRITE_SETTINGS -> Settings.System.canWrite(context)
            CardoPermission.EXACT_ALARMS -> context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
            CardoPermission.FULL_SCREEN_ALARMS -> Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || notifications.canUseFullScreenIntent()
            CardoPermission.CAR -> granted(Manifest.permission.BLUETOOTH_CONNECT)
            // The user's decision about the internet is not a system permission; OnlineServices reads it.
            CardoPermission.ONLINE -> true
        }
    }

    private fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
}
