package com.isedalabs.stickler.wear.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.isedalabs.stickler.wear.surfaces.WatchSurfaces
import com.isedalabs.stickler.wear.sync.CurrentTaskStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * After a watch reboot or an app update the reminder notification is gone, but the phone's data
 * item is still cached on the watch: show it again, quietly (the alert already happened).
 */
class WatchBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val state = CurrentTaskStore.load(app)
                if (state != null) WatchReminder.show(app, state, alert = false)
                WatchSurfaces.requestUpdate(app)
            } finally {
                pending.finish()
            }
        }
    }
}
