package com.isedalabs.stickler.core.reminder

import com.isedalabs.stickler.core.data.Device
import com.isedalabs.stickler.core.data.MissedReason
import com.isedalabs.stickler.core.data.PlanRepository
import com.isedalabs.stickler.core.data.canMarkDoneLate
import com.isedalabs.stickler.core.data.ReminderEventLog
import com.isedalabs.stickler.core.data.ReminderEventType
import com.isedalabs.stickler.core.data.SettingsRepository
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.core.data.TaskRepository
import com.isedalabs.stickler.core.data.TaskStatus
import com.isedalabs.stickler.core.data.canDelete
import com.isedalabs.stickler.core.data.canEditTime
import com.isedalabs.stickler.core.data.canEditTitle
import com.isedalabs.stickler.core.data.canSnooze
import com.isedalabs.stickler.core.data.realertsSinceLastFire
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** Debug: the task [ReminderEngine.createTestTask] created and when its alarm fires. */
data class TestTaskScheduled(val taskId: Long, val at: Instant, val result: ScheduleResult)

/** Outcome of adding or editing a task. */
sealed interface EditResult {
    /** Stored; [schedule] is the alarm result, or null if the alarm didn't change (title-only edit). */
    data class Saved(val taskId: Long, val schedule: ScheduleResult?) : EditResult

    /** The requested time isn't in the future. */
    data object TimeInPast : EditResult

    /** The task's state doesn't allow this change (see `canEditTitle`, `canEditTime`). */
    data object NotAllowed : EditResult

    data object NotFound : EditResult
}

/**
 * Owns every reminder state change (spec: Reminder behaviour design). Handlers reload the task and
 * ignore events that no longer apply (e.g. a repost alarm for a task already marked Done), so stale
 * intents are harmless. Every reminder action is written to the [events] log, which also drives
 * escalation: the re-alerts since the task last fired decide whether the next one is escalated.
 *
 * Alarms and notification actions (receivers, on a background thread) and the UI can call in at
 * the same moment, so each public method holds [mutex] for its whole read-modify-write. The lock
 * isn't reentrant: public methods call only private `...Locked` bodies, never each other.
 */
@Singleton
class ReminderEngine @Inject constructor(
    private val tasks: TaskRepository,
    private val scheduler: AlarmScheduler,
    private val notifier: ReminderNotifier,
    private val pane: ReminderPane,
    private val watch: ReminderWatch,
    private val settings: SettingsRepository,
    private val events: ReminderEventLog,
    private val plans: PlanRepository,
    private val clock: Clock,
) {
    private val mutex = Mutex()

    /** Debug: creates a task due [delay] from now and schedules it. */
    suspend fun createTestTask(
        delay: Duration = ReminderPolicy.TEST_TASK_DELAY,
        title: String = "Test task",
    ): TestTaskScheduled = mutex.withLock {
        val at = clock.instant().plus(delay)
        val id = tasks.insert(Task(title = title, scheduledAt = at, remindAt = at))
        TestTaskScheduled(id, at, scheduler.schedule(id, at, AlarmKind.TaskDue))
    }

    /** Stores a new task and schedules its alarm. Only future times are accepted. */
    suspend fun addTask(task: Task): EditResult = mutex.withLock {
        if (!task.scheduledAt.isAfter(clock.instant())) return@withLock EditResult.TimeInPast
        val id = tasks.insert(
            task.copy(id = 0, title = task.title.trim(), status = TaskStatus.Scheduled, snoozeCount = 0, remindAt = task.scheduledAt),
        )
        EditResult.Saved(id, scheduler.schedule(id, task.scheduledAt, AlarmKind.TaskDue))
    }

    /**
     * Changes a task's title and time. The title can change while the task is active; the time
     * only before its time has come (otherwise moving it would bypass the snooze limit).
     */
    suspend fun editTask(taskId: Long, title: String, scheduledAt: Instant): EditResult = mutex.withLock {
        val task = tasks.get(taskId) ?: return@withLock EditResult.NotFound
        if (!task.canEditTitle) return@withLock EditResult.NotAllowed
        if (scheduledAt == task.scheduledAt) {
            val renamed = task.copy(title = title.trim())
            tasks.update(renamed)
            // A title fix isn't a new alert, so update the notification silently.
            if (renamed.status == TaskStatus.Due) show(renamed, silent = true)
            return@withLock EditResult.Saved(taskId, null)
        }
        val now = clock.instant()
        if (!task.canEditTime(now)) return@withLock EditResult.NotAllowed
        if (!scheduledAt.isAfter(now)) return@withLock EditResult.TimeInPast
        tasks.update(task.copy(title = title.trim(), scheduledAt = scheduledAt, remindAt = scheduledAt))
        // Same (task, kind) PendingIntent, so this replaces the old alarm.
        EditResult.Saved(taskId, scheduler.schedule(taskId, scheduledAt, AlarmKind.TaskDue))
    }

    /** Deletes a task whose time hasn't come yet, with its alarms. Returns false if not allowed. */
    suspend fun deleteTask(taskId: Long): Boolean = mutex.withLock {
        val task = tasks.get(taskId) ?: return@withLock false
        if (!task.canDelete(clock.instant())) return@withLock false
        cancelReminders(taskId)
        tasks.delete(task)
        true
    }

    suspend fun onTaskDue(taskId: Long) = mutex.withLock { taskDueLocked(taskId) }

    /** Done from the phone (notification, pane, Now screen) or, with [device] Watch, from the watch. */
    suspend fun onDone(taskId: Long, device: Device = Device.Phone) = mutex.withLock {
        resolveLocked(taskId, ReminderEventType.Done, device) {
            it.copy(status = TaskStatus.Done, completedAt = clock.instant(), remindAt = null)
        }
    }

    /**
     * The user marked the task Missed: clear it everywhere and offer Undo for [ReminderPolicy.UNDO_WINDOW].
     * Returns false if there was nothing to mark (already resolved or gone), so no Undo is offered.
     */
    suspend fun onMissed(taskId: Long, device: Device = Device.Phone): Boolean = mutex.withLock {
        val missed = resolveLocked(taskId, ReminderEventType.MarkedMissed, device) {
            it.copy(status = TaskStatus.Missed, missedReason = MissedReason.UserMarked, remindAt = null)
        }
        if (missed != null) notifier.showMissedUndo(missed)
        missed != null
    }

    /**
     * Undoes a Missed tap within [ReminderPolicy.UNDO_WINDOW]: the task is Due again, without a new
     * alert, and its re-alerts carry on. Refused once the window has passed, for an automatic Missed,
     * or if a later task has become due meanwhile (the handover rule would mark it Missed again).
     */
    suspend fun undoMissed(taskId: Long): Boolean = mutex.withLock {
        notifier.cancelMissedUndo(taskId)
        val task = tasks.get(taskId) ?: return@withLock false
        if (task.status != TaskStatus.Missed || task.missedReason != MissedReason.UserMarked) return@withLock false
        val now = clock.instant()
        val markedAt = events.forTask(taskId).lastOrNull { it.type == ReminderEventType.MarkedMissed }?.at
            ?: return@withLock false
        if (Duration.between(markedAt, now) > ReminderPolicy.UNDO_WINDOW) return@withLock false
        if (laterTaskDue(task, tasks.getActive())) return@withLock false
        if (planEnded(task, now)) return@withLock false
        val due = task.copy(status = TaskStatus.Due, missedReason = null, completedAt = null)
        tasks.update(due)
        val canSnooze = canSnooze(due)
        notifier.show(due, canSnooze, silent = true)
        pane.show(due, canSnooze)
        watch.refresh()
        log(taskId, ReminderEventType.Undone)
        scheduleRealert(taskId, settings.get().realertIntervalMin)
        schedulePlanEnd(due)
        true
    }

    /**
     * Changes a Missed task to Done, until the end of its local day in [zone] (spec: Missed rules).
     * It keeps its missedReason, so the review shows it as done late.
     */
    suspend fun markDoneLate(taskId: Long, zone: java.time.ZoneId): Boolean = mutex.withLock {
        val task = tasks.get(taskId) ?: return@withLock false
        val now = clock.instant()
        if (!task.canMarkDoneLate(now, zone)) return@withLock false
        tasks.update(task.copy(status = TaskStatus.Done, completedAt = now))
        notifier.cancelMissedUndo(taskId)
        log(taskId, ReminderEventType.DoneLate)
        true
    }

    /**
     * Rolls missed tasks to tomorrow (spec: Review): each becomes a new Scheduled task in the plan for
     * the day after its own local day, at the same local time. The missed original stays as it is,
     * for the record. Skipped: tasks that aren't Missed, ones whose new time has already passed, and
     * ones already rolled (the same title and time is already planned). Returns how many were added.
     */
    suspend fun rollToTomorrow(taskIds: List<Long>, zone: java.time.ZoneId): Int = mutex.withLock {
        val now = clock.instant()
        var added = 0
        for (id in taskIds) {
            val task = tasks.get(id) ?: continue
            if (task.status != TaskStatus.Missed) continue
            val target = task.scheduledAt.atZone(zone).plusDays(1)
            val at = target.toInstant()
            if (!at.isAfter(now)) continue
            val planId = plans.getOrCreateDayPlan(target.toLocalDate(), zone)
            // Any task already at that time with that title, whatever its state, counts as rolled.
            val targetDay = com.isedalabs.stickler.core.data.dayWindow(target.toLocalDate(), zone)
            val alreadyRolled = tasks.getIn(targetDay).any { it.title == task.title && it.scheduledAt == at }
            if (alreadyRolled) continue
            val newId = tasks.insert(
                Task(planId = planId, title = task.title, note = task.note, scheduledAt = at, durationMin = task.durationMin, remindAt = at),
            )
            scheduler.schedule(newId, at, AlarmKind.TaskDue)
            added++
        }
        added
    }

    /** The plan window ended: an unresolved task is marked Missed (PlanEnded). */
    suspend fun onPlanEnd(taskId: Long) = mutex.withLock {
        val task = tasks.get(taskId) ?: return@withLock
        if (task.status.isActive && planEnded(task, clock.instant())) autoMiss(task, MissedReason.PlanEnded)
    }

    /** Returns false if the task isn't Due or has used all its snoozes. */
    suspend fun onSnooze(taskId: Long): Boolean = mutex.withLock {
        val task = tasks.get(taskId) ?: return@withLock false
        val current = settings.get()
        if (task.status != TaskStatus.Due || !task.canSnooze(current.maxSnoozes)) return@withLock false
        val until = clock.instant().plus(Duration.ofMinutes(current.snoozeMin.toLong()))
        tasks.update(task.copy(status = TaskStatus.Snoozed, snoozeCount = task.snoozeCount + 1, remindAt = until))
        scheduler.cancel(taskId, AlarmKind.Repost)
        scheduler.cancel(taskId, AlarmKind.Realert)
        notifier.cancel(taskId)
        scheduler.schedule(taskId, until, AlarmKind.TaskDue)
        watch.refresh()
        log(taskId, ReminderEventType.Snoozed)
        true
    }

    /** The user swiped the notification away: bring it back after [ReminderPolicy.REPOST_DELAY]. */
    suspend fun onDismissed(taskId: Long) = mutex.withLock {
        val task = tasks.get(taskId) ?: return@withLock
        if (task.status != TaskStatus.Due) return@withLock
        scheduler.schedule(taskId, clock.instant().plus(ReminderPolicy.REPOST_DELAY), AlarmKind.Repost)
        log(taskId, ReminderEventType.Dismissed)
    }

    suspend fun onRepost(taskId: Long) = mutex.withLock {
        val task = tasks.get(taskId) ?: return@withLock
        if (task.status != TaskStatus.Due) return@withLock
        show(task)
        log(taskId, ReminderEventType.Reposted)
    }

    /**
     * The re-alert alarm: while the task is still Due, alert again on the notification and the pane
     * (expanding a bubble), and schedule the next one. Once [Settings.escalateAfter] re-alerts have
     * been ignored since the task last fired, each further one is Escalated: the stronger pattern.
     */
    suspend fun onRealert(taskId: Long) = mutex.withLock {
        val task = tasks.get(taskId) ?: return@withLock
        if (task.status != TaskStatus.Due) return@withLock
        val current = settings.get()
        val escalated = events.forTask(taskId).realertsSinceLastFire() >= current.escalateAfter
        // Logged before showing: the watch takes its alert time from this event.
        log(taskId, if (escalated) ReminderEventType.Escalated else ReminderEventType.Realerted)
        show(task, escalated = escalated, alert = true)
        scheduleRealert(taskId, current.realertIntervalMin)
    }

    /**
     * The app came to the foreground: bring back every due task's surfaces, in case the pane's
     * service was killed. Its foreground notification is the task's own reminder notification, so a
     * crash or kill of the service takes that notification with it; re-post each one (silently, it's
     * not a new alert), then (re)start the pane for the current task.
     */
    suspend fun restoreSurfaces() = mutex.withLock {
        val due = tasks.getActive().filter { it.status == TaskStatus.Due }
        for (task in due) notifier.show(task, canSnooze(task), silent = true)
        watch.refresh()
        val current = PanePolicy.currentTask(due) ?: return@withLock
        pane.show(current, canSnooze(current))
    }

    /** After boot, app update or an exact-alarm permission change: restore alarms and notifications. */
    suspend fun rescheduleAll() = mutex.withLock {
        val now = clock.instant()
        // Oldest first, so when several came due while the phone was off, the handover leaves the latest.
        for (stale in tasks.getActive().sortedWith(compareBy<Task>({ it.scheduledAt }, { it.id }))) {
            // Re-read: an earlier iteration's handover may have resolved it.
            val task = tasks.get(stale.id)?.takeIf { it.status.isActive } ?: continue
            if (task.status != TaskStatus.Scheduled && planEnded(task, now)) {
                autoMiss(task, MissedReason.PlanEnded)
                continue
            }
            if (task.status != TaskStatus.Scheduled) schedulePlanEnd(task)
            when (task.status) {
                TaskStatus.Scheduled, TaskStatus.Snoozed -> {
                    val at = task.remindAt ?: task.scheduledAt
                    if (at.isAfter(now)) scheduler.schedule(task.id, at, AlarmKind.TaskDue) else taskDueLocked(task.id)
                }
                TaskStatus.Due -> {
                    show(task)
                    // Alarms don't survive a reboot; carry on re-alerting from now.
                    scheduleRealert(task.id, settings.get().realertIntervalMin)
                }
                TaskStatus.Done, TaskStatus.Missed -> Unit
            }
        }
    }

    private suspend fun taskDueLocked(taskId: Long) {
        val task = tasks.get(taskId) ?: return
        when (task.status) {
            TaskStatus.Scheduled, TaskStatus.Snoozed -> {
                val now = clock.instant()
                if (planEnded(task, now)) {
                    autoMiss(task, MissedReason.PlanEnded)
                    return
                }
                val active = tasks.getActive()
                // A late alarm (inexact, or a snooze ending) for a task a later one has already replaced.
                if (laterTaskDue(task, active)) {
                    autoMiss(task, MissedReason.NextTaskDue)
                    return
                }
                handOverFrom(task, active, now)
                val due = task.copy(status = TaskStatus.Due, remindAt = null)
                tasks.update(due)
                log(taskId, ReminderEventType.Fired) // before show: see onRealert
                show(due)
                scheduleRealert(taskId, settings.get().realertIntervalMin)
                schedulePlanEnd(due)
            }
            TaskStatus.Due -> show(task)
            TaskStatus.Done, TaskStatus.Missed -> Unit
        }
    }

    /**
     * Hand over (spec: Missed rules): [next] is becoming due, so every unresolved task scheduled
     * strictly earlier is marked Missed (NextTaskDue), snoozed ones included. Tasks due at the same
     * time don't hand over to each other. A Scheduled task counts only once its time has passed
     * (its alarm is merely late).
     */
    private suspend fun handOverFrom(next: Task, active: List<Task>, now: Instant) {
        for (earlier in active) {
            if (earlier.id == next.id || !earlier.scheduledAt.isBefore(next.scheduledAt)) continue
            val unresolved = when (earlier.status) {
                TaskStatus.Due, TaskStatus.Snoozed -> true
                TaskStatus.Scheduled -> !earlier.scheduledAt.isAfter(now)
                TaskStatus.Done, TaskStatus.Missed -> false
            }
            if (unresolved) autoMiss(earlier, MissedReason.NextTaskDue)
        }
    }

    private fun laterTaskDue(task: Task, active: List<Task>): Boolean =
        active.any { it.id != task.id && it.status == TaskStatus.Due && it.scheduledAt.isAfter(task.scheduledAt) }

    private suspend fun autoMiss(task: Task, reason: MissedReason) {
        tasks.update(task.copy(status = TaskStatus.Missed, missedReason = reason, remindAt = null))
        cancelReminders(task.id)
        log(task.id, ReminderEventType.AutoMissed)
    }

    /** Whether [task]'s plan window has ended. Tasks without a plan (debug) never plan-end. */
    private suspend fun planEnded(task: Task, now: Instant): Boolean {
        val end = task.planId?.let { plans.get(it) }?.endDate ?: return false
        return !now.isBefore(end)
    }

    /** The alarm that marks the task Missed when its plan window ends, if it has a plan. */
    private suspend fun schedulePlanEnd(task: Task) {
        val end = task.planId?.let { plans.get(it) }?.endDate ?: return
        scheduler.schedule(task.id, end, AlarmKind.PlanEnd)
    }

    /** Returns the resolved task, or null if there was nothing to resolve. */
    private suspend fun resolveLocked(
        taskId: Long,
        event: ReminderEventType,
        device: Device,
        transform: (Task) -> Task,
    ): Task? {
        val task = tasks.get(taskId)
        if (task == null) {
            // Done/Missed from a notification whose task no longer exists: still clear it.
            cancelReminders(taskId)
            return null
        }
        if (!task.status.isActive) {
            // Already resolved, e.g. a leftover notification's button: just make sure it's cleared.
            cancelReminders(taskId)
            return null
        }
        val resolved = transform(task)
        tasks.update(resolved)
        cancelReminders(taskId)
        log(taskId, event, device)
        return resolved
    }

    /** Clears every alarm and the notification; the watch then shows whatever is still due (or nothing). */
    private fun cancelReminders(taskId: Long) {
        AlarmKind.entries.forEach { scheduler.cancel(taskId, it) }
        notifier.cancel(taskId)
        watch.refresh()
    }

    private fun scheduleRealert(taskId: Long, intervalMin: Int) {
        scheduler.schedule(taskId, clock.instant().plus(Duration.ofMinutes(intervalMin.toLong())), AlarmKind.Realert)
    }

    private suspend fun log(taskId: Long, type: ReminderEventType, device: Device = Device.Phone) =
        events.log(taskId, type, clock.instant(), device)

    /** Snoozes per task come from the app-wide setting (default 2). */
    private suspend fun canSnooze(task: Task) = task.canSnooze(settings.get().maxSnoozes)

    /**
     * The notification is always posted, pane or not: it's the fallback when the overlay permission
     * is missing or the phone is locked, and the pane's foreground service reuses it. A silent update
     * (title fix) doesn't need the pane: it follows the database on its own.
     */
    private suspend fun show(task: Task, silent: Boolean = false, escalated: Boolean = false, alert: Boolean = false) {
        val canSnooze = canSnooze(task)
        // Takeover only on alerts (fire, re-alert, re-post), never on quiet updates; opt-in setting.
        val fullScreen = !silent && settings.get().fullScreenEnabled
        notifier.show(task, canSnooze, silent, escalated, fullScreen)
        if (silent) {
            watch.refresh()
        } else {
            pane.show(task, canSnooze, alert, escalated, fullScreen)
            // Spec ladder: the watch vibrates at the task time and on each re-alert.
            watch.alert(task, escalated)
        }
    }
}
