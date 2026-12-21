package com.isedalabs.stickler.core.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class ReminderEventLogTest {

    private lateinit var db: SticklerDatabase
    private lateinit var log: RoomReminderEventLog
    private lateinit var settings: RoomSettingsRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), SticklerDatabase::class.java).build()
        log = RoomReminderEventLog(db.reminderEventDao())
        settings = RoomSettingsRepository(db.settingsDao())
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun logsAndReadsBackInOrder_andFiltersByTaskWindow() = runBlocking {
        val dayStart = Instant.parse("2026-09-27T00:00:00Z")
        val inDay = db.taskDao().insert(Task(title = "in", scheduledAt = dayStart.plusSeconds(3600)))
        val nextDay = db.taskDao().insert(Task(title = "next", scheduledAt = dayStart.plusSeconds(90_000)))
        val t = dayStart.plusSeconds(3600)

        log.log(inDay, ReminderEventType.Fired, t)
        log.log(inDay, ReminderEventType.Realerted, t.plusSeconds(300))
        log.log(nextDay, ReminderEventType.Fired, t.plusSeconds(90_000), Device.Watch)

        assertEquals(
            listOf(ReminderEventType.Fired, ReminderEventType.Realerted),
            log.forTask(inDay).map { it.type },
        )
        val window = TimeWindow(dayStart, dayStart.plusSeconds(86_400))
        assertEquals(listOf(inDay, inDay), log.observeForTasksIn(window).first().map { it.taskId })
        assertEquals(Device.Watch, log.forTask(nextDay).single().device)
    }

    @Test
    fun settings_defaultUntilSaved_thenUpdatedAndClamped() = runBlocking {
        assertEquals(Settings(), settings.get())

        settings.update { it.copy(realertIntervalMin = 0, snoozeMin = 3) }

        assertEquals(1, settings.get().realertIntervalMin)
        assertEquals(3, settings.get().snoozeMin)
        assertEquals(settings.get(), settings.observe().first())
    }
}
