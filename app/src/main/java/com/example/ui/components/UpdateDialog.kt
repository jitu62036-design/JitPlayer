package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.updater.GitHubReleaseInfo
import com.example.updater.UpdateUiState
import com.example.util.FormatUtils

@Composable
fun UpdateDialog(
    state: UpdateUiState,
    onUpdateNow: (GitHubReleaseInfo) -> Unit,
    onLater: (String) -> Unit,
    onOpenInstallPermission: () -> Unit,
    onInstallApk: (java.io.File) -> Unit,
    onDismiss: () -> Unit
) {
    when (state) {
        is UpdateUiState.Available -> {
            if (!state.showDialog) return
            val release = state.release
            AlertDialog(
                onDismissRequest = { onLater(release.tagName) },
                icon = {
                    Icon(
                        Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = {
                    Text(stringResource(R.string.update_available_title))
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    release.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    "${release.tagName} • ${FormatUtils.formatFileSize(release.apkSizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            }
                        }

                        if (release.releaseNotes.isNotBlank()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(
                                    text = release.releaseNotes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { onUpdateNow(release) },
                        modifier = Modifier.testTag("update_now_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.update_now))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { onLater(release.tagName) },
                        modifier = Modifier.testTag("update_later_button")
                    ) {
                        Text(stringResource(R.string.update_later))
                    }
                }
            )
        }

        is UpdateUiState.Downloading -> {
            val pct = (state.progress * 100).toInt().coerceIn(0, 100)
            AlertDialog(
                onDismissRequest = {},
                icon = { Icon(Icons.Default.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = { Text(stringResource(R.string.update_downloading)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(state.release.apkFileName, style = MaterialTheme.typography.bodySmall)
                        if (state.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { state.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "${FormatUtils.formatFileSize(state.downloadedBytes)} / ${FormatUtils.formatFileSize(state.totalBytes)}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Text("$pct%", style = MaterialTheme.typography.labelSmall)
                            }
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text(
                                FormatUtils.formatFileSize(state.downloadedBytes),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                },
                confirmButton = {}
            )
        }

        is UpdateUiState.Verifying -> {
            AlertDialog(
                onDismissRequest = {},
                icon = { Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = { Text(stringResource(R.string.update_verifying)) },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                        Text(
                            "Checking package ID, archive integrity, and signing certificate match…",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                },
                confirmButton = {}
            )
        }

        is UpdateUiState.ReadyToInstall -> {
            val verified = state.verifiedApk
            AlertDialog(
                onDismissRequest = { onLater(state.release.tagName) },
                icon = {
                    Icon(
                        Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = {
                    Text(
                        if (state.needsInstallPermission) {
                            stringResource(R.string.update_install_permission_title)
                        } else {
                            stringResource(R.string.update_install_ready)
                        }
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "APK integrity & signing certificate verified.",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "Version: ${verified.versionName} (Build ${verified.versionCode})",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Signer SHA-256: ${verified.signerSha256.take(23)}…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (state.needsInstallPermission) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                stringResource(R.string.update_install_permission_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                confirmButton = {
                    if (state.needsInstallPermission) {
                        Button(
                            onClick = onOpenInstallPermission,
                            modifier = Modifier.testTag("grant_install_permission_button")
                        ) {
                            Text(stringResource(R.string.update_open_install_settings))
                        }
                    } else {
                        Button(
                            onClick = { onInstallApk(verified.apkFile) },
                            modifier = Modifier.testTag("install_verified_apk_button")
                        ) {
                            Text(stringResource(R.string.update_install_ready))
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { onLater(state.release.tagName) }) {
                        Text(stringResource(R.string.update_later))
                    }
                }
            )
        }

        is UpdateUiState.Error -> {
            if (!state.showDialog) return
            AlertDialog(
                onDismissRequest = onDismiss,
                icon = {
                    Icon(
                        Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                title = { Text("Update Check Notice") },
                text = {
                    Text(state.message, style = MaterialTheme.typography.bodyMedium)
                },
                confirmButton = {
                    val retryRelease = state.release
                    if (retryRelease != null) {
                        Button(onClick = { onUpdateNow(retryRelease) }) {
                            Text("Retry")
                        }
                    } else {
                        Button(onClick = onDismiss) {
                            Text(stringResource(R.string.close))
                        }
                    }
                },
                dismissButton = {
                    if (state.release != null) {
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.close))
                        }
                    }
                }
            )
        }

        else -> Unit
    }
}
