package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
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
import com.example.data.model.MediaType
import com.example.data.model.RepeatModeState
import com.example.player.PlaybackController
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.CreatePlaylistDialog
import com.example.ui.components.MediaThumbnail
import com.example.util.ArtworkColorPalette
import com.example.util.FormatUtils
import com.example.util.SeekBarMath
import com.example.util.findActivity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private data class AudioPlayerUiSnapshot(
    val currentItem: MediaItemModel? = null,
    val queue: List<MediaItemModel> = emptyList(),
    val currentQueueIndex: Int = -1,
    val nextItem: MediaItemModel? = null,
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
            nextItem = state.nextItem ?: computeFallbackNextItem(state.queue, state.currentQueueIndex, state.repeatMode),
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
                    nextItem = state.nextItem ?: computeFallbackNextItem(state.queue, state.currentQueueIndex, state.repeatMode),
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
    val volumeController = rememberMediaVolumeController()

    var showMoreMenuSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showSongDetailsDialog by remember { mutableStateOf(false) }
    var showAddToPlaylistDialog by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }

    // Subtle artwork swipe volume HUD state
    var showArtworkVolumeHud by remember { mutableStateOf(false) }
    var artworkVolumeHudTrigger by remember { mutableIntStateOf(0) }
    var artworkHeightPx by remember { mutableIntStateOf(1) }

    LaunchedEffect(artworkVolumeHudTrigger) {
        if (artworkVolumeHudTrigger > 0) {
            showArtworkVolumeHud = true
            delay(850L)
            if (!volumeController.isAdjusting) {
                showArtworkVolumeHud = false
            }
        }
    }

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
    val nextItem = uiState.nextItem

    // Track natural artwork aspect ratio per track to eliminate vertical letterboxing
    val defaultAspectRatio = if (item?.mediaType == MediaType.VIDEO) 16f / 9f else 1f
    var resolvedAspectRatio by remember(item?.uri, item?.albumArtUri) {
        mutableFloatStateOf(defaultAspectRatio)
    }
    val animatedAspectRatio by animateFloatAsState(
        targetValue = resolvedAspectRatio.coerceIn(0.80f, 1.85f),
        animationSpec = tween(durationMillis = 260),
        label = "audio_artwork_aspect_ratio"
    )

    val amoledAmbientBrush = remember(
        palette.backgroundTop,
        palette.backgroundMid,
        palette.accentColor,
        palette.complementaryAccent
    ) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to lerp(palette.backgroundTop, palette.accentColor, 0.08f),
                0.34f to palette.backgroundMid,
                0.70f to Color.Black,
                1.0f to Color.Black
            )
        )
    }
    val artworkBorderBrush = remember(palette.accentColor, palette.complementaryAccent) {
        Brush.linearGradient(
            colors = listOf(
                palette.accentColor.copy(alpha = 0.72f),
                palette.complementaryAccent.copy(alpha = 0.52f),
                palette.accentColor.copy(alpha = 0.34f)
            )
        )
    }
    val controlAccentTint = lerp(palette.contentColor, palette.accentColor, 0.24f)
    val playRingBrush = remember(palette.accentColor, palette.complementaryAccent) {
        Brush.linearGradient(
            colors = listOf(palette.accentColor, palette.complementaryAccent)
        )
    }

    // Dedicated, 100% opaque full-screen AMOLED container that completely conceals Home beneath
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .background(amoledAmbientBrush)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {}
            )
            .testTag("audio_player_fullscreen"),
        contentAlignment = Alignment.TopCenter
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val isCompactHeight = maxHeight < 700.dp
            val isTallHeight = maxHeight >= 800.dp
            val horizontalPad = if (maxWidth < 360.dp) 14.dp else 20.dp
            val availableWidth = (maxWidth - horizontalPad * 2).coerceAtLeast(180.dp)
            val hasNext = nextItem != null

            // Cap artwork height smartly so every control fits cleanly with zero dead gaps
            val artworkMaxHeight = when {
                isCompactHeight && hasNext -> (maxHeight * 0.28f).coerceIn(140.dp, 205.dp)
                isCompactHeight -> (maxHeight * 0.36f).coerceIn(160.dp, 240.dp)
                isTallHeight && hasNext -> (maxHeight * 0.36f).coerceIn(220.dp, 310.dp)
                hasNext -> (maxHeight * 0.33f).coerceIn(195.dp, 275.dp)
                else -> (maxHeight * 0.40f).coerceIn(230.dp, 340.dp)
            }
            val idealHeightForFullWidth = availableWidth / animatedAspectRatio
            val artworkWidth = if (idealHeightForFullWidth <= artworkMaxHeight) {
                availableWidth
            } else {
                (artworkMaxHeight * animatedAspectRatio).coerceAtMost(availableWidth)
            }
            val artworkHeight = if (idealHeightForFullWidth <= artworkMaxHeight) {
                idealHeightForFullWidth.coerceAtLeast(120.dp)
            } else {
                artworkMaxHeight
            }

            val artworkToInfoGap = if (isCompactHeight) 10.dp else 16.dp
            val infoToSeekGap = if (isCompactHeight) 4.dp else 8.dp
            val seekToControlsGap = if (isCompactHeight) 4.dp else 6.dp
            val controlsToQuickGap = if (isCompactHeight) 8.dp else 12.dp
            val bottomSectionGap = if (isCompactHeight) 8.dp else 10.dp
            val artworkShape = RoundedCornerShape(22.dp)
            val currentVolumeController by rememberUpdatedState(volumeController)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState(), enabled = isCompactHeight)
                    .padding(horizontal = horizontalPad),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1. Top Navigation Bar (minimize, favorite, three-dot menu)
                var dragAccumulator by remember { mutableFloatStateOf(0f) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = if (isCompactHeight) 0.dp else 4.dp)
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

                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.testTag("audio_favorite_button")
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = stringResource(R.string.favorite),
                            tint = if (isFavorite) {
                                palette.accentColor
                            } else {
                                lerp(palette.contentColor, palette.accentColor, 0.14f).copy(alpha = 0.88f)
                            },
                            modifier = Modifier.size(24.dp)
                        )
                    }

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

                Spacer(Modifier.height(if (isCompactHeight) 4.dp else 8.dp))

                // 2. Adaptive Album Artwork with subtle dynamic gradient border & soft ambient glow
                Box(
                    modifier = Modifier
                        .width(artworkWidth)
                        .height(artworkHeight)
                        .drawBehind {
                            val cornerPx = 22.dp.toPx()
                            val glowSpreadOuter = 20.dp.toPx()
                            val glowSpreadInner = 8.dp.toPx()

                            // Soft outer ambient wash matching extracted dominant & complementary colors
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        palette.accentColor.copy(alpha = 0.24f),
                                        palette.complementaryAccent.copy(alpha = 0.10f),
                                        Color.Transparent
                                    ),
                                    center = Offset(size.width * 0.5f, size.height * 0.52f),
                                    radius = size.maxDimension * 0.72f + glowSpreadOuter
                                ),
                                radius = size.maxDimension * 0.72f + glowSpreadOuter,
                                center = Offset(size.width * 0.5f, size.height * 0.52f)
                            )
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        palette.accentColor.copy(alpha = 0.18f),
                                        palette.complementaryAccent.copy(alpha = 0.12f)
                                    )
                                ),
                                topLeft = Offset(-glowSpreadInner, -glowSpreadInner),
                                size = Size(size.width + glowSpreadInner * 2f, size.height + glowSpreadInner * 2f),
                                cornerRadius = CornerRadius(cornerPx + glowSpreadInner, cornerPx + glowSpreadInner)
                            )
                        }
                        .onSizeChanged { artworkHeightPx = it.height.coerceAtLeast(1) }
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    currentVolumeController.isAdjusting = true
                                    showArtworkVolumeHud = true
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    val sensitivity = artworkHeightPx.toFloat().coerceAtLeast(180f)
                                    val delta = -dragAmount / sensitivity
                                    currentVolumeController.adjustByDelta(delta)
                                    showArtworkVolumeHud = true
                                },
                                onDragEnd = {
                                    currentVolumeController.isAdjusting = false
                                    artworkVolumeHudTrigger++
                                },
                                onDragCancel = {
                                    currentVolumeController.isAdjusting = false
                                    artworkVolumeHudTrigger++
                                }
                            )
                        }
                        .testTag("audio_album_artwork"),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = artworkShape,
                        color = palette.surfaceElevated.copy(alpha = 0.65f),
                        shadowElevation = 18.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .border(width = 1.5.dp, brush = artworkBorderBrush, shape = artworkShape)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (item != null) {
                                MediaThumbnail(
                                    item = item,
                                    cornerRadius = 22.dp,
                                    requestWidthPx = 1080,
                                    requestHeightPx = 1080,
                                    contentScale = ContentScale.Crop,
                                    useDefaultArtworkImageFallback = true,
                                    onAspectRatioResolved = { ratio ->
                                        if (ratio.isFinite() && ratio > 0.1f) {
                                            resolvedAspectRatio = ratio.coerceIn(0.80f, 1.85f)
                                        }
                                    },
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

                            // Translucent volume feedback overlay during artwork vertical swipe
                            androidx.compose.animation.AnimatedVisibility(
                                visible = showArtworkVolumeHud,
                                enter = fadeIn(tween(120)),
                                exit = fadeOut(tween(240)),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.Black.copy(alpha = 0.74f))
                                        .border(1.dp, palette.accentColor.copy(alpha = 0.56f), RoundedCornerShape(50))
                                        .padding(horizontal = 14.dp, vertical = 7.dp)
                                        .testTag("audio_artwork_volume_hud"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (volumeController.isMuted) {
                                            Icons.AutoMirrored.Rounded.VolumeOff
                                        } else {
                                            Icons.AutoMirrored.Rounded.VolumeUp
                                        },
                                        contentDescription = null,
                                        tint = palette.accentColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    LinearProgressIndicator(
                                        progress = { volumeController.volumeFraction },
                                        color = palette.accentColor,
                                        trackColor = Color.White.copy(alpha = 0.24f),
                                        strokeCap = StrokeCap.Round,
                                        modifier = Modifier
                                            .width(76.dp)
                                            .height(4.dp)
                                    )
                                    Text(
                                        text = "${volumeController.volumePercent}%",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(artworkToInfoGap))

                // 3. Song Title, Artist Name & Equalizer Icon
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = item?.title ?: "Nothing Playing",
                            style = if (isCompactHeight) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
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

                    IconButton(
                        onClick = { showEqualizerSheet = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("open_equalizer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = stringResource(R.string.equalizer),
                            tint = if (eqState.enabled) palette.accentColor else controlAccentTint,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Spacer(Modifier.height(infoToSeekGap))

                // 4. Playback Seekbar with elapsed and total duration
                AudioSeekSection(
                    controller = controller,
                    itemUri = item?.uri,
                    durationMs = uiState.durationMs,
                    fallbackDurationMs = item?.durationMs ?: 0L,
                    palette = palette
                )

                Spacer(Modifier.height(seekToControlsGap))

                // 5. Main Playback Controls (moved closer to seekbar)
                // Order: Repeat | Previous Track | Play/Pause | Next Track | Playback Queue
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                                tint = if (repeatActive) {
                                    palette.accentColor
                                } else {
                                    lerp(palette.secondaryContentColor, palette.accentColor, 0.22f)
                                },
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

                    IconButton(
                        onClick = { controller.skipPrevious() },
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("audio_prev_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous track",
                            tint = controlAccentTint,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    val playButtonSize = if (isCompactHeight) 62.dp else 70.dp
                    Box(
                        modifier = Modifier
                            .size(playButtonSize)
                            .drawBehind {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            palette.accentColor.copy(alpha = 0.28f),
                                            palette.complementaryAccent.copy(alpha = 0.10f),
                                            Color.Transparent
                                        )
                                    ),
                                    radius = size.maxDimension * 0.78f
                                )
                            }
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        palette.accentColor.copy(alpha = 0.20f),
                                        palette.complementaryAccent.copy(alpha = 0.12f)
                                    )
                                )
                            )
                            .border(
                                width = 2.dp,
                                brush = playRingBrush,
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
                            modifier = Modifier.size(if (isCompactHeight) 34.dp else 38.dp)
                        )
                    }

                    IconButton(
                        onClick = { controller.skipNext() },
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("audio_next_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next track",
                            tint = controlAccentTint,
                            modifier = Modifier.size(34.dp)
                        )
                    }

                    IconButton(
                        onClick = { showQueueSheet = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("open_queue_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "Playback queue",
                            tint = controlAccentTint,
                            modifier = Modifier.size(25.dp)
                        )
                    }
                }

                // Distribute remaining space gently without leaving dead voids
                if (!isCompactHeight) {
                    Spacer(Modifier.weight(1f, fill = true))
                    Spacer(Modifier.height(controlsToQuickGap))
                } else {
                    Spacer(Modifier.height(controlsToQuickGap))
                }

                // 6. Quick Audio Controls: Shuffle | Equalizer | Sleep Timer | Speed
                AudioQuickControlsRow(
                    shuffleEnabled = uiState.shuffleEnabled,
                    equalizerEnabled = eqState.enabled,
                    sleepTimerRemainingSec = uiState.sleepTimerRemainingSec,
                    sleepAfterCurrentTrack = uiState.sleepAfterCurrentTrack,
                    playbackSpeed = uiState.playbackSpeed,
                    palette = palette,
                    compact = isCompactHeight,
                    onToggleShuffle = { controller.toggleShuffle() },
                    onOpenEqualizer = { showEqualizerSheet = true },
                    onOpenSleepTimer = { showSleepSheet = true },
                    onOpenSpeed = { showSpeedSheet = true }
                )

                // 7. Up Next Card (directly below Quick Audio Controls and ABOVE Volume Slider)
                AnimatedVisibility(
                    visible = nextItem != null,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(150))
                ) {
                    Column {
                        Spacer(Modifier.height(bottomSectionGap))
                        if (nextItem != null) {
                            UpNextCard(
                                nextItem = nextItem,
                                palette = palette,
                                compact = isCompactHeight,
                                onClick = { showQueueSheet = true }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(bottomSectionGap))

                // 8. Media Volume Slider (at bottom, below Up Next Card)
                AudioVolumeSliderCard(
                    volumeController = volumeController,
                    palette = palette,
                    compact = isCompactHeight
                )

                Spacer(Modifier.height(if (isCompactHeight) 10.dp else 14.dp))
            }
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
            onDismiss = { showSpeedSheet = false },
            accentColor = palette.accentColor,
            containerColor = palette.surfaceElevated,
            contentColor = palette.contentColor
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

private fun computeFallbackNextItem(
    queue: List<MediaItemModel>,
    currentIndex: Int,
    repeatMode: RepeatModeState
): MediaItemModel? {
    val nextIdx = PlaybackController.resolveNextQueueIndex(
        queueSize = queue.size,
        currentIndex = currentIndex,
        repeatMode = repeatMode
    ) ?: return null
    return queue.getOrNull(nextIdx)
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
        MinimalArtworkSlider(
            progress = progressFraction,
            enabled = effectiveDurationMs > 0L,
            activeColor = palette.accentColor,
            activeEndColor = palette.complementaryAccent,
            inactiveColor = palette.contentColor.copy(alpha = 0.22f),
            thumbColor = palette.contentColor,
            thumbRingColor = palette.accentColor,
            onValueChange = { frac ->
                if (effectiveDurationMs > 0L) {
                    isSeeking = true
                    scrubPositionMs = SeekBarMath.fractionToPositionMs(frac, effectiveDurationMs)
                }
            },
            onValueCommit = { frac ->
                if (effectiveDurationMs > 0L) {
                    val target = SeekBarMath.fractionToPositionMs(frac, effectiveDurationMs)
                    scrubPositionMs = target
                    controller.seekTo(target)
                }
                isSeeking = false
            },
            onValueCancel = {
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
