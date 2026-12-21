package com.isedalabs.stickler.reminder

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.isedalabs.stickler.core.onboarding.OnboardingInput
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * What the reminder needs from the user; screens show a warning when notifications or exact alarms
 * are missing. [overlay] ("Display over other apps") enables the Stickler pane; without it reminders
 * fall back to the notification. [fullScreen] is the system's full-screen-intent permission (the
 * takeover also needs the user's setting); [batteryUnrestricted] means battery optimisation is off.
 */
data class ReminderPermissions(
    val notifications: Boolean,
    val exactAlarms: Boolean,
    val overlay: Boolean,
    val fullScreen: Boolean = true,
    val batteryUnrestricted: Boolean = true,
)

class PermissionChecker @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val scheduler: AndroidAlarmScheduler,
) {
    fun read() = ReminderPermissions(
        notifications = notificationsAllowed(),
        exactAlarms = scheduler.canScheduleExact(),
        overlay = Settings.canDrawOverlays(context),
        fullScreen = AndroidReminderNotifier.canUseFullScreenIntent(context),
        batteryUnrestricted = context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName),
    )

    fun onboardingInput(): OnboardingInput = read().let {
        OnboardingInput(
            notificationsAllowed = it.notifications,
            exactAlarmsAllowed = it.exactAlarms,
            overlayAllowed = it.overlay,
            batteryOptimisationIgnored = it.batteryUnrestricted,
            manufacturer = Build.MANUFACTURER,
        )
    }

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
