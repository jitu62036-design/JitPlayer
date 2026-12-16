package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.RepeatModeState
import com.example.player.PlaybackUiState
import com.example.util.ArtworkPaletteExtractor
import com.example.util.MediaThumbnailFetcher
import com.example.util.MediaThumbnailRequest
import com.example.util.MiniPlayerPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Persistent bottom mini player whose surface gradient, accent progress bar, and control highlights
 * dynamically adapt to the active media's album artwork or video preview frame while preserving
 * WCAG readability and clean Android system navigation bar insets.
 */
@Composable
fun MiniPlayerBar(
    playbackState: PlaybackUiState,
    onExpand: () -> Unit,
    onToggleRepeat: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val item = playbackState.currentItem ?: return
    val context = LocalContext.current

    val paletteKey = "${item.uri}|${item.albumArtUri.orEmpty()}"
    var targetPalette by remember(paletteKey) {
        mutableStateOf(ArtworkPaletteExtractor.getCached(paletteKey) ?: MiniPlayerPalette.Default)
    }

    LaunchedEffect(paletteKey) {
        val cached = ArtworkPaletteExtractor.getCached(paletteKey)
        if (cached != null) {
            targetPalette = cached
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.Default) {
            val bitmap = MediaThumbnailFetcher.loadThumbnailBitmap(
                context = context,
                request = MediaThumbnailRequest(
                    uri = item.uri,
                    mediaType = item.mediaType,
                    albumArtUri = item.albumArtUri,
                    widthPx = 128,
                    heightPx = 128
                )
            )
            if (bitmap != null) {
                ArtworkPaletteExtractor.extractFromBitmap(bitmap)
            } else {
                MiniPlayerPalette.Default
            }
        }
        ArtworkPaletteExtractor.putCached(paletteKey, extracted)
        targetPalette = extracted
    }

    val containerStart by animateColorAsState(
        targetValue = targetPalette.containerColor,
        animationSpec = tween(durationMillis = 360),
        label = "mini_bg_start"
    )
    val containerEnd by animateColorAsState(
        targetValue = targetPalette.containerEndColor,
        animationSpec = tween(durationMillis = 360),
        label = "mini_bg_end"
    )
    val accentColor by animateColorAsState(
        targetValue = targetPalette.accentColor,
        animationSpec = tween(durationMillis = 360),
        label = "mini_accent"
    )
    val contentColor by animateColorAsState(
        targetValue = targetPalette.contentColor,
        animationSpec = tween(durationMillis = 360),
        label = "mini_content"
    )
    val secondaryColor by animateColorAsState(
        targetValue = targetPalette.secondaryContentColor,
        animationSpec = tween(durationMillis = 360),
        label = "mini_secondary"
    )

    val progress = if (playbackState.durationMs > 0L) {
        (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f))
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
                .background(Brush.horizontalGradient(listOf(containerStart, containerEnd)))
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
                    // Artwork / Video Thumbnail
                    MediaThumbnail(
                        item = item,
                        cornerRadius = 10.dp,
                        requestWidthPx = 160,
                        requestHeightPx = 160,
                        fallbackIconSize = 20.dp,
                        modifier = Modifier.size(46.dp)
                    )

                    Spacer(Modifier.width(10.dp))

                    // Title & Artist
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.artist.ifBlank {
                                item.folderName.ifBlank { item.displayName }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.width(4.dp))

                    // Repeat button
                    val repeatActive = playbackState.repeatMode != RepeatModeState.OFF
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .testTag("mini_repeat_button")
                            .clickable(onClick = onToggleRepeat),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playbackState.repeatMode == RepeatModeState.ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = "Repeat",
                            tint = if (repeatActive) accentColor else contentColor.copy(alpha = 0.68f),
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
                            tint = contentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Prominent Play / Pause button
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 2.dp)
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.24f))
                            .testTag("mini_play_pause")
                            .clickable(onClick = onTogglePlay),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playbackState.isPlaying) "Pause" else "Play",
                            tint = contentColor,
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
                            tint = contentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Playback progress indicator
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                    color = accentColor,
                    trackColor = contentColor.copy(alpha = 0.14f),
                    strokeCap = StrokeCap.Round
                )
            }
        }
    }
}
