package com.isedalabs.stickler.reminder

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * What the reminder needs from the user; screens show a warning when notifications or exact alarms
 * are missing. [overlay] ("Display over other apps") enables the Stickler pane; without it reminders
 * fall back to the notification.
 */
data class ReminderPermissions(val notifications: Boolean, val exactAlarms: Boolean, val overlay: Boolean)

class PermissionChecker @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val scheduler: AndroidAlarmScheduler,
) {
    fun read() = ReminderPermissions(
        notifications = notificationsAllowed(),
        exactAlarms = scheduler.canScheduleExact(),
        overlay = Settings.canDrawOverlays(context),
    )

    private fun notificationsAllowed(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }
}
