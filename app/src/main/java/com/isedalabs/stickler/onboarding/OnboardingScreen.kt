package com.isedalabs.stickler.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.isedalabs.stickler.R
import com.isedalabs.stickler.core.onboarding.OnboardingStep
import com.isedalabs.stickler.ui.SystemSettings
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** One step per screen: what it's for, a button to grant it, and Next / Skip. */
@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel) {
    val index by viewModel.index.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val tryItAt by viewModel.tryItAt.collectAsState()
    val context = LocalContext.current
    val step = viewModel.steps[index]
    val granted = viewModel.granted(step, permissions, settings)

    // Android 13+: the in-app prompt; once the user has said no, Android stops showing it, so the
    // next tap opens the notification settings instead.
    var notificationAsked by remember { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationAsked = true
        viewModel.refreshPermissions()
    }

    BackHandler(enabled = index > 0) { viewModel.back() }

    Scaffold { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    stringResource(R.string.onboarding_progress, index + 1, viewModel.steps.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(stringResource(step.title()), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(step.body()), style = MaterialTheme.typography.bodyLarge)

                if (step != OnboardingStep.Welcome && step != OnboardingStep.TryIt && granted) {
                    Text(
                        "✓ " + stringResource(R.string.onboarding_allowed),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (step == OnboardingStep.TryIt && tryItAt != null) {
                    val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(tryItAt!!.atZone(ZoneId.systemDefault()))
                    Text(stringResource(R.string.onboarding_try_scheduled, time), style = MaterialTheme.typography.titleMedium)
                }

                Spacer(Modifier.height(8.dp))

                // The step's own action, while it isn't done yet.
                when (step) {
                    OnboardingStep.Notifications -> if (!granted) {
                        Button(onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationAsked) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                SystemSettings.openNotifications(context)
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.onboarding_allow_notifications)) }
                    }
                    OnboardingStep.ExactAlarms -> if (!granted) {
                        Button(onClick = { SystemSettings.openExactAlarms(context) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.onboarding_allow_exact))
                        }
                    }
                    OnboardingStep.Overlay -> if (!granted) {
                        Button(onClick = { SystemSettings.openOverlay(context) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.onboarding_allow_overlay))
                        }
                    }
                    OnboardingStep.FullScreen -> if (!granted) {
                        Button(onClick = {
                            // Android 14+ without the permission: send the user to allow it first, and turn
                            // the setting on only once it's allowed (a second tap after coming back).
                            if (permissions.fullScreen) viewModel.setFullScreen(true) else SystemSettings.openFullScreen(context)
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(if (permissions.fullScreen) R.string.onboarding_turn_on_fullscreen else R.string.onboarding_allow_fullscreen))
                        }
                    }
                    OnboardingStep.Battery -> if (!granted) {
                        Button(onClick = { SystemSettings.openBattery(context) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.onboarding_open_battery))
                        }
                    }
                    OnboardingStep.TryIt -> if (tryItAt == null) {
                        Button(onClick = viewModel::tryIt, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.onboarding_try_button))
                        }
                    }
                    OnboardingStep.Welcome -> Unit
                }

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (index > 0) TextButton(onClick = viewModel::back) { Text(stringResource(R.string.onboarding_back)) }
                    Spacer(Modifier.weight(1f))
                    val last = index == viewModel.steps.lastIndex
                    val label = when {
                        last && (step != OnboardingStep.TryIt || tryItAt != null) -> R.string.onboarding_finish
                        last -> R.string.onboarding_skip_finish
                        granted || step == OnboardingStep.Welcome -> R.string.onboarding_next
                        else -> R.string.onboarding_skip
                    }
                    OutlinedButton(onClick = viewModel::next, enabled = viewModel.canContinue(step)) { Text(stringResource(label)) }
                }
                if (!viewModel.canContinue(step)) {
                    Text(
                        stringResource(R.string.onboarding_overlay_required),
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private fun OnboardingStep.title(): Int = when (this) {
    OnboardingStep.Welcome -> R.string.onboarding_welcome_title
    OnboardingStep.Notifications -> R.string.onboarding_notifications_title
    OnboardingStep.ExactAlarms -> R.string.onboarding_exact_title
    OnboardingStep.Overlay -> R.string.onboarding_overlay_title
    OnboardingStep.FullScreen -> R.string.onboarding_fullscreen_title
    OnboardingStep.Battery -> R.string.onboarding_battery_title
    OnboardingStep.TryIt -> R.string.onboarding_try_title
}

private fun OnboardingStep.body(): Int = when (this) {
    OnboardingStep.Welcome -> R.string.onboarding_welcome_body
    OnboardingStep.Notifications -> R.string.onboarding_notifications_body
    OnboardingStep.ExactAlarms -> R.string.onboarding_exact_body
    OnboardingStep.Overlay -> R.string.onboarding_overlay_body
    OnboardingStep.FullScreen -> R.string.onboarding_fullscreen_body
    OnboardingStep.Battery -> R.string.onboarding_battery_body
    OnboardingStep.TryIt -> R.string.onboarding_try_body
}
