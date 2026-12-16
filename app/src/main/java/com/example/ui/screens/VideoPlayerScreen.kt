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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
import com.example.data.model.DecoderMode
import com.example.player.PlaybackController
import com.example.util.FormatUtils
import com.example.util.findActivity
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

private enum class ActiveGestureMode {
    NONE,
    BRIGHTNESS,
    VOLUME,
    SEEK,
    ZOOM
}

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
    val uiState by controller.uiState.collectAsStateWithLifecycle()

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

    // Slider scrub state to prevent out-of-range crashes and seek spam
    var isSliderScrubbing by remember { mutableStateOf(false) }
    var sliderScrubPosMs by remember { mutableLongStateOf(0L) }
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

    // Auto-hide controls after 4 seconds while playing
    LaunchedEffect(controlsVisible, uiState.isPlaying, isLocked, activeGesture) {
        if (controlsVisible && uiState.isPlaying && !isLocked && activeGesture == ActiveGestureMode.NONE) {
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
        // Video Surface Frame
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

        // Gesture Interceptor Layer (Tap, Double-Tap, Brightness, Volume, Horizontal Seek, Pinch Zoom)
        if (!isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isLocked, containerSize) {
                        detectTapGestures(
                            onTap = {
                                if (isLocked) {
                                    showUnlockPill = !showUnlockPill
                                } else {
                                    controlsVisible = !controlsVisible
                                }
                            },
                            onDoubleTap = { offset ->
                                if (isLocked) return@detectTapGestures
                                val halfW = containerSize.width / 2f
                                if (offset.x < halfW) {
                                    controller.seekBy(-10_000L)
                                    skipFeedbackText = "-10s"
                                } else {
                                    controller.seekBy(10_000L)
                                    skipFeedbackText = "+10s"
                                }
                            }
                        )
                    }
                    .pointerInput(isLocked, containerSize, uiState.durationMs) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (isLocked) return@awaitEachGesture

                            val startX = down.position.x
                            val startY = down.position.y
                            var mode = ActiveGestureMode.NONE
                            val startBrightness = brightnessLevel
                            val startVol = (audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)?.toFloat() ?: 7f) / maxVolume
                            val startPosMs = controller.uiState.value.positionMs
                            val durMs = controller.uiState.value.durationMs.coerceAtLeast(1L)

                            while (true) {
                                val event = awaitPointerEvent()
                                val activePointers = event.changes.filter { it.pressed }
                                if (activePointers.isEmpty()) break

                                // Pinch to zoom when 2+ fingers down
                                if (activePointers.size >= 2) {
                                    val zoomChange = event.calculateZoom()
                                    if (abs(zoomChange - 1f) > 0.01f) {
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

                                if (mode == ActiveGestureMode.NONE) {
                                    if (abs(dx) > 28f || abs(dy) > 28f) {
                                        mode = if (abs(dx) > abs(dy)) {
                                            ActiveGestureMode.SEEK
                                        } else if (startX < containerSize.width / 2f) {
                                            ActiveGestureMode.BRIGHTNESS
                                        } else {
                                            ActiveGestureMode.VOLUME
                                        }
                                        activeGesture = mode
                                    }
                                }

                                when (mode) {
                                    ActiveGestureMode.BRIGHTNESS -> {
                                        val h = containerSize.height.coerceAtLeast(1).toFloat()
                                        val nextB = (startBrightness - (dy / (h * 0.65f))).coerceIn(0.02f, 1f)
                                        brightnessLevel = nextB
                                        activity?.window?.let { w ->
                                            val lp = w.attributes
                                            lp.screenBrightness = nextB
                                            w.attributes = lp
                                        }
                                        change.consume()
                                    }

                                    ActiveGestureMode.VOLUME -> {
                                        val h = containerSize.height.coerceAtLeast(1).toFloat()
                                        val nextV = (startVol - (dy / (h * 0.65f))).coerceIn(0f, 1f)
                                        volumeFraction = nextV
                                        val targetInt = (nextV * maxVolume).toInt().coerceIn(0, maxVolume)
                                        runCatching {
                                            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetInt, 0)
                                        }
                                        change.consume()
                                    }

                                    ActiveGestureMode.SEEK -> {
                                        val w = containerSize.width.coerceAtLeast(1).toFloat()
                                        val delta = ((dx / w) * 90_000L).toLong()
                                        seekDeltaMs = delta
                                        seekPreviewPositionMs = (startPosMs + delta).coerceIn(0L, durMs)
                                        change.consume()
                                    }

                                    else -> Unit
                                }
                            }

                            if (mode == ActiveGestureMode.SEEK) {
                                controller.seekTo(seekPreviewPositionMs)
                            }
                            activeGesture = ActiveGestureMode.NONE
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
                .padding(bottom = if (controlsVisible && !isInPipMode) 112.dp else 28.dp)
        )

        // Buffering Indicator
        if (uiState.isBuffering) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary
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
                            OutlinedButton(onClick = { controller.switchDecoderMode(DecoderMode.HW_PLUS) }) {
                                Text("Try HW+")
                            }
                            Button(onClick = { controller.switchDecoderMode(DecoderMode.SW) }) {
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
                    modifier = Modifier.align(Alignment.Center)
                )

                ActiveGestureMode.VOLUME -> GestureMeterHud(
                    icon = { Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = Color.White) },
                    label = "${(volumeFraction * 100).toInt()}%",
                    progress = volumeFraction,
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
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "${FormatUtils.formatDuration(seekPreviewPositionMs)} / ${FormatUtils.formatDuration(uiState.durationMs)}",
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
                        Icon(Icons.Default.ZoomIn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "${(zoomScale * 100).toInt()}%",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                    }
                }

                ActiveGestureMode.NONE -> Unit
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
                        Icon(Icons.Default.LockOpen, contentDescription = "Unlock screen", tint = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.screen_locked), color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // Full Video Controls Overlay
            AnimatedVisibility(
                visible = controlsVisible && !isLocked,
                enter = fadeIn(),
                exit = fadeOut(),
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

                        // Decoder Pill (HW / HW+ / SW)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                            modifier = Modifier
                                .testTag("decoder_badge_button")
                                .clickable { showDecoderSheet = true }
                        ) {
                            Text(
                                text = uiState.decoderMode.shortLabel,
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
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

                    // Center Transport Controls
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { controller.skipPrevious() },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                        ) {
                            Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(32.dp))
                        }

                        IconButton(
                            onClick = { controller.togglePlayPause() },
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .testTag("video_play_pause_button")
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
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f))
                        ) {
                            Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(32.dp))
                        }
                    }

                    // Bottom Scrim, Seekbar & Utility Actions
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
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        val safeDurationMs = uiState.durationMs.coerceAtLeast(1L)
                        val displayedPositionMs = (if (isSliderScrubbing) sliderScrubPosMs else uiState.positionMs)
                            .coerceIn(0L, safeDurationMs)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = FormatUtils.formatDuration(displayedPositionMs),
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium
                            )
                            Slider(
                                value = displayedPositionMs.toFloat(),
                                onValueChange = {
                                    isSliderScrubbing = true
                                    sliderScrubPosMs = it.toLong().coerceIn(0L, safeDurationMs)
                                },
                                onValueChangeFinished = {
                                    if (isSliderScrubbing) {
                                        controller.seekTo(sliderScrubPosMs)
                                        isSliderScrubbing = false
                                    }
                                },
                                valueRange = 0f..safeDurationMs.toFloat(),
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 10.dp)
                                    .testTag("video_seek_slider")
                            )
                            Text(
                                text = FormatUtils.formatDuration(uiState.durationMs),
                                color = Color.White.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }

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

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .testTag("speed_pill_button")
                                    .clickable { showSpeedSheet = true }
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%.2fx", uiState.playbackSpeed),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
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

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .testTag("aspect_ratio_button")
                                    .clickable { controller.cycleAspectRatio() }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.AspectRatio, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = when (uiState.aspectRatioMode) {
                                            AspectRatioMode.FIT -> stringResource(R.string.aspect_fit)
                                            AspectRatioMode.FILL -> stringResource(R.string.aspect_fill)
                                            AspectRatioMode.CROP -> stringResource(R.string.aspect_zoom)
                                            AspectRatioMode.RATIO_16_9 -> stringResource(R.string.aspect_16_9)
                                            AspectRatioMode.RATIO_4_3 -> stringResource(R.string.aspect_4_3)
                                        },
                                        color = Color.White,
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

    // Bottom Sheets
    if (showDecoderSheet) {
        DecoderSelectorSheet(
            currentMode = uiState.decoderMode,
            onSelect = { controller.switchDecoderMode(it) },
            onDismiss = { showDecoderSheet = false }
        )
    }

    if (showSpeedSheet) {
        SpeedSelectorSheet(
            currentSpeed = uiState.playbackSpeed,
            onSelectSpeed = { controller.setPlaybackSpeed(it) },
            onDismiss = { showSpeedSheet = false }
        )
    }

    if (showAudioSheet) {
        AudioTracksSheet(
            tracks = uiState.audioTracks,
            onSelectTrack = { g, t -> controller.selectAudioTrack(g, t) },
            onDismiss = { showAudioSheet = false }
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
            onDismiss = { showSubtitleSheet = false }
        )
    }
}

@Composable
private fun GestureMeterHud(
    icon: @Composable () -> Unit,
    label: String,
    progress: Float,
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
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color.White.copy(alpha = 0.25f)
            )
        }
    }
}
