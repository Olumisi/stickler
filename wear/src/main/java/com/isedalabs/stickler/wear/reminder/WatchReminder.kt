package com.isedalabs.stickler.wear.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.isedalabs.stickler.core.sync.WatchTaskState
import com.isedalabs.stickler.wear.R
import com.isedalabs.stickler.wear.presentation.MainActivity

/**
 * The watch's own reminder for the phone's current due task (spec: Watch surface): an ongoing
 * notification with Done and Missed, shown as an ongoing activity on the watch face. Each alert
 * re-posts it with sound off and vibration from the channel; quiet updates don't vibrate.
 */
object WatchReminder {
    private const val TAG = "WatchReminder"
    private const val CHANNEL_ID = "watch_reminders"
    private const val URGENT_CHANNEL_ID = "watch_reminders_urgent"
    private const val NOTIFICATION_ID = 1

    const val ACTION_DONE = "com.isedalabs.stickler.wear.action.DONE"
    const val ACTION_MISSED = "com.isedalabs.stickler.wear.action.MISSED"
    const val EXTRA_TASK_ID = "taskId"

    /** Spec ladder: one vibration when the task fires and on each re-alert; long pulses once escalated. */
    private val VIBRATION = longArrayOf(0, 400)
    private val URGENT_VIBRATION = longArrayOf(0, 1000, 400, 1000, 400, 1000)

    fun createChannels(context: Context) {
        val normal = NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_watch), NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
            vibrationPattern = VIBRATION
            setSound(null, null)
        }
        val urgent = NotificationChannel(URGENT_CHANNEL_ID, context.getString(R.string.channel_watch_urgent), NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
            vibrationPattern = URGENT_VIBRATION
            setSound(null, null)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(normal, urgent))
    }

    /** Shows [state]; [alert] vibrates (a new alert from the phone), otherwise the update is quiet. */
    fun show(context: Context, state: WatchTaskState, alert: Boolean) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            // Wear OS 4+ needs the runtime permission; the app asks on first open. The card and tile still work.
            Log.w(TAG, "Notifications not allowed on the watch; task ${state.taskId} shows in the app and tile only")
            return
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, if (state.escalated) URGENT_CHANNEL_ID else CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_reminder)
            .setContentTitle(state.title)
            .setContentText(context.getString(R.string.watch_due_now))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setSilent(!alert)
            .setContentIntent(open)
            .addAction(0, context.getString(R.string.watch_done), action(context, ACTION_DONE, state.taskId))
            .addAction(0, context.getString(R.string.watch_missed), action(context, ACTION_MISSED, state.taskId))

        // Ongoing activity: keeps the task on the watch face and in recents until it's resolved.
        OngoingActivity.Builder(context, NOTIFICATION_ID, builder)
            .setStaticIcon(R.drawable.ic_stat_reminder)
            .setTouchIntent(open)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setStatus(Status.Builder().addTemplate(state.title).build())
            .build()
            .apply(context)

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission revoked", e)
        }
    }

    fun clear(context: Context) = NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)

    private fun action(context: Context, action: String, taskId: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, WatchActionReceiver::class.java)
            .setAction(action)
            .setData("stickler-watch://task/$taskId/$action".toUri())
            .putExtra(EXTRA_TASK_ID, taskId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
