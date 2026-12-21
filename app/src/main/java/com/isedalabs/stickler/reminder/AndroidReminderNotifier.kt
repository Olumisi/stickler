package com.isedalabs.stickler.reminder

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.isedalabs.stickler.MainActivity
import com.isedalabs.stickler.R
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.core.reminder.ReminderNotifier
import com.isedalabs.stickler.core.reminder.ReminderPolicy
import com.isedalabs.stickler.takeover.TakeoverActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The ongoing reminder notification. From Android 14 the user can still swipe it away while
 * unlocked; the delete intent reports that so the engine can re-post it.
 */
@Singleton
class AndroidReminderNotifier @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : ReminderNotifier {

    private val manager = NotificationManagerCompat.from(context)

    override fun show(task: Task, canSnooze: Boolean, silent: Boolean, escalated: Boolean, fullScreen: Boolean) {
        if (!canPost()) {
            Log.w(TAG, "Notifications not allowed; task ${task.id} is due but can't be shown")
            return
        }
        try {
            manager.notify(task.id.notificationId, build(task, canSnooze, silent, escalated, fullScreen = fullScreen))
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission revoked", e)
        }
    }

    /**
     * The reminder notification for [task]. The pane's foreground service uses the same one, under
     * the same id, so there's never a second notification. Standard template only (Android 17 note).
     */
    /**
     * [onlyAlertOnce]: for the pane's service, which re-posts the notification the engine has just
     * posted. Android stops a notification's sound and vibration when it's updated by a *silent*
     * version, so the service must use the same channel and only-alert-once instead of silent: the
     * update then neither alerts again nor cuts the current alert short.
     */
    fun build(
        task: Task,
        canSnooze: Boolean,
        silent: Boolean,
        escalated: Boolean = false,
        onlyAlertOnce: Boolean = false,
        fullScreen: Boolean = false,
    ): Notification {
        val dueAt = task.scheduledAt.atZone(ZoneId.systemDefault()).format(TIME_FORMAT)
        // Escalated alerts use the urgent channel: its sound and long vibration come from the channel,
        // which works from the background on Android 17 (app-started background audio doesn't).
        val builder = NotificationCompat.Builder(context, if (escalated) URGENT_CHANNEL_ID else CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_reminder)
            .setContentTitle(task.title)
            .setContentText(context.getString(R.string.reminder_due_at, dueAt))
            .setWhen(task.scheduledAt.toEpochMilli())
            .setShowWhen(true)
            .setOngoing(true)
            .setAutoCancel(false)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSilent(silent)
            .setOnlyAlertOnce(onlyAlertOnce)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent())
            .setDeleteIntent(action(ReminderIntents.ACTION_DISMISSED, task.id))
            .addAction(0, context.getString(R.string.reminder_action_done), action(ReminderIntents.ACTION_DONE, task.id))
            .addAction(0, context.getString(R.string.reminder_action_missed), action(ReminderIntents.ACTION_MISSED, task.id))
        if (canSnooze) {
            builder.addAction(0, context.getString(R.string.reminder_action_snooze), action(ReminderIntents.ACTION_SNOOZE, task.id))
        }
        if (fullScreen && canUseFullScreenIntent(context)) {
            // Opt-in takeover over the lock screen. When the phone is in use the system shows a heads-up
            // instead. Without the permission (14+, user-granted) the reminder stays a normal notification.
            builder.setFullScreenIntent(takeoverIntent(task.id), true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            // Android 16+: ask for a Live Update status-bar chip with a short task label. The system may
            // decline (it targets ongoing activities); it's a bonus surface, never the only one (spec).
            // Needs the standard template (no custom style or colourising), which this notification uses.
            builder.setRequestPromotedOngoing(true)
                .setShortCriticalText(task.title.take(CHIP_TEXT_MAX))
        }
        return builder.build()
    }

    override fun cancel(taskId: Long) = manager.cancel(taskId.notificationId)

    /**
     * "Marked missed · Undo", quiet, for the 10-second Undo window (spec: Missed rules). A separate
     * tag, so it never replaces or is replaced by the task's reminder notification; it times out by itself.
     */
    override fun showMissedUndo(task: Task) {
        if (!canPost()) return
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_reminder)
            .setContentTitle(context.getString(R.string.undo_missed_title))
            .setContentText(task.title)
            .setSilent(true)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setTimeoutAfter(ReminderPolicy.UNDO_WINDOW.toMillis())
            // Phone only (spec decision, Phase 4): not bridged to the watch.
            .setLocalOnly(true)
            .addAction(0, context.getString(R.string.undo_missed_action), action(ReminderIntents.ACTION_UNDO_MISSED, task.id))
            .build()
        try {
            manager.notify(UNDO_TAG, task.id.notificationId, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission revoked", e)
        }
    }

    override fun cancelMissedUndo(taskId: Long) = manager.cancel(UNDO_TAG, taskId.notificationId)

    private fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return manager.areNotificationsEnabled()
    }

    private fun action(action: String, taskId: Long) =
        ReminderIntents.pendingIntent(context, action, taskId)

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        // Opens the Now screen (spec: Android 17 note, activities open only from a notification tap).
        // SINGLE_TOP: an open app gets onNewIntent rather than a new copy.
        Intent(context, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
        ),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun takeoverIntent(taskId: Long): PendingIntent = PendingIntent.getActivity(
        context,
        taskId.notificationId,
        Intent(context, TakeoverActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private val Long.notificationId: Int get() = toInt()

    companion object {
        private const val TAG = "ReminderNotifier"
        const val CHANNEL_ID = "reminders"
        const val URGENT_CHANNEL_ID = "reminders_urgent"
        private const val UNDO_TAG = "undo-missed"

        /** The status-bar chip has room for a few characters only; the system truncates beyond that. */
        private const val CHIP_TEXT_MAX = 12
        private val TIME_FORMAT = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

        /**
         * Whether full-screen intents are allowed: user-granted from Android 14 (spec: Android version
         * table, `canUseFullScreenIntent()` check); granted at install on 12–13.
         */
        fun canUseFullScreenIntent(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
            } else {
                true
            }

        /** Long vibration for escalated re-alerts: three 1-second pulses. */
        val URGENT_VIBRATION = longArrayOf(0, 1000, 400, 1000, 400, 1000)

        fun createChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.channel_reminders_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.channel_reminders_description)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            // Escalation (spec ladder step 3): sound plus long vibration, both from the channel. The sound
            // uses the alarm stream so it's heard in silent mode; the user can change it in system settings.
            val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val urgent = NotificationChannel(
                URGENT_CHANNEL_ID,
                context.getString(R.string.channel_urgent_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.channel_urgent_description)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                enableVibration(true)
                vibrationPattern = URGENT_VIBRATION
                setSound(
                    alarmSound,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(channel, urgent))
        }
    }
}
