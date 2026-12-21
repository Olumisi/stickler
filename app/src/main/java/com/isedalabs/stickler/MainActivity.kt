package com.isedalabs.stickler

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.isedalabs.stickler.core.reminder.PanePolicy
import com.isedalabs.stickler.core.reminder.ReminderEngine
import com.isedalabs.stickler.debug.DebugScreen
import com.isedalabs.stickler.debug.DebugViewModel
import com.isedalabs.stickler.now.MissedUndoHost
import com.isedalabs.stickler.now.NowScreen
import com.isedalabs.stickler.now.NowViewModel
import com.isedalabs.stickler.onboarding.OnboardingScreen
import com.isedalabs.stickler.onboarding.OnboardingStore
import com.isedalabs.stickler.onboarding.OnboardingViewModel
import com.isedalabs.stickler.review.ReviewScreen
import com.isedalabs.stickler.review.ReviewViewModel
import com.isedalabs.stickler.settings.SettingsScreen
import com.isedalabs.stickler.settings.SettingsViewModel
import com.isedalabs.stickler.today.TodayScreen
import com.isedalabs.stickler.today.TodayViewModel
import com.isedalabs.stickler.ui.OverlayRequiredScreen
import com.isedalabs.stickler.ui.theme.SticklerTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val todayViewModel: TodayViewModel by viewModels()
    private val nowViewModel: NowViewModel by viewModels()
    private val reviewViewModel: ReviewViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()
    private val onboardingViewModel: OnboardingViewModel by viewModels()

    // The Phase 1 reminder debug screen stays reachable from Today for on-device testing.
    private val debugViewModel: DebugViewModel by viewModels()

    @Inject lateinit var engine: ReminderEngine

    /**
     * The due task the user left the Now screen for (to see the plan). The Now screen comes back for
     * a different task, or when they tap the reminder notification.
     */
    private var leftNowFor by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SticklerTheme {
                val permissions by settingsViewModel.permissions.collectAsState()
                val now by nowViewModel.state.collectAsState()
                var showDebug by rememberSaveable { mutableStateOf(false) }
                var showReview by rememberSaveable { mutableStateOf(false) }
                var showSettings by rememberSaveable { mutableStateOf(false) }
                val current = now
                val onboarded by onboardingViewModel.done.collectAsState()
                Box {
                    when {
                        // First run (spec: Phase 5). It also covers requireOverlayPermission, whose step can't be skipped.
                        !onboarded && !OnboardingStore.isDone(this@MainActivity) -> OnboardingScreen(onboardingViewModel)
                        // Only when requireOverlayPermission is switched on (v1: off).
                        !PanePolicy.appUsable(permissions.overlay) -> OverlayRequiredScreen()
                        // Spec: the Now screen is the app's home while a task is due.
                        current != null && leftNowFor != current.task.id ->
                            NowScreen(current, nowViewModel, onOpenPlan = { leftNowFor = current.task.id })
                        showDebug && BuildConfig.DEBUG -> {
                            BackHandler { showDebug = false }
                            DebugScreen(debugViewModel)
                        }
                        showReview -> {
                            BackHandler { showReview = false }
                            ReviewScreen(reviewViewModel, onBack = { showReview = false })
                        }
                        showSettings -> {
                            BackHandler { showSettings = false }
                            SettingsScreen(settingsViewModel, onBack = { showSettings = false })
                        }
                        else -> TodayScreen(
                            todayViewModel,
                            onOpenDebug = { showDebug = true },
                            onOpenReview = { showReview = true },
                            onOpenSettings = { showSettings = true },
                            showDebug = BuildConfig.DEBUG,
                        )
                    }
                    MissedUndoHost(nowViewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A tap on the reminder notification: show the Now screen again.
        leftNowFor = null
    }

    override fun onResume() {
        super.onResume()
        // The date, time zone and permissions can all change while the app is in the background.
        todayViewModel.refresh()
        // The debug view model is created only in debug builds (viewModels() is lazy).
        if (BuildConfig.DEBUG) debugViewModel.refreshPermissions()
        settingsViewModel.refreshPermissions()
        onboardingViewModel.refreshPermissions()
        // Bring the pane and the due notifications back if the pane's service was killed while a task
        // is due. The app is in the foreground, so starting the foreground service is allowed here.
        lifecycleScope.launch { engine.restoreSurfaces() }
    }
}
