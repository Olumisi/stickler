package com.isedalabs.stickler.now

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isedalabs.stickler.core.data.SettingsRepository
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.core.data.TaskRepository
import com.isedalabs.stickler.core.data.canSnooze
import com.isedalabs.stickler.core.reminder.PanePolicy
import com.isedalabs.stickler.core.reminder.ReminderEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The task the Now screen shows: the latest-due one, as on the pane. */
data class NowState(val task: Task, val canSnooze: Boolean, val moreDue: Int)

/** A task the user just marked Missed in the app, offered for Undo. */
data class MissedUndo(val task: Task)

/**
 * The in-app "Now" screen (spec: Reminder surfaces): the current due task with a large Done, plus
 * Missed and Snooze. Actions go through the same engine calls as the notification and the pane.
 */
@HiltViewModel
class NowViewModel @Inject constructor(
    private val engine: ReminderEngine,
    tasks: TaskRepository,
    settings: SettingsRepository,
) : ViewModel() {

    val state: StateFlow<NowState?> = combine(tasks.observeDue(), settings.observe()) { due, s ->
        PanePolicy.currentTask(due)?.let { NowState(it, it.canSnooze(s.maxSnoozes), moreDue = due.size - 1) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _undo = Channel<MissedUndo>(Channel.BUFFERED)
    val undo: Flow<MissedUndo> = _undo.receiveAsFlow()

    fun done(task: Task) {
        viewModelScope.launch { engine.onDone(task.id) }
    }

    fun missed(task: Task) {
        viewModelScope.launch {
            // Offer Undo only if this tap actually marked it (not already resolved elsewhere).
            if (engine.onMissed(task.id)) _undo.send(MissedUndo(task))
        }
    }

    fun snooze(task: Task) {
        viewModelScope.launch { engine.onSnooze(task.id) }
    }

    fun undoMissed(task: Task) {
        viewModelScope.launch { engine.undoMissed(task.id) }
    }
}
