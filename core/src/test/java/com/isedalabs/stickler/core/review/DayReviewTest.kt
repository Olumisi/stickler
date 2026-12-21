package com.isedalabs.stickler.core.review

import com.isedalabs.stickler.core.data.Device
import com.isedalabs.stickler.core.data.MissedReason
import com.isedalabs.stickler.core.data.ReminderEvent
import com.isedalabs.stickler.core.data.ReminderEventType
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.core.data.TaskStatus
import com.isedalabs.stickler.core.reminder.AlarmKind
import com.isedalabs.stickler.core.reminder.EditResult
import com.isedalabs.stickler.core.reminder.FakeAlarmScheduler
import com.isedalabs.stickler.core.reminder.FakeEventLog
import com.isedalabs.stickler.core.reminder.FakeNotifier
import com.isedalabs.stickler.core.reminder.FakePane
import com.isedalabs.stickler.core.reminder.FakePlanRepository
import com.isedalabs.stickler.core.reminder.FakeSettingsRepository
import com.isedalabs.stickler.core.reminder.FakeTaskRepository
import com.isedalabs.stickler.core.reminder.MutableClock
import com.isedalabs.stickler.core.reminder.ReminderEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class DayReviewTest {

    private val at = Instant.parse("2026-09-27T09:00:00Z")

    private fun task(id: Long, status: TaskStatus, reason: MissedReason? = null, snoozes: Int = 0, minutes: Long = id) =
        Task(id = id, title = "t$id", scheduledAt = at.plus(Duration.ofMinutes(minutes)), status = status, missedReason = reason, snoozeCount = snoozes)

    private fun snoozed(taskId: Long) = ReminderEvent(taskId = taskId, type = ReminderEventType.Snoozed, at = at, device = Device.Phone)

    @Test
    fun groupsDoneOnTimeDoneLateMissedAndOpen() {
        val tasks = listOf(
            task(1, TaskStatus.Done),
            task(2, TaskStatus.Done, MissedReason.NextTaskDue), // done late
            task(3, TaskStatus.Missed, MissedReason.UserMarked),
            task(4, TaskStatus.Missed, MissedReason.NextTaskDue),
            task(5, TaskStatus.Missed, MissedReason.PlanEnded),
            task(6, TaskStatus.Scheduled),
        )

        val review = buildReview(tasks, emptyList())

        assertEquals(listOf(1L), review.doneOnTime.map { it.task.id })
        assertEquals(listOf(2L), review.doneLate.map { it.task.id })
        assertEquals(MissedReason.NextTaskDue, review.doneLate.single().missedReason)
        assertEquals(listOf(3L, 4L, 5L), review.missed.map { it.task.id })
        assertEquals(listOf(6L), review.open.map { it.task.id })
        assertEquals(1, review.markedMissed)
        assertEquals(1, review.handedOver)
        assertEquals(1, review.planEnded)
        assertEquals(listOf(3L, 4L, 5L), review.unfinished.map { it.id })
    }

    @Test
    fun snoozeCounts_comeFromTheEventLog_withTheTaskCounterAsFallback() {
        val tasks = listOf(task(1, TaskStatus.Done, snoozes = 2), task(2, TaskStatus.Missed, MissedReason.UserMarked, snoozes = 1))
        val events = listOf(snoozed(1), snoozed(1))

        val review = buildReview(tasks, events)

        assertEquals(2, review.items[0].snoozes)
        assertEquals(1, review.items[1].snoozes) // no events logged (e.g. before Phase 3): use the counter
        assertEquals(3, review.totalSnoozes)
    }

    @Test
    fun itemsAreInTimeOrder() {
        val tasks = listOf(task(1, TaskStatus.Done, minutes = 30), task(2, TaskStatus.Done, minutes = 10))

        assertEquals(listOf(2L, 1L), buildReview(tasks, emptyList()).items.map { it.task.id })
    }

    // --- Roll to tomorrow (engine) ---

    private val zone: ZoneId = ZoneOffset.UTC
    private val clock = MutableClock(Instant.parse("2026-09-27T20:00:00Z"))
    private val repo = FakeTaskRepository()
    private val scheduler = FakeAlarmScheduler()
    private val plans = FakePlanRepository()
    private val engine = ReminderEngine(
        repo, scheduler, FakeNotifier(), FakePane(), com.isedalabs.stickler.core.reminder.FakeWatch(),
        FakeSettingsRepository(), FakeEventLog(), plans, clock,
    )

    private suspend fun missedAt(time: String): Long {
        val planId = plans.getOrCreateDayPlan(LocalDate.of(2026, 9, 27), zone)
        return repo.insert(
            Task(planId = planId, title = "Run $time", scheduledAt = Instant.parse("2026-09-27T${time}:00Z"), status = TaskStatus.Missed, missedReason = MissedReason.UserMarked),
        )
    }

    @Test
    fun rollToTomorrow_addsScheduledCopiesAtTheSameLocalTime() = runBlocking {
        val a = missedAt("09:00")
        val b = missedAt("15:30")

        assertEquals(2, engine.rollToTomorrow(listOf(a, b), zone))

        val tomorrowPlan = plans.getOrCreateDayPlan(LocalDate.of(2026, 9, 28), zone)
        val rolled = repo.getActive()
        assertEquals(listOf("2026-09-28T09:00:00Z", "2026-09-28T15:30:00Z"), rolled.map { it.scheduledAt.toString() }.sorted())
        assertTrue(rolled.all { it.planId == tomorrowPlan && it.status == TaskStatus.Scheduled })
        rolled.forEach { assertEquals(it.scheduledAt, scheduler.pending[it.id to AlarmKind.TaskDue]) }
        assertEquals(TaskStatus.Missed, repo.require(a).status) // the original stays for the record
    }

    @Test
    fun rollToTomorrow_twice_doesNotDuplicate() = runBlocking {
        val a = missedAt("09:00")

        engine.rollToTomorrow(listOf(a), zone)
        assertEquals(0, engine.rollToTomorrow(listOf(a), zone))

        assertEquals(1, repo.getActive().size)
    }

    @Test
    fun rollToTomorrow_afterTheRolledCopyIsResolved_stillDoesNotDuplicate() = runBlocking {
        val a = missedAt("09:00")
        engine.rollToTomorrow(listOf(a), zone)
        val copy = repo.getActive().single()
        repo.update(copy.copy(status = TaskStatus.Done))

        assertEquals(0, engine.rollToTomorrow(listOf(a), zone))
    }

    @Test
    fun rollToTomorrow_skipsTasksNotMissed_andTimesAlreadyPast() = runBlocking {
        val missedYesterday = repo.insert(
            Task(title = "old", scheduledAt = Instant.parse("2026-09-26T09:00:00Z"), status = TaskStatus.Missed),
        )
        val planId = plans.getOrCreateDayPlan(LocalDate.of(2026, 9, 27), zone)
        val due = (engine.addTask(Task(planId = planId, title = "later", scheduledAt = clock.now.plusSeconds(60))) as EditResult.Saved).taskId

        assertEquals(0, engine.rollToTomorrow(listOf(missedYesterday, due), zone))
    }

    @Test
    fun rollToTomorrow_keepsLocalTimeAcrossDaylightSaving() = runBlocking {
        // Europe/London leaves summer time on 2026-10-25: 09:00 local is 08:00Z on the 24th, 09:00Z on the 25th.
        val london = ZoneId.of("Europe/London")
        clock.now = Instant.parse("2026-10-24T12:00:00Z")
        val id = repo.insert(Task(title = "x", scheduledAt = Instant.parse("2026-10-24T08:00:00Z"), status = TaskStatus.Missed))

        engine.rollToTomorrow(listOf(id), london)

        assertEquals(Instant.parse("2026-10-25T09:00:00Z"), repo.getActive().single().scheduledAt)
    }
}
