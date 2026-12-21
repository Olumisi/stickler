package com.isedalabs.stickler.core.reminder

import com.isedalabs.stickler.core.data.Device
import com.isedalabs.stickler.core.data.Plan
import com.isedalabs.stickler.core.data.PlanRepository
import com.isedalabs.stickler.core.data.dayWindow
import java.time.LocalDate
import com.isedalabs.stickler.core.data.ReminderEvent
import com.isedalabs.stickler.core.data.ReminderEventLog
import com.isedalabs.stickler.core.data.ReminderEventType
import com.isedalabs.stickler.core.data.Settings
import com.isedalabs.stickler.core.data.SettingsRepository
import kotlinx.coroutines.flow.flowOf
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.core.data.TaskRepository
import com.isedalabs.stickler.core.data.TimeWindow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class FakeTaskRepository : TaskRepository {
    private val tasks = mutableMapOf<Long, Task>()
    private var nextId = 1L

    override suspend fun insert(task: Task): Long {
        val id = nextId++
        tasks[id] = task.copy(id = id)
        return id
    }

    /** Like Room's @Update: a no-op if the row was deleted. */
    override suspend fun update(task: Task) {
        if (task.id in tasks) tasks[task.id] = task
    }

    override suspend fun delete(task: Task) {
        tasks.remove(task.id)
    }

    /**
     * When set, the next [get] reads the row and then suspends until this completes before
     * returning it, so a test can run another call in between (the stale-read race).
     */
    var holdAfterGet: CompletableDeferred<Unit>? = null

    override suspend fun get(id: Long): Task? {
        val task = tasks[id]
        holdAfterGet?.let {
            holdAfterGet = null
            it.await()
        }
        return task
    }

    override suspend fun getActive(): List<Task> = tasks.values.filter { it.status.isActive }

    override suspend fun getIn(window: TimeWindow): List<Task> = tasks.values.filter { it.scheduledAt in window }

    override fun observeAll(): Flow<List<Task>> = throw UnsupportedOperationException()

    override fun observeIn(window: TimeWindow): Flow<List<Task>> = throw UnsupportedOperationException()

    override fun observeDue(): Flow<List<Task>> = throw UnsupportedOperationException()

    fun require(id: Long): Task = tasks.getValue(id)

    fun contains(id: Long): Boolean = id in tasks
}

class FakeSettingsRepository(var settings: Settings = Settings()) : SettingsRepository {
    override suspend fun get(): Settings = settings

    override suspend fun update(transform: (Settings) -> Settings) {
        settings = transform(settings).sanitized()
    }

    override fun observe(): Flow<Settings> = flowOf(settings)
}

class FakePlanRepository : PlanRepository {
    val plans = mutableMapOf<Long, Plan>()
    private var nextId = 1L

    override suspend fun getOrCreateDayPlan(date: LocalDate, zone: ZoneId): Long {
        val window = dayWindow(date, zone)
        plans.values.firstOrNull { it.startDate == window.start }?.let { return it.id }
        val id = nextId++
        plans[id] = Plan(id, date.toString(), window.start, window.end, window.start)
        return id
    }

    override suspend fun get(id: Long): Plan? = plans[id]
}

class FakeEventLog : ReminderEventLog {
    val events = mutableListOf<ReminderEvent>()

    override suspend fun log(taskId: Long, type: ReminderEventType, at: Instant, device: Device) {
        events += ReminderEvent(id = events.size + 1L, taskId = taskId, type = type, at = at, device = device)
    }

    override suspend fun forTask(taskId: Long): List<ReminderEvent> = events.filter { it.taskId == taskId }

    override fun observeForTasksIn(window: TimeWindow): Flow<List<ReminderEvent>> = flowOf(events.toList())

    fun types(taskId: Long): List<ReminderEventType> = events.filter { it.taskId == taskId }.map { it.type }
}

class FakeAlarmScheduler : AlarmScheduler {
    var result = ScheduleResult.Exact

    /** Pending alarms, as the platform would hold them: one per (task, kind). */
    val pending = mutableMapOf<Pair<Long, AlarmKind>, Instant>()

    override fun schedule(taskId: Long, at: Instant, kind: AlarmKind): ScheduleResult {
        pending[taskId to kind] = at
        return result
    }

    override fun cancel(taskId: Long, kind: AlarmKind) {
        pending.remove(taskId to kind)
    }
}

class FakeNotifier : ReminderNotifier {
    /** Currently visible notifications: task id to canSnooze. */
    val showing = mutableMapOf<Long, Boolean>()
    var showCount = 0

    /** Whether the most recent [show] was silent. */
    var lastSilent: Boolean? = null

    /** Whether the most recent [show] was escalated. */
    var lastEscalated: Boolean? = null

    /** Whether the most recent [show] asked for the full-screen takeover. */
    var lastFullScreen: Boolean? = null

    override fun show(task: Task, canSnooze: Boolean, silent: Boolean, escalated: Boolean, fullScreen: Boolean) {
        showing[task.id] = canSnooze
        showCount++
        lastSilent = silent
        lastEscalated = escalated
        lastFullScreen = fullScreen
    }

    override fun cancel(taskId: Long) {
        showing.remove(taskId)
    }

    /** Tasks whose "Marked missed · Undo" notification is showing. */
    val undoShowing = mutableSetOf<Long>()

    override fun showMissedUndo(task: Task) {
        undoShowing += task.id
    }

    override fun cancelMissedUndo(taskId: Long) {
        undoShowing -= taskId
    }

    /** Simulates the user swiping the notification away. */
    fun swipe(taskId: Long) {
        showing.remove(taskId)
    }
}

class FakePane : ReminderPane {
    /** Every [show] call, in order: task id to canSnooze. */
    val shown = mutableListOf<Pair<Long, Boolean>>()

    /** Task ids of the [show] calls that were re-alerts (expand a bubble). */
    val alerts = mutableListOf<Long>()

    var lastFullScreen: Boolean? = null

    override fun show(task: Task, canSnooze: Boolean, alert: Boolean, escalated: Boolean, fullScreen: Boolean) {
        lastFullScreen = fullScreen
        shown += task.id to canSnooze
        if (alert) alerts += task.id
    }
}

class FakeWatch : ReminderWatch {
    /** Every alert, in order: task id to escalated. */
    val alerts = mutableListOf<Pair<Long, Boolean>>()
    var refreshes = 0

    override fun alert(task: Task, escalated: Boolean) {
        alerts += task.id to escalated
    }

    override fun refresh() {
        refreshes++
    }
}

class MutableClock(var now: Instant) : Clock() {
    override fun instant(): Instant = now
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?): Clock = this

    fun advance(by: Duration) {
        now = now.plus(by)
    }
}
