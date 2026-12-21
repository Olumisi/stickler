package com.isedalabs.stickler.core.reminder

import com.isedalabs.stickler.core.data.Device
import com.isedalabs.stickler.core.data.ReminderEvent
import com.isedalabs.stickler.core.data.ReminderEventType
import com.isedalabs.stickler.core.data.ReminderEventType.Dismissed
import com.isedalabs.stickler.core.data.ReminderEventType.Done
import com.isedalabs.stickler.core.data.ReminderEventType.Escalated
import com.isedalabs.stickler.core.data.ReminderEventType.Fired
import com.isedalabs.stickler.core.data.ReminderEventType.MarkedMissed
import com.isedalabs.stickler.core.data.ReminderEventType.Realerted
import com.isedalabs.stickler.core.data.ReminderEventType.Reposted
import com.isedalabs.stickler.core.data.ReminderEventType.Snoozed
import com.isedalabs.stickler.core.data.Settings
import com.isedalabs.stickler.core.data.TaskStatus
import com.isedalabs.stickler.core.data.realertsSinceLastFire
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant

/** The escalation ladder and the event log (spec: Reminder behaviour design, Phase 3). */
class EscalationTest {

    private val start = Instant.parse("2026-09-27T14:00:00Z")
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

    private suspend fun dueTask(): Long {
        engine.createTestTask()
        val id = repo.getActive().maxOf { it.id }
        clock.advance(ReminderPolicy.TEST_TASK_DELAY)
        engine.onTaskDue(id)
        return id
    }

    /** Advances to the pending re-alert alarm and fires it, as AlarmManager would. */
    private suspend fun fireRealert(id: Long) {
        val at = requireNotNull(scheduler.pending[id to AlarmKind.Realert]) { "no re-alert pending" }
        clock.now = at
        engine.onRealert(id)
    }

    private val minutes5 = Duration.ofMinutes(5)

    // --- Full-screen takeover (opt-in setting) ---

    @Test
    fun fullScreen_offByDefault_neverRequested() = test {
        val id = dueTask()
        assertEquals(false, notifier.lastFullScreen)
        fireRealert(id)
        assertEquals(false, notifier.lastFullScreen)
    }

    @Test
    fun fullScreen_whenEnabled_requestedOnFireAndRealert_butNotOnQuietUpdates() = test {
        settings.settings = Settings(fullScreenEnabled = true)
        val id = dueTask()
        assertEquals(true, notifier.lastFullScreen)
        assertEquals(true, pane.lastFullScreen) // the pane service's copy keeps the full-screen intent

        fireRealert(id)
        assertEquals(true, notifier.lastFullScreen)
        assertEquals(true, pane.lastFullScreen)

        engine.editTask(id, "Renamed", repo.require(id).scheduledAt) // quiet title update
        assertEquals(true, notifier.lastSilent)
        assertEquals(false, notifier.lastFullScreen)

        engine.restoreSurfaces() // app open: silent re-post
        assertEquals(false, notifier.lastFullScreen)
    }

    // --- Step 1 and 2: fire, then re-alert every realertIntervalMin ---

    @Test
    fun firing_logsFiredAndSchedulesFirstRealertAfterInterval() = test {
        val id = dueTask()

        assertEquals(listOf(Fired), events.types(id))
        assertEquals(clock.now.plus(minutes5), scheduler.pending[id to AlarmKind.Realert])
        assertEquals(false, notifier.lastEscalated)
    }

    @Test
    fun realert_alertsAgainOnNotificationAndPane_andSchedulesTheNext() = test {
        val id = dueTask()
        notifier.showCount = 0

        fireRealert(id)

        assertEquals(1, notifier.showCount)
        assertEquals(false, notifier.lastSilent)
        assertEquals(false, notifier.lastEscalated)
        assertEquals(listOf(id), pane.alerts) // expands a bubble
        assertEquals(listOf(Fired, Realerted), events.types(id))
        assertEquals(clock.now.plus(minutes5), scheduler.pending[id to AlarmKind.Realert])
    }

    @Test
    fun fullLadder_threeNormalRealerts_thenEveryFurtherOneEscalated() = test {
        val id = dueTask()
        val escalatedFlags = mutableListOf<Boolean>()

        repeat(6) {
            fireRealert(id)
            escalatedFlags += notifier.lastEscalated!!
        }

        assertEquals(listOf(false, false, false, true, true, true), escalatedFlags)
        assertEquals(
            listOf(Fired, Realerted, Realerted, Realerted, Escalated, Escalated, Escalated),
            events.types(id),
        )
        assertEquals(TaskStatus.Due, repo.require(id).status) // never auto-clears by itself
        assertEquals(6, pane.alerts.size)
    }

    @Test
    fun realertsAreFiveMinutesApart_byDefault() = test {
        val id = dueTask()
        val fireTimes = mutableListOf<Instant>()

        repeat(4) {
            fireRealert(id)
            fireTimes += clock.now
        }

        fireTimes.zipWithNext().forEach { (a, b) -> assertEquals(minutes5, Duration.between(a, b)) }
    }

    @Test
    fun realertInterval_comesFromSettings() = test {
        settings.settings = Settings(realertIntervalMin = 1)
        val id = dueTask()

        assertEquals(clock.now.plus(Duration.ofMinutes(1)), scheduler.pending[id to AlarmKind.Realert])
        fireRealert(id)
        assertEquals(clock.now.plus(Duration.ofMinutes(1)), scheduler.pending[id to AlarmKind.Realert])
    }

    @Test
    fun escalateAfter_comesFromSettings() = test {
        settings.settings = Settings(escalateAfter = 1)
        val id = dueTask()

        fireRealert(id)
        assertEquals(false, notifier.lastEscalated)
        fireRealert(id)
        assertEquals(true, notifier.lastEscalated)
    }

    @Test
    fun escalateAfterZero_escalatesTheFirstRealert() = test {
        settings.settings = Settings(escalateAfter = 0)
        val id = dueTask()

        fireRealert(id)

        assertEquals(true, notifier.lastEscalated)
    }

    // --- Snooze resets the ladder ---

    @Test
    fun snooze_stopsRealerts_andTheLadderRestartsWhenItFiresAgain() = test {
        val id = dueTask()
        repeat(4) { fireRealert(id) }
        assertEquals(true, notifier.lastEscalated)

        engine.onSnooze(id)
        assertNull(scheduler.pending[id to AlarmKind.Realert])
        clock.advance(ReminderPolicy.SNOOZE)
        engine.onTaskDue(id)
        assertEquals(false, notifier.lastEscalated)

        val flags = mutableListOf<Boolean>()
        repeat(4) {
            fireRealert(id)
            flags += notifier.lastEscalated!!
        }
        assertEquals(listOf(false, false, false, true), flags)
        assertEquals(2, events.types(id).count { it == Fired })
        assertEquals(1, events.types(id).count { it == Snoozed })
    }

    @Test
    fun snoozeLength_comesFromSettings() = test {
        settings.settings = Settings(snoozeMin = 3)
        val id = dueTask()

        engine.onSnooze(id)

        val expected = clock.now.plus(Duration.ofMinutes(3))
        assertEquals(expected, repo.require(id).remindAt)
        assertEquals(expected, scheduler.pending[id to AlarmKind.TaskDue])
    }

    @Test
    fun staleRealert_forSnoozedTask_doesNothing() = test {
        val id = dueTask()
        engine.onSnooze(id)
        notifier.showCount = 0

        engine.onRealert(id)

        assertEquals(0, notifier.showCount)
        assertFalse(Realerted in events.types(id))
    }

    // --- Resolving ends the ladder ---

    @Test
    fun done_cancelsRealerts_andLogsDone() = test {
        val id = dueTask()
        fireRealert(id)

        engine.onDone(id)

        assertNull(scheduler.pending[id to AlarmKind.Realert])
        assertEquals(listOf(Fired, Realerted, Done), events.types(id))
    }

    @Test
    fun missed_cancelsRealerts_andLogsMarkedMissed() = test {
        val id = dueTask()

        engine.onMissed(id)

        assertNull(scheduler.pending[id to AlarmKind.Realert])
        assertEquals(listOf(Fired, MarkedMissed), events.types(id))
    }

    @Test
    fun realert_afterDone_doesNothing() = test {
        val id = dueTask()
        engine.onDone(id)
        notifier.showCount = 0

        engine.onRealert(id)

        assertEquals(0, notifier.showCount)
        assertTrue(notifier.showing.isEmpty())
        assertEquals(listOf(Fired, Done), events.types(id))
    }

    @Test
    fun resolvingTwice_logsOnce() = test {
        val id = dueTask()

        engine.onDone(id)
        engine.onDone(id)
        engine.onMissed(id)

        assertEquals(listOf(Fired, Done), events.types(id))
    }

    @Test
    fun deleteBeforeTime_cancelsEveryAlarm() = test {
        val id = (engine.addTask(com.isedalabs.stickler.core.data.Task(title = "t", scheduledAt = start.plus(minutes5))) as EditResult.Saved).taskId

        engine.deleteTask(id)

        assertTrue(scheduler.pending.keys.none { it.first == id })
    }

    // --- Swipe and repost ---

    @Test
    fun dismissAndRepost_areLogged_andDontCountAsRealerts() = test {
        val id = dueTask()
        engine.onDismissed(id)
        clock.advance(ReminderPolicy.REPOST_DELAY)
        engine.onRepost(id)

        assertEquals(listOf(Fired, Dismissed, Reposted), events.types(id))
        repeat(3) { fireRealert(id) }
        assertEquals(false, notifier.lastEscalated)
    }

    @Test
    fun events_areStampedWithClockTime_andDevicePhone() = test {
        val id = dueTask()

        val fired = events.events.single { it.taskId == id }
        assertEquals(clock.now, fired.at)
        assertEquals(Device.Phone, fired.device)
    }

    // --- Reboot ---

    @Test
    fun rescheduleAll_restartsRealertsForDueTasks() = test {
        val id = dueTask()
        scheduler.pending.clear() // a reboot clears alarms
        clock.advance(Duration.ofMinutes(30))

        engine.rescheduleAll()

        assertEquals(clock.now.plus(minutes5), scheduler.pending[id to AlarmKind.Realert])
    }

    // --- Pure helpers ---

    @Test
    fun realertsSinceLastFire_countsOnlyAfterTheLatestFire() {
        fun e(type: ReminderEventType) = ReminderEvent(taskId = 1, type = type, at = start, device = Device.Phone)
        val log = listOf(e(Fired), e(Realerted), e(Escalated), e(Snoozed), e(Fired), e(Realerted), e(Dismissed), e(Reposted))

        assertEquals(1, log.realertsSinceLastFire())
        assertEquals(0, emptyList<ReminderEvent>().realertsSinceLastFire())
        assertEquals(2, log.take(3).realertsSinceLastFire())
    }

    @Test
    fun settings_areClampedToUsableRanges() {
        val s = Settings(realertIntervalMin = 0, escalateAfter = -1, snoozeMin = 500, maxSnoozes = 99).sanitized()

        assertEquals(1, s.realertIntervalMin)
        assertEquals(0, s.escalateAfter)
        assertEquals(60, s.snoozeMin)
        assertEquals(10, s.maxSnoozes)
        assertEquals(Settings(), Settings().sanitized())
    }
}
