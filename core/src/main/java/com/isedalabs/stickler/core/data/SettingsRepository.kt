package com.isedalabs.stickler.core.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** App-wide settings; an interface so the reminder engine can be tested with a fake. */
interface SettingsRepository {
    /** The stored settings, or the defaults if none have been saved. */
    suspend fun get(): Settings

    /** Changes the settings; values are kept in range (see [Settings.sanitized]). */
    suspend fun update(transform: (Settings) -> Settings)

    fun observe(): Flow<Settings>
}

class RoomSettingsRepository @Inject constructor(private val dao: SettingsDao) : SettingsRepository {
    override suspend fun get(): Settings = dao.get() ?: Settings()

    override suspend fun update(transform: (Settings) -> Settings) {
        dao.upsert(transform(get()).sanitized().copy(id = Settings.ID))
    }

    override fun observe(): Flow<Settings> = dao.observe().map { it ?: Settings() }
}
