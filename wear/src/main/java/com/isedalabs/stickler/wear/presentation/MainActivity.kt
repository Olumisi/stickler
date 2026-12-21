package com.isedalabs.stickler.wear.presentation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.isedalabs.stickler.core.sync.WatchAction
import com.isedalabs.stickler.core.sync.WatchTaskState
import com.isedalabs.stickler.wear.R
import com.isedalabs.stickler.wear.reminder.WatchActions
import com.isedalabs.stickler.wear.sync.CurrentTaskStore
import com.isedalabs.stickler.wear.sync.PhoneDataService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The watch card: the phone's current due task with Done and Missed (spec: Watch surface). */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by CurrentTaskStore.state.collectAsState()
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            var sending by remember { mutableStateOf(false) }

            val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                // Granted later: show the reminder for the task that's already due.
                if (granted) CurrentTaskStore.state.value?.let { PhoneDataService.apply(context, it) }
            }
            LaunchedEffect(Unit) {
                CurrentTaskStore.load(context)
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            WatchCard(
                state = state,
                sending = sending,
                onAction = { action ->
                    sending = true
                    scope.launch {
                        if (WatchActions.perform(context.applicationContext, action)) CurrentTaskStore.set(null)
                        sending = false
                    }
                },
            )
        }
    }
}

@Composable
fun WatchCard(state: WatchTaskState?, sending: Boolean, onAction: (WatchAction) -> Unit) {
    MaterialTheme {
        AppScaffold {
            ScreenScaffold {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                ) {
                    if (state == null) {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.tile_nothing_due), textAlign = TextAlign.Center)
                        return@Column
                    }
                    val since = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                        .format(state.scheduledAt.atZone(ZoneId.systemDefault()))
                    Text(stringResource(R.string.tile_due_since, since), style = MaterialTheme.typography.labelSmall)
                    Text(
                        state.title,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                    if (state.moreDue > 0) {
                        Text(
                            pluralStringResource(R.plurals.tile_more_due, state.moreDue, state.moreDue),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    Button(
                        onClick = { onAction(WatchAction.Done(state.taskId)) },
                        enabled = !sending,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.watch_done)) }
                    FilledTonalButton(
                        onClick = { onAction(WatchAction.Missed(state.taskId)) },
                        enabled = !sending,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.watch_missed)) }
                }
            }
        }
    }
}

@Preview(device = "id:wearos_small_round", showSystemUi = true)
@Composable
fun WatchCardPreview() {
    WatchCard(
        state = WatchTaskState(1, "Stretch", Instant.parse("2026-09-27T14:00:00Z"), 1, Instant.parse("2026-09-27T14:00:00Z"), false),
        sending = false,
        onAction = {},
    )
}
