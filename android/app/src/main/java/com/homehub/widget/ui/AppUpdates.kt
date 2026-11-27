package com.homehub.widget.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.homehub.widget.R
import com.homehub.widget.updates.AppUpdateState
import com.homehub.widget.updates.UpdateFailure

@Composable
fun AppUpdateCard(state: AppUpdateState, onInstall: () -> Unit) {
    val release = state.release ?: return
    var showNotes by remember(release.versionCode) { mutableStateOf(false) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.app_update_available, release.versionName), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.app_update_install_help), style = MaterialTheme.typography.bodyMedium)
            state.error?.let { Text(updateError(it), color = MaterialTheme.colorScheme.error) }
            when {
                state.downloading -> {
                    Text(stringResource(R.string.app_update_downloading, state.progress))
                    LinearProgressIndicator(progress = { state.progress / 100f }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = state::cancelDownload) { Text(stringResource(R.string.app_update_cancel)) }
                }
                state.verifying -> {
                    Text(stringResource(R.string.app_update_verifying))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                state.readyApk != null -> {
                    Button(onClick = onInstall, enabled = !state.checking) { Text(stringResource(R.string.app_update_install)) }
                }
                else -> {
                    Button(onClick = state::download, enabled = !state.checking) { Text(stringResource(R.string.app_update_download)) }
                }
            }
            if (release.notes.isNotBlank()) {
                TextButton(onClick = { showNotes = !showNotes }) { Text(stringResource(R.string.app_update_notes)) }
                if (showNotes) Text(release.notes, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun AppUpdateCheck(state: AppUpdateState) {
    Text(stringResource(R.string.app_updates), style = MaterialTheme.typography.titleMedium)
    val status = when {
        !state.configured -> stringResource(R.string.app_update_not_configured)
        state.checking -> stringResource(R.string.app_update_checking)
        state.error != null -> updateError(requireNotNull(state.error))
        state.release != null -> stringResource(R.string.app_update_available, requireNotNull(state.release).versionName)
        state.checked -> stringResource(R.string.app_update_none)
        else -> stringResource(R.string.app_update_auto)
    }
    Text(status, style = MaterialTheme.typography.bodyMedium)
    if (state.configured) {
        TextButton(onClick = state::check, enabled = !state.checking && !state.downloading && !state.verifying) {
            Text(stringResource(R.string.app_update_check))
        }
    }
}

@Composable
private fun updateError(error: UpdateFailure): String = stringResource(
    when (error) {
        UpdateFailure.NETWORK -> R.string.app_update_network_error
        UpdateFailure.INVALID_RELEASE -> R.string.app_update_invalid
        UpdateFailure.INCOMPATIBLE -> R.string.app_update_incompatible
        UpdateFailure.SIGNATURE -> R.string.app_update_signature
        UpdateFailure.INSTALLER -> R.string.app_update_installer_error
        UpdateFailure.INSTALL_PERMISSION -> R.string.app_update_permission
    },
)
