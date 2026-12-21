package com.isedalabs.stickler.core.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.time.ZoneId

/**
 * A planned task (spec: Data model). All times are UTC instants.
 *
 * [planId] is null only for debug test tasks, which don't belong to a plan.
 * [remindAt] is when the next alarm for this task should fire (first fire, or the end of a
 * snooze); null once the task is Due or resolved. The boot receiver reschedules from it.
 */
@Entity(
    tableName = "task",
    foreignKeys = [
        ForeignKey(entity = Plan::class, parentColumns = ["id"], childColumns = ["planId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("status"), Index("planId"), Index("scheduledAt")],
)
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long? = null,
    val title: String,
    val note: String? = null,
    val scheduledAt: Instant,
    val durationMin: Int? = null,
    val status: TaskStatus = TaskStatus.Scheduled,
    val snoozeCount: Int = 0,
    val missedReason: MissedReason? = null,
    val completedAt: Instant? = null,
    val remindAt: Instant? = null,
)

/** The title can be fixed while the task is still active, even once it's due. */
val Task.canEditTitle: Boolean get() = status.isActive

/**
 * The time is locked once the task's time has come, even if a late (inexact) alarm hasn't marked
 * it Due yet, so editing can't bypass the snooze limit.
 */
fun Task.canEditTime(now: Instant): Boolean = status == TaskStatus.Scheduled && scheduledAt.isAfter(now)

/** Only a task whose time hasn't come can be deleted; a due task is resolved with Done or Missed. */
fun Task.canDelete(now: Instant): Boolean = canEditTime(now)

/** Snoozes per task come from the app-wide setting [maxSnoozes] (default 2); no daily cap. */
fun Task.canSnooze(maxSnoozes: Int): Boolean = snoozeCount < maxSnoozes

/** Missed first, then changed to Done before local midnight (spec: Missed rules); keeps its missedReason. */
val Task.isDoneLate: Boolean get() = status == TaskStatus.Done && missedReason != null

/** A missed task can be changed to Done until the end of its local day (midnight in [zone]). */
fun Task.doneLateDeadline(zone: ZoneId): Instant = dayWindow(scheduledAt.atZone(zone).toLocalDate(), zone).end

fun Task.canMarkDoneLate(now: Instant, zone: ZoneId): Boolean =
    status == TaskStatus.Missed && now.isBefore(doneLateDeadline(zone))

enum class TaskStatus {
    Scheduled, Due, Snoozed, Done, Missed;

    val isActive: Boolean get() = this == Scheduled || this == Due || this == Snoozed
}

enum class MissedReason { UserMarked, NextTaskDue, PlanEnded }
