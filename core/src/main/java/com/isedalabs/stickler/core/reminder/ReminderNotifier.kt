package com.isedalabs.stickler.core.reminder

import com.isedalabs.stickler.core.data.Task

/** Shows and clears the reminder notification for a task; implemented in `:app`. */
interface ReminderNotifier {
    /**
     * Posts or updates the reminder. [silent] updates it without sound, vibration or heads-up;
     * [escalated] uses the stronger pattern (sound plus long vibration, from the notification
     * channel, per the Android 17 background-audio note). [fullScreen] asks for the opt-in
     * full-screen takeover; the implementation adds it only if the system allows full-screen intents.
     */
    fun show(task: Task, canSnooze: Boolean, silent: Boolean = false, escalated: Boolean = false, fullScreen: Boolean = false)

    fun cancel(taskId: Long)

    /** "Marked missed · Undo" for [ReminderPolicy.UNDO_WINDOW] after the user taps Missed. */
    fun showMissedUndo(task: Task)

    fun cancelMissedUndo(taskId: Long)
}
