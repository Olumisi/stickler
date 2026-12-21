package com.isedalabs.stickler.now

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.isedalabs.stickler.R
import com.isedalabs.stickler.core.reminder.ReminderPolicy
import com.isedalabs.stickler.pane.dueSinceText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Full-screen current task (spec: In-app "Now" screen): the app's home while a task is due, and
 * where a notification tap lands. No locked orientation or size: the content is centred with a
 * maximum width and scrolls, so it works on phones, tablets and foldables (Android 17 note).
 */
@Composable
fun NowScreen(state: NowState, viewModel: NowViewModel, onOpenPlan: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(modifier = modifier.fillMaxSize()) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    stringResource(R.string.now_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    state.task.title,
                    style = MaterialTheme.typography.displaySmall,
                    textAlign = TextAlign.Center,
                )
                Text(
                    dueSinceText(state.task.scheduledAt),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.moreDue > 0) {
                    Text(
                        pluralStringResource(R.plurals.pane_more_due, state.moreDue, state.moreDue),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Button(
                    onClick = { viewModel.done(state.task) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(top = 16.dp),
                ) {
                    Text(stringResource(R.string.reminder_action_done), style = MaterialTheme.typography.headlineSmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { viewModel.missed(state.task) }, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.reminder_action_missed))
                    }
                    if (state.canSnooze) {
                        OutlinedButton(onClick = { viewModel.snooze(state.task) }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.reminder_action_snooze))
                        }
                    }
                }
                if (!state.canSnooze) {
                    Text(
                        stringResource(R.string.now_no_snoozes_left),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onOpenPlan) { Text(stringResource(R.string.now_open_plan)) }
            }
        }
    }
}

/**
 * The in-app "Marked missed · Undo" bar. It lives above every screen, not in [NowScreen], because
 * marking the task Missed takes the app off the Now screen straight away. Undo is offered for the
 * engine's 10-second window, then the bar goes away.
 */
@Composable
fun MissedUndoHost(viewModel: NowViewModel, modifier: Modifier = Modifier) {
    val snackbar = remember { SnackbarHostState() }
    val undoLabel = stringResource(R.string.undo_missed_action)
    val markedMissed = stringResource(R.string.undo_missed_title)

    LaunchedEffect(viewModel) {
        // collectLatest: a newer Missed replaces the bar at once instead of queueing behind it, so each
        // bar is shown inside its own 10-second window.
        viewModel.undo.collectLatest { missed ->
            val dismiss = launch {
                delay(ReminderPolicy.UNDO_WINDOW.toMillis())
                snackbar.currentSnackbarData?.dismiss()
            }
            val result = snackbar.showSnackbar(
                message = "$markedMissed: ${missed.task.title}",
                actionLabel = undoLabel,
                duration = SnackbarDuration.Indefinite,
            )
            dismiss.cancel()
            if (result == SnackbarResult.ActionPerformed) viewModel.undoMissed(missed.task)
        }
    }
    Box(modifier.fillMaxSize().padding(bottom = 88.dp), contentAlignment = Alignment.BottomCenter) {
        SnackbarHost(snackbar)
    }
}
