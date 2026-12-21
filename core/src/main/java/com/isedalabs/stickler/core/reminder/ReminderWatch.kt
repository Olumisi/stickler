package com.isedalabs.stickler.core.reminder

import com.isedalabs.stickler.core.data.Task

/**
 * The watch surface (spec: Reminder surfaces, Watch); implemented in `:app` over the Data Layer.
 * Like the pane, it's extra: the phone notification is always posted. The implementation reads
 * the database for the current due task, so the engine only says when something changed.
 */
interface ReminderWatch {
    /** [task] alerted (fired, re-alerted, re-posted): the watch shows the current task and vibrates. */
    fun alert(task: Task, escalated: Boolean)

    /** Something stopped being due, or a quiet change: the watch shows the current task (or nothing) without vibrating. */
    fun refresh()
}
