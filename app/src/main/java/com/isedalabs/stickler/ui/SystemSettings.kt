package com.isedalabs.stickler.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri

/**
 * The system screens where the user grants Stickler's special permissions. Play policy: direct the
 * user there rather than asking in-app. Each falls back to the app's details page if a maker removed it.
 */
object SystemSettings {

    fun openNotifications(context: Context) = context.open(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
    )

    fun openExactAlarms(context: Context) = context.open(
        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()),
    )

    fun openOverlay(context: Context) = context.open(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()),
    )

    /** Android 14+: "Full-screen notifications" for Stickler. Before 14 the permission is granted at install. */
    fun openFullScreen(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            context.open(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, "package:${context.packageName}".toUri()))
        }
    }

    /**
     * The battery optimisation list, where the user picks Stickler and chooses "Don't optimise" (or
     * "Unrestricted"). Uses the list rather than the direct request, so the app doesn't need
     * `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, which Play restricts.
     */
    fun openBattery(context: Context) = context.open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

    private fun Context.open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
        }
    }
}
