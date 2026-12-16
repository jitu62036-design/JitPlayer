package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.MediaType
import com.example.data.model.RepeatModeState
import com.example.player.AudioEffectsManager
import com.example.player.PlaybackController
import com.example.util.FormatUtils
import java.util.Locale

@Composable
fun AudioPlayerScreen(
    controller: PlaybackController,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPersistAudioFx: () -> Unit,
    onSwitchToVideo: () -> Unit,
    onCollapse: () -> Unit
) {
    val uiState by controller.uiState.collectAsStateWithLifecycle()
    val eqState by controller.audioEffects.state.collectAsStateWithLifecycle()

    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var isSeeking by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    BackHandler { onCollapse() }

    val item = uiState.currentItem
    val primary = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.22f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onCollapse, modifier = Modifier.testTag("audio_collapse_button")) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Collapse", modifier = Modifier.size(30.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (item?.isNetwork == true) "NETWORK STREAM" else "NOW PLAYING",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    val appName = stringResource(R.string.app_name)
                    Text(
                        text = item?.folderName?.ifBlank { appName } ?: appName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item?.mediaType == MediaType.VIDEO) {
                    IconButton(onClick = onSwitchToVideo, modifier = Modifier.testTag("switch_to_video_button")) {
                        Icon(Icons.Default.OndemandVideo, contentDescription = "Switch to Video", tint = primary)
                    }
                } else {
                    IconButton(onClick = onToggleFavorite, modifier = Modifier.testTag("audio_favorite_button")) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = stringResource(R.string.favorite),
                            tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            // Album Art Card
            Surface(
                shape = RoundedCornerShape(28.dp),
                tonalElevation = 8.dp,
                shadowElevation = 18.dp,
                modifier = Modifier
                    .fillMaxWidth(0.84f)
                    .aspectRatio(1f)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(R.drawable.img_default_audio_art_1797374224652),
                        contentDescription = "Default artwork",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (!item?.albumArtUri.isNullOrBlank()) {
                        AsyncImage(
                            model = item?.albumArtUri,
                            contentDescription = item?.title ?: "Album Art",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            Spacer(Modifier.height(26.dp))

            // Metadata
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item?.title ?: "Nothing Playing",
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = listOfNotNull(
                            item?.artist?.takeIf { it.isNotBlank() },
                            item?.album?.takeIf { it.isNotBlank() }
                        ).joinToString(" • ").ifBlank { item?.displayName ?: "Select a track" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (uiState.sleepTimerRemainingSec != null || uiState.sleepAfterCurrentTrack) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.clickable { showSleepSheet = true }
                    ) {
                        Text(
                            text = uiState.sleepTimerRemainingSec?.let { FormatUtils.formatCountdown(it) } ?: "End",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Seekbar (clamped with scrub commit to prevent out-of-range crashes and seek spam)
            val safeDurationMs = uiState.durationMs.coerceAtLeast(1L)
            val displayedPosMs = (if (isSeeking) scrubPositionMs else uiState.positionMs)
                .coerceIn(0L, safeDurationMs)
            Slider(
                value = displayedPosMs.toFloat(),
                onValueChange = {
                    isSeeking = true
                    scrubPositionMs = it.toLong().coerceIn(0L, safeDurationMs)
                },
                onValueChangeFinished = {
                    if (isSeeking) {
                        controller.seekTo(scrubPositionMs)
                        isSeeking = false
                    }
                },
                valueRange = 0f..safeDurationMs.toFloat(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("audio_seek_slider")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(FormatUtils.formatDuration(displayedPosMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(FormatUtils.formatDuration(uiState.durationMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Spacer(Modifier.height(14.dp))

            // Transport Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { controller.toggleShuffle() },
                    modifier = Modifier.testTag("audio_shuffle_button")
                ) {
                    Icon(
                        Icons.Default.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (uiState.shuffleEnabled) primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { controller.skipPrevious() },
                    modifier = Modifier.size(52.dp).testTag("audio_prev_button")
                ) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp))
                }
                IconButton(
                    onClick = { controller.togglePlayPause() },
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(primary)
                        .testTag("audio_play_pause_button")
                ) {
                    Icon(
                        imageVector = if (uiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(38.dp)
                    )
                }
                IconButton(
                    onClick = { controller.skipNext() },
                    modifier = Modifier.size(52.dp).testTag("audio_next_button")
                ) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
                }
                IconButton(
                    onClick = { controller.cycleRepeatMode() },
                    modifier = Modifier.testTag("audio_repeat_button")
                ) {
                    Icon(
                        imageVector = if (uiState.repeatMode == RepeatModeState.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                        contentDescription = "Repeat",
                        tint = if (uiState.repeatMode != RepeatModeState.OFF) primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // Studio Audio Action Row (EQ, Sleep Timer, Speed, Queue)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    AudioQuickAction(
                        icon = Icons.Default.Equalizer,
                        label = stringResource(R.string.equalizer),
                        active = eqState.enabled,
                        testTag = "open_equalizer_button",
                        onClick = { showEqualizerSheet = true }
                    )
                    AudioQuickAction(
                        icon = Icons.Default.Bedtime,
                        label = stringResource(R.string.sleep_timer),
                        active = uiState.sleepTimerRemainingSec != null || uiState.sleepAfterCurrentTrack,
                        testTag = "open_sleep_timer_button",
                        onClick = { showSleepSheet = true }
                    )
                    AudioQuickAction(
                        icon = Icons.Default.Speed,
                        label = String.format(Locale.US, "%.2fx", uiState.playbackSpeed),
                        active = uiState.playbackSpeed != 1f,
                        testTag = "audio_speed_button",
                        onClick = { showSpeedSheet = true }
                    )
                    AudioQuickAction(
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        label = "Queue (${uiState.queue.size})",
                        active = false,
                        testTag = "open_queue_button",
                        onClick = { showQueueSheet = true }
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }

    if (showEqualizerSheet) {
        EqualizerBottomSheet(
            audioEffects = controller.audioEffects,
            onPersist = onPersistAudioFx,
            onDismiss = { showEqualizerSheet = false }
        )
    }

    if (showSleepSheet) {
        SleepTimerSheet(
            remainingSec = uiState.sleepTimerRemainingSec,
            sleepAfterTrack = uiState.sleepAfterCurrentTrack,
            onSelectMinutes = { controller.setSleepTimerMinutes(it) },
            onSelectEndOfTrack = { controller.setSleepAfterCurrentTrack(true) },
            onDismiss = { showSleepSheet = false }
        )
    }

    if (showSpeedSheet) {
        SpeedSelectorSheet(
            currentSpeed = uiState.playbackSpeed,
            onSelectSpeed = { controller.setPlaybackSpeed(it) },
            onDismiss = { showSpeedSheet = false }
        )
    }

    if (showQueueSheet) {
        QueueBottomSheet(
            queue = uiState.queue,
            activeIndex = uiState.currentQueueIndex,
            onPlayIndex = {
                controller.playQueueIndex(it)
                showQueueSheet = false
            },
            onDismiss = { showQueueSheet = false }
        )
    }
}

@Composable
private fun AudioQuickAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .testTag(testTag)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EqualizerBottomSheet(
    audioEffects: AudioEffectsManager,
    onPersist: () -> Unit,
    onDismiss: () -> Unit
) {
    val eq by audioEffects.state.collectAsStateWithLifecycle()

    ModalBottomSheet(onDismissRequest = {
        onPersist()
        onDismiss()
    }) {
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Equalizer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.equalizer), style = MaterialTheme.typography.titleLarge)
                }
                Switch(
                    checked = eq.enabled,
                    onCheckedChange = {
                        audioEffects.setEnabled(it)
                        onPersist()
                    },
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
                        label = { Text(preset) }
                    )
                }
            }

            HorizontalDivider()

            val safeMinMb = eq.minLevelMb.toFloat()
            val safeMaxMb = eq.maxLevelMb.coerceAtLeast(eq.minLevelMb + 1).toFloat()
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
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = String.format(Locale.US, "%+.1fdB", db),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(52.dp)
                    )
                }
            }

            HorizontalDivider()

            Text(
                "${stringResource(R.string.bass_boost)}: ${eq.bassBoostStrength / 10}%",
                style = MaterialTheme.typography.titleSmall
            )
            Slider(
                value = eq.bassBoostStrength.toFloat(),
                onValueChange = {
                    if (!eq.enabled) audioEffects.setEnabled(true)
                    audioEffects.setBassBoost(it.toInt())
                },
                onValueChangeFinished = onPersist,
                valueRange = 0f..1000f,
                modifier = Modifier.testTag("bass_boost_slider")
            )

            Text(
                "${stringResource(R.string.virtualizer)}: ${eq.virtualizerStrength / 10}%",
                style = MaterialTheme.typography.titleSmall
            )
            Slider(
                value = eq.virtualizerStrength.toFloat(),
                onValueChange = {
                    if (!eq.enabled) audioEffects.setEnabled(true)
                    audioEffects.setVirtualizer(it.toInt())
                },
                onValueChangeFinished = onPersist,
                valueRange = 0f..1000f,
                modifier = Modifier.testTag("virtualizer_slider")
            )

            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SleepTimerSheet(
    remainingSec: Int?,
    sleepAfterTrack: Boolean,
    onSelectMinutes: (Int?) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.sleep_timer), style = MaterialTheme.typography.titleLarge)
            }
            if (remainingSec != null) {
                Text(
                    "Playback will pause in ${FormatUtils.formatCountdown(remainingSec)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = remainingSec == null && !sleepAfterTrack,
                    onClick = { onSelectMinutes(null); onDismiss() },
                    label = { Text(stringResource(R.string.sleep_timer_off)) }
                )
                listOf(5, 15, 30, 45, 60).forEach { mins ->
                    FilterChip(
                        selected = false,
                        onClick = { onSelectMinutes(mins); onDismiss() },
                        label = { Text("$mins min") }
                    )
                }
                FilterChip(
                    selected = sleepAfterTrack,
                    onClick = { onSelectEndOfTrack(); onDismiss() },
                    label = { Text("End of Track") }
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueBottomSheet(
    queue: List<com.example.data.model.MediaItemModel>,
    activeIndex: Int,
    onPlayIndex: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text("Up Next (${queue.size})", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.height(340.dp)
            ) {
                itemsIndexed(queue) { idx, media ->
                    val isCurrent = idx == activeIndex
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPlayIndex(idx) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(26.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    media.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (media.artist.isNotBlank()) {
                                    Text(
                                        media.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                            Text(
                                FormatUtils.formatDuration(media.durationMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
