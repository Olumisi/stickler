package com.isedalabs.stickler.core.data

import kotlinx.coroutines.flow.Flow
import java.time.Instant
import javax.inject.Inject

/**
 * The reminder history (spec: Data model, `ReminderEvent`). It drives escalation (re-alerts since
 * the last fire) and the end-of-day review. An interface so the engine can be tested with a fake.
 */
interface ReminderEventLog {
    suspend fun log(taskId: Long, type: ReminderEventType, at: Instant, device: Device = Device.Phone)

    /** A task's events, oldest first. */
    suspend fun forTask(taskId: Long): List<ReminderEvent>

    /** Events for tasks scheduled in [window], oldest first; for the review. */
    fun observeForTasksIn(window: TimeWindow): Flow<List<ReminderEvent>>
}

class RoomReminderEventLog @Inject constructor(private val dao: ReminderEventDao) : ReminderEventLog {
    override suspend fun log(taskId: Long, type: ReminderEventType, at: Instant, device: Device) {
        dao.insert(ReminderEvent(taskId = taskId, type = type, at = at, device = device))
    }

    override suspend fun forTask(taskId: Long): List<ReminderEvent> = dao.getForTask(taskId)

    override fun observeForTasksIn(window: TimeWindow): Flow<List<ReminderEvent>> =
        dao.observeForTasksBetween(window.start, window.end)
}

/** Re-alerts since the task last fired (first fire or end of a snooze), counted from its events. */
fun List<ReminderEvent>.realertsSinceLastFire(): Int {
    val lastFire = indexOfLast { it.type == ReminderEventType.Fired }
    return drop(lastFire + 1).count { it.type == ReminderEventType.Realerted || it.type == ReminderEventType.Escalated }
}
