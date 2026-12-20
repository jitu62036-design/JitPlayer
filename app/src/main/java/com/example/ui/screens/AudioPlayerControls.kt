package com.example.ui.screens

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.model.MediaItemModel
import com.example.ui.components.MediaThumbnail
import com.example.util.ArtworkColorPalette
import com.example.util.FormatUtils
import com.example.util.SeekBarMath
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
private const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"

@Stable
internal class MediaVolumeController(
    private val audioManager: AudioManager?
) {
    private val maxVolume: Int =
        audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15

    var volumeFraction by mutableFloatStateOf(readSystemVolumeFraction())
        private set

    var isAdjusting by mutableStateOf(false)

    private var lastNonZeroFraction: Float = volumeFraction.takeIf { it > 0.01f } ?: 0.5f

    val volumePercent: Int
        get() = (volumeFraction.coerceIn(0f, 1f) * 100f).roundToInt()

    val isMuted: Boolean
        get() = volumePercent == 0

    fun applyVolumeFraction(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        volumeFraction = clamped
        if (clamped > 0.01f) {
            lastNonZeroFraction = clamped
        }
        val targetStep = (clamped * maxVolume).roundToInt().coerceIn(0, maxVolume)
        runCatching {
            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
        }
    }

    fun adjustByDelta(deltaFraction: Float) {
        applyVolumeFraction(volumeFraction + deltaFraction)
    }

    fun toggleMute() {
        if (isMuted) {
            applyVolumeFraction(lastNonZeroFraction.coerceIn(0.15f, 1f))
        } else {
            lastNonZeroFraction = volumeFraction.coerceAtLeast(0.15f)
            applyVolumeFraction(0f)
        }
    }

    fun syncFromSystem(force: Boolean = false) {
        if (isAdjusting && !force) return
        val systemFrac = readSystemVolumeFraction()
        volumeFraction = systemFrac
        if (systemFrac > 0.01f) {
            lastNonZeroFraction = systemFrac
        }
    }

    private fun readSystemVolumeFraction(): Float {
        val current = runCatching {
            audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)
        }.getOrNull() ?: return 0.5f
        return (current.toFloat() / maxVolume.toFloat()).coerceIn(0f, 1f)
    }
}

@Composable
internal fun rememberMediaVolumeController(): MediaVolumeController {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val audioManager = remember(context) {
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val controller = remember(audioManager) { MediaVolumeController(audioManager) }

    DisposableEffect(context, lifecycleOwner, controller) {
        val appContext = context.applicationContext

        val volumeReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == ACTION_VOLUME_CHANGED) {
                    val stream = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1)
                    if (stream == -1 || stream == AudioManager.STREAM_MUSIC) {
                        controller.syncFromSystem()
                    }
                }
            }
        }
        val filter = IntentFilter(ACTION_VOLUME_CHANGED)
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                volumeReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }

        val settingsObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                controller.syncFromSystem()
            }
        }
        runCatching {
            appContext.contentResolver.registerContentObserver(
                Settings.System.CONTENT_URI,
                true,
                settingsObserver
            )
        }

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                controller.syncFromSystem(force = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            runCatching { appContext.unregisterReceiver(volumeReceiver) }
            runCatching { appContext.contentResolver.unregisterContentObserver(settingsObserver) }
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    return controller
}

@Composable
internal fun AudioQuickControlsRow(
    shuffleEnabled: Boolean,
    equalizerEnabled: Boolean,
    sleepTimerRemainingSec: Int?,
    sleepAfterCurrentTrack: Boolean,
    playbackSpeed: Float,
    palette: ArtworkColorPalette,
    onToggleShuffle: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenSpeed: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val sleepActive = sleepTimerRemainingSec != null || sleepAfterCurrentTrack
    val speedActive = abs(playbackSpeed - 1.0f) > 0.01f
    val sleepLabel = when {
        sleepTimerRemainingSec != null -> FormatUtils.formatCountdown(sleepTimerRemainingSec)
        sleepAfterCurrentTrack -> "End"
        else -> stringResource(R.string.sleep_timer)
    }
    val speedDisplay = formatSpeedBadge(playbackSpeed)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        QuickControlTile(
            label = stringResource(R.string.shuffle),
            icon = Icons.Rounded.Shuffle,
            active = shuffleEnabled,
            palette = palette,
            compact = compact,
            testTag = "audio_quick_shuffle_button",
            onClick = onToggleShuffle,
            modifier = Modifier.weight(1f)
        )
        QuickControlTile(
            label = stringResource(R.string.equalizer),
            icon = Icons.Rounded.Tune,
            active = equalizerEnabled,
            palette = palette,
            compact = compact,
            testTag = "audio_quick_equalizer_button",
            onClick = onOpenEqualizer,
            modifier = Modifier.weight(1f)
        )
        QuickControlTile(
            label = sleepLabel,
            icon = Icons.Rounded.Timer,
            active = sleepActive,
            palette = palette,
            compact = compact,
            testTag = "audio_quick_sleep_timer_button",
            onClick = onOpenSleepTimer,
            modifier = Modifier.weight(1f)
        )
        QuickControlTile(
            label = stringResource(R.string.speed_short),
            textIcon = speedDisplay,
            active = speedActive,
            palette = palette,
            compact = compact,
            testTag = "audio_quick_speed_button",
            onClick = onOpenSpeed,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun QuickControlTile(
    label: String,
    palette: ArtworkColorPalette,
    active: Boolean,
    compact: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    textIcon: String? = null
) {
    val shape = RoundedCornerShape(16.dp)
    val bgStartColor by animateColorAsState(
        targetValue = if (active) {
            palette.accentColor.copy(alpha = 0.24f)
        } else {
            lerp(palette.surfaceElevated, palette.accentColor, 0.08f).copy(alpha = 0.72f)
        },
        animationSpec = tween(220),
        label = "quick_bg_start_$testTag"
    )
    val bgEndColor by animateColorAsState(
        targetValue = if (active) {
            palette.complementaryAccent.copy(alpha = 0.14f)
        } else {
            palette.surfaceElevated.copy(alpha = 0.56f)
        },
        animationSpec = tween(220),
        label = "quick_bg_end_$testTag"
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) {
            palette.accentColor.copy(alpha = 0.85f)
        } else {
            palette.accentColor.copy(alpha = 0.18f)
        },
        animationSpec = tween(220),
        label = "quick_border_$testTag"
    )
    val fgColor by animateColorAsState(
        targetValue = if (active) {
            palette.contentColor
        } else {
            lerp(palette.secondaryContentColor, palette.contentColor, 0.45f)
        },
        animationSpec = tween(220),
        label = "quick_fg_$testTag"
    )
    val iconTint by animateColorAsState(
        targetValue = if (active) {
            palette.accentColor
        } else {
            lerp(palette.contentColor, palette.accentColor, 0.28f)
        },
        animationSpec = tween(220),
        label = "quick_icon_$testTag"
    )

    Column(
        modifier = modifier
            .heightIn(min = if (compact) 52.dp else 58.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(bgStartColor, bgEndColor)))
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = if (compact) 6.dp else 8.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(if (compact) 20.dp else 22.dp)
            )
        } else if (textIcon != null) {
            Text(
                text = textIcon,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = if (compact) 14.sp else 15.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = iconTint,
                maxLines = 1
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (compact) 10.sp else 11.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (active) fgColor else palette.secondaryContentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun AudioVolumeSliderCard(
    volumeController: MediaVolumeController,
    palette: ArtworkColorPalette,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(18.dp)
    val volumeFraction = volumeController.volumeFraction
    val percent = volumeController.volumePercent
    val muted = volumeController.isMuted
    val iconAccent = lerp(palette.contentColor, palette.accentColor, 0.34f)
    val borderBrush = Brush.horizontalGradient(
        listOf(
            palette.accentColor.copy(alpha = 0.28f),
            palette.complementaryAccent.copy(alpha = 0.16f),
            palette.accentColor.copy(alpha = 0.22f)
        )
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(lerp(palette.surfaceElevated, palette.accentColor, 0.06f).copy(alpha = 0.72f))
            .border(1.dp, borderBrush, shape)
            .padding(start = 2.dp, end = 12.dp, top = if (compact) 0.dp else 2.dp, bottom = if (compact) 0.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = { volumeController.toggleMute() },
            modifier = Modifier.testTag("audio_volume_mute_button")
        ) {
            Icon(
                imageVector = if (muted) {
                    Icons.AutoMirrored.Rounded.VolumeOff
                } else {
                    Icons.AutoMirrored.Rounded.VolumeDown
                },
                contentDescription = stringResource(if (muted) R.string.unmute else R.string.mute),
                tint = if (muted) palette.accentColor else iconAccent,
                modifier = Modifier.size(22.dp)
            )
        }

        MinimalArtworkSlider(
            progress = volumeFraction,
            enabled = true,
            activeColor = palette.accentColor,
            activeEndColor = palette.complementaryAccent,
            inactiveColor = palette.contentColor.copy(alpha = 0.20f),
            thumbColor = palette.contentColor,
            thumbRingColor = palette.accentColor,
            showInnerThumbDot = true,
            touchHeight = 36.dp,
            onValueChange = { frac ->
                volumeController.isAdjusting = true
                volumeController.applyVolumeFraction(frac)
            },
            onValueCommit = { frac ->
                volumeController.applyVolumeFraction(frac)
                volumeController.isAdjusting = false
            },
            onValueCancel = {
                volumeController.isAdjusting = false
            },
            modifier = Modifier
                .weight(1f)
                .testTag("audio_volume_slider")
        )

        Spacer(Modifier.width(8.dp))

        Icon(
            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = stringResource(R.string.volume_label),
            tint = iconAccent,
            modifier = Modifier.size(20.dp)
        )

        Spacer(Modifier.width(6.dp))

        Text(
            text = "$percent%",
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum"
            ),
            color = palette.contentColor,
            textAlign = TextAlign.End,
            modifier = Modifier
                .widthIn(min = 36.dp)
                .testTag("audio_volume_percent")
        )
    }
}

@Composable
internal fun UpNextCard(
    nextItem: MediaItemModel,
    palette: ArtworkColorPalette,
    compact: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(18.dp)
    val artistText = nextItem.artist.ifBlank {
        nextItem.album.takeIf { it.isNotBlank() && it != "Unknown Album" }
            ?: nextItem.folderName.ifBlank { nextItem.displayName }
    }
    val borderBrush = Brush.horizontalGradient(
        listOf(
            palette.accentColor.copy(alpha = 0.34f),
            palette.complementaryAccent.copy(alpha = 0.20f),
            palette.accentColor.copy(alpha = 0.28f)
        )
    )
    val cardBrush = Brush.horizontalGradient(
        listOf(
            lerp(palette.surfaceElevated, palette.accentColor, 0.08f).copy(alpha = 0.78f),
            palette.surfaceElevated.copy(alpha = 0.62f)
        )
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardBrush)
            .border(1.dp, borderBrush, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 10.dp)
            .testTag("audio_up_next_card"),
        verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 6.dp)
    ) {
        Text(
            text = stringResource(R.string.up_next).uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp
            ),
            color = palette.accentColor,
            maxLines = 1
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MediaThumbnail(
                item = nextItem,
                cornerRadius = 10.dp,
                requestWidthPx = 180,
                requestHeightPx = 180,
                useDefaultArtworkImageFallback = true,
                modifier = Modifier
                    .size(if (compact) 38.dp else 44.dp)
                    .border(
                        width = 0.75.dp,
                        color = palette.accentColor.copy(alpha = 0.28f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .testTag("audio_up_next_thumbnail")
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = nextItem.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = palette.contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("audio_up_next_title")
                )
                Text(
                    text = artistText,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryContentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("audio_up_next_artist")
                )
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open playback queue",
                tint = palette.accentColor.copy(alpha = 0.92f),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/**
 * Shared thin, minimal slider (3.dp rounded track with crisp circular handle and generous touch
 * area) used by both the audio seek bar and media volume slider.
 */
@Composable
internal fun MinimalArtworkSlider(
    progress: Float,
    enabled: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    thumbColor: Color,
    onValueChange: (Float) -> Unit,
    onValueCommit: (Float) -> Unit,
    onValueCancel: () -> Unit,
    modifier: Modifier = Modifier,
    activeEndColor: Color = activeColor,
    thumbRingColor: Color = activeColor,
    showInnerThumbDot: Boolean = true,
    touchHeight: Dp = 36.dp
) {
    val thumbRadiusPx = with(LocalDensity.current) { 6.dp.toPx() }
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueCommit by rememberUpdatedState(onValueCommit)
    val currentOnValueCancel by rememberUpdatedState(onValueCancel)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(progress) }

    val displayedFraction = (if (isDragging) dragFraction else progress).coerceIn(0f, 1f)
    val thumbRadiusDp by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 6.dp,
        animationSpec = tween(140),
        label = "slider_thumb_radius"
    )

    Box(
        modifier = modifier
            .height(touchHeight)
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
                    currentOnValueChange(currentFraction)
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
                                currentOnValueChange(currentFraction)
                            }
                            pointer.consume()
                        }
                    } finally {
                        isDragging = false
                        if (committed) {
                            currentOnValueCommit(currentFraction)
                        } else {
                            currentOnValueCancel()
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

            drawLine(
                color = inactiveColor,
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = trackStroke,
                cap = StrokeCap.Round
            )

            if (thumbX > startX) {
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(activeColor, activeEndColor),
                        startX = startX,
                        endX = thumbX.coerceAtLeast(startX + 1f)
                    ),
                    start = Offset(startX, centerY),
                    end = Offset(thumbX, centerY),
                    strokeWidth = trackStroke,
                    cap = StrokeCap.Round
                )
            }

            if (isDragging) {
                drawCircle(
                    color = thumbRingColor.copy(alpha = 0.30f),
                    radius = thumbRadius * 1.95f,
                    center = Offset(thumbX, centerY)
                )
            } else {
                drawCircle(
                    color = thumbRingColor.copy(alpha = 0.16f),
                    radius = thumbRadius * 1.45f,
                    center = Offset(thumbX, centerY)
                )
            }

            drawCircle(
                color = thumbColor,
                radius = thumbRadius,
                center = Offset(thumbX, centerY)
            )
            if (showInnerThumbDot) {
                drawCircle(
                    color = thumbRingColor,
                    radius = (thumbRadius * 0.45f).coerceAtLeast(1.5f),
                    center = Offset(thumbX, centerY)
                )
            }
        }
    }
}

internal fun formatSpeedBadge(speed: Float): String {
    val rounded = (speed * 100f).roundToInt()
    return when {
        rounded % 100 == 0 -> "${rounded / 100}.0×"
        rounded % 10 == 0 -> String.format(Locale.US, "%.1f×", speed)
        else -> String.format(Locale.US, "%.2f×", speed)
    }
}
