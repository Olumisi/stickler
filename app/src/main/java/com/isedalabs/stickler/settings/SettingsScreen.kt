package com.isedalabs.stickler.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import android.os.Build
import com.isedalabs.stickler.R
import com.isedalabs.stickler.core.onboarding.Onboarding
import com.isedalabs.stickler.ui.SystemSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val settings by viewModel.settings.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.review_back)) } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .widthIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionTitle(stringResource(R.string.settings_section_reminders))
            Stepper(
                label = stringResource(R.string.settings_realert),
                value = settings.realertIntervalMin,
                choices = SettingsViewModel.REALERT_CHOICES,
                format = { pluralStringResource(R.plurals.settings_minutes, it, it) },
                onChange = { v -> viewModel.update { it.copy(realertIntervalMin = v) } },
            )
            Stepper(
                label = stringResource(R.string.settings_escalate),
                value = settings.escalateAfter,
                choices = SettingsViewModel.ESCALATE_CHOICES,
                format = { if (it == 0) stringResource(R.string.settings_escalate_now) else pluralStringResource(R.plurals.settings_realerts, it, it) },
                onChange = { v -> viewModel.update { it.copy(escalateAfter = v) } },
            )
            Stepper(
                label = stringResource(R.string.settings_snooze_length),
                value = settings.snoozeMin,
                choices = SettingsViewModel.SNOOZE_CHOICES,
                format = { pluralStringResource(R.plurals.settings_minutes, it, it) },
                onChange = { v -> viewModel.update { it.copy(snoozeMin = v) } },
            )
            Stepper(
                label = stringResource(R.string.settings_snoozes_per_task),
                value = settings.maxSnoozes,
                choices = SettingsViewModel.MAX_SNOOZE_CHOICES,
                format = { if (it == 0) stringResource(R.string.settings_no_snooze) else it.toString() },
                onChange = { v -> viewModel.update { it.copy(maxSnoozes = v) } },
            )

            HorizontalDivider()
            SectionTitle(stringResource(R.string.settings_section_fullscreen))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_fullscreen), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.settings_fullscreen_hint), style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = settings.fullScreenEnabled,
                    onCheckedChange = { on ->
                        viewModel.update { it.copy(fullScreenEnabled = on) }
                        if (on && !permissions.fullScreen) SystemSettings.openFullScreen(context)
                    },
                )
            }
            if (settings.fullScreenEnabled && !permissions.fullScreen) {
                PermissionRow(
                    label = stringResource(R.string.settings_fullscreen_permission_needed),
                    granted = false,
                    onOpen = { SystemSettings.openFullScreen(context) },
                )
            }

            HorizontalDivider()
            SectionTitle(stringResource(R.string.settings_section_permissions))
            PermissionRow(stringResource(R.string.perm_notifications), permissions.notifications) { SystemSettings.openNotifications(context) }
            PermissionRow(stringResource(R.string.perm_exact_alarms), permissions.exactAlarms) { SystemSettings.openExactAlarms(context) }
            PermissionRow(stringResource(R.string.perm_overlay), permissions.overlay) { SystemSettings.openOverlay(context) }
            // Same rule as onboarding: only on makers known to stop background alarms.
            if (Onboarding.needsBatteryStep(Build.MANUFACTURER, ignored = false)) {
                PermissionRow(stringResource(R.string.perm_battery), permissions.batteryUnrestricted) { SystemSettings.openBattery(context) }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}

/** Steps through [choices]; a value set elsewhere (e.g. a debug preset) is shown and stepped from. */
@Composable
private fun Stepper(
    label: String,
    value: Int,
    choices: List<Int>,
    format: @Composable (Int) -> String,
    onChange: (Int) -> Unit,
) {
    val lower = choices.lastOrNull { it < value }
    val higher = choices.firstOrNull { it > value }
    val shown = format(value)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        val less = stringResource(R.string.settings_less, label)
        val more = stringResource(R.string.settings_more, label)
        OutlinedButton(
            onClick = { lower?.let(onChange) },
            enabled = lower != null,
            modifier = Modifier.semantics { contentDescription = less },
        ) { Text("−") }
        OutlinedButton(
            onClick = { higher?.let(onChange) },
            enabled = higher != null,
            modifier = Modifier.padding(start = 8.dp).semantics { contentDescription = more },
        ) { Text("+") }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onOpen: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "$label: " + stringResource(if (granted) R.string.perm_granted else R.string.perm_denied),
            modifier = Modifier.weight(1f),
        )
        if (!granted) TextButton(onClick = onOpen) { Text(stringResource(R.string.perm_open_settings)) }
    }
}
