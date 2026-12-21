package com.isedalabs.stickler.pane

import android.app.ForegroundServiceStartNotAllowedException
import android.content.Context
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.core.reminder.ReminderPane
import com.isedalabs.stickler.reminder.AndroidReminderNotifier
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Starts [SticklerPaneService] for a due task when "Display over other apps" is allowed. The engine
 * has already posted the reminder notification, so when the permission is missing or the system
 * refuses the foreground-service start, the notification alone carries on (spec: Stickler pane rules).
 */
@Singleton
class AndroidReminderPane @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val notifier: AndroidReminderNotifier,
) : ReminderPane {

    override fun show(task: Task, canSnooze: Boolean, alert: Boolean, escalated: Boolean, fullScreen: Boolean) {
        if (!Settings.canDrawOverlays(context)) return
        // Called from an exact alarm, boot, a notification action or the open app, which may all start
        // a foreground service. An inexact alarm on Android 15+ may not (spec: known limitation).
        // The same notification the engine just posted, including its full-screen intent, but
        // only-alert-once (see AndroidReminderNotifier.build).
        val notification = notifier.build(
            task, canSnooze, silent = false, escalated = escalated, onlyAlertOnce = true, fullScreen = fullScreen,
        )
        val intent = SticklerPaneService.intent(context, task.id, notification, alert)
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (e: ForegroundServiceStartNotAllowedException) {
            Log.w(TAG, "Pane not allowed to start now; task ${task.id} stays notification-only", e)
        }
    }

    private companion object {
        const val TAG = "ReminderPane"
    }
}
