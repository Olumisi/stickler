package com.isedalabs.stickler.core.reminder

import com.isedalabs.stickler.core.data.MissedReason
import com.isedalabs.stickler.core.data.ReminderEventType.AutoMissed
import com.isedalabs.stickler.core.data.ReminderEventType.Done
import com.isedalabs.stickler.core.data.ReminderEventType.DoneLate
import com.isedalabs.stickler.core.data.ReminderEventType.Fired
import com.isedalabs.stickler.core.data.ReminderEventType.MarkedMissed
import com.isedalabs.stickler.core.data.ReminderEventType.Undone
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.core.data.TaskStatus
import com.isedalabs.stickler.core.data.canMarkDoneLate
import com.isedalabs.stickler.core.data.isDoneLate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Missed, the automatic handover, plan end, Undo and done late (spec: Missed rules, Phase 3). */
class MissedRulesTest {

    private val zone = ZoneOffset.UTC
    private val start = Instant.parse("2026-09-27T14:00:00Z")
    private val planEnd = Instant.parse("2026-09-28T00:00:00Z")
    private val clock = MutableClock(start)
    private val repo = FakeTaskRepository()
    private val scheduler = FakeAlarmScheduler()
    private val notifier = FakeNotifier()
    private val settings = FakeSettingsRepository()
    private val pane = FakePane()
    private val events = FakeEventLog()
    private val plans = FakePlanRepository()
    private val watch = FakeWatch()
    private val engine = ReminderEngine(repo, scheduler, notifier, pane, watch, settings, events, plans, clock)

    private fun test(block: suspend () -> Unit) = runBlocking { block() }

    /** A task in today's plan, [minutes] after [start]. */
    private suspend fun planned(minutes: Long): Long {
        val planId = plans.getOrCreateDayPlan(LocalDate.of(2026, 9, 27), zone)
        val task = Task(planId = planId, title = "t$minutes", scheduledAt = start.plus(Duration.ofMinutes(minutes)))
        return (engine.addTask(task) as EditResult.Saved).taskId
    }

    /** Moves the clock to the task's time (never backwards) and fires its alarm. */
    private suspend fun fire(id: Long) {
        val at = repo.require(id).remindAt ?: repo.require(id).scheduledAt
        if (at.isAfter(clock.now)) clock.now = at
        engine.onTaskDue(id)
    }

    private fun status(id: Long) = repo.require(id).status
    private fun reason(id: Long) = repo.require(id).missedReason

    // --- Automatic handover ---

    @Test
    fun laterTaskDue_marksEarlierDueTaskMissed_andTakesOver() = test {
        val a = planned(10)
        val b = planned(30)
        fire(a)

        fire(b)

        assertEquals(TaskStatus.Missed, status(a))
        assertEquals(MissedReason.NextTaskDue, reason(a))
        assertEquals(listOf(Fired, AutoMissed), events.types(a))
        assertFalse(a in notifier.showing)
        assertTrue(scheduler.pending.keys.none { it.first == a })
        assertEquals(TaskStatus.Due, status(b))
        assertTrue(b in notifier.showing)
        assertEquals(b, pane.shown.last().first)
    }

    @Test
    fun handover_includesSnoozedTasks_andCancelsTheirSnoozeAlarm() = test {
        val a = planned(10)
        val b = planned(15)
        fire(a)
        engine.onSnooze(a) // would come back at +20

        fire(b)

        assertEquals(TaskStatus.Missed, status(a))
        assertEquals(MissedReason.NextTaskDue, reason(a))
        assertNull(scheduler.pending[a to AlarmKind.TaskDue])
    }

    @Test
    fun tasksDueAtTheSameTime_dontHandOver() = test {
        val a = planned(10)
        val b = planned(10)

        fire(a)
        fire(b)

        assertEquals(TaskStatus.Due, status(a))
        assertEquals(TaskStatus.Due, status(b))
        assertFalse(AutoMissed in events.types(a))
    }

    @Test
    fun handover_marksEarlierTaskWhoseAlarmIsLate() = test {
        val a = planned(10)
        val b = planned(20)
        // a's inexact alarm hasn't arrived yet when b's fires.

        fire(b)

        assertEquals(TaskStatus.Missed, status(a))
        assertEquals(MissedReason.NextTaskDue, reason(a))
        assertNull(scheduler.pending[a to AlarmKind.TaskDue])
    }

    @Test
    fun handover_leavesFutureAndResolvedTasksAlone() = test {
        val done = planned(5)
        val due = planned(10)
        val later = planned(60)
        fire(done)
        engine.onDone(done)

        fire(due)

        assertEquals(TaskStatus.Done, status(done))
        assertEquals(TaskStatus.Scheduled, status(later))
        assertEquals(TaskStatus.Due, status(due))
    }

    @Test
    fun lateAlarm_forEarlierTask_afterLaterOneIsDue_marksItMissedWithoutShowing() = test {
        val a = planned(10)
        val b = planned(20)
        // b fires first (a's alarm was delayed and a was somehow still unresolved), then a's alarm lands.
        clock.now = start.plus(Duration.ofMinutes(20))
        engine.onTaskDue(b)
        repo.update(repo.require(a).copy(status = TaskStatus.Scheduled, missedReason = null)) // a not handed over
        notifier.showCount = 0

        engine.onTaskDue(a)

        assertEquals(TaskStatus.Missed, status(a))
        assertEquals(MissedReason.NextTaskDue, reason(a))
        assertEquals(0, notifier.showCount)
        assertEquals(TaskStatus.Due, status(b))
    }

    @Test
    fun handover_afterReboot_keepsOnlyTheLatestDueTask() = test {
        val a = planned(10)
        val b = planned(20)
        val c = planned(30)
        scheduler.pending.clear()
        clock.now = start.plus(Duration.ofMinutes(40)) // phone was off for all three

        engine.rescheduleAll()

        assertEquals(TaskStatus.Missed, status(a))
        assertEquals(TaskStatus.Missed, status(b))
        assertEquals(TaskStatus.Due, status(c))
        assertEquals(setOf(c), notifier.showing.keys)
    }

    // --- Plan end ---

    @Test
    fun firing_schedulesPlanEnd_atThePlanWindowEnd() = test {
        val a = planned(10)

        fire(a)

        assertEquals(planEnd, scheduler.pending[a to AlarmKind.PlanEnd])
    }

    @Test
    fun planEnd_marksTheLastTaskMissedPlanEnded() = test {
        val a = planned(540) // 23:00, the plan's last task
        fire(a)

        clock.now = planEnd
        engine.onPlanEnd(a)

        assertEquals(TaskStatus.Missed, status(a))
        assertEquals(MissedReason.PlanEnded, reason(a))
        assertEquals(listOf(Fired, AutoMissed), events.types(a))
        assertTrue(notifier.showing.isEmpty())
    }

    @Test
    fun planEnd_coversASnoozedTask() = test {
        val a = planned(535) // 22:55
        fire(a)
        engine.onSnooze(a) // until 23:05

        clock.now = planEnd
        engine.onPlanEnd(a)

        assertEquals(MissedReason.PlanEnded, reason(a))
    }

    @Test
    fun staleOrEarlyPlanEnd_doesNothing() = test {
        val a = planned(10)
        fire(a)

        engine.onPlanEnd(a) // before the window ends
        assertEquals(TaskStatus.Due, status(a))

        engine.onDone(a)
        clock.now = planEnd
        engine.onPlanEnd(a)
        assertEquals(TaskStatus.Done, status(a))
    }

    @Test
    fun snoozeEndingAfterPlanEnd_isMissedPlanEnded() = test {
        val a = planned(535)
        fire(a)
        engine.onSnooze(a)

        clock.now = planEnd.plusSeconds(60)
        engine.onTaskDue(a) // the snooze alarm, late

        assertEquals(MissedReason.PlanEnded, reason(a))
        assertTrue(notifier.showing.isEmpty())
    }

    @Test
    fun rescheduleAll_afterPlanEnded_marksActiveTaskMissed() = test {
        val a = planned(30)
        fire(a)
        scheduler.pending.clear()
        clock.now = planEnd.plus(Duration.ofHours(2))

        engine.rescheduleAll()

        assertEquals(MissedReason.PlanEnded, reason(a))
        assertTrue(notifier.showing.isEmpty())
    }

    @Test
    fun rescheduleAll_restoresPlanEndAlarm() = test {
        val a = planned(30)
        fire(a)
        scheduler.pending.clear()

        engine.rescheduleAll()

        assertEquals(planEnd, scheduler.pending[a to AlarmKind.PlanEnd])
    }

    @Test
    fun debugTaskWithoutPlan_neverPlanEnds() = test {
        val id = engine.createTestTask().taskId
        clock.advance(ReminderPolicy.TEST_TASK_DELAY)
        engine.onTaskDue(id)

        assertNull(scheduler.pending[id to AlarmKind.PlanEnd])
        clock.now = planEnd.plus(Duration.ofDays(1))
        engine.onPlanEnd(id)
        assertEquals(TaskStatus.Due, status(id))
    }

    // --- Manual Missed and Undo ---

    @Test
    fun missed_showsUndo() = test {
        val a = planned(10)
        fire(a)

        engine.onMissed(a)

        assertEquals(setOf(a), notifier.undoShowing)
        assertEquals(MissedReason.UserMarked, reason(a))
    }

    @Test
    fun undoWithinTenSeconds_restoresTheDueTaskQuietly() = test {
        val a = planned(10)
        fire(a)
        engine.onMissed(a)
        clock.advance(Duration.ofSeconds(9))

        assertTrue(engine.undoMissed(a))

        assertEquals(TaskStatus.Due, status(a))
        assertNull(reason(a))
        assertTrue(a in notifier.showing)
        assertEquals(true, notifier.lastSilent)
        assertEquals(a, pane.shown.last().first)
        assertTrue(notifier.undoShowing.isEmpty())
        assertEquals(listOf(Fired, MarkedMissed, Undone), events.types(a))
        assertEquals(clock.now.plus(Duration.ofMinutes(5)), scheduler.pending[a to AlarmKind.Realert])
        assertEquals(planEnd, scheduler.pending[a to AlarmKind.PlanEnd])
    }

    @Test
    fun undoAfterTenSeconds_isRefused() = test {
        val a = planned(10)
        fire(a)
        engine.onMissed(a)
        clock.advance(Duration.ofSeconds(11))

        assertFalse(engine.undoMissed(a))

        assertEquals(TaskStatus.Missed, status(a))
        assertTrue(notifier.undoShowing.isEmpty())
    }

    @Test
    fun undoOfAutomaticMissed_isRefused() = test {
        val a = planned(10)
        val b = planned(20)
        fire(a)
        fire(b)

        assertFalse(engine.undoMissed(a))
        assertEquals(MissedReason.NextTaskDue, reason(a))
    }

    @Test
    fun undo_whenALaterTaskBecameDueMeanwhile_isRefused() = test {
        val a = planned(10)
        fire(a)
        engine.onMissed(a)
        // A task 5 seconds later becomes due inside the Undo window.
        val later = repo.insert(Task(title = "later", scheduledAt = clock.now.plusSeconds(5), remindAt = clock.now.plusSeconds(5)))
        clock.advance(Duration.ofSeconds(5))
        engine.onTaskDue(later)

        assertFalse(engine.undoMissed(a))
        assertEquals(TaskStatus.Missed, status(a))
    }

    @Test
    fun undoOfDoneTask_isRefused() = test {
        val a = planned(10)
        fire(a)
        engine.onDone(a)

        assertFalse(engine.undoMissed(a))
        assertEquals(listOf(Fired, Done), events.types(a))
    }

    // --- Done late ---

    @Test
    fun missedTask_canBeMarkedDoneLate_beforeLocalMidnight() = test {
        val a = planned(10)
        fire(a)
        engine.onMissed(a)
        clock.now = planEnd.minusSeconds(1)

        assertTrue(engine.markDoneLate(a, zone))

        val task = repo.require(a)
        assertEquals(TaskStatus.Done, task.status)
        assertTrue(task.isDoneLate)
        assertEquals(MissedReason.UserMarked, task.missedReason) // kept for the review
        assertEquals(clock.now, task.completedAt)
        assertEquals(listOf(Fired, MarkedMissed, DoneLate), events.types(a))
    }

    @Test
    fun handedOverTask_canAlsoBeDoneLate() = test {
        val a = planned(10)
        val b = planned(20)
        fire(a)
        fire(b)

        assertTrue(engine.markDoneLate(a, zone))
        assertEquals(MissedReason.NextTaskDue, repo.require(a).missedReason)
    }

    @Test
    fun doneLate_afterMidnight_isRefused() = test {
        val a = planned(10)
        fire(a)
        engine.onMissed(a)
        clock.now = planEnd

        assertFalse(engine.markDoneLate(a, zone))
        assertEquals(TaskStatus.Missed, status(a))
    }

    @Test
    fun doneLate_ofTaskNotMissed_isRefused() = test {
        val a = planned(10)
        fire(a)

        assertFalse(engine.markDoneLate(a, zone))
        engine.onDone(a)
        assertFalse(engine.markDoneLate(a, zone))
        assertFalse(repo.require(a).isDoneLate)
    }

    @Test
    fun doneLateDeadline_followsTheGivenZone() {
        // 23:30 UTC on the 27th is 01:30 on the 28th in UTC+2: its local day ends 22:00 UTC on the 28th.
        val task = Task(title = "t", scheduledAt = Instant.parse("2026-09-27T23:30:00Z"), status = TaskStatus.Missed)
        val plus2 = ZoneOffset.ofHours(2)

        assertTrue(task.canMarkDoneLate(Instant.parse("2026-09-28T21:59:00Z"), plus2))
        assertFalse(task.canMarkDoneLate(Instant.parse("2026-09-28T22:00:00Z"), plus2))
    }
}
