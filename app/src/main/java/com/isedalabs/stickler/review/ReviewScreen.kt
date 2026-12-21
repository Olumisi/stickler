package com.isedalabs.stickler.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.isedalabs.stickler.R
import com.isedalabs.stickler.core.data.MissedReason
import com.isedalabs.stickler.core.review.ReviewItem
import com.isedalabs.stickler.core.review.ReviewOutcome
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val DATE_FORMAT = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
private val TIME_FORMAT = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(viewModel: ReviewViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val date by viewModel.date.collectAsState()
    val review by viewModel.review.collectAsState()
    val rolledDates by viewModel.rolledDates.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalContext.current.resources

    LaunchedEffect(viewModel) {
        viewModel.rolled.collect { count ->
            snackbar.showSnackbar(resources.getQuantityString(R.plurals.review_rolled, count, count))
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.review_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.review_back)) } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val current = review
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = viewModel::previousDay) { Text(stringResource(R.string.review_previous_day)) }
                    Text(date.format(DATE_FORMAT), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
                    TextButton(onClick = viewModel::nextDay, enabled = !viewModel.isToday) {
                        Text(stringResource(R.string.review_next_day))
                    }
                }
            }
            if (current == null) return@LazyColumn
            if (current.items.isEmpty()) {
                item { Text(stringResource(R.string.review_empty), style = MaterialTheme.typography.bodyLarge) }
                return@LazyColumn
            }
            item {
                Text(
                    stringResource(
                        R.string.review_summary,
                        current.doneOnTime.size,
                        current.doneLate.size,
                        current.missed.size,
                        current.totalSnoozes,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (current.missed.isNotEmpty()) {
                    Text(
                        stringResource(R.string.review_missed_breakdown, current.markedMissed, current.handedOver, current.planEnded),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(current.items, key = { it.task.id }) { ReviewRow(it) }
            if (current.unfinished.isNotEmpty() && date !in rolledDates) {
                item {
                    Button(onClick = viewModel::rollUnfinishedToTomorrow, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(
                            pluralStringResource(R.plurals.review_roll, current.unfinished.size, current.unfinished.size),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewRow(item: ReviewItem) {
    val zone = ZoneId.systemDefault()
    val missedWhy = when (item.missedReason) {
        MissedReason.NextTaskDue -> stringResource(R.string.status_missed_handed_over)
        MissedReason.PlanEnded -> stringResource(R.string.status_missed_plan_ended)
        MissedReason.UserMarked, null -> stringResource(R.string.review_missed_marked)
    }
    val outcome = when (item.outcome) {
        ReviewOutcome.DoneOnTime -> stringResource(R.string.status_done)
        // Done late keeps why it was missed (spec decision 2026-12-21).
        ReviewOutcome.DoneLate -> stringResource(R.string.status_done_late) + " (" + missedWhy + ")"
        ReviewOutcome.Missed -> missedWhy
        ReviewOutcome.Open -> stringResource(R.string.review_open)
    }
    val snoozes = if (item.snoozes > 0) {
        " · " + pluralStringResource(R.plurals.review_snoozes, item.snoozes, item.snoozes)
    } else {
        ""
    }
    ListItem(
        leadingContent = { Text(item.task.scheduledAt.atZone(zone).format(TIME_FORMAT), style = MaterialTheme.typography.titleMedium) },
        headlineContent = { Text(item.task.title) },
        supportingContent = { Text(outcome + snoozes) },
    )
}
