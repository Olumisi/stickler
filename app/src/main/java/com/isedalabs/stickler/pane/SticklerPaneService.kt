package com.isedalabs.stickler.pane

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.IntentCompat
import com.isedalabs.stickler.core.data.SettingsRepository
import com.isedalabs.stickler.core.data.TaskRepository
import com.isedalabs.stickler.core.data.TaskStatus
import com.isedalabs.stickler.core.data.canSnooze
import com.isedalabs.stickler.core.reminder.PanePolicy
import com.isedalabs.stickler.reminder.AndroidReminderNotifier
import com.isedalabs.stickler.reminder.ReminderIntents
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Hosts the Stickler pane (a `specialUse` foreground service, spec: Android platform constraints).
 *
 * Its foreground notification is the due task's own reminder notification, under the same id, so
 * the user never sees an extra one. After the first start it follows the database, not intents:
 * it shows the pane for the current Due task, moves its notification to the next due task when that
 * one is resolved or snoozed, and stops when nothing is due. Done/Missed/Snooze on the pane send the
 * notification's own action intents, so either surface resolves the task and both clear.
 */
@AndroidEntryPoint
class SticklerPaneService : Service() {

    @Inject lateinit var tasks: TaskRepository
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var notifier: AndroidReminderNotifier

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observing: Job? = null
    private var window: PaneWindow? = null

    /** The task whose notification is the foreground notification, and that notification. */
    private var foregroundId: Long? = null
    private var foregroundNotification: Notification? = null

    /** The newest notification the engine sent for each due task (via [intent]). */
    private val latest = mutableMapOf<Long, Notification>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val taskId = intent?.getLongExtra(EXTRA_TASK_ID, -1L)?.takeIf { it >= 0 }
        val notification = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_NOTIFICATION, Notification::class.java) }
        // The engine's newest notification for that task (normal or escalated, only-alert-once); reusing
        // it keeps a re-promotion from cutting the alert that was just posted short.
        if (taskId != null && notification != null) latest[taskId] = notification
        // A startForegroundService() must be answered with startForeground() straight away; keep the
        // current foreground task if there is one; the database decides which task the pane shows.
        val fgId = foregroundId
        val fgNotification = fgId?.let { latest[it] } ?: foregroundNotification
        val restarted = fgId == null && (taskId == null || notification == null)
        val promoted = when {
            fgId != null && fgNotification != null -> promote(fgId, fgNotification)
            taskId != null && notification != null -> promote(taskId, notification)
            // Sticky restart after the process was killed: no intent. render() adds the window first
            // (Android 15+ needs a visible overlay to allow this), then promotes.
            else -> true
        }
        if (!promoted) {
            stop()
            return START_NOT_STICKY
        }
        // A re-alert: if the pane is shrunk to a bubble, open it again (spec: escalation on the pane).
        if (intent?.getBooleanExtra(EXTRA_ALERT, false) == true) window?.expand()
        if (observing == null) {
            // The emission is only a trigger: render() reads the Due tasks afresh, so a stale emission
            // can't stop the service just after a new task became due.
            observing = scope.launch {
                // The process was killed with the service, and its foreground notification (a due
                // task's own reminder) went with it: re-post every due reminder before anything else,
                // so the notification fallback survives even if the pane can't come back.
                if (restarted) repostDue()
                tasks.observeDue().collect { render() }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        window?.remove()
        window = null
        super.onDestroy()
    }

    private suspend fun render() {
        val due = tasks.getActive().filter { it.status == TaskStatus.Due }
        val current = PanePolicy.currentTask(due)
        if (current == null || !Settings.canDrawOverlays(this)) {
            // Nothing due, or the user turned the overlay permission off: the notification carries on alone.
            stopAndClean()
            return
        }
        latest.keys.retainAll(due.map { it.id }.toSet())
        val canSnooze = current.canSnooze(settings.get().maxSnoozes)
        // A title fix since the engine's last alert: don't let a later re-promotion bring the old title back.
        for (task in due) {
            val cached = latest[task.id] ?: continue
            if (cached.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() != task.title) {
                latest[task.id] = notifier.build(task, task.canSnooze(settings.get().maxSnoozes), silent = false, onlyAlertOnce = true)
            }
        }
        val pane = window ?: PaneWindow(this, ::sendAction).also { window = it }
        if (!pane.show(PaneState(current, canSnooze, moreDue = due.size - 1))) {
            stopAndClean()
            return
        }
        val previous = foregroundId
        // The service's notification is always the pane task's own (spec: Stickler pane rules).
        if (previous != current.id) {
            // Usually the engine has just posted this task's alert: re-post it only-alert-once, never
            // silent, so the alert isn't cut short (see AndroidReminderNotifier.build).
            val forCurrent = latest[current.id] ?: notifier.build(current, canSnooze, silent = false, onlyAlertOnce = true)
            if (!promote(current.id, forCurrent)) {
                stopAndClean()
                return
            }
            if (previous != null) {
                val old = tasks.get(previous)
                if (old?.status == TaskStatus.Due) {
                    // Moving the foreground role may take the old notification down; it's still due, so keep it.
                    notifier.show(old, old.canSnooze(settings.get().maxSnoozes), silent = true)
                } else {
                    // The engine's cancel can't remove a notification while it's the foreground one; do it now.
                    notifier.cancel(previous)
                }
            }
        }
    }

    /** Silently re-posts the reminder notification of every Due task. */
    private suspend fun repostDue() {
        val maxSnoozes = settings.get().maxSnoozes
        tasks.getActive().filter { it.status == TaskStatus.Due }
            .forEach { notifier.show(it, it.canSnooze(maxSnoozes), silent = true) }
    }

    private fun promote(taskId: Long, notification: Notification): Boolean {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        return try {
            ServiceCompat.startForeground(this, taskId.toInt(), notification, type)
            foregroundId = taskId
            foregroundNotification = notification
            true
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException: no exemption right now. The notification stays.
            Log.w(TAG, "Couldn't start the pane in the foreground", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Couldn't start the pane in the foreground", e)
            false
        }
    }

    /**
     * [stop], removing the old foreground notification with the service if its task is no longer
     * Due. The engine's cancel was ignored while the notification belonged to the service, and a
     * cancel right after a detach can race the detach and be refused too (Phase 2b re-test,
     * Blocker 1), so the system removes it as part of stopping. Checked before stopping, because
     * stopping cancels this coroutine.
     */
    private suspend fun stopAndClean() {
        val previous = foregroundId
        val previousDue = previous != null && tasks.get(previous)?.status == TaskStatus.Due
        stop(removeNotification = previous != null && !previousDue)
    }

    /**
     * Removes the pane and stops. The foreground notification is detached unless [removeNotification],
     * so a due task always keeps its notification (the fallback must keep working).
     */
    private fun stop(removeNotification: Boolean = false) {
        window?.remove()
        window = null
        if (foregroundId != null) {
            val mode = if (removeNotification) ServiceCompat.STOP_FOREGROUND_REMOVE else ServiceCompat.STOP_FOREGROUND_DETACH
            ServiceCompat.stopForeground(this, mode)
        }
        foregroundId = null
        foregroundNotification = null
        stopSelf()
    }

    /** Same broadcast as the notification's action button, so both surfaces take one path through the engine. */
    private fun sendAction(taskId: Long, action: String) {
        try {
            ReminderIntents.pendingIntent(this, action, taskId)?.send()
        } catch (e: PendingIntent.CanceledException) {
            Log.w(TAG, "Pane action $action for task $taskId was cancelled", e)
        }
    }

    companion object {
        private const val TAG = "PaneService"
        private const val EXTRA_TASK_ID = "taskId"
        private const val EXTRA_NOTIFICATION = "notification"
        private const val EXTRA_ALERT = "alert"

        fun intent(context: Context, taskId: Long, notification: Notification, alert: Boolean = false): Intent =
            Intent(context, SticklerPaneService::class.java)
                .putExtra(EXTRA_TASK_ID, taskId)
                .putExtra(EXTRA_NOTIFICATION, notification)
                .putExtra(EXTRA_ALERT, alert)
    }
}
