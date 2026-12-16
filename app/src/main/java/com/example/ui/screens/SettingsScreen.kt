package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.model.AccentPreset
import com.example.data.model.AppLanguage
import com.example.data.model.DecoderMode
import com.example.data.model.ThemeMode
import com.example.player.CodecCapabilityInspector
import com.example.updater.UpdateUiState
import com.example.viewmodel.AuraViewModel
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: AuraViewModel
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val codecs by viewModel.codecCapabilities.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var expandCodecs by remember { mutableStateOf(false) }
    var showRepoDialog by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_jitplay_icon),
                    contentDescription = stringResource(R.string.app_name),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Column {
                    Text(stringResource(R.string.nav_settings), style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "${stringResource(R.string.app_name)} v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Appearance Section
        item {
            SettingsCard(
                icon = Icons.Default.Palette,
                title = stringResource(R.string.settings_appearance)
            ) {
                Text(stringResource(R.string.theme_mode), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemeMode.AMOLED to stringResource(R.string.theme_amoled),
                        ThemeMode.DARK to stringResource(R.string.theme_dark),
                        ThemeMode.LIGHT to stringResource(R.string.theme_light)
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.setThemeMode(mode) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                        )
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.dynamic_color), style = MaterialTheme.typography.bodyLarge)
                        Switch(
                            checked = settings.useDynamicColor,
                            onCheckedChange = { viewModel.setUseDynamicColor(it) },
                            modifier = Modifier.testTag("dynamic_color_switch")
                        )
                    }
                }

                if (!settings.useDynamicColor || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    Text(stringResource(R.string.accent_color), style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        AccentPreset.entries.forEach { preset ->
                            val selected = settings.accentPreset == preset
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(preset.swatchColor)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .testTag("accent_swatch_${preset.name.lowercase()}")
                                    .clickable { viewModel.setAccentPreset(preset) },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(Icons.Default.Check, contentDescription = preset.displayName, tint = Color.Black, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Language Section (Hindi & English)
        item {
            SettingsCard(
                icon = Icons.Default.Language,
                title = stringResource(R.string.language)
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        AppLanguage.SYSTEM to stringResource(R.string.lang_system),
                        AppLanguage.ENGLISH to stringResource(R.string.lang_en),
                        AppLanguage.HINDI to stringResource(R.string.lang_hi)
                    ).forEach { (lang, label) ->
                        FilterChip(
                            selected = settings.language == lang,
                            onClick = { viewModel.setLanguage(lang) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("lang_chip_${lang.name.lowercase()}")
                        )
                    }
                }
            }
        }

        // Playback Engine Section
        item {
            SettingsCard(
                icon = Icons.Default.PlayCircle,
                title = stringResource(R.string.settings_playback)
            ) {
                Text(stringResource(R.string.decoder_mode), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        DecoderMode.HW to stringResource(R.string.decoder_hw),
                        DecoderMode.HW_PLUS to stringResource(R.string.decoder_hw_plus),
                        DecoderMode.SW to stringResource(R.string.decoder_sw)
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = settings.defaultDecoder == mode,
                            onClick = { viewModel.setDefaultDecoder(mode) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("settings_decoder_${mode.name.lowercase()}")
                        )
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(R.string.resume_playback), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.resumePlayback,
                        onCheckedChange = { viewModel.setResumePlayback(it) }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(R.string.background_playback_default), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.backgroundPlayback,
                        onCheckedChange = { viewModel.setBackgroundPlayback(it) }
                    )
                }

                FilledTonalButton(
                    onClick = { showEqualizerSheet = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Equalizer, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("${stringResource(R.string.equalizer)}, ${stringResource(R.string.bass_boost)} & ${stringResource(R.string.virtualizer)}")
                }
            }
        }

        // Device Hardware & Codec Capability Inspector
        item {
            SettingsCard(
                icon = Icons.Default.Memory,
                title = stringResource(R.string.hardware_codecs_title)
            ) {
                Text(
                    stringResource(R.string.hardware_codecs_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = { expandCodecs = !expandCodecs },
                    modifier = Modifier.testTag("toggle_codec_inspector_button")
                ) {
                    Text(if (expandCodecs) "Hide Codec Matrix" else "Inspect ${codecs.size} Device Codecs")
                }

                if (expandCodecs) {
                    Spacer(Modifier.height(4.dp))
                    codecs.forEach { info ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(info.friendlyName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    Text(
                                        info.maxResolutionTier,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    "HW: ${info.hardwareDecoders.size} • SW: ${info.softwareDecoders.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // App Updates Section (GitHub Releases API + 6h WorkManager)
        item {
            SettingsCard(
                icon = Icons.Default.SystemUpdate,
                title = stringResource(R.string.settings_updates)
            ) {
                Text(
                    text = "${stringResource(R.string.app_name)} v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = if (settings.githubRepo.isNotBlank()) {
                        "GitHub Repo: ${settings.githubRepo} • Auto-checks on launch & every 6 hours"
                    } else {
                        "Set your GitHub repository (owner/repo) to enable automatic GitHub Releases updates."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (settings.lastUpdateCheckMs > 0L) {
                    val formattedTime = remember(settings.lastUpdateCheckMs) {
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                            .format(Date(settings.lastUpdateCheckMs))
                    }
                    Text(
                        text = "Last checked: $formattedTime",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { viewModel.checkForUpdates(manual = true) },
                        enabled = updateState !is UpdateUiState.Checking &&
                            updateState !is UpdateUiState.Downloading &&
                            updateState !is UpdateUiState.Verifying,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_check_updates_button")
                    ) {
                        if (updateState is UpdateUiState.Checking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.checking_for_updates))
                        } else {
                            Text(stringResource(R.string.check_for_updates))
                        }
                    }
                    OutlinedButton(
                        onClick = { showRepoDialog = true },
                        modifier = Modifier.testTag("settings_configure_repo_button")
                    ) {
                        Text(if (settings.githubRepo.isBlank()) "Set Repo" else "Edit Repo")
                    }
                }
            }
        }

        // Hardware & Codec Compatibility Transparency Card
        item {
            SettingsCard(
                icon = Icons.Default.Info,
                title = "Codec & Hardware Compatibility Notes"
            ) {
                CodecCapabilityInspector.getCompatibilityNotes().forEach { note ->
                    Text(
                        text = "• $note",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showEqualizerSheet) {
        EqualizerBottomSheet(
            audioEffects = viewModel.playbackController.audioEffects,
            onPersist = { viewModel.persistAudioFx() },
            onDismiss = { showEqualizerSheet = false }
        )
    }

    if (showRepoDialog) {
        var repoText by remember(settings.githubRepo) { mutableStateOf(settings.githubRepo) }
        AlertDialog(
            onDismissRequest = { showRepoDialog = false },
            title = { Text(stringResource(R.string.update_configure_repo)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter the public GitHub repository hosting your Releases (for example: myname/jitplay).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = repoText,
                        onValueChange = { repoText = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.update_repo_label)) },
                        modifier = Modifier.testTag("github_repo_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (viewModel.setGithubRepo(repoText)) {
                            showRepoDialog = false
                        }
                    },
                    modifier = Modifier.testTag("save_github_repo_button")
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRepoDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}
