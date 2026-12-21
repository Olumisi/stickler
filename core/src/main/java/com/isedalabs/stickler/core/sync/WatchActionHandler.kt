package com.isedalabs.stickler.core.sync

import com.isedalabs.stickler.core.data.Device
import com.isedalabs.stickler.core.reminder.ReminderEngine
import javax.inject.Inject

/**
 * Applies a Done/Missed sent from the watch. It takes the same engine path as the phone's own
 * buttons, so the task clears everywhere; the event is logged with device = Watch.
 */
class WatchActionHandler @Inject constructor(private val engine: ReminderEngine) {

    /** Returns false for a malformed message. */
    suspend fun handle(message: ByteArray): Boolean {
        when (val action = WatchSync.decodeAction(message) ?: return false) {
            is WatchAction.Done -> engine.onDone(action.taskId, Device.Watch)
            is WatchAction.Missed -> engine.onMissed(action.taskId, Device.Watch)
        }
        return true
    }
}
