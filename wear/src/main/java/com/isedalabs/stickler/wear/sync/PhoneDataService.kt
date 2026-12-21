package com.isedalabs.stickler.wear.sync

import android.content.Context
import androidx.core.content.edit
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import com.isedalabs.stickler.core.sync.WatchSync
import com.isedalabs.stickler.core.sync.WatchTaskState
import com.isedalabs.stickler.wear.reminder.WatchReminder
import com.isedalabs.stickler.wear.surfaces.WatchSurfaces

/**
 * The phone published a new current task, or deleted it. Play services starts this service for
 * Data Layer changes even when the watch app isn't running. A change in `alertAt` is a new alert
 * (fire or re-alert on the phone), so the watch vibrates; anything else is a quiet update.
 */
class PhoneDataService : WearableListenerService() {

    override fun onDataChanged(events: DataEventBuffer) {
        events.filter { it.dataItem.uri.path == WatchSync.PATH_CURRENT }.forEach { event ->
            when (event.type) {
                DataEvent.TYPE_CHANGED -> {
                    val state = WatchSync.decode(DataMapItem.fromDataItem(event.dataItem).dataMap.toMap()) ?: return@forEach
                    apply(this, state)
                }
                DataEvent.TYPE_DELETED -> apply(this, null)
            }
        }
    }

    companion object {
        private const val PREFS = "watch_sync"
        private const val KEY_LAST_ALERT = "lastAlert"

        /** Updates every watch surface for [state] (null: nothing due). */
        fun apply(context: Context, state: WatchTaskState?) {
            CurrentTaskStore.set(state)
            if (state == null) {
                WatchReminder.clear(context)
            } else {
                WatchReminder.show(context, state, alert = isNewAlert(context, state))
            }
            WatchSurfaces.requestUpdate(context)
        }

        /** Remembered across process restarts, so a re-delivered item doesn't vibrate twice. */
        private fun isNewAlert(context: Context, state: WatchTaskState): Boolean {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val key = "${state.taskId}@${state.alertAt.toEpochMilli()}"
            if (prefs.getString(KEY_LAST_ALERT, null) == key) return false
            prefs.edit { putString(KEY_LAST_ALERT, key) }
            return true
        }
    }
}
