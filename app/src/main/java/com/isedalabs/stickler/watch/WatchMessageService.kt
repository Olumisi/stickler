package com.isedalabs.stickler.watch

import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.isedalabs.stickler.core.sync.WatchActionHandler
import com.isedalabs.stickler.core.sync.WatchSync
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

/**
 * Done/Missed tapped on the watch. Play services starts this service when a message arrives, even
 * with the phone app closed, and calls it on a background thread, so blocking on the engine is fine.
 */
@AndroidEntryPoint
class WatchMessageService : WearableListenerService() {

    @Inject lateinit var handler: WatchActionHandler

    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WatchSync.PATH_ACTION) return
        val handled = runBlocking { handler.handle(event.data) }
        if (!handled) Log.w(TAG, "Ignored a malformed watch action")
    }

    private companion object {
        const val TAG = "WatchMessageService"
    }
}
