package com.example.ui.screens

import android.graphics.drawable.Drawable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.graphicsLayer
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
import com.example.util.ArtworkPaletteExtractor
import com.example.util.FormatUtils
import com.example.util.SeekBarMath
import com.example.util.findActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    onCollapse: () -> Unit,
    dynamicArtworkColorsEnabled: Boolean = true,
    onArtworkPaletteExtracted: (cacheKey: String, palette: ArtworkColorPalette) -> Unit = { _, _ -> },
    onArtworkUnavailable: (cacheKey: String) -> Unit = {}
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
    val paletteScope = rememberCoroutineScope()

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
    val itemCacheKey = if (item != null) "${item.uri}|${item.albumArtUri.orEmpty()}" else ""
    val currentItemCacheKey by rememberUpdatedState(itemCacheKey)
    val currentDynamicEnabled by rememberUpdatedState(dynamicArtworkColorsEnabled)
    val currentOnExtracted by rememberUpdatedState(onArtworkPaletteExtracted)
    val currentOnUnavailable by rememberUpdatedState(onArtworkUnavailable)

    // Preserve exact original aspect ratio per track (cached to eliminate flicker when revisiting)
    val fallbackAspectRatio = if (item?.mediaType == MediaType.VIDEO) 16f / 9f else 1f
    var resolvedAspectRatio by remember(itemCacheKey) {
        mutableFloatStateOf(
            AudioPlayerLayoutMath.getCachedAspectRatio(itemCacheKey) ?: fallbackAspectRatio
        )
    }

    // Extract colors directly from the actual Coil Drawable once loaded so colors ALWAYS match
    // the displayed artwork and never stay stuck on blue/cyan.
    val handleArtworkDrawableLoaded: (String, Drawable?) -> Unit = remember {
        { expectedKey: String, drawable: Drawable? ->
            if (currentDynamicEnabled && expectedKey.isNotEmpty() && expectedKey == currentItemCacheKey) {
                if (drawable == null) {
                    currentOnUnavailable(expectedKey)
                } else {
                    val cached = ArtworkPaletteExtractor.getCached(expectedKey)
                    if (cached != null && cached.isArtworkDerived) {
                        currentOnExtracted(expectedKey, cached)
                    } else {
                        paletteScope.launch {
                            val extracted = withContext(Dispatchers.Default) {
                                ArtworkPaletteExtractor.extractFromDrawable(drawable)
                            }
                            if (currentDynamicEnabled && expectedKey == currentItemCacheKey) {
                                if (extracted != null && extracted.isArtworkDerived) {
                                    currentOnExtracted(expectedKey, extracted)
                                } else {
                                    currentOnUnavailable(expectedKey)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val amoledAmbientBrush = remember(
        palette.backgroundTop,
        palette.backgroundMid,
        palette.accentColor
    ) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to lerp(palette.backgroundTop, palette.accentColor, 0.12f),
                0.36f to palette.backgroundMid,
                0.72f to Color.Black,
                1.0f to Color.Black
            )
        )
    }
    val artworkBorderBrush = remember(palette.accentColor, palette.complementaryAccent) {
        Brush.linearGradient(
            colors = listOf(
                palette.accentColor.copy(alpha = 0.78f),
                palette.complementaryAccent.copy(alpha = 0.56f),
                palette.accentColor.copy(alpha = 0.36f)
            )
        )
    }
    val controlAccentTint = lerp(palette.contentColor, palette.accentColor, 0.28f)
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
            val horizontalPad = if (maxWidth < 360.dp) 14.dp else 20.dp
            val hasNext = nextItem != null

            val targetLayout = AudioPlayerLayoutMath.compute(
                screenWidthDp = maxWidth.value,
                screenHeightDp = maxHeight.value,
                horizontalPaddingDp = horizontalPad.value,
                rawAspectRatio = resolvedAspectRatio,
                hasNextItem = hasNext
            )

            // Smooth layout transitions when switching between rectangular and square artwork
            val layoutAnimSpec = tween<androidx.compose.ui.unit.Dp>(durationMillis = 280)
            val artworkWidth by animateDpAsState(targetLayout.artworkWidthDp.dp, layoutAnimSpec, label = "art_w")
            val artworkHeight by animateDpAsState(targetLayout.artworkHeightDp.dp, layoutAnimSpec, label = "art_h")
            val gapTopToArt by animateDpAsState(targetLayout.gapTopToArtDp.dp, layoutAnimSpec, label = "gap_top")
            val gapArtToInfo by animateDpAsState(targetLayout.gapArtToInfoDp.dp, layoutAnimSpec, label = "gap_art_info")
            val gapInfoToSeek by animateDpAsState(targetLayout.gapInfoToSeekDp.dp, layoutAnimSpec, label = "gap_info_seek")
            val gapSeekToControls by animateDpAsState(targetLayout.gapSeekToControlsDp.dp, layoutAnimSpec, label = "gap_seek_ctrl")
            val gapControlsToQuick by animateDpAsState(targetLayout.gapControlsToQuickDp.dp, layoutAnimSpec, label = "gap_ctrl_quick")
            val gapQuickToUpNext by animateDpAsState(targetLayout.gapQuickToUpNextDp.dp, layoutAnimSpec, label = "gap_quick_next")
            val gapUpNextToVolume by animateDpAsState(targetLayout.gapUpNextToVolumeDp.dp, layoutAnimSpec, label = "gap_next_vol")
            val bottomPadding by animateDpAsState(targetLayout.bottomPaddingDp.dp, layoutAnimSpec, label = "pad_bottom")

            val isCompact = targetLayout.isCompact
            val artworkShape = RoundedCornerShape(22.dp)
            val currentVolumeController by rememberUpdatedState(volumeController)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState(), enabled = targetLayout.needsScroll)
                    .padding(horizontal = horizontalPad),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 1. Top Navigation Bar (minimize and three-dot menu only)
                var dragAccumulator by remember { mutableFloatStateOf(0f) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp)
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
                        onClick = { showMoreMenuSheet = true },
                        modifier = Modifier.testTag("audio_more_menu_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "More options",
                            tint = palette.contentColor.copy(alpha = 0.92f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(Modifier.height(gapTopToArt))

                // 2. Adaptive Album Artwork preserving exact original aspect ratio (no crop/stretch/bars)
                Box(
                    modifier = Modifier
                        .width(artworkWidth)
                        .height(artworkHeight)
                        .drawBehind {
                            val cornerPx = 22.dp.toPx()
                            val glowSpreadOuter = 22.dp.toPx()
                            val glowSpreadInner = 7.dp.toPx()

                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        palette.accentColor.copy(alpha = 0.28f),
                                        palette.complementaryAccent.copy(alpha = 0.12f),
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
                                        palette.accentColor.copy(alpha = 0.20f),
                                        palette.complementaryAccent.copy(alpha = 0.14f)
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
                        color = Color.Transparent,
                        shadowElevation = 18.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .border(width = 1.5.dp, brush = artworkBorderBrush, shape = artworkShape)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (item != null) {
                                val expectedKey = itemCacheKey
                                MediaThumbnail(
                                    item = item,
                                    cornerRadius = 22.dp,
                                    requestWidthPx = 1080,
                                    requestHeightPx = 1080,
                                    contentScale = ContentScale.Fit,
                                    useDefaultArtworkImageFallback = true,
                                    onAspectRatioResolved = { ratio ->
                                        if (ratio.isFinite() && ratio > 0.1f) {
                                            val clamped = ratio.coerceIn(
                                                AudioPlayerLayoutMath.MIN_ASPECT_RATIO,
                                                AudioPlayerLayoutMath.MAX_ASPECT_RATIO
                                            )
                                            AudioPlayerLayoutMath.putCachedAspectRatio(expectedKey, clamped)
                                            if (expectedKey == currentItemCacheKey) {
                                                resolvedAspectRatio = clamped
                                            }
                                        }
                                    },
                                    onArtworkDrawableLoaded = { drawable ->
                                        handleArtworkDrawableLoaded(expectedKey, drawable)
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

                Spacer(Modifier.height(gapArtToInfo))

                // 3. Song Title, Artist Name & Animated Favorite Heart Button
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
                            style = if (isCompact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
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

                    val favoriteScale = remember { Animatable(1f) }
                    var hasObservedFavoriteState by remember { mutableStateOf(false) }
                    LaunchedEffect(isFavorite) {
                        if (hasObservedFavoriteState) {
                            favoriteScale.snapTo(1f)
                            favoriteScale.animateTo(
                                targetValue = if (isFavorite) 1.24f else 0.88f,
                                animationSpec = tween(durationMillis = 120)
                            )
                            favoriteScale.animateTo(
                                targetValue = 1f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                        } else {
                            hasObservedFavoriteState = true
                        }
                    }
                    val favoriteTint by animateColorAsState(
                        targetValue = if (isFavorite) {
                            palette.accentColor
                        } else {
                            lerp(palette.contentColor, palette.accentColor, 0.16f).copy(alpha = 0.88f)
                        },
                        animationSpec = tween(durationMillis = 200),
                        label = "favorite_tint"
                    )

                    IconButton(
                        onClick = onToggleFavorite,
                        enabled = item != null,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("audio_favorite_button")
                    ) {
                        AnimatedContent(
                            targetState = isFavorite,
                            transitionSpec = {
                                (fadeIn(tween(150)) + scaleIn(tween(180), initialScale = 0.72f)) togetherWith
                                    (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.72f))
                            },
                            label = "favorite_icon"
                        ) { favored ->
                            Icon(
                                imageVector = if (favored) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = stringResource(R.string.favorite),
                                tint = favoriteTint,
                                modifier = Modifier
                                    .size(26.dp)
                                    .graphicsLayer {
                                        scaleX = favoriteScale.value
                                        scaleY = favoriteScale.value
                                    }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(gapInfoToSeek))

                // 4. Playback Seekbar with elapsed and total duration
                AudioSeekSection(
                    controller = controller,
                    itemUri = item?.uri,
                    durationMs = uiState.durationMs,
                    fallbackDurationMs = item?.durationMs ?: 0L,
                    palette = palette
                )

                Spacer(Modifier.height(gapSeekToControls))

                // 5. Main Playback Controls: Repeat | Previous | Play/Pause | Next | Playback Queue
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
                                    lerp(palette.secondaryContentColor, palette.accentColor, 0.24f)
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

                    val playButtonSize = if (isCompact) 62.dp else 70.dp
                    Box(
                        modifier = Modifier
                            .size(playButtonSize)
                            .drawBehind {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            palette.accentColor.copy(alpha = 0.30f),
                                            palette.complementaryAccent.copy(alpha = 0.12f),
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
                                        palette.accentColor.copy(alpha = 0.22f),
                                        palette.complementaryAccent.copy(alpha = 0.13f)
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
                            modifier = Modifier.size(if (isCompact) 34.dp else 38.dp)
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

                Spacer(Modifier.height(gapControlsToQuick))

                // 6. Quick Audio Controls: Shuffle | Equalizer | Sleep Timer | Speed
                AudioQuickControlsRow(
                    shuffleEnabled = uiState.shuffleEnabled,
                    equalizerEnabled = eqState.enabled,
                    sleepTimerRemainingSec = uiState.sleepTimerRemainingSec,
                    sleepAfterCurrentTrack = uiState.sleepAfterCurrentTrack,
                    playbackSpeed = uiState.playbackSpeed,
                    palette = palette,
                    compact = isCompact,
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
                        Spacer(Modifier.height(gapQuickToUpNext))
                        if (nextItem != null) {
                            UpNextCard(
                                nextItem = nextItem,
                                palette = palette,
                                compact = isCompact,
                                onClick = { showQueueSheet = true }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(gapUpNextToVolume))

                // 8. Media Volume Slider (at bottom, below Up Next Card)
                AudioVolumeSliderCard(
                    volumeController = volumeController,
                    palette = palette,
                    compact = isCompact
                )

                Spacer(Modifier.height(bottomPadding))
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
            onMoveItem = { fromIdx, toIdx ->
                controller.moveQueueItem(fromIdx, toIdx)
            },
            onRemoveItem = { removeIdx ->
                controller.removeQueueItem(removeIdx)
            },
            onUndoRemove = { entry ->
                controller.undoRemoveQueueItem(entry)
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
