package com.isedalabs.stickler.core.reminder

import com.isedalabs.stickler.core.data.Task

/**
 * The floating Stickler pane; implemented in `:app`. It's an extra surface on top of the
 * notification, never a replacement: the implementation shows nothing when the overlay permission
 * is missing, and clears itself when the task stops being Due.
 */
interface ReminderPane {
    fun show(task: Task, canSnooze: Boolean)
}
