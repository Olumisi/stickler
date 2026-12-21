package com.isedalabs.stickler.review

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isedalabs.stickler.core.data.ReminderEventLog
import com.isedalabs.stickler.core.data.TaskRepository
import com.isedalabs.stickler.core.data.dayWindow
import com.isedalabs.stickler.core.reminder.ReminderEngine
import com.isedalabs.stickler.core.review.DayReview
import com.isedalabs.stickler.core.review.buildReview
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/**
 * End-of-day review (spec: flow 6): done on time and late, missed with the reason, snooze counts,
 * and rolling unfinished tasks to tomorrow. Shows today by default; the user can step back a day.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ReviewViewModel @Inject constructor(
    private val engine: ReminderEngine,
    private val clock: Clock,
    tasks: TaskRepository,
    events: ReminderEventLog,
) : ViewModel() {

    private val zone: ZoneId get() = ZoneId.systemDefault()

    private val _date = MutableStateFlow(today())
    val date: StateFlow<LocalDate> = _date.asStateFlow()

    val review: StateFlow<DayReview?> = _date.flatMapLatest { date ->
        val window = dayWindow(date, zone)
        combine(tasks.observeIn(window), events.observeForTasksIn(window)) { t, e -> buildReview(t, e) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _rolled = Channel<Int>(Channel.BUFFERED)

    /** How many tasks the last "roll to tomorrow" added. */
    val rolled: Flow<Int> = _rolled.receiveAsFlow()

    val isToday: Boolean get() = _date.value == today()

    fun previousDay() {
        _date.value = _date.value.minusDays(1)
    }

    fun nextDay() {
        if (_date.value < today()) _date.value = _date.value.plusDays(1)
    }

    private val _rolledDates = MutableStateFlow<Set<LocalDate>>(emptySet())

    /** Days whose unfinished tasks were rolled in this session; the roll button hides for them. */
    val rolledDates: StateFlow<Set<LocalDate>> = _rolledDates.asStateFlow()

    fun rollUnfinishedToTomorrow() {
        val ids = review.value?.unfinished?.map { it.id } ?: return
        val day = _date.value
        viewModelScope.launch {
            _rolled.send(engine.rollToTomorrow(ids, zone))
            _rolledDates.value = _rolledDates.value + day
        }
    }

    private fun today(): LocalDate = clock.instant().atZone(zone).toLocalDate()
}
