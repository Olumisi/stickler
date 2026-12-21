package com.isedalabs.stickler.wear.sync

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.isedalabs.stickler.core.sync.WatchSync
import com.isedalabs.stickler.core.sync.WatchTaskState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * The watch's copy of the phone's current due task (the phone is the source of truth). The listener
 * service updates it on every Data Layer change; the app, tile and complication read it, and
 * [load] fills it from the Data Layer's local cache after the process starts.
 */
object CurrentTaskStore {
    private val _state = MutableStateFlow<WatchTaskState?>(null)
    val state: StateFlow<WatchTaskState?> = _state.asStateFlow()

    fun set(state: WatchTaskState?) {
        _state.value = state
    }

    /** Reads the current item from the Data Layer (works offline: items are cached on the watch). */
    suspend fun load(context: Context): WatchTaskState? = withContext(Dispatchers.IO) {
        try {
            val uri = Uri.Builder().scheme("wear").path(WatchSync.PATH_CURRENT).build()
            val items = Tasks.await(Wearable.getDataClient(context).getDataItems(uri), 10, TimeUnit.SECONDS)
            val state = try {
                items.firstOrNull()?.let { WatchSync.decode(DataMapItem.fromDataItem(it).dataMap.toMap()) }
            } finally {
                items.release()
            }
            _state.value = state
            state
        } catch (e: Exception) {
            Log.w("CurrentTaskStore", "Couldn't read the current task", e)
            _state.value
        }
    }
}

fun DataMap.toMap(): Map<String, Any?> = keySet().associateWith { get<Any?>(it) }
