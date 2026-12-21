package com.isedalabs.stickler.wear.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.isedalabs.stickler.core.sync.WatchAction
import com.isedalabs.stickler.wear.R
import com.isedalabs.stickler.wear.sync.PhoneActions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Done/Missed on the watch notification: tell the phone, which clears the task everywhere. */
class WatchActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getLongExtra(WatchReminder.EXTRA_TASK_ID, -1L).takeIf { it > 0 } ?: return
        val action = when (intent.action) {
            WatchReminder.ACTION_DONE -> WatchAction.Done(taskId)
            WatchReminder.ACTION_MISSED -> WatchAction.Missed(taskId)
            else -> return
        }
        val pending = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                WatchActions.perform(context.applicationContext, action)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Shared by the notification actions and the app's buttons. */
object WatchActions {
    /**
     * Sends [action] to the phone. On success the reminder clears here at once; the phone's update
     * (the data item deleted or moved to the next due task) follows within seconds. If the phone
     * can't be reached, the reminder stays and the user is told.
     */
    suspend fun perform(context: Context, action: WatchAction): Boolean {
        val sent = PhoneActions.send(context, action)
        if (sent) {
            WatchReminder.clear(context)
        } else {
            Toast.makeText(context, R.string.watch_phone_unreachable, Toast.LENGTH_LONG).show()
        }
        return sent
    }
}
