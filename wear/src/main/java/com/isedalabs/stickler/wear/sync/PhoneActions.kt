package com.isedalabs.stickler.wear.sync

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import com.isedalabs.stickler.core.sync.WatchAction
import com.isedalabs.stickler.core.sync.WatchSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Sends Done/Missed to the phone app, which resolves the task everywhere (and so clears the watch). */
object PhoneActions {

    /** Returns true if at least one phone running Stickler received it. */
    suspend fun send(context: Context, action: WatchAction): Boolean = withContext(Dispatchers.IO) {
        try {
            val capability = Tasks.await(
                Wearable.getCapabilityClient(context).getCapability(WatchSync.CAPABILITY_PHONE, CapabilityClient.FILTER_REACHABLE),
                TIMEOUT_S,
                TimeUnit.SECONDS,
            )
            val messages = Wearable.getMessageClient(context)
            val bytes = WatchSync.encodeAction(action)
            capability.nodes.count { node ->
                runCatching {
                    Tasks.await(messages.sendMessage(node.id, WatchSync.PATH_ACTION, bytes), TIMEOUT_S, TimeUnit.SECONDS)
                }.onFailure { Log.w(TAG, "Send to ${node.displayName} failed", it) }.isSuccess
            } > 0
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't reach the phone", e)
            false
        }
    }

    private const val TAG = "PhoneActions"
    private const val TIMEOUT_S = 10L
}
