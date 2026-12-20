package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.MediaItemModel
import com.example.data.model.RepeatModeState
import com.example.player.PlaybackController
import com.example.util.ArtworkColorPalette
import com.example.util.SeekBarMath
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Persistent bottom mini player synchronized with the full-screen audio player's animated
 * [ArtworkColorPalette], adapting its surface gradient, accent progress bar, and playback
 * control highlights smoothly whenever the active song changes.
 * Progress ticks are scoped exclusively to [MiniPlayerProgressBar] to avoid root recompositions.
 */
@Composable
fun MiniPlayerBar(
    currentItem: MediaItemModel,
    isPlaying: Boolean,
    repeatMode: RepeatModeState,
    controller: PlaybackController,
    palette: ArtworkColorPalette,
    onExpand: () -> Unit,
    onToggleRepeat: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val containerBrush = remember(palette.containerColor, palette.containerEndColor) {
        Brush.horizontalGradient(listOf(palette.containerColor, palette.containerEndColor))
    }

    val borderBrush = remember(palette.accentColor, palette.complementaryAccent) {
        Brush.horizontalGradient(
            listOf(
                palette.accentColor.copy(alpha = 0.42f),
                palette.complementaryAccent.copy(alpha = 0.24f),
                palette.accentColor.copy(alpha = 0.34f)
            )
        )
    }
    val controlTint = lerp(palette.contentColor, palette.accentColor, 0.22f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f))
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color.Transparent,
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(containerBrush)
                .border(
                    width = 0.9.dp,
                    brush = borderBrush,
                    shape = RoundedCornerShape(18.dp)
                )
                .testTag("mini_player_bar")
                .clickable(onClick = onExpand)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Sharp Artwork / Video Thumbnail
                    MediaThumbnail(
                        item = currentItem,
                        cornerRadius = 10.dp,
                        requestWidthPx = 240,
                        requestHeightPx = 240,
                        fallbackIconSize = 20.dp,
                        useDefaultArtworkImageFallback = true,
                        modifier = Modifier.size(46.dp)
                    )

                    Spacer(Modifier.width(10.dp))

                    // Title & Artist
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = currentItem.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentItem.artist.ifBlank {
                                currentItem.folderName.ifBlank { currentItem.displayName }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.secondaryContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.width(4.dp))

                    // Repeat button
                    val repeatActive = repeatMode != RepeatModeState.OFF
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .testTag("mini_repeat_button")
                            .clickable(onClick = onToggleRepeat),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (repeatMode == RepeatModeState.ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = "Repeat",
                            tint = if (repeatActive) palette.accentColor else lerp(palette.secondaryContentColor, palette.accentColor, 0.20f),
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // Previous button
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .testTag("mini_prev_button")
                            .clickable(onClick = onPrevious),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous",
                            tint = controlTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Prominent Play / Pause button
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(palette.accentColor.copy(alpha = 0.22f))
                            .border(
                                width = 1.25.dp,
                                brush = Brush.linearGradient(
                                    listOf(palette.accentColor, palette.complementaryAccent)
                                ),
                                shape = CircleShape
                            )
                            .testTag("mini_play_pause")
                            .clickable(onClick = onTogglePlay),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = palette.contentColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    // Next button
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .testTag("mini_next_button")
                            .clickable(onClick = onNext),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            tint = controlTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                MiniPlayerProgressBar(
                    controller = controller,
                    accentColor = palette.accentColor,
                    trackColor = palette.contentColor.copy(alpha = 0.14f)
                )
            }
        }
    }
}

@Composable
private fun MiniPlayerProgressBar(
    controller: PlaybackController,
    accentColor: Color,
    trackColor: Color
) {
    val initialProgress = remember(controller) {
        val state = controller.uiState.value
        val dur = SeekBarMath.resolveEffectiveDurationMs(
            playerDurationMs = 0L,
            stateDurationMs = state.durationMs,
            itemDurationMs = state.currentItem?.durationMs ?: 0L
        )
        SeekBarMath.positionToFraction(state.positionMs, dur)
    }

    val progress by remember(controller) {
        controller.uiState
            .map { state ->
                val dur = SeekBarMath.resolveEffectiveDurationMs(
                    playerDurationMs = 0L,
                    stateDurationMs = state.durationMs,
                    itemDurationMs = state.currentItem?.durationMs ?: 0L
                )
                SeekBarMath.positionToFraction(state.positionMs, dur)
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = initialProgress)

    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp),
        color = accentColor,
        trackColor = trackColor,
        strokeCap = StrokeCap.Round
    )
}
