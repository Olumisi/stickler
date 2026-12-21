package com.isedalabs.stickler.core.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * App-wide reminder settings (spec: Data model). A single row with [id] = [ID]; when the row
 * hasn't been written yet the defaults apply.
 */
@Entity(tableName = "settings")
data class Settings(
    @PrimaryKey val id: Int = ID,
    val realertIntervalMin: Int = 5,
    val escalateAfter: Int = 3,
    val snoozeMin: Int = 10,
    val maxSnoozes: Int = 2,
    val fullScreenEnabled: Boolean = false,
) {
    /** Clamped to usable ranges, so a bad value can't stop reminders (e.g. a 0-minute re-alert loop). */
    fun sanitized(): Settings = copy(
        realertIntervalMin = realertIntervalMin.coerceIn(1, 60),
        escalateAfter = escalateAfter.coerceIn(0, 20),
        snoozeMin = snoozeMin.coerceIn(1, 60),
        maxSnoozes = maxSnoozes.coerceIn(0, 10),
    )

    companion object {
        const val ID = 1
    }
}
