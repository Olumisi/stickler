package com.isedalabs.stickler.core.sync

import com.isedalabs.stickler.core.data.Device
import com.isedalabs.stickler.core.data.ReminderEventType
import com.isedalabs.stickler.core.data.Settings
import com.isedalabs.stickler.core.data.TaskStatus
import com.isedalabs.stickler.core.reminder.AlarmKind
import com.isedalabs.stickler.core.reminder.FakeAlarmScheduler
import com.isedalabs.stickler.core.reminder.FakeEventLog
import com.isedalabs.stickler.core.reminder.FakeNotifier
import com.isedalabs.stickler.core.reminder.FakePane
import com.isedalabs.stickler.core.reminder.FakePlanRepository
import com.isedalabs.stickler.core.reminder.FakeSettingsRepository
import com.isedalabs.stickler.core.reminder.FakeTaskRepository
import com.isedalabs.stickler.core.reminder.FakeWatch
import com.isedalabs.stickler.core.reminder.MutableClock
import com.isedalabs.stickler.core.reminder.ReminderEngine
import com.isedalabs.stickler.core.reminder.ReminderPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The phone ↔ watch sync layer, without a paired device (BUILD-RUN Stage C). */
class WatchSyncTest {

    private val state = WatchTaskState(
        taskId = 42,
        title = "Stretch",
        scheduledAt = Instant.parse("2026-09-27T14:00:00Z"),
        moreDue = 1,
        alertAt = Instant.parse("2026-09-27T14:05:00Z"),
        escalated = true,
    )

    // --- Codec ---

    @Test
    fun state_roundTrips() {
        assertEquals(state, WatchSync.decode(WatchSync.encode(state)))
    }

    @Test
    fun state_usesOnlyDataMapFriendlyTypes() {
        WatchSync.encode(state).values.forEach {
            assertTrue("$it", it is Long || it is Int || it is String || it is Boolean)
        }
    }

    @Test
    fun decode_rejectsMissingFieldsAndOtherVersions() {
        val good = WatchSync.encode(state)

        assertNull(WatchSync.decode(emptyMap()))
        assertNull(WatchSync.decode(good - "taskId"))
        assertNull(WatchSync.decode(good - "title"))
        assertNull(WatchSync.decode(good + ("v" to 2)))
        assertNull(WatchSync.decode(good + ("taskId" to "42"))) // wrong type
    }

    @Test
    fun decode_defaultsOptionalFields() {
        val decoded = WatchSync.decode(WatchSync.encode(state) - "moreDue" - "escalated")

        assertEquals(0, decoded!!.moreDue)
        assertFalse(decoded.escalated)
    }

    @Test
    fun actions_roundTrip() {
        listOf(WatchAction.Done(7), WatchAction.Missed(8)).forEach {
            assertEquals(it, WatchSync.decodeAction(WatchSync.encodeAction(it)))
        }
    }

    @Test
    fun decodeAction_rejectsGarbage() {
        listOf("", "done", "done:", "done:x", "done:-1", "done:0", "snooze:5", "done:1:2").forEach {
            assertNull(it, WatchSync.decodeAction(it.toByteArray()))
        }
    }

    // --- Actions from the watch, through the engine ---

    private val clock = MutableClock(Instant.parse("2026-09-27T14:00:00Z"))
    private val repo = FakeTaskRepository()
    private val scheduler = FakeAlarmScheduler()
    private val notifier = FakeNotifier()
    private val pane = FakePane()
    private val watch = FakeWatch()
    private val events = FakeEventLog()
    private val settings = FakeSettingsRepository()
    private val engine = ReminderEngine(repo, scheduler, notifier, pane, watch, settings, events, FakePlanRepository(), clock)
    private val handler = WatchActionHandler(engine)

    private suspend fun dueTask(): Long {
        val id = engine.createTestTask().taskId
        clock.advance(ReminderPolicy.TEST_TASK_DELAY)
        engine.onTaskDue(id)
        return id
    }

    @Test
    fun doneFromWatch_resolvesEverywhere_andLogsDeviceWatch() = runBlocking {
        val id = dueTask()

        assertTrue(handler.handle(WatchSync.encodeAction(WatchAction.Done(id))))

        assertEquals(TaskStatus.Done, repo.require(id).status)
        assertTrue(notifier.showing.isEmpty())
        assertTrue(scheduler.pending.keys.none { it.first == id })
        val done = events.events.single { it.type == ReminderEventType.Done }
        assertEquals(Device.Watch, done.device)
    }

    @Test
    fun missedFromWatch_marksMissed_logsDeviceWatch_andOffersUndoOnThePhone() = runBlocking {
        val id = dueTask()

        handler.handle(WatchSync.encodeAction(WatchAction.Missed(id)))

        assertEquals(TaskStatus.Missed, repo.require(id).status)
        assertEquals(Device.Watch, events.events.single { it.type == ReminderEventType.MarkedMissed }.device)
        assertEquals(setOf(id), notifier.undoShowing)
    }

    @Test
    fun malformedMessage_isIgnored() = runBlocking {
        val id = dueTask()

        assertFalse(handler.handle("nonsense".toByteArray()))
        assertEquals(TaskStatus.Due, repo.require(id).status)
    }

    @Test
    fun staleWatchAction_forResolvedTask_isHarmless() = runBlocking {
        val id = dueTask()
        engine.onDone(id)

        handler.handle(WatchSync.encodeAction(WatchAction.Missed(id)))

        assertEquals(TaskStatus.Done, repo.require(id).status)
        assertEquals(1, events.events.count { it.type == ReminderEventType.Done })
    }

    // --- When the watch vibrates: the alert time comes from the event log (stateFor) ---

    private suspend fun watchState(id: Long) = WatchSync.stateFor(repo.require(id), 1, events.forTask(id))

    @Test
    fun stateFor_alertTimeIsTheFire_andStaysPutForQuietChanges() = runBlocking {
        val id = dueTask()
        val fired = watchState(id)
        assertEquals(clock.now, fired.alertAt)

        // Quiet changes, as after the phone app was killed and reopened: same alert, no vibration.
        clock.advance(java.time.Duration.ofMinutes(1))
        engine.restoreSurfaces()
        engine.editTask(id, "Renamed", repo.require(id).scheduledAt)
        engine.onDismissed(id)
        clock.advance(ReminderPolicy.REPOST_DELAY)
        engine.onRepost(id)

        val after = watchState(id)
        assertEquals(fired.alertAt, after.alertAt)
        assertEquals("Renamed", after.title)
    }

    @Test
    fun stateFor_eachRealertIsANewAlert_andEscalationIsFlagged() = runBlocking {
        settings.settings = Settings(escalateAfter = 1)
        val id = dueTask()
        val fired = watchState(id).alertAt

        clock.now = scheduler.pending.getValue(id to AlarmKind.Realert)
        engine.onRealert(id)
        val realert = watchState(id)
        clock.now = scheduler.pending.getValue(id to AlarmKind.Realert)
        engine.onRealert(id)
        val escalated = watchState(id)

        assertTrue(realert.alertAt > fired)
        assertFalse(realert.escalated)
        assertTrue(escalated.alertAt > realert.alertAt)
        assertTrue(escalated.escalated)
    }

    @Test
    fun stateFor_undoAfterMissedOnTheWatch_doesNotVibrateAgain() = runBlocking {
        val id = dueTask()
        val fired = watchState(id).alertAt

        engine.onMissed(id, Device.Watch)
        assertTrue(engine.undoMissed(id))

        assertEquals(fired, watchState(id).alertAt)
    }

    @Test
    fun stateFor_endOfSnoozeIsANewFire() = runBlocking {
        val id = dueTask()
        val fired = watchState(id).alertAt

        engine.onSnooze(id)
        clock.now = scheduler.pending.getValue(id to AlarmKind.TaskDue)
        engine.onTaskDue(id)

        assertTrue(watchState(id).alertAt > fired)
    }

    @Test
    fun stateFor_withoutEvents_usesTheTaskTime_andCountsOthersDue() = runBlocking {
        val id = engine.createTestTask().taskId
        val state = WatchSync.stateFor(repo.require(id), 3, emptyList())

        assertEquals(repo.require(id).scheduledAt, state.alertAt)
        assertEquals(2, state.moreDue)
        assertFalse(state.escalated)
    }

    // --- What the engine tells the watch ---

    @Test
    fun watchAlerts_onFireAndEveryRealert_withEscalation() = runBlocking {
        settings.settings = Settings(escalateAfter = 1)
        val id = dueTask()
        repeat(2) {
            clock.now = scheduler.pending.getValue(id to AlarmKind.Realert)
            engine.onRealert(id)
        }

        assertEquals(listOf(id to false, id to false, id to true), watch.alerts)
    }

    @Test
    fun watchRefreshes_withoutAlerting_whenATaskStopsBeingDue() = runBlocking {
        val id = dueTask()
        val alertsBefore = watch.alerts.size
        val refreshesBefore = watch.refreshes

        engine.onSnooze(id)

        assertEquals(alertsBefore, watch.alerts.size)
        assertTrue(watch.refreshes > refreshesBefore)
    }

    @Test
    fun watchRefreshes_onDoneAndOnQuietUpdates() = runBlocking {
        val id = dueTask()
        val before = watch.refreshes

        engine.editTask(id, "Renamed", repo.require(id).scheduledAt) // quiet title fix
        engine.onDone(id)

        assertTrue(watch.refreshes >= before + 2)
        assertEquals(1, watch.alerts.size) // only the fire
    }
}
