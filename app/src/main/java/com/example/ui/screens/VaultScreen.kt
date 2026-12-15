package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.MediaItemModel
import com.example.viewmodel.AuraViewModel

@Composable
fun VaultScreen(
    viewModel: AuraViewModel,
    onImportMediaToVault: () -> Unit,
    onPlayVaultMedia: (MediaItemModel, List<MediaItemModel>) -> Unit
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val unlocked by viewModel.vaultUnlocked.collectAsStateWithLifecycle()
    val vaultError by viewModel.vaultError.collectAsStateWithLifecycle()
    val vaultItems by viewModel.vaultItems.collectAsStateWithLifecycle()

    if (!unlocked) {
        VaultPinGate(
            isSettingUp = !settings.hasVaultPin,
            errorKey = vaultError,
            onCreatePin = { viewModel.setupVaultPin(it) },
            onUnlockPin = { viewModel.unlockVault(it) }
        )
        return
    }

    var deleteItem by remember { mutableStateOf<MediaItemModel?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.vault_title), style = MaterialTheme.typography.headlineMedium)
                Text(
                    "${vaultItems.size} private files • Hidden from system gallery & history",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = { viewModel.lockVault() },
                modifier = Modifier.testTag("vault_lock_button")
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.vault_lock))
            }
        }

        FilledTonalButton(
            onClick = onImportMediaToVault,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("vault_import_button")
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.vault_import_media))
        }

        Spacer(Modifier.height(10.dp))

        if (vaultItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        Icons.Default.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp)
                    )
                    Text("Your Private Vault is Empty", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Imported videos and audio files are stored inside app-private storage with .nomedia isolation and never logged in Recent History.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(vaultItems, key = { it.id }) { item ->
                    MediaRowCard(
                        item = item,
                        isFavorite = false,
                        progressFraction = 0f,
                        onClick = { onPlayVaultMedia(item, vaultItems) },
                        onMoreClick = { deleteItem = item },
                        moreIcon = Icons.Default.Delete
                    )
                }
            }
        }
    }

    deleteItem?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteItem = null },
            title = { Text("Delete from Vault") },
            text = { Text("Permanently remove \"${item.displayName}\" from the Private Vault?") },
            confirmButton = {
                Button(onClick = {
                    viewModel.deleteMedia(item)
                    deleteItem = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteItem = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun VaultPinGate(
    isSettingUp: Boolean,
    errorKey: String?,
    onCreatePin: (String) -> Unit,
    onUnlockPin: (String) -> Unit
) {
    var enteredPin by remember { mutableStateOf("") }
    var firstSetupPin by remember { mutableStateOf<String?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 360.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
            }

            Text(
                text = when {
                    isSettingUp && firstSetupPin == null -> stringResource(R.string.vault_setup_pin)
                    isSettingUp -> "Confirm Passcode"
                    else -> stringResource(R.string.vault_enter_pin)
                },
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )

            // PIN Dots
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val count = maxOf(4, enteredPin.length)
                repeat(count) { idx ->
                    val filled = idx < enteredPin.length
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    )
                }
            }

            val errText = localError ?: if (errorKey != null) stringResource(R.string.vault_wrong_pin) else null
            if (errText != null) {
                Text(errText, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            // Keypad Grid
            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("C", "0", "⌫")
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                rows.forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        row.forEach { key ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .size(72.dp)
                                    .testTag("vault_key_$key")
                                    .clickable {
                                        localError = null
                                        when (key) {
                                            "C" -> enteredPin = ""
                                            "⌫" -> if (enteredPin.isNotEmpty()) enteredPin = enteredPin.dropLast(1)
                                            else -> if (enteredPin.length < 8) enteredPin += key
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (key == "⌫") {
                                        Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace")
                                    } else {
                                        Text(key, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    if (enteredPin.length < 4) {
                        localError = "Enter at least 4 digits"
                        return@Button
                    }
                    if (isSettingUp) {
                        if (firstSetupPin == null) {
                            firstSetupPin = enteredPin
                            enteredPin = ""
                        } else if (firstSetupPin == enteredPin) {
                            onCreatePin(enteredPin)
                        } else {
                            localError = "Passcodes did not match. Try again."
                            firstSetupPin = null
                            enteredPin = ""
                        }
                    } else {
                        onUnlockPin(enteredPin)
                        enteredPin = ""
                    }
                },
                enabled = enteredPin.length >= 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_submit_pin_button")
            ) {
                Text(if (isSettingUp) stringResource(R.string.confirm) else stringResource(R.string.vault_unlock))
            }
        }
    }
}
