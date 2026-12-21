package com.isedalabs.stickler.takeover

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.isedalabs.stickler.MainActivity
import com.isedalabs.stickler.now.MissedUndoHost
import com.isedalabs.stickler.now.NowScreen
import com.isedalabs.stickler.now.NowViewModel
import com.isedalabs.stickler.ui.theme.SticklerTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Full-screen takeover (spec: Reminder surfaces, opt-in): the Now screen shown over the lock
 * screen. Opened only by the reminder's full-screen intent, never directly from an alarm (Android
 * 17 background-activity note). Closes itself once nothing is due.
 */
@AndroidEntryPoint
class TakeoverActivity : ComponentActivity() {

    private val nowViewModel: NowViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Manifest also sets these; the calls cover the activity being reused for a later alert.
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        setContent {
            SticklerTheme {
                val now by nowViewModel.state.collectAsState()
                LaunchedEffect(Unit) {
                    // The state is null until the database answers: give it a moment to show a due task,
                    // then stay until nothing is due (resolved here, on the notification, pane or watch).
                    val due = withTimeoutOrNull(LOAD_TIMEOUT_MS) { nowViewModel.state.first { it != null } }
                    if (due != null) nowViewModel.state.first { it == null }
                    finish()
                }
                Box {
                    now?.let { current ->
                        NowScreen(current, nowViewModel, onOpenPlan = ::openApp)
                    }
                    MissedUndoHost(nowViewModel)
                }
            }
        }
    }

    /** "Open today's plan": the app itself (the system asks to unlock first if the phone is locked). */
    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    private companion object {
        const val LOAD_TIMEOUT_MS = 3_000L
    }
}
