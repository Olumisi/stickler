package com.isedalabs.stickler.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isedalabs.stickler.core.data.Settings
import com.isedalabs.stickler.core.data.SettingsRepository
import com.isedalabs.stickler.reminder.PermissionChecker
import com.isedalabs.stickler.reminder.ReminderPermissions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Settings (spec: Data model, Settings): re-alert interval, escalate after, snooze length, snoozes
 * per task, full-screen takeover. Values are clamped by [Settings.sanitized] when stored, and each
 * applies from the next alert or snooze (the engine reads settings each time).
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: SettingsRepository,
    private val permissionChecker: PermissionChecker,
) : ViewModel() {

    val settings: StateFlow<Settings> = repository.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings())

    private val _permissions = MutableStateFlow(permissionChecker.read())
    val permissions: StateFlow<ReminderPermissions> = _permissions.asStateFlow()

    fun refreshPermissions() {
        _permissions.value = permissionChecker.read()
    }

    fun update(transform: (Settings) -> Settings) {
        viewModelScope.launch { repository.update { transform(it).sanitized() } }
    }

    companion object {
        /** The choices offered for each setting; all inside [Settings.sanitized]'s ranges. */
        val REALERT_CHOICES = listOf(1, 2, 3, 5, 10, 15, 30)
        val ESCALATE_CHOICES = listOf(0, 1, 2, 3, 5, 10)
        val SNOOZE_CHOICES = listOf(5, 10, 15, 20, 30)
        val MAX_SNOOZE_CHOICES = listOf(0, 1, 2, 3, 5)
    }
}
