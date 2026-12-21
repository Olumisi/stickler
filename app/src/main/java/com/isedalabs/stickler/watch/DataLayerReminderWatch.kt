package com.isedalabs.stickler.watch

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.core.data.TaskRepository
import com.isedalabs.stickler.core.data.TaskStatus
import com.isedalabs.stickler.core.reminder.PanePolicy
import com.isedalabs.stickler.core.reminder.ReminderWatch
import com.isedalabs.stickler.core.sync.WatchSync
import com.isedalabs.stickler.core.sync.WatchTaskState
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Instant
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Publishes the current due task to the watch as the data item [WatchSync.PATH_CURRENT], or deletes
 * it when nothing is due (spec: Watch surface; the phone is the source of truth). The watch app
 * reacts to the change: it vibrates when `alertAt` is new, and updates its card, tile and complication.
 *
 * Requests are queued and applied in order on one background coroutine, reading the database
 * afresh each time, so a burst of engine calls ends with the watch showing the latest state. With no
 * watch paired, the Data Layer simply keeps the item; nothing fails.
 */
@Singleton
class DataLayerReminderWatch @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val tasks: TaskRepository,
    private val clock: Clock,
) : ReminderWatch {

    private sealed interface Request {
        data class Alert(val taskId: Long, val escalated: Boolean, val at: Instant) : Request
        data object Refresh : Request
    }

    private val requests = Channel<Request>(Channel.UNLIMITED)
    private val dataClient by lazy { Wearable.getDataClient(context) }

    /** The alert the watch last saw; a quiet refresh keeps it so the watch doesn't vibrate again. */
    private var lastAlert: Pair<Long, Instant>? = null
    private var lastEscalated = false

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (request in requests) {
                try {
                    publish(request)
                } catch (e: Exception) {
                    // No Play services, no watch app, a timeout: the phone's own surfaces carry on.
                    Log.w(TAG, "Couldn't sync with the watch", e)
                }
            }
        }
    }

    override fun alert(task: Task, escalated: Boolean) {
        requests.trySend(Request.Alert(task.id, escalated, clock.instant()))
    }

    override fun refresh() {
        requests.trySend(Request.Refresh)
    }

    /** Runs on [Dispatchers.IO]; `Tasks.await` blocks that thread only. */
    private suspend fun publish(request: Request) {
        if (request is Request.Alert) {
            lastAlert = request.taskId to request.at
            lastEscalated = request.escalated
        }
        val due = tasks.getActive().filter { it.status == TaskStatus.Due }
        val current = PanePolicy.currentTask(due)
        if (current == null) {
            lastAlert = null
            Tasks.await(dataClient.deleteDataItems(WatchSync.currentUri()), TIMEOUT_S, TimeUnit.SECONDS)
            return
        }
        // The alert time only counts for the task it belongs to; a switch to another task without an
        // alert (e.g. the newer one was resolved) shows it quietly with its own due time.
        val (alertTask, alertAt) = lastAlert ?: (current.id to current.scheduledAt)
        val state = WatchTaskState(
            taskId = current.id,
            title = current.title,
            scheduledAt = current.scheduledAt,
            moreDue = due.size - 1,
            alertAt = if (alertTask == current.id) alertAt else current.scheduledAt,
            escalated = alertTask == current.id && lastEscalated,
        )
        val put = PutDataMapRequest.create(WatchSync.PATH_CURRENT)
        put.dataMap.putAll(WatchSync.encode(state).toDataMap())
        // Urgent: deliver now rather than in the next batch, so the watch vibrates on time.
        Tasks.await(dataClient.putDataItem(put.asPutDataRequest().setUrgent()), TIMEOUT_S, TimeUnit.SECONDS)
    }

    private companion object {
        const val TAG = "WatchSync"
        const val TIMEOUT_S = 10L
    }
}

/** The item's URI without a host (`wear:` + path), which matches it on any node. */
internal fun WatchSync.currentUri(): android.net.Uri =
    android.net.Uri.Builder().scheme("wear").path(PATH_CURRENT).build()

internal fun Map<String, Any>.toDataMap(): DataMap = DataMap().also { map ->
    forEach { (key, value) ->
        when (value) {
            is Long -> map.putLong(key, value)
            is Int -> map.putInt(key, value)
            is String -> map.putString(key, value)
            is Boolean -> map.putBoolean(key, value)
            else -> error("Unsupported value for $key: $value")
        }
    }
}
