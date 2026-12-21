package com.isedalabs.stickler.core.reminder

import com.isedalabs.stickler.core.data.Task

/**
 * The floating Stickler pane; implemented in `:app`. It's an extra surface on top of the
 * notification, never a replacement: the implementation shows nothing when the overlay permission
 * is missing, and clears itself when the task stops being Due.
 */
interface ReminderPane {
    /**
     * [alert]: a re-alert; if the pane is shrunk to a bubble, expand it. [escalated]: the
     * notification just posted used the escalated pattern, so the pane's service keeps that one.
     * [fullScreen]: it also carried the full-screen intent; the service's copy must keep it too.
     */
    fun show(task: Task, canSnooze: Boolean, alert: Boolean = false, escalated: Boolean = false, fullScreen: Boolean = false)
}
