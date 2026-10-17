package com.isedalabs.stickler.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.isedalabs.stickler.R

/**
 * Blocks the app until "Display over other apps" is allowed. Shown only when the
 * `requireOverlayPermission` pane flag is on (v1: off); real onboarding comes in Phase 5.
 */
@Composable
fun OverlayRequiredScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Scaffold(modifier = modifier.fillMaxSize()) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(24.dp).fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.overlay_required_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.overlay_required_body), style = MaterialTheme.typography.bodyLarge)
            Button(onClick = context::openOverlaySettings) { Text(stringResource(R.string.perm_open_settings)) }
        }
    }
}
