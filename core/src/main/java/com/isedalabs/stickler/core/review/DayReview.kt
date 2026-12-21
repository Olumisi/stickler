package com.isedalabs.stickler.core.review

import com.isedalabs.stickler.core.data.MissedReason
import com.isedalabs.stickler.core.data.ReminderEvent
import com.isedalabs.stickler.core.data.ReminderEventType
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.core.data.TaskStatus
import com.isedalabs.stickler.core.data.isDoneLate

/** How a task ended the day, for the end-of-day review (spec: User stories, flow 6). */
enum class ReviewOutcome { DoneOnTime, DoneLate, Missed, Open }

data class ReviewItem(
    val task: Task,
    val outcome: ReviewOutcome,
    /** Why it was missed (also kept for done-late tasks); null otherwise. */
    val missedReason: MissedReason?,
    /** Times snoozed, from the event log (falls back to the task's counter for tasks without events). */
    val snoozes: Int,
)

data class DayReview(val items: List<ReviewItem>) {
    val doneOnTime: List<ReviewItem> get() = items.filter { it.outcome == ReviewOutcome.DoneOnTime }
    val doneLate: List<ReviewItem> get() = items.filter { it.outcome == ReviewOutcome.DoneLate }
    val missed: List<ReviewItem> get() = items.filter { it.outcome == ReviewOutcome.Missed }

    /** Not finished and not resolved yet (the day isn't over). */
    val open: List<ReviewItem> get() = items.filter { it.outcome == ReviewOutcome.Open }

    val totalSnoozes: Int get() = items.sumOf { it.snoozes }

    /** Tasks that can be rolled to tomorrow: missed and never done. */
    val unfinished: List<Task> get() = missed.map { it.task }

    val markedMissed: Int get() = missed.count { it.missedReason == MissedReason.UserMarked }
    val handedOver: Int get() = missed.count { it.missedReason == MissedReason.NextTaskDue }
    val planEnded: Int get() = missed.count { it.missedReason == MissedReason.PlanEnded }
}

/** Builds the review of [tasks] (one day's tasks, in time order) from their reminder [events]. */
fun buildReview(tasks: List<Task>, events: List<ReminderEvent>): DayReview {
    val snoozesByTask = events.filter { it.type == ReminderEventType.Snoozed }.groupingBy { it.taskId }.eachCount()
    val items = tasks.sortedWith(compareBy({ it.scheduledAt }, { it.id })).map { task ->
        val outcome = when {
            task.isDoneLate -> ReviewOutcome.DoneLate
            task.status == TaskStatus.Done -> ReviewOutcome.DoneOnTime
            task.status == TaskStatus.Missed -> ReviewOutcome.Missed
            else -> ReviewOutcome.Open
        }
        ReviewItem(
            task = task,
            outcome = outcome,
            missedReason = task.missedReason,
            snoozes = snoozesByTask[task.id] ?: task.snoozeCount,
        )
    }
    return DayReview(items)
}
