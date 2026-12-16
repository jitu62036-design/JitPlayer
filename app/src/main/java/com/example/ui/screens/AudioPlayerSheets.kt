package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.player.AudioEffectsManager
import com.example.ui.components.MediaThumbnail
import com.example.util.ArtworkColorPalette
import com.example.util.FormatUtils
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerMoreOptionsSheet(
    item: MediaItemModel?,
    palette: ArtworkColorPalette,
    shuffleEnabled: Boolean,
    sleepTimerRemainingSec: Int?,
    sleepAfterCurrentTrack: Boolean,
    playbackSpeed: Float,
    onToggleShuffle: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenPlaybackSpeed: () -> Unit,
    onOpenSongDetails: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onSwitchToVideo: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        contentColor = palette.contentColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (item != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    MediaThumbnail(
                        item = item,
                        cornerRadius = 10.dp,
                        requestWidthPx = 220,
                        requestHeightPx = 220,
                        useDefaultArtworkImageFallback = true,
                        modifier = Modifier.size(46.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.artist.ifBlank { item.album.ifBlank { item.folderName } },
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = palette.contentColor.copy(alpha = 0.10f))
                Spacer(Modifier.height(4.dp))
            }

            PlayerMenuRow(
                icon = Icons.Rounded.Shuffle,
                label = stringResource(R.string.shuffle),
                trailingBadge = if (shuffleEnabled) "ON" else "OFF",
                highlighted = shuffleEnabled,
                palette = palette,
                testTag = "audio_shuffle_button",
                onClick = {
                    onToggleShuffle()
                    onDismiss()
                }
            )

            val sleepBadge = when {
                sleepTimerRemainingSec != null -> FormatUtils.formatCountdown(sleepTimerRemainingSec)
                sleepAfterCurrentTrack -> "End"
                else -> stringResource(R.string.sleep_timer_off)
            }
            PlayerMenuRow(
                icon = Icons.Rounded.Bedtime,
                label = stringResource(R.string.sleep_timer),
                trailingBadge = sleepBadge,
                highlighted = sleepTimerRemainingSec != null || sleepAfterCurrentTrack,
                palette = palette,
                testTag = "open_sleep_timer_button",
                onClick = {
                    onDismiss()
                    onOpenSleepTimer()
                }
            )

            PlayerMenuRow(
                icon = Icons.Rounded.Speed,
                label = stringResource(R.string.playback_speed),
                trailingBadge = String.format(Locale.US, "%.2fx", playbackSpeed),
                highlighted = playbackSpeed != 1.0f,
                palette = palette,
                testTag = "audio_speed_button",
                onClick = {
                    onDismiss()
                    onOpenPlaybackSpeed()
                }
            )

            if (item?.mediaType == MediaType.VIDEO) {
                PlayerMenuRow(
                    icon = Icons.Rounded.OndemandVideo,
                    label = "Switch to Video",
                    palette = palette,
                    testTag = "switch_to_video_button",
                    onClick = {
                        onDismiss()
                        onSwitchToVideo()
                    }
                )
            }

            PlayerMenuRow(
                icon = Icons.Rounded.Info,
                label = stringResource(R.string.song_details),
                palette = palette,
                testTag = "audio_song_details_button",
                onClick = {
                    onDismiss()
                    onOpenSongDetails()
                }
            )

            if (item != null) {
                PlayerMenuRow(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    label = stringResource(R.string.add_to_playlist),
                    palette = palette,
                    testTag = "audio_add_to_playlist_button",
                    onClick = {
                        onDismiss()
                        onAddToPlaylist()
                    }
                )

                if (!item.isPrivate) {
                    PlayerMenuRow(
                        icon = Icons.Rounded.Share,
                        label = stringResource(R.string.share),
                        palette = palette,
                        testTag = "audio_share_button",
                        onClick = {
                            onDismiss()
                            onShare()
                        }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PlayerMenuRow(
    icon: ImageVector,
    label: String,
    palette: ArtworkColorPalette,
    trailingBadge: String? = null,
    highlighted: Boolean = false,
    testTag: String = "",
    onClick: () -> Unit
) {
    val iconTint = if (highlighted) palette.accentColor else palette.contentColor.copy(alpha = 0.90f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = palette.contentColor,
            modifier = Modifier.weight(1f)
        )
        if (!trailingBadge.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (highlighted) palette.accentColor.copy(alpha = 0.22f) else palette.contentColor.copy(alpha = 0.08f)
            ) {
                Text(
                    text = trailingBadge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (highlighted) palette.accentColor else palette.secondaryContentColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun SongDetailsDialog(
    item: MediaItemModel,
    durationMs: Long,
    palette: ArtworkColorPalette,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        titleContentColor = palette.contentColor,
        textContentColor = palette.secondaryContentColor,
        title = {
            Text(
                text = stringResource(R.string.song_details),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailRow("Title", item.title, palette)
                if (item.artist.isNotBlank()) DetailRow("Artist", item.artist, palette)
                if (item.album.isNotBlank()) DetailRow("Album", item.album, palette)
                DetailRow("Duration", FormatUtils.formatDuration(durationMs.coerceAtLeast(item.durationMs)), palette)
                if (item.sizeBytes > 0L) DetailRow("File Size", FormatUtils.formatFileSize(item.sizeBytes), palette)
                if (item.mimeType.isNotBlank()) DetailRow("Format", item.mimeType, palette)
                if (item.folderName.isNotBlank()) DetailRow("Folder", item.folderName, palette)
                if (item.displayName.isNotBlank()) DetailRow("File Name", item.displayName, palette)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close), color = palette.accentColor)
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String, palette: ArtworkColorPalette) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = palette.accentColor
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.contentColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EqualizerBottomSheet(
    audioEffects: AudioEffectsManager,
    onPersist: () -> Unit,
    onDismiss: () -> Unit,
    palette: ArtworkColorPalette? = null
) {
    val eq by audioEffects.state.collectAsStateWithLifecycle()
    val sheetBg = palette?.surfaceElevated ?: MaterialTheme.colorScheme.surfaceContainerLow
    val accent = palette?.accentColor ?: MaterialTheme.colorScheme.primary
    val textColor = palette?.contentColor ?: MaterialTheme.colorScheme.onSurface

    ModalBottomSheet(
        onDismissRequest = {
            onPersist()
            onDismiss()
        },
        containerColor = sheetBg,
        contentColor = textColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Equalizer, contentDescription = null, tint = accent)
                    Text(stringResource(R.string.equalizer), style = MaterialTheme.typography.titleLarge, color = textColor)
                }
                Switch(
                    checked = eq.enabled,
                    onCheckedChange = {
                        audioEffects.setEnabled(it)
                        onPersist()
                    },
                    colors = SwitchDefaults.colors(checkedTrackColor = accent),
                    modifier = Modifier.testTag("equalizer_enable_switch")
                )
            }

            if (!eq.supported) {
                Text(
                    "Hardware audio effects are unavailable on this audio output session.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                audioEffects.presets.keys.forEach { preset ->
                    FilterChip(
                        selected = eq.presetName == preset,
                        onClick = {
                            if (!eq.enabled) audioEffects.setEnabled(true)
                            audioEffects.applyPreset(preset)
                            onPersist()
                        },
                        label = { Text(preset) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent.copy(alpha = 0.22f),
                            selectedLabelColor = accent
                        )
                    )
                }
            }

            HorizontalDivider(color = textColor.copy(alpha = 0.12f))

            val safeMinMb = eq.minLevelMb.toFloat()
            val safeMaxMb = eq.maxLevelMb.coerceAtLeast(eq.minLevelMb + 1).toFloat()
            val sliderColors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = textColor.copy(alpha = 0.2f)
            )

            eq.bands.forEach { band ->
                val clampedBandLevel = band.levelMb.toFloat().coerceIn(safeMinMb, safeMaxMb)
                val db = clampedBandLevel / 100f
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = FormatUtils.formatFrequency(band.centerFreqHz),
                        style = MaterialTheme.typography.labelMedium,
                        color = textColor,
                        modifier = Modifier.width(62.dp)
                    )
                    Slider(
                        value = clampedBandLevel,
                        onValueChange = {
                            if (!eq.enabled) audioEffects.setEnabled(true)
                            audioEffects.setBandLevel(band.index, it.toInt())
                        },
                        onValueChangeFinished = onPersist,
                        valueRange = safeMinMb..safeMaxMb,
                        colors = sliderColors,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = String.format(Locale.US, "%+.1fdB", db),
                        style = MaterialTheme.typography.labelSmall,
                        color = textColor,
                        modifier = Modifier.width(52.dp)
                    )
                }
            }

            HorizontalDivider(color = textColor.copy(alpha = 0.12f))

            Text(
                "${stringResource(R.string.bass_boost)}: ${eq.bassBoostStrength / 10}%",
                style = MaterialTheme.typography.titleSmall,
                color = textColor
            )
            Slider(
                value = eq.bassBoostStrength.toFloat(),
                onValueChange = {
                    if (!eq.enabled) audioEffects.setEnabled(true)
                    audioEffects.setBassBoost(it.toInt())
                },
                onValueChangeFinished = onPersist,
                valueRange = 0f..1000f,
                colors = sliderColors,
                modifier = Modifier.testTag("bass_boost_slider")
            )

            Text(
                "${stringResource(R.string.virtualizer)}: ${eq.virtualizerStrength / 10}%",
                style = MaterialTheme.typography.titleSmall,
                color = textColor
            )
            Slider(
                value = eq.virtualizerStrength.toFloat(),
                onValueChange = {
                    if (!eq.enabled) audioEffects.setEnabled(true)
                    audioEffects.setVirtualizer(it.toInt())
                },
                onValueChangeFinished = onPersist,
                valueRange = 0f..1000f,
                colors = sliderColors,
                modifier = Modifier.testTag("virtualizer_slider")
            )

            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SleepTimerSheet(
    remainingSec: Int?,
    sleepAfterTrack: Boolean,
    palette: ArtworkColorPalette,
    onSelectMinutes: (Int?) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        contentColor = palette.contentColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = palette.accentColor)
                Text(stringResource(R.string.sleep_timer), style = MaterialTheme.typography.titleLarge, color = palette.contentColor)
            }
            if (remainingSec != null) {
                Text(
                    "Playback will pause in ${FormatUtils.formatCountdown(remainingSec)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.accentColor
                )
            }
            val chipColors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = palette.accentColor.copy(alpha = 0.24f),
                selectedLabelColor = palette.accentColor,
                labelColor = palette.contentColor
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = remainingSec == null && !sleepAfterTrack,
                    onClick = { onSelectMinutes(null); onDismiss() },
                    colors = chipColors,
                    label = { Text(stringResource(R.string.sleep_timer_off)) }
                )
                listOf(5, 15, 30, 45, 60).forEach { mins ->
                    FilterChip(
                        selected = false,
                        onClick = { onSelectMinutes(mins); onDismiss() },
                        colors = chipColors,
                        label = { Text("$mins min") }
                    )
                }
                FilterChip(
                    selected = sleepAfterTrack,
                    onClick = { onSelectEndOfTrack(); onDismiss() },
                    colors = chipColors,
                    label = { Text("End of Track") }
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(
    queue: List<MediaItemModel>,
    activeIndex: Int,
    palette: ArtworkColorPalette,
    onPlayIndex: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceElevated,
        contentColor = palette.contentColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Up Next (${queue.size})",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.contentColor
                )
                if (activeIndex in queue.indices) {
                    Text(
                        text = "${activeIndex + 1} / ${queue.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accentColor
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.height(360.dp)
            ) {
                itemsIndexed(queue) { idx, media ->
                    val isCurrent = idx == activeIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isCurrent) palette.accentColor.copy(alpha = 0.18f) else Color.Transparent)
                            .clickable { onPlayIndex(idx) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.width(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isCurrent) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = "Playing",
                                    tint = palette.accentColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.secondaryContentColor
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        MediaThumbnail(
                            item = media,
                            cornerRadius = 8.dp,
                            requestWidthPx = 110,
                            requestHeightPx = 110,
                            fallbackIconSize = 18.dp,
                            modifier = Modifier.size(42.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = media.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                color = if (isCurrent) palette.accentColor else palette.contentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (media.artist.isNotBlank()) {
                                Text(
                                    text = media.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.secondaryContentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = FormatUtils.formatDuration(media.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.secondaryContentColor
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
