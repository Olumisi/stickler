package com.isedalabs.stickler.core.reminder

import java.time.Duration

/** Fixed reminder timings (spec: Reminder behaviour design). The user-adjustable ones live in `Settings`. */
object ReminderPolicy {
    /** The default snooze length (`Settings.snoozeMin` default); the engine reads the setting. */
    val SNOOZE: Duration = Duration.ofMinutes(10)
    val REPOST_DELAY: Duration = Duration.ofSeconds(60)

    /** How long a Missed tap can be undone (spec: Missed rules). */
    val UNDO_WINDOW: Duration = Duration.ofSeconds(10)

    /** Phase 1 debug screen: how far ahead the test task is scheduled. */
    val TEST_TASK_DELAY: Duration = Duration.ofMinutes(1)
}
