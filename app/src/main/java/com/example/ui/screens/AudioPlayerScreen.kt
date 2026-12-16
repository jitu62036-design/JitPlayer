package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.PlaylistEntity
import com.example.data.model.MediaItemModel
import com.example.data.model.RepeatModeState
import com.example.player.PlaybackController
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.CreatePlaylistDialog
import com.example.ui.components.MediaThumbnail
import com.example.util.ArtworkColorPalette
import com.example.util.FormatUtils
import com.example.util.SeekBarMath
import com.example.util.findActivity
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale

private data class AudioPlayerUiSnapshot(
    val currentItem: MediaItemModel? = null,
    val queue: List<MediaItemModel> = emptyList(),
    val currentQueueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeState = RepeatModeState.OFF,
    val sleepTimerRemainingSec: Int? = null,
    val sleepAfterCurrentTrack: Boolean = false
)

@Composable
fun AudioPlayerScreen(
    controller: PlaybackController,
    palette: ArtworkColorPalette,
    isFavorite: Boolean,
    playlists: List<PlaylistEntity>,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: (Long, MediaItemModel) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onShareMedia: (MediaItemModel) -> Unit,
    onPersistAudioFx: () -> Unit,
    onSwitchToVideo: () -> Unit,
    onCollapse: () -> Unit
) {
    val initialSnapshot = remember(controller) {
        val state = controller.uiState.value
        AudioPlayerUiSnapshot(
            currentItem = state.currentItem,
            queue = state.queue,
            currentQueueIndex = state.currentQueueIndex,
            isPlaying = state.isPlaying,
            durationMs = state.durationMs,
            playbackSpeed = state.playbackSpeed,
            shuffleEnabled = state.shuffleEnabled,
            repeatMode = state.repeatMode,
            sleepTimerRemainingSec = state.sleepTimerRemainingSec,
            sleepAfterCurrentTrack = state.sleepAfterCurrentTrack
        )
    }
    val uiState by remember(controller) {
        controller.uiState
            .map { state ->
                AudioPlayerUiSnapshot(
                    currentItem = state.currentItem,
                    queue = state.queue,
                    currentQueueIndex = state.currentQueueIndex,
                    isPlaying = state.isPlaying,
                    durationMs = state.durationMs,
                    playbackSpeed = state.playbackSpeed,
                    shuffleEnabled = state.shuffleEnabled,
                    repeatMode = state.repeatMode,
                    sleepTimerRemainingSec = state.sleepTimerRemainingSec,
                    sleepAfterCurrentTrack = state.sleepAfterCurrentTrack
                )
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialSnapshot)
    val eqState by controller.audioEffects.state.collectAsStateWithLifecycle()

    var showMoreMenuSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showSongDetailsDialog by remember { mutableStateOf(false) }
    var showAddToPlaylistDialog by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }

    BackHandler { onCollapse() }

    // Synchronize Android status bar & navigation bar icon luminance with the dark full-screen player
    val view = LocalView.current
    val appThemeIsLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    DisposableEffect(view, appThemeIsLight) {
        val window = view.context.findActivity()?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, view) }
        insetsController?.isAppearanceLightStatusBars = false
        insetsController?.isAppearanceLightNavigationBars = false
        onDispose {
            insetsController?.isAppearanceLightStatusBars = appThemeIsLight
            insetsController?.isAppearanceLightNavigationBars = appThemeIsLight
        }
    }

    val item = uiState.currentItem
    val fullScreenGradient = remember(
        palette.backgroundTop,
        palette.backgroundMid,
        palette.backgroundBottom
    ) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to palette.backgroundTop,
                0.48f to palette.backgroundMid,
                1.0f to palette.backgroundBottom
            )
        )
    }

    // Dedicated, 100% opaque full-screen container that completely conceals the Home screen beneath
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .background(fullScreenGradient)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {}
            )
            .testTag("audio_player_fullscreen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Navigation Bar (swipe down anywhere on header to minimize)
            var dragAccumulator by remember { mutableFloatStateOf(0f) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 6.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragAccumulator = 0f },
                            onVerticalDrag = { _, dragAmount -> dragAccumulator += dragAmount },
                            onDragEnd = {
                                if (dragAccumulator > 90f) onCollapse()
                                dragAccumulator = 0f
                            }
                        )
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Downward chevron in top-left corner to minimize
                IconButton(
                    onClick = onCollapse,
                    modifier = Modifier.testTag("audio_collapse_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Minimize player",
                        tint = palette.contentColor,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Spacer(Modifier.weight(1f))

                // Favorite heart icon in top-right
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("audio_favorite_button")
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = stringResource(R.string.favorite),
                        tint = if (isFavorite) palette.accentColor else palette.contentColor.copy(alpha = 0.88f),
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Three-dot menu beside Favorite icon
                IconButton(
                    onClick = { showMoreMenuSheet = true },
                    modifier = Modifier.testTag("audio_more_menu_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More options",
                        tint = palette.contentColor.copy(alpha = 0.90f),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Large Square Album Artwork (upper center, original proportions preserved, rounded corners)
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = palette.surfaceElevated.copy(alpha = 0.72f),
                shadowElevation = 22.dp,
                modifier = Modifier
                    .fillMaxWidth(0.90f)
                    .widthIn(max = 360.dp)
                    .aspectRatio(1f)
                    .testTag("audio_album_artwork")
            ) {
                if (item != null) {
                    MediaThumbnail(
                        item = item,
                        cornerRadius = 24.dp,
                        requestWidthPx = 1080,
                        requestHeightPx = 1080,
                        contentScale = ContentScale.Fit,
                        useDefaultArtworkImageFallback = true,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.img_default_audio_art_1797374224652),
                        contentDescription = "Default artwork",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(Modifier.height(28.dp))

            // Song Information + Equalizer icon on the right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = item?.title ?: "Nothing Playing",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.contentColor,
                        maxLines = 1,
                        modifier = Modifier
                            .fillMaxWidth()
                            .basicMarquee(iterations = Int.MAX_VALUE)
                            .testTag("audio_song_title")
                    )

                    val subtitle = buildString {
                        val artistText = item?.artist?.takeIf { it.isNotBlank() }
                        val albumText = item?.album?.takeIf { it.isNotBlank() && it != "Unknown Album" }
                        when {
                            artistText != null && albumText != null -> append("$artistText • $albumText")
                            artistText != null -> append(artistText)
                            albumText != null -> append(albumText)
                            else -> append(item?.folderName?.ifBlank { item.displayName } ?: "Select a track")
                        }
                    }

                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.secondaryContentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("audio_song_subtitle")
                    )
                }

                Spacer(Modifier.width(8.dp))

                // Equalizer icon right next to song info
                IconButton(
                    onClick = { showEqualizerSheet = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("open_equalizer_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = stringResource(R.string.equalizer),
                        tint = if (eqState.enabled) palette.accentColor else palette.contentColor.copy(alpha = 0.85f),
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            // Subtle active secondary status chips (only shown when Sleep Timer or Speed is non-default)
            val hasSleep = uiState.sleepTimerRemainingSec != null || uiState.sleepAfterCurrentTrack
            val hasCustomSpeed = uiState.playbackSpeed != 1.0f
            if (hasSleep || hasCustomSpeed || uiState.shuffleEnabled) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (uiState.shuffleEnabled) {
                        StatusMicroPill(
                            text = "Shuffle On",
                            palette = palette,
                            onClick = { controller.toggleShuffle() }
                        )
                    }
                    if (hasCustomSpeed) {
                        StatusMicroPill(
                            text = String.format(Locale.US, "%.2fx", uiState.playbackSpeed),
                            palette = palette,
                            onClick = { showSpeedSheet = true }
                        )
                    }
                    if (hasSleep) {
                        val sleepText = uiState.sleepTimerRemainingSec?.let { FormatUtils.formatCountdown(it) } ?: "End of track"
                        StatusMicroPill(
                            text = "Sleep: $sleepText",
                            palette = palette,
                            onClick = { showSleepSheet = true }
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            // Thin Minimal Seek Bar + timestamps isolated to prevent full-screen tick recompositions
            AudioSeekSection(
                controller = controller,
                itemUri = item?.uri,
                durationMs = uiState.durationMs,
                fallbackDurationMs = item?.durationMs ?: 0L,
                palette = palette
            )

            Spacer(Modifier.height(22.dp))

            // Five Horizontal Playback Controls in Exact Order:
            // Repeat | Previous | Large Circular Outlined Play/Pause | Next | Playback Queue
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 1. Repeat
                val repeatActive = uiState.repeatMode != RepeatModeState.OFF
                Box(contentAlignment = Alignment.BottomCenter) {
                    IconButton(
                        onClick = { controller.cycleRepeatMode() },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("audio_repeat_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.repeatMode == RepeatModeState.ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = "Repeat",
                            tint = if (repeatActive) palette.accentColor else palette.contentColor.copy(alpha = 0.72f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    if (repeatActive) {
                        Box(
                            modifier = Modifier
                                .padding(bottom = 4.dp)
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(palette.accentColor)
                        )
                    }
                }

                // 2. Previous Track
                IconButton(
                    onClick = { controller.skipPrevious() },
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("audio_prev_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = "Previous track",
                        tint = palette.contentColor,
                        modifier = Modifier.size(34.dp)
                    )
                }

                // 3. Large Circular Outlined Play/Pause Button (Center)
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(palette.accentColor.copy(alpha = 0.16f))
                        .border(
                            width = 2.dp,
                            color = palette.accentColor,
                            shape = CircleShape
                        )
                        .clickable { controller.togglePlayPause() }
                        .testTag("audio_play_pause_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                        tint = palette.contentColor,
                        modifier = Modifier.size(38.dp)
                    )
                }

                // 4. Next Track
                IconButton(
                    onClick = { controller.skipNext() },
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("audio_next_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next track",
                        tint = palette.contentColor,
                        modifier = Modifier.size(34.dp)
                    )
                }

                // 5. Playback Queue
                IconButton(
                    onClick = { showQueueSheet = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("open_queue_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                        contentDescription = "Playback queue",
                        tint = palette.contentColor.copy(alpha = 0.86f),
                        modifier = Modifier.size(25.dp)
                    )
                }
            }

            Spacer(Modifier.height(28.dp))
        }
    }

    // Secondary Menus & Modals
    if (showMoreMenuSheet) {
        PlayerMoreOptionsSheet(
            item = item,
            palette = palette,
            shuffleEnabled = uiState.shuffleEnabled,
            sleepTimerRemainingSec = uiState.sleepTimerRemainingSec,
            sleepAfterCurrentTrack = uiState.sleepAfterCurrentTrack,
            playbackSpeed = uiState.playbackSpeed,
            onToggleShuffle = { controller.toggleShuffle() },
            onOpenSleepTimer = { showSleepSheet = true },
            onOpenPlaybackSpeed = { showSpeedSheet = true },
            onOpenSongDetails = { showSongDetailsDialog = true },
            onAddToPlaylist = { showAddToPlaylistDialog = true },
            onShare = { item?.let(onShareMedia) },
            onSwitchToVideo = onSwitchToVideo,
            onDismiss = { showMoreMenuSheet = false }
        )
    }

    if (showEqualizerSheet) {
        EqualizerBottomSheet(
            audioEffects = controller.audioEffects,
            onPersist = onPersistAudioFx,
            onDismiss = { showEqualizerSheet = false },
            palette = palette
        )
    }

    if (showSleepSheet) {
        SleepTimerSheet(
            remainingSec = uiState.sleepTimerRemainingSec,
            sleepAfterTrack = uiState.sleepAfterCurrentTrack,
            palette = palette,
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
            palette = palette,
            onPlayIndex = {
                controller.playQueueIndex(it)
                showQueueSheet = false
            },
            onDismiss = { showQueueSheet = false }
        )
    }

    if (showSongDetailsDialog && item != null) {
        SongDetailsDialog(
            item = item,
            durationMs = uiState.durationMs,
            palette = palette,
            onDismiss = { showSongDetailsDialog = false }
        )
    }

    if (showAddToPlaylistDialog && item != null) {
        AddToPlaylistDialog(
            playlists = playlists,
            onSelectPlaylist = { pl ->
                onAddToPlaylist(pl.id, item)
                showAddToPlaylistDialog = false
            },
            onCreateNew = {
                showAddToPlaylistDialog = false
                showCreatePlaylistDialog = true
            },
            onDismiss = { showAddToPlaylistDialog = false }
        )
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onConfirm = { name ->
                onCreatePlaylist(name)
                showCreatePlaylistDialog = false
            },
            onDismiss = { showCreatePlaylistDialog = false }
        )
    }
}

@Composable
private fun StatusMicroPill(
    text: String,
    palette: ArtworkColorPalette,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = palette.accentColor.copy(alpha = 0.18f),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = palette.accentColor,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun AudioSeekSection(
    controller: PlaybackController,
    itemUri: String?,
    durationMs: Long,
    fallbackDurationMs: Long,
    palette: ArtworkColorPalette
) {
    val positionMs by remember(controller) {
        controller.uiState
            .map { it.positionMs }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = controller.uiState.value.positionMs)

    var isSeeking by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(itemUri) {
        isSeeking = false
        scrubPositionMs = 0L
    }

    val effectiveDurationMs = SeekBarMath.resolveEffectiveDurationMs(
        playerDurationMs = 0L,
        stateDurationMs = durationMs,
        itemDurationMs = fallbackDurationMs
    )
    val displayedPosMs = if (effectiveDurationMs > 0L) {
        (if (isSeeking) scrubPositionMs else positionMs).coerceIn(0L, effectiveDurationMs)
    } else {
        positionMs.coerceAtLeast(0L)
    }
    val progressFraction = SeekBarMath.positionToFraction(displayedPosMs, effectiveDurationMs)

    Column(modifier = Modifier.fillMaxWidth()) {
        MinimalArtworkSeekBar(
            progress = progressFraction,
            enabled = effectiveDurationMs > 0L,
            activeColor = palette.accentColor,
            inactiveColor = palette.contentColor.copy(alpha = 0.22f),
            thumbColor = palette.contentColor,
            onSeekFractionChange = { frac ->
                if (effectiveDurationMs > 0L) {
                    isSeeking = true
                    scrubPositionMs = SeekBarMath.fractionToPositionMs(frac, effectiveDurationMs)
                }
            },
            onSeekCommit = { frac ->
                if (effectiveDurationMs > 0L) {
                    val target = SeekBarMath.fractionToPositionMs(frac, effectiveDurationMs)
                    scrubPositionMs = target
                    controller.seekTo(target)
                }
                isSeeking = false
            },
            onSeekCancel = {
                isSeeking = false
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("audio_seek_slider")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = FormatUtils.formatDuration(displayedPosMs),
                style = MaterialTheme.typography.labelMedium,
                color = palette.secondaryContentColor
            )
            Text(
                text = FormatUtils.formatDuration(effectiveDurationMs),
                style = MaterialTheme.typography.labelMedium,
                color = palette.secondaryContentColor
            )
        }
    }
}

/**
 * Thin, minimal seek bar (3.dp track with a crisp circular seek handle and generous 36.dp vertical
 * touch target) supporting both tap-to-seek and smooth drag scrubbing with dynamic artwork colors.
 */
@Composable
private fun MinimalArtworkSeekBar(
    progress: Float,
    enabled: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    thumbColor: Color,
    onSeekFractionChange: (Float) -> Unit,
    onSeekCommit: (Float) -> Unit,
    onSeekCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbRadiusPx = with(LocalDensity.current) { 6.dp.toPx() }
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnSeekChange by rememberUpdatedState(onSeekFractionChange)
    val currentOnSeekCommit by rememberUpdatedState(onSeekCommit)
    val currentOnSeekCancel by rememberUpdatedState(onSeekCancel)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }

    val displayedFraction = (if (isDragging) dragFraction else progress).coerceIn(0f, 1f)
    val thumbRadiusDp by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 6.dp,
        animationSpec = tween(140),
        label = "seek_thumb_radius"
    )

    Box(
        modifier = modifier
            .height(36.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled) return@awaitEachGesture
                    val trackWidth = size.width.toFloat()
                    if (trackWidth <= 1f) return@awaitEachGesture

                    isDragging = true
                    var currentFraction = SeekBarMath.touchXToFraction(
                        xPx = down.position.x,
                        widthPx = trackWidth,
                        thumbRadiusPx = thumbRadiusPx
                    )
                    dragFraction = currentFraction
                    currentOnSeekChange(currentFraction)
                    down.consume()

                    var committed = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pointer = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (pointer == null || !pointer.pressed) {
                                if (pointer != null && pointer.changedToUpIgnoreConsumed()) {
                                    currentFraction = SeekBarMath.touchXToFraction(
                                        xPx = pointer.position.x,
                                        widthPx = trackWidth,
                                        thumbRadiusPx = thumbRadiusPx
                                    )
                                    dragFraction = currentFraction
                                    pointer.consume()
                                    committed = true
                                }
                                break
                            }
                            if (pointer.position != pointer.previousPosition) {
                                currentFraction = SeekBarMath.touchXToFraction(
                                    xPx = pointer.position.x,
                                    widthPx = trackWidth,
                                    thumbRadiusPx = thumbRadiusPx
                                )
                                dragFraction = currentFraction
                                currentOnSeekChange(currentFraction)
                            }
                            pointer.consume()
                        }
                    } finally {
                        isDragging = false
                        if (committed) {
                            currentOnSeekCommit(currentFraction)
                        } else {
                            currentOnSeekCancel()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
        ) {
            val trackStroke = 3.dp.toPx()
            val thumbRadius = thumbRadiusDp.toPx()
            val centerY = size.height / 2f
            val startX = thumbRadius
            val endX = (size.width - thumbRadius).coerceAtLeast(startX + 1f)
            val thumbX = startX + (endX - startX) * displayedFraction

            // Inactive background track
            drawLine(
                color = inactiveColor,
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = trackStroke,
                cap = StrokeCap.Round
            )

            // Active progress track
            if (thumbX > startX) {
                drawLine(
                    color = activeColor,
                    start = Offset(startX, centerY),
                    end = Offset(thumbX, centerY),
                    strokeWidth = trackStroke,
                    cap = StrokeCap.Round
                )
            }

            // Soft halo when actively scrubbing
            if (isDragging) {
                drawCircle(
                    color = activeColor.copy(alpha = 0.28f),
                    radius = thumbRadius * 1.9f,
                    center = Offset(thumbX, centerY)
                )
            }

            // Crisp small circular seek handle
            drawCircle(
                color = thumbColor,
                radius = thumbRadius,
                center = Offset(thumbX, centerY)
            )
            drawCircle(
                color = activeColor,
                radius = (thumbRadius * 0.45f).coerceAtLeast(1.5f),
                center = Offset(thumbX, centerY)
            )
        }
    }
}
