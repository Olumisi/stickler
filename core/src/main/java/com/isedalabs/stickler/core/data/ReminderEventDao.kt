package com.isedalabs.stickler.core.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import java.time.Instant

@Dao
interface ReminderEventDao {
    @Insert
    suspend fun insert(event: ReminderEvent): Long

    @Query("SELECT * FROM reminder_event WHERE taskId = :taskId ORDER BY at, id")
    suspend fun getForTask(taskId: Long): List<ReminderEvent>

    /** Events of the tasks scheduled in `[start, end)`. */
    @Query(
        "SELECT e.* FROM reminder_event e JOIN task t ON t.id = e.taskId " +
            "WHERE t.scheduledAt >= :start AND t.scheduledAt < :end ORDER BY e.at, e.id",
    )
    fun observeForTasksBetween(start: Instant, end: Instant): Flow<List<ReminderEvent>>
}
