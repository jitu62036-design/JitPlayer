package com.example.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.os.Build
import android.util.Rational
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioTrackInfo
import com.example.data.model.DecoderMode
import com.example.data.model.MediaItemModel
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTrackInfo
import com.example.player.HoldGestureMode
import com.example.player.PlaybackController
import com.example.ui.components.rememberVideoThumbnailAccentColor
import com.example.util.FormatUtils
import com.example.util.SeekBarMath
import com.example.util.findActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private enum class ActiveGestureMode {
    NONE,
    BRIGHTNESS,
    VOLUME,
    SEEK,
    ZOOM,
    LONG_PRESS_REWIND,
    LONG_PRESS_FORWARD
}

private data class VideoPlayerUiSnapshot(
    val currentItem: MediaItemModel? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val decoderMode: DecoderMode = DecoderMode.HW_PLUS,
    val playerRevision: Int = 0,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val audioTracks: List<AudioTrackInfo> = emptyList(),
    val subtitleTracks: List<SubtitleTrackInfo> = emptyList(),
    val externalSubtitleName: String? = null,
    val activeSubtitleText: String = "",
    val subtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(),
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val errorMessage: String? = null,
    val holdGestureMode: HoldGestureMode = HoldGestureMode.NONE
)

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    controller: PlaybackController,
    isInPipMode: Boolean,
    onBack: () -> Unit,
    onSwitchToBackgroundAudio: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val initialSnapshot = remember(controller) {
        val state = controller.uiState.value
        VideoPlayerUiSnapshot(
            currentItem = state.currentItem,
            isPlaying = state.isPlaying,
            isBuffering = state.isBuffering,
            durationMs = state.durationMs,
            playbackSpeed = state.playbackSpeed,
            decoderMode = state.decoderMode,
            playerRevision = state.playerRevision,
            aspectRatioMode = state.aspectRatioMode,
            audioTracks = state.audioTracks,
            subtitleTracks = state.subtitleTracks,
            externalSubtitleName = state.externalSubtitleName,
            activeSubtitleText = state.activeSubtitleText,
            subtitleStyle = state.subtitleStyle,
            videoWidth = state.videoWidth,
            videoHeight = state.videoHeight,
            errorMessage = state.errorMessage,
            holdGestureMode = state.holdGestureMode
        )
    }
    val uiState by remember(controller) {
        controller.uiState
            .map { state ->
                VideoPlayerUiSnapshot(
                    currentItem = state.currentItem,
                    isPlaying = state.isPlaying,
                    isBuffering = state.isBuffering,
                    durationMs = state.durationMs,
                    playbackSpeed = state.playbackSpeed,
                    decoderMode = state.decoderMode,
                    playerRevision = state.playerRevision,
                    aspectRatioMode = state.aspectRatioMode,
                    audioTracks = state.audioTracks,
                    subtitleTracks = state.subtitleTracks,
                    externalSubtitleName = state.externalSubtitleName,
                    activeSubtitleText = state.activeSubtitleText,
                    subtitleStyle = state.subtitleStyle,
                    videoWidth = state.videoWidth,
                    videoHeight = state.videoHeight,
                    errorMessage = state.errorMessage,
                    holdGestureMode = state.holdGestureMode
                )
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialSnapshot)

    val videoAccentColor = rememberVideoThumbnailAccentColor(uiState.currentItem)

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showUnlockPill by remember { mutableStateOf(false) }
    var isLandscapeForced by remember { mutableStateOf(false) }

    var showDecoderSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSubtitleSheet by remember { mutableStateOf(false) }

    // Pinch-to-zoom state
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    // Slider scrub state pauses auto-hide timer during drag
    var isSliderScrubbing by remember { mutableStateOf(false) }
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    // Gesture HUD state
    var activeGesture by remember { mutableStateOf(ActiveGestureMode.NONE) }
    var brightnessLevel by remember {
        mutableFloatStateOf(
            activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f
        )
    }
    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val maxVolume = remember(audioManager) {
        audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
    }
    var volumeFraction by remember {
        mutableFloatStateOf(
            (audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)?.toFloat() ?: 7f) / maxVolume
        )
    }
    var seekPreviewPositionMs by remember { mutableLongStateOf(0L) }
    var seekDeltaMs by remember { mutableLongStateOf(0L) }

    // Double-tap skip HUD
    var skipFeedbackText by remember { mutableStateOf<String?>(null) }

    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "subtitle.srt"
            controller.loadExternalSubtitle(uri, name)
        }
    }

    // Manage immersive system bars, brightness, surface cleanup & restore orientation on leave
    DisposableEffect(activity) {
        val window = activity?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        insetsController?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            // Detach PlayerView from singleton ExoPlayer immediately to prevent Surface/Activity leaks
            playerViewRef?.let { view ->
                view.player = null
                view.keepScreenOn = false
            }
            playerViewRef = null
            window?.let { w ->
                runCatching {
                    val lp = w.attributes
                    lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    w.attributes = lp
                }
            }
            insetsController?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.onVideoScreenClosed()
        }
    }

    // Auto-hide controls after 4 seconds while playing (paused during seek/gesture)
    LaunchedEffect(controlsVisible, uiState.isPlaying, isLocked, activeGesture, isSliderScrubbing) {
        if (controlsVisible &&
            uiState.isPlaying &&
            !isLocked &&
            activeGesture == ActiveGestureMode.NONE &&
            !isSliderScrubbing
        ) {
            delay(4000L)
            controlsVisible = false
        }
    }

    LaunchedEffect(showUnlockPill) {
        if (showUnlockPill) {
            delay(3000L)
            showUnlockPill = false
        }
    }

    LaunchedEffect(skipFeedbackText) {
        if (skipFeedbackText != null) {
            delay(750L)
            skipFeedbackText = null
        }
    }

    LaunchedEffect(isLocked, isInPipMode) {
        if (isLocked || isInPipMode) {
            controller.stopTemporaryHoldGesture()
        }
    }

    DisposableEffect(controller) {
        onDispose {
            controller.stopTemporaryHoldGesture()
        }
    }

    BackHandler {
        if (isLocked) {
            showUnlockPill = true
        } else {
            onBack()
        }
    }

    val player = remember(uiState.decoderMode, uiState.playerRevision) { controller.getOrCreatePlayer() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerSize = it }
    ) {
        // Video Surface Frame (original video colors, brightness & contrast untouched)
        val videoFrameModifier = when (uiState.aspectRatioMode) {
            AspectRatioMode.RATIO_16_9 -> Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
            AspectRatioMode.RATIO_4_3 -> Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
            else -> Modifier.fillMaxSize()
        }

        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = uiState.isPlaying
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    subtitleView?.visibility = android.view.View.GONE // Custom synced Compose subtitle overlay handles rendering
                    this.player = player
                    playerViewRef = this
                }
            },
            update = { view ->
                playerViewRef = view
                if (view.player !== player) {
                    view.player = player
                }
                view.keepScreenOn = uiState.isPlaying || uiState.isBuffering
                view.resizeMode = when (uiState.aspectRatioMode) {
                    AspectRatioMode.FIT, AspectRatioMode.RATIO_16_9, AspectRatioMode.RATIO_4_3 ->
                        AspectRatioFrameLayout.RESIZE_MODE_FIT
                    AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    AspectRatioMode.CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
            },
            onRelease = { view ->
                view.player = null
                view.keepScreenOn = false
                if (playerViewRef === view) {
                    playerViewRef = null
                }
            },
            modifier = videoFrameModifier.graphicsLayer {
                scaleX = zoomScale
                scaleY = zoomScale
            }
        )

        // Unified Gesture Interceptor Layer (Long-Press 2x Rewind/Forward, Tap, Double-Tap, Brightness, Volume, Seek, Pinch Zoom)
        if (!isInPipMode) {
            val currentIsLocked by rememberUpdatedState(isLocked)
            val currentController by rememberUpdatedState(controller)
            val currentControlsVisible by rememberUpdatedState(controlsVisible)
            val currentShowUnlockPill by rememberUpdatedState(showUnlockPill)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("video_gesture_surface")
                    .pointerInput(isLocked) {
                        coroutineScope {
                            var pendingSingleTapJob: Job? = null
                            var lastTapUpUptimeMs = 0L
                            var lastTapPosition = Offset.Zero

                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = true)
                                val gestureWidth = size.width.coerceAtLeast(1).toFloat()
                                val gestureHeight = size.height.coerceAtLeast(1).toFloat()
                                val halfW = gestureWidth / 2f
                                val startX = down.position.x
                                val startY = down.position.y

                                if (currentIsLocked) {
                                    var dragged = false
                                    val slopPx = viewConfiguration.touchSlop.coerceAtLeast(24f)
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val active = event.changes.filter { it.pressed }
                                        if (active.isEmpty()) {
                                            val liftedCleanly = event.changes.any {
                                                it.changedToUpIgnoreConsumed() && !it.isConsumed
                                            }
                                            if (liftedCleanly && !dragged) {
                                                showUnlockPill = !currentShowUnlockPill
                                            }
                                            break
                                        }
                                        val first = active.first()
                                        if (abs(first.position.x - startX) > slopPx || abs(first.position.y - startY) > slopPx) {
                                            dragged = true
                                        }
                                    }
                                    return@awaitEachGesture
                                }

                                var mode = ActiveGestureMode.NONE
                                val startBrightness = brightnessLevel
                                val startVol = (audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)?.toFloat() ?: 7f) / maxVolume
                                val snapshot = currentController.uiState.value
                                val startPosMs = snapshot.positionMs
                                val durMs = SeekBarMath.resolveEffectiveDurationMs(
                                    playerDurationMs = 0L,
                                    stateDurationMs = snapshot.durationMs,
                                    itemDurationMs = snapshot.currentItem?.durationMs ?: 0L
                                )
                                val holdTimeoutMs = viewConfiguration.longPressTimeoutMillis.coerceIn(360L, 450L)
                                val swipeSlopPx = viewConfiguration.touchSlop.coerceAtLeast(36f)
                                val doubleTapSlopPx = (viewConfiguration.touchSlop * 4f).coerceAtLeast(96f)
                                val doubleTapTimeoutMs = viewConfiguration.doubleTapTimeoutMillis

                                // Cancel any pending single-tap immediately if second tap starts in double-tap window
                                if (lastTapUpUptimeMs > 0L && (down.uptimeMillis - lastTapUpUptimeMs) <= doubleTapTimeoutMs) {
                                    pendingSingleTapJob?.cancel()
                                    pendingSingleTapJob = null
                                }

                                val holdTimerJob = launch {
                                    delay(holdTimeoutMs)
                                    if (isActive && mode == ActiveGestureMode.NONE && !currentIsLocked) {
                                        pendingSingleTapJob?.cancel()
                                        pendingSingleTapJob = null
                                        lastTapUpUptimeMs = 0L

                                        val nextHold = if (startX < halfW) {
                                            ActiveGestureMode.LONG_PRESS_REWIND
                                        } else {
                                            ActiveGestureMode.LONG_PRESS_FORWARD
                                        }
                                        mode = nextHold
                                        activeGesture = nextHold
                                        currentController.startTemporaryHoldGesture(
                                            if (nextHold == ActiveGestureMode.LONG_PRESS_REWIND) {
                                                HoldGestureMode.REWIND_2X
                                            } else {
                                                HoldGestureMode.FORWARD_2X
                                            }
                                        )
                                    }
                                }

                                var liftedCleanly = false
                                var liftUptimeMs = down.uptimeMillis
                                var pinchOccurred = false

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val activePointers = event.changes.filter { it.pressed }
                                        if (activePointers.isEmpty()) {
                                            val upChange = event.changes.firstOrNull { it.changedToUpIgnoreConsumed() }
                                            liftedCleanly = upChange != null && !upChange.isConsumed
                                            if (upChange != null) {
                                                liftUptimeMs = upChange.uptimeMillis
                                            }
                                            if (mode != ActiveGestureMode.NONE) {
                                                event.changes.forEach { it.consume() }
                                            }
                                            break
                                        }

                                        // Pinch to zoom when 2+ fingers down
                                        if (activePointers.size >= 2) {
                                            pinchOccurred = true
                                            holdTimerJob.cancel()
                                            if (mode == ActiveGestureMode.LONG_PRESS_REWIND || mode == ActiveGestureMode.LONG_PRESS_FORWARD) {
                                                currentController.stopTemporaryHoldGesture()
                                            }
                                            val zoomChange = event.calculateZoom()
                                            if (abs(zoomChange - 1f) > 0.01f || mode == ActiveGestureMode.ZOOM) {
                                                mode = ActiveGestureMode.ZOOM
                                                activeGesture = ActiveGestureMode.ZOOM
                                                zoomScale = (zoomScale * zoomChange).coerceIn(1f, 4f)
                                                event.changes.forEach { it.consume() }
                                            }
                                            continue
                                        }

                                        val change = activePointers.first()
                                        val dx = change.position.x - startX
                                        val dy = change.position.y - startY

                                        if (mode == ActiveGestureMode.LONG_PRESS_REWIND || mode == ActiveGestureMode.LONG_PRESS_FORWARD) {
                                            // Keep consuming touch updates while held so slight finger drift
                                            // never hijacks the active hold gesture.
                                            change.consume()
                                            continue
                                        }

                                        if (mode == ActiveGestureMode.NONE) {
                                            if (abs(dx) > swipeSlopPx || abs(dy) > swipeSlopPx) {
                                                holdTimerJob.cancel()
                                                pendingSingleTapJob?.cancel()
                                                pendingSingleTapJob = null
                                                lastTapUpUptimeMs = 0L
                                                mode = if (abs(dx) > abs(dy)) {
                                                    ActiveGestureMode.SEEK
                                                } else if (startX < halfW) {
                                                    ActiveGestureMode.BRIGHTNESS
                                                } else {
                                                    ActiveGestureMode.VOLUME
                                                }
                                                activeGesture = mode
                                            }
                                        }

                                        when (mode) {
                                            ActiveGestureMode.BRIGHTNESS -> {
                                                val nextB = (startBrightness - (dy / (gestureHeight * 0.65f))).coerceIn(0.02f, 1f)
                                                brightnessLevel = nextB
                                                activity?.window?.let { w ->
                                                    val lp = w.attributes
                                                    lp.screenBrightness = nextB
                                                    w.attributes = lp
                                                }
                                                change.consume()
                                            }

                                            ActiveGestureMode.VOLUME -> {
                                                val nextV = (startVol - (dy / (gestureHeight * 0.65f))).coerceIn(0f, 1f)
                                                volumeFraction = nextV
                                                val targetInt = (nextV * maxVolume).toInt().coerceIn(0, maxVolume)
                                                runCatching {
                                                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetInt, 0)
                                                }
                                                change.consume()
                                            }

                                            ActiveGestureMode.SEEK -> {
                                                val delta = ((dx / gestureWidth) * 90_000L).toLong()
                                                seekDeltaMs = delta
                                                seekPreviewPositionMs = if (durMs > 0L) {
                                                    SeekBarMath.clampSeekTargetMs(startPosMs + delta, durMs)
                                                } else {
                                                    (startPosMs + delta).coerceAtLeast(0L)
                                                }
                                                change.consume()
                                            }

                                            else -> Unit
                                        }
                                    }
                                } finally {
                                    holdTimerJob.cancel()
                                    if (mode == ActiveGestureMode.LONG_PRESS_REWIND || mode == ActiveGestureMode.LONG_PRESS_FORWARD) {
                                        currentController.stopTemporaryHoldGesture()
                                    }
                                    if (mode == ActiveGestureMode.SEEK) {
                                        currentController.seekTo(seekPreviewPositionMs)
                                    }
                                    activeGesture = ActiveGestureMode.NONE
                                }

                                // Tap / Double-Tap (only when no hold, swipe, or pinch activated)
                                if (mode == ActiveGestureMode.NONE && !pinchOccurred && liftedCleanly && !currentIsLocked) {
                                    val withinDoubleTapTime = lastTapUpUptimeMs > 0L &&
                                        (down.uptimeMillis - lastTapUpUptimeMs) in 0L..doubleTapTimeoutMs
                                    val withinDoubleTapDistance = (down.position - lastTapPosition).getDistance() <= doubleTapSlopPx
                                    if (withinDoubleTapTime && withinDoubleTapDistance) {
                                        pendingSingleTapJob?.cancel()
                                        pendingSingleTapJob = null
                                        lastTapUpUptimeMs = 0L
                                        if (startX < halfW) {
                                            currentController.seekBy(-10_000L)
                                            skipFeedbackText = "-10s"
                                        } else {
                                            currentController.seekBy(10_000L)
                                            skipFeedbackText = "+10s"
                                        }
                                    } else {
                                        lastTapUpUptimeMs = liftUptimeMs
                                        lastTapPosition = down.position
                                        pendingSingleTapJob?.cancel()
                                        pendingSingleTapJob = launch {
                                            delay(doubleTapTimeoutMs)
                                            lastTapUpUptimeMs = 0L
                                            if (!currentIsLocked) {
                                                controlsVisible = !currentControlsVisible
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
            )
        }

        // Synchronized Subtitle Overlay
        SubtitleOverlayRenderer(
            text = uiState.activeSubtitleText,
            style = uiState.subtitleStyle,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (controlsVisible && !isInPipMode) 128.dp else 28.dp)
        )

        // Buffering Indicator
        if (uiState.isBuffering) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = videoAccentColor
            )
        }

        // Error Banner with quick decoder fallback buttons
        uiState.errorMessage?.let { err ->
            if (!isInPipMode) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xDD1C1116),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Playback Error", style = MaterialTheme.typography.titleMedium, color = Color(0xFFFF6B81))
                        Text(err, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { controller.switchDecoderMode(DecoderMode.HW_PLUS) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = videoAccentColor)
                            ) {
                                Text("Try HW+")
                            }
                            Button(
                                onClick = { controller.switchDecoderMode(DecoderMode.SW) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = videoAccentColor,
                                    contentColor = Color.Black
                                )
                            ) {
                                Text("Try SW Decoder")
                            }
                        }
                    }
                }
            }
        }

        // Gesture HUD Overlays (Brightness / Volume / Seek / Zoom / Double-tap Skip)
        if (!isInPipMode) {
            when (activeGesture) {
                ActiveGestureMode.BRIGHTNESS -> GestureMeterHud(
                    icon = { Icon(Icons.Default.BrightnessHigh, contentDescription = null, tint = Color.White) },
                    label = "${(brightnessLevel * 100).toInt()}%",
                    progress = brightnessLevel,
                    accentColor = videoAccentColor,
                    modifier = Modifier.align(Alignment.Center)
                )

                ActiveGestureMode.VOLUME -> GestureMeterHud(
                    icon = { Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = Color.White) },
                    label = "${(volumeFraction * 100).toInt()}%",
                    progress = volumeFraction,
                    accentColor = videoAccentColor,
                    modifier = Modifier.align(Alignment.Center)
                )

                ActiveGestureMode.SEEK -> Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "${if (seekDeltaMs >= 0) "+" else "-"}${FormatUtils.formatDuration(abs(seekDeltaMs))}",
                            style = MaterialTheme.typography.headlineSmall,
                            color = videoAccentColor
                        )
                        val hudDurMs = SeekBarMath.resolveEffectiveDurationMs(
                            playerDurationMs = 0L,
                            stateDurationMs = uiState.durationMs,
                            itemDurationMs = uiState.currentItem?.durationMs ?: 0L
                        )
                        Text(
                            text = "${FormatUtils.formatDuration(seekPreviewPositionMs)} / ${FormatUtils.formatDuration(hudDurMs)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                    }
                }

                ActiveGestureMode.ZOOM -> Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.Black.copy(alpha = 0.75f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.ZoomIn, contentDescription = null, tint = videoAccentColor)
                        Text(
                            text = "${(zoomScale * 100).toInt()}%",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                    }
                }

                ActiveGestureMode.NONE,
                ActiveGestureMode.LONG_PRESS_REWIND,
                ActiveGestureMode.LONG_PRESS_FORWARD -> Unit
            }

            // Long-Press 2x Rewind / Forward Visual Feedback (hides immediately upon release)
            val holdMode = uiState.holdGestureMode
            if (holdMode != HoldGestureMode.NONE && !isLocked) {
                HoldSpeedIndicatorHud(
                    mode = holdMode,
                    accentColor = videoAccentColor,
                    modifier = Modifier
                        .align(
                            if (holdMode == HoldGestureMode.REWIND_2X) {
                                Alignment.CenterStart
                            } else {
                                Alignment.CenterEnd
                            }
                        )
                        .safeDrawingPadding()
                        .padding(horizontal = 24.dp)
                )
            }

            // Double-Tap Skip Feedback Badge
            AnimatedVisibility(
                visible = skipFeedbackText != null,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(
                    if (skipFeedbackText?.startsWith("-") == true) Alignment.CenterStart else Alignment.CenterEnd
                )
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (skipFeedbackText?.startsWith("-") == true) Icons.Default.FastRewind else Icons.Default.FastForward,
                            contentDescription = null,
                            tint = Color.White
                        )
                        Text(
                            text = skipFeedbackText.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                    }
                }
            }

            // Zoom Reset Pill when zoomed in
            if (zoomScale > 1.05f && controlsVisible && !isLocked) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.7f),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .safeDrawingPadding()
                        .padding(top = 56.dp)
                        .border(1.dp, videoAccentColor.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                        .clickable { zoomScale = 1f }
                ) {
                    Text(
                        text = "Zoom ${(zoomScale * 100).toInt()}% • Tap to Reset",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Locked Screen Floating Unlock Button
            AnimatedVisibility(
                visible = isLocked && showUnlockPill,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .safeDrawingPadding()
                    .padding(start = 20.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    modifier = Modifier
                        .border(1.dp, videoAccentColor.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
                        .testTag("unlock_screen_button")
                        .clickable {
                            isLocked = false
                            controlsVisible = true
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.LockOpen, contentDescription = "Unlock screen", tint = videoAccentColor)
                        Text(stringResource(R.string.screen_locked), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // Full Video Controls Overlay
            AnimatedVisibility(
                visible = controlsVisible && !isLocked,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(180)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Top Scrim & Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
                                )
                            )
                            .safeDrawingPadding()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("player_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                        }

                        Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            Text(
                                text = uiState.currentItem?.title ?: stringResource(R.string.app_name),
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val meta = buildList {
                                if (uiState.videoWidth > 0 && uiState.videoHeight > 0) {
                                    add("${uiState.videoWidth}×${uiState.videoHeight}")
                                }
                                if (uiState.playbackSpeed != 1f) {
                                    add(String.format(Locale.US, "%.2fx", uiState.playbackSpeed))
                                }
                            }.joinToString(" • ")
                            if (meta.isNotEmpty()) {
                                Text(meta, color = Color.White.copy(alpha = 0.72f), style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        // Decoder Pill (HW / HW+ / SW) styled with dynamic thumbnail accent
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("decoder_badge_button")
                                .clickable(role = Role.Button) { showDecoderSheet = true },
                            contentAlignment = Alignment.Center
                        ) {
                            val pillShape = RoundedCornerShape(10.dp)
                            Surface(
                                shape = pillShape,
                                color = videoAccentColor.copy(alpha = 0.18f),
                                modifier = Modifier.border(1.dp, videoAccentColor.copy(alpha = 0.55f), pillShape)
                            ) {
                                Text(
                                    text = uiState.decoderMode.shortLabel,
                                    color = videoAccentColor,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        IconButton(onClick = { showAudioSheet = true }, modifier = Modifier.testTag("audio_track_button")) {
                            Icon(Icons.Default.Audiotrack, contentDescription = stringResource(R.string.audio_tracks), tint = Color.White)
                        }

                        IconButton(onClick = { showSubtitleSheet = true }, modifier = Modifier.testTag("subtitle_button")) {
                            Icon(Icons.Default.ClosedCaption, contentDescription = stringResource(R.string.subtitles), tint = Color.White)
                        }

                        IconButton(
                            onClick = {
                                controller.setBackgroundAudioMode(true)
                                onSwitchToBackgroundAudio()
                            },
                            modifier = Modifier.testTag("background_play_button")
                        ) {
                            Icon(Icons.Default.Headphones, contentDescription = stringResource(R.string.background_play), tint = Color.White)
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                            IconButton(
                                onClick = {
                                    val w = uiState.videoWidth.takeIf { it > 0 } ?: 16
                                    val h = uiState.videoHeight.takeIf { it > 0 } ?: 9
                                    val clampedRatio = (w.toFloat() / h.toFloat()).coerceIn(0.45f, 2.35f)
                                    val rational = Rational((clampedRatio * 100).toInt(), 100)
                                    runCatching {
                                        activity.enterPictureInPictureMode(
                                            PictureInPictureParams.Builder()
                                                .setAspectRatio(rational)
                                                .build()
                                        )
                                    }
                                },
                                modifier = Modifier.testTag("pip_button")
                            ) {
                                Icon(Icons.Default.PictureInPictureAlt, contentDescription = stringResource(R.string.pip_mode), tint = Color.White)
                            }
                        }
                    }

                    // Center Minimal Transport Controls (matches AudioPlayerScreen outlined style)
                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { controller.skipPrevious() },
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.28f))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                .testTag("video_prev_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        // Transparent Circular Outlined Play/Pause Button with White Icon
                        Box(
                            modifier = Modifier
                                .size(70.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.22f))
                                .border(
                                    width = 2.dp,
                                    color = videoAccentColor,
                                    shape = CircleShape
                                )
                                .clickable(role = Role.Button) { controller.togglePlayPause() }
                                .testTag("video_play_pause_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = uiState.isPlaying,
                                transitionSpec = {
                                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.82f, animationSpec = tween(180))) togetherWith
                                        (fadeOut(tween(140)) + scaleOut(targetScale = 0.82f, animationSpec = tween(140)))
                                },
                                label = "video_play_pause_icon"
                            ) { playing ->
                                Icon(
                                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (playing) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = { controller.skipNext() },
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.28f))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                .testTag("video_next_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    // Bottom Scrim, Thin 3dp Seekbar + Timestamps Below, & Utility Actions
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                                )
                            )
                            .safeDrawingPadding()
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 720.dp)
                        ) {
                            VideoSeekSection(
                                controller = controller,
                                itemUri = uiState.currentItem?.uri,
                                durationMs = uiState.durationMs,
                                fallbackDurationMs = uiState.currentItem?.durationMs ?: 0L,
                                accentColor = videoAccentColor,
                                onScrubStateChanged = { isSliderScrubbing = it }
                            )

                            Spacer(Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        isLocked = true
                                        controlsVisible = false
                                        showUnlockPill = true
                                    },
                                    modifier = Modifier.testTag("lock_screen_button")
                                ) {
                                    Icon(Icons.Default.Lock, contentDescription = "Lock screen", tint = Color.White)
                                }

                                val speedModified = abs(uiState.playbackSpeed - 1f) >= 0.01f
                                val speedBg by animateColorAsState(
                                    targetValue = if (speedModified) videoAccentColor.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.14f),
                                    animationSpec = tween(220),
                                    label = "speed_pill_bg"
                                )
                                val speedBorder by animateColorAsState(
                                    targetValue = if (speedModified) videoAccentColor.copy(alpha = 0.55f) else Color.Transparent,
                                    animationSpec = tween(220),
                                    label = "speed_pill_border"
                                )
                                val speedTextColor by animateColorAsState(
                                    targetValue = if (speedModified) videoAccentColor else Color.White,
                                    animationSpec = tween(220),
                                    label = "speed_pill_text"
                                )
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("speed_pill_button")
                                        .clickable(role = Role.Button) { showSpeedSheet = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val pillShape = RoundedCornerShape(10.dp)
                                    Surface(
                                        shape = pillShape,
                                        color = speedBg,
                                        modifier = Modifier.border(1.dp, speedBorder, pillShape)
                                    ) {
                                        Text(
                                            text = String.format(Locale.US, "%.2fx", uiState.playbackSpeed),
                                            color = speedTextColor,
                                            style = MaterialTheme.typography.labelLarge,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        isLandscapeForced = !isLandscapeForced
                                        activity?.requestedOrientation = if (isLandscapeForced) {
                                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                        } else {
                                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                        }
                                    },
                                    modifier = Modifier.testTag("rotate_screen_button")
                                ) {
                                    Icon(Icons.Default.ScreenRotation, contentDescription = "Rotate screen", tint = Color.White)
                                }

                                val aspectActive = uiState.aspectRatioMode != AspectRatioMode.FIT
                                val aspectBg by animateColorAsState(
                                    targetValue = if (aspectActive) videoAccentColor.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.14f),
                                    animationSpec = tween(220),
                                    label = "aspect_pill_bg"
                                )
                                val aspectBorder by animateColorAsState(
                                    targetValue = if (aspectActive) videoAccentColor.copy(alpha = 0.55f) else Color.Transparent,
                                    animationSpec = tween(220),
                                    label = "aspect_pill_border"
                                )
                                val aspectContentColor by animateColorAsState(
                                    targetValue = if (aspectActive) videoAccentColor else Color.White,
                                    animationSpec = tween(220),
                                    label = "aspect_pill_text"
                                )
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("aspect_ratio_button")
                                        .clickable(role = Role.Button) { controller.cycleAspectRatio() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val pillShape = RoundedCornerShape(10.dp)
                                    Surface(
                                        shape = pillShape,
                                        color = aspectBg,
                                        modifier = Modifier.border(1.dp, aspectBorder, pillShape)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.AspectRatio,
                                                contentDescription = null,
                                                tint = aspectContentColor,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = when (uiState.aspectRatioMode) {
                                                    AspectRatioMode.FIT -> stringResource(R.string.aspect_fit)
                                                    AspectRatioMode.FILL -> stringResource(R.string.aspect_fill)
                                                    AspectRatioMode.CROP -> stringResource(R.string.aspect_zoom)
                                                    AspectRatioMode.RATIO_16_9 -> stringResource(R.string.aspect_16_9)
                                                    AspectRatioMode.RATIO_4_3 -> stringResource(R.string.aspect_4_3)
                                                },
                                                color = aspectContentColor,
                                                style = MaterialTheme.typography.labelMedium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Bottom Sheets synchronized with videoAccentColor
    if (showDecoderSheet) {
        DecoderSelectorSheet(
            currentMode = uiState.decoderMode,
            onSelect = { controller.switchDecoderMode(it) },
            onDismiss = { showDecoderSheet = false },
            accentColor = videoAccentColor
        )
    }

    if (showSpeedSheet) {
        SpeedSelectorSheet(
            currentSpeed = uiState.playbackSpeed,
            onSelectSpeed = { controller.setPlaybackSpeed(it) },
            onDismiss = { showSpeedSheet = false },
            accentColor = videoAccentColor
        )
    }

    if (showAudioSheet) {
        AudioTracksSheet(
            tracks = uiState.audioTracks,
            onSelectTrack = { g, t -> controller.selectAudioTrack(g, t) },
            onDismiss = { showAudioSheet = false },
            accentColor = videoAccentColor
        )
    }

    if (showSubtitleSheet) {
        SubtitleControlSheet(
            tracks = uiState.subtitleTracks,
            externalSubtitleName = uiState.externalSubtitleName,
            styleConfig = uiState.subtitleStyle,
            onSelectEmbedded = { g, t -> controller.selectEmbeddedSubtitle(g, t) },
            onPickExternalSubtitle = {
                subtitlePicker.launch(arrayOf("*/*"))
            },
            onUpdateStyle = { controller.updateSubtitleStyle(it) },
            onDismiss = { showSubtitleSheet = false },
            accentColor = videoAccentColor
        )
    }
}

/**
 * Isolated seekbar section observing [PlaybackController.uiState] position ticks so rapid progress
 * updates never recompose the parent [VideoPlayerScreen] overlay or [PlayerView].
 */
@Composable
private fun VideoSeekSection(
    controller: PlaybackController,
    itemUri: String?,
    durationMs: Long,
    fallbackDurationMs: Long,
    accentColor: Color,
    onScrubStateChanged: (Boolean) -> Unit
) {
    val initialPosMs = remember(controller) { controller.uiState.value.positionMs }
    val positionMs by remember(controller) {
        controller.uiState
            .map { it.positionMs }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialPosMs)

    var isSeeking by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(itemUri) {
        isSeeking = false
        scrubPositionMs = 0L
        onScrubStateChanged(false)
    }

    val effectiveDurationMs = SeekBarMath.resolveEffectiveDurationMs(
        playerDurationMs = 0L,
        stateDurationMs = durationMs,
        itemDurationMs = fallbackDurationMs
    )
    val displayedPosMs = if (isSeeking) {
        scrubPositionMs
    } else {
        positionMs.coerceIn(0L, if (effectiveDurationMs > 0L) effectiveDurationMs else Long.MAX_VALUE)
    }
    val progressFraction = SeekBarMath.positionToFraction(displayedPosMs, effectiveDurationMs)

    Column(modifier = Modifier.fillMaxWidth()) {
        VideoMinimalSeekBar(
            progress = progressFraction,
            enabled = effectiveDurationMs > 0L,
            activeColor = accentColor,
            inactiveColor = Color.White.copy(alpha = 0.28f),
            thumbColor = accentColor,
            onSeekFractionChange = { frac ->
                if (effectiveDurationMs > 0L) {
                    if (!isSeeking) {
                        isSeeking = true
                        onScrubStateChanged(true)
                    }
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
                onScrubStateChanged(false)
            },
            onSeekCancel = {
                isSeeking = false
                onScrubStateChanged(false)
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("video_seek_slider")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = FormatUtils.formatDuration(displayedPosMs),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium
            )
            Text(
                text = FormatUtils.formatDuration(effectiveDurationMs),
                color = Color.White.copy(alpha = 0.80f),
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

/**
 * Slim 3.dp rounded video seekbar with a small circular thumb and generous 40.dp invisible touch
 * area, matching the minimal music player seekbar aesthetic.
 */
@Composable
private fun VideoMinimalSeekBar(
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
        label = "video_seek_thumb_radius"
    )

    Box(
        modifier = modifier
            .height(40.dp)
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

            // Remaining track (translucent gray/white)
            drawLine(
                color = inactiveColor,
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = trackStroke,
                cap = StrokeCap.Round
            )

            // Played progress track
            if (thumbX > startX) {
                drawLine(
                    color = activeColor,
                    start = Offset(startX, centerY),
                    end = Offset(thumbX, centerY),
                    strokeWidth = trackStroke,
                    cap = StrokeCap.Round
                )
            }

            // Soft halo while actively scrubbing
            if (isDragging) {
                drawCircle(
                    color = activeColor.copy(alpha = 0.28f),
                    radius = thumbRadius * 1.9f,
                    center = Offset(thumbX, centerY)
                )
            }

            // Small circular thumb in dynamic thumbnail accent color
            drawCircle(
                color = thumbColor,
                radius = thumbRadius,
                center = Offset(thumbX, centerY)
            )
        }
    }
}

@Composable
private fun HoldSpeedIndicatorHud(
    mode: HoldGestureMode,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val isRewind = mode == HoldGestureMode.REWIND_2X
    val infiniteTransition = rememberInfiniteTransition(label = "hold_speed_arrows")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 720, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "hold_speed_arrow_phase"
    )

    val label = if (isRewind) {
        stringResource(R.string.hold_rewind_2x)
    } else {
        stringResource(R.string.hold_forward_2x)
    }
    val tag = if (isRewind) "hold_rewind_indicator" else "hold_forward_indicator"

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Black.copy(alpha = 0.54f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
        modifier = modifier.testTag(tag)
    ) {
        Box(
            modifier = Modifier
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            accentColor.copy(alpha = 0.22f),
                            accentColor.copy(alpha = 0.10f)
                        )
                    )
                )
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isRewind) {
                    AnimatedDirectionalChevrons(
                        pointRight = false,
                        phase = phase,
                        accentColor = accentColor
                    )
                }
                Text(
                    text = label,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (!isRewind) {
                    AnimatedDirectionalChevrons(
                        pointRight = true,
                        phase = phase,
                        accentColor = accentColor
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedDirectionalChevrons(
    pointRight: Boolean,
    phase: Float,
    accentColor: Color
) {
    val driftPx = with(LocalDensity.current) { 3.dp.toPx() }
    Canvas(modifier = Modifier.size(width = 28.dp, height = 16.dp)) {
        val chevronCount = 3
        val strokeWidth = 2.2.dp.toPx()
        val chevronWidth = size.width / (chevronCount + 0.5f)
        val halfH = size.height * 0.34f
        val centerY = size.height / 2f

        for (index in 0 until chevronCount) {
            // Sequential wave moving right for forward, left for rewind
            val directionalIndex = if (pointRight) index else (chevronCount - 1 - index)
            val offsetPhase = (phase - directionalIndex / chevronCount.toFloat() + 1f) % 1f
            val alpha = (1f - offsetPhase).coerceIn(0.22f, 1f)
            val motionOffset = if (pointRight) phase * driftPx else -phase * driftPx

            val baseX = (index * chevronWidth) + (chevronWidth * 0.65f) + motionOffset
            val path = Path().apply {
                if (pointRight) {
                    moveTo(baseX - chevronWidth * 0.32f, centerY - halfH)
                    lineTo(baseX + chevronWidth * 0.28f, centerY)
                    lineTo(baseX - chevronWidth * 0.32f, centerY + halfH)
                } else {
                    moveTo(baseX + chevronWidth * 0.32f, centerY - halfH)
                    lineTo(baseX - chevronWidth * 0.28f, centerY)
                    lineTo(baseX + chevronWidth * 0.32f, centerY + halfH)
                }
            }
            drawPath(
                path = path,
                color = accentColor.copy(alpha = alpha),
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

@Composable
private fun GestureMeterHud(
    icon: @Composable () -> Unit,
    label: String,
    progress: Float,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color.Black.copy(alpha = 0.78f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            icon()
            Text(label, color = Color.White, style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .width(120.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = accentColor,
                trackColor = Color.White.copy(alpha = 0.25f)
            )
        }
    }
}
