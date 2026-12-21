package com.isedalabs.stickler.pane

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.isedalabs.stickler.R
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.reminder.ReminderIntents
import kotlinx.coroutines.delay
import java.time.Instant

/** What the pane shows: the current due task, and how many other tasks are also due. */
data class PaneState(val task: Task, val canSnooze: Boolean, val moreDue: Int)

/**
 * The full card, or the bubble it shrinks to. There's no close control: the pane goes away only
 * when the task is resolved. [onAction] gets a [ReminderIntents] action (Done, Missed, Snooze).
 */
@Composable
fun PaneContent(
    state: PaneState,
    bubble: Boolean,
    canShrink: Boolean,
    onShrink: () -> Unit,
    onExpand: () -> Unit,
    onAction: (String) -> Unit,
) {
    // The outer padding keeps the shadow inside the wrap-content window.
    if (bubble) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            shadowElevation = 6.dp,
            modifier = Modifier.padding(6.dp).size(56.dp).clickable(onClick = onExpand),
        ) {
            Icon(
                painterResource(R.drawable.ic_stat_reminder),
                contentDescription = stringResource(R.string.pane_expand, state.task.title),
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.padding(14.dp),
            )
        }
        return
    }
    Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        modifier = Modifier.padding(6.dp).width(300.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    state.task.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (canShrink) TextButton(onClick = onShrink) { Text(stringResource(R.string.pane_shrink)) }
            }
            Text(dueSinceText(state.task.scheduledAt), style = MaterialTheme.typography.bodyMedium)
            if (state.moreDue > 0) {
                Text(pluralStringResource(R.plurals.pane_more_due, state.moreDue, state.moreDue), style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Button(onClick = { onAction(ReminderIntents.ACTION_DONE) }) {
                    Text(stringResource(R.string.reminder_action_done))
                }
                OutlinedButton(onClick = { onAction(ReminderIntents.ACTION_MISSED) }) {
                    Text(stringResource(R.string.reminder_action_missed))
                }
                if (state.canSnooze) {
                    TextButton(onClick = { onAction(ReminderIntents.ACTION_SNOOZE) }) {
                        Text(stringResource(R.string.pane_snooze))
                    }
                }
            }
        }
    }
}

@Composable
internal fun dueSinceText(scheduledAt: Instant): String {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = Instant.now()
        }
    }
    val since = DueSince.between(scheduledAt, now)
    return when {
        since.hours > 0 -> stringResource(R.string.pane_due_hours, since.hours, since.minutes)
        since.minutes > 0 -> stringResource(R.string.pane_due_minutes, since.minutes)
        else -> stringResource(R.string.pane_due_now)
    }
}
