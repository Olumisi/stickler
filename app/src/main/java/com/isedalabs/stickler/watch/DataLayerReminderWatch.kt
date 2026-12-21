package com.isedalabs.stickler.watch

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.isedalabs.stickler.core.data.ReminderEventLog
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.core.data.TaskRepository
import com.isedalabs.stickler.core.data.TaskStatus
import com.isedalabs.stickler.core.reminder.PanePolicy
import com.isedalabs.stickler.core.reminder.ReminderWatch
import com.isedalabs.stickler.core.sync.WatchSync
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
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
    private val events: ReminderEventLog,
) : ReminderWatch {

    /** Conflated: a burst of engine calls collapses into one publish of the latest state. */
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val dataClient by lazy { Wearable.getDataClient(context) }
    private var loggedUnavailable = false

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            for (request in requests) {
                try {
                    publish()
                } catch (e: Exception) {
                    // No Play services, no Wear OS app, a timeout: the phone's own surfaces carry on.
                    // Log the cause once, then quietly (it repeats on every change without a watch).
                    if (!loggedUnavailable) Log.w(TAG, "Couldn't sync with the watch", e) else Log.d(TAG, "Watch sync: ${e.message}")
                    loggedUnavailable = true
                }
            }
        }
    }

    // Both read everything from the database; whether the watch vibrates depends only on the alert
    // time in the event log (WatchSync.stateFor), so it's the same after the app is killed.
    override fun alert(task: Task, escalated: Boolean) {
        requests.trySend(Unit)
    }

    override fun refresh() {
        requests.trySend(Unit)
    }

    /** Runs on [Dispatchers.IO]; `Tasks.await` blocks that thread only. */
    private suspend fun publish() {
        val due = tasks.getActive().filter { it.status == TaskStatus.Due }
        val current = PanePolicy.currentTask(due)
        if (current == null) {
            Tasks.await(dataClient.deleteDataItems(WatchSync.currentUri()), TIMEOUT_S, TimeUnit.SECONDS)
            return
        }
        val state = WatchSync.stateFor(current, due.size, events.forTask(current.id))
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
