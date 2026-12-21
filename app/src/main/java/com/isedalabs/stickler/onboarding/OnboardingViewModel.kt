package com.isedalabs.stickler.onboarding

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.isedalabs.stickler.R
import com.isedalabs.stickler.core.data.PlanRepository
import com.isedalabs.stickler.core.data.Settings
import com.isedalabs.stickler.core.data.SettingsRepository
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.core.onboarding.Onboarding
import com.isedalabs.stickler.core.onboarding.OnboardingStep
import com.isedalabs.stickler.core.reminder.EditResult
import com.isedalabs.stickler.core.reminder.ReminderEngine
import com.isedalabs.stickler.reminder.PermissionChecker
import com.isedalabs.stickler.reminder.ReminderPermissions
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/** Whether the first-run flow has been finished (or skipped through). A preference, not a DB row. */
object OnboardingStore {
    private const val PREFS = "onboarding"
    private const val KEY_DONE = "done"

    fun isDone(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_DONE, false)

    fun markDone(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_DONE, true) }
}

/** First run (spec: Phase 5): explain, ask for each permission, then a real reminder in a minute. */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
    private val settingsRepository: SettingsRepository,
    private val engine: ReminderEngine,
    private val plans: PlanRepository,
    private val clock: Clock,
) : ViewModel() {

    /** Fixed when onboarding starts, so steps don't vanish under the user as they grant things. */
    val steps: List<OnboardingStep> = Onboarding.steps(permissionChecker.onboardingInput())

    private val _index = MutableStateFlow(0)
    val index: StateFlow<Int> = _index.asStateFlow()

    private val _permissions = MutableStateFlow(permissionChecker.read())
    val permissions: StateFlow<ReminderPermissions> = _permissions.asStateFlow()

    val settings: StateFlow<Settings> = settingsRepository.observe()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings())

    private val _tryItAt = MutableStateFlow<Instant?>(null)

    /** When the "try it" reminder will fire, once scheduled. */
    val tryItAt: StateFlow<Instant?> = _tryItAt.asStateFlow()

    private val _done = MutableStateFlow(false)
    val done: StateFlow<Boolean> = _done.asStateFlow()

    fun refreshPermissions() {
        _permissions.value = permissionChecker.read()
    }

    /** Whether [step] is satisfied now (Welcome and Try it always are). */
    fun granted(step: OnboardingStep, p: ReminderPermissions = _permissions.value, s: Settings = settings.value): Boolean = when (step) {
        OnboardingStep.Notifications -> p.notifications
        OnboardingStep.ExactAlarms -> p.exactAlarms
        OnboardingStep.Overlay -> p.overlay
        OnboardingStep.FullScreen -> s.fullScreenEnabled && p.fullScreen
        OnboardingStep.Battery -> p.batteryUnrestricted
        OnboardingStep.Welcome, OnboardingStep.TryIt -> true
    }

    fun canContinue(step: OnboardingStep): Boolean = Onboarding.canSkip(step, granted(step))

    fun next() {
        val step = steps[_index.value]
        if (!canContinue(step)) return
        if (_index.value == steps.lastIndex) finish() else _index.value++
    }

    fun back() {
        if (_index.value > 0) _index.value--
    }

    fun setFullScreen(on: Boolean) {
        viewModelScope.launch { settingsRepository.update { it.copy(fullScreenEnabled = on) } }
    }

    /** A real task in today's plan, due in a minute: the fastest path to a working reminder (spec gate). */
    fun tryIt() {
        if (_tryItAt.value != null) return
        viewModelScope.launch {
            val zone = ZoneId.systemDefault()
            val at = clock.instant().plus(TRY_IT_DELAY)
            val planId = plans.getOrCreateDayPlan(at.atZone(zone).toLocalDate(), zone)
            val result = engine.addTask(Task(planId = planId, title = context.getString(R.string.onboarding_try_task), scheduledAt = at))
            if (result is EditResult.Saved) _tryItAt.value = at
        }
    }

    fun finish() {
        OnboardingStore.markDone(context)
        _done.value = true
    }

    private companion object {
        val TRY_IT_DELAY: Duration = Duration.ofMinutes(1)
    }
}
