package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.model.AudioTrackInfo
import com.example.data.model.DecoderMode
import com.example.data.model.SubtitleEdgeStyle
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTrackInfo
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SubtitleOverlayRenderer(
    text: String,
    style: SubtitleStyleConfig,
    modifier: Modifier = Modifier
) {
    if (text.isBlank()) return
    val textColor = Color(style.textColorArgb.toInt())
    val shadow = when (style.edgeStyle) {
        SubtitleEdgeStyle.NONE -> null
        SubtitleEdgeStyle.DROP_SHADOW -> Shadow(color = Color.Black, offset = Offset(2f, 2f), blurRadius = 6f)
        SubtitleEdgeStyle.OUTLINE -> Shadow(color = Color.Black, offset = Offset(0f, 0f), blurRadius = 10f)
    }

    Box(
        modifier = modifier
            .padding(horizontal = 24.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = style.backgroundOpacity.coerceIn(0f, 1f)))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = style.fontSizeSp.sp,
            lineHeight = (style.fontSizeSp * 1.3f).sp,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Medium,
            style = TextStyle(shadow = shadow)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DecoderSelectorSheet(
    currentMode: DecoderMode,
    onSelect: (DecoderMode) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.decoder_mode), style = MaterialTheme.typography.titleLarge)
            }
            val options = listOf(
                Triple(
                    DecoderMode.HW,
                    stringResource(R.string.decoder_hw),
                    "Dedicated hardware MediaCodec. Best battery efficiency & 4K/8K smoothness."
                ),
                Triple(
                    DecoderMode.HW_PLUS,
                    stringResource(R.string.decoder_hw_plus),
                    "Hardware decoding with async buffer queueing + automatic fallback for MKV/AVI/FLV."
                ),
                Triple(
                    DecoderMode.SW,
                    stringResource(R.string.decoder_sw),
                    "Software MediaCodec decoders (c2.android / Google SW). Highest compatibility."
                )
            )
            options.forEach { (mode, title, desc) ->
                val selected = mode == currentMode
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("decoder_option_${mode.name.lowercase()}")
                        .clickable {
                            onSelect(mode)
                            onDismiss()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(2.dp))
                            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (selected) {
                            Icon(Icons.Default.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeedSelectorSheet(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val presets = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 3.0f, 4.0f)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Speed, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    "${stringResource(R.string.playback_speed)} • ${String.format(Locale.US, "%.2fx", currentSpeed)}",
                    style = MaterialTheme.typography.titleLarge
                )
            }
            Slider(
                value = currentSpeed,
                onValueChange = { raw ->
                    val snapped = (raw * 20f).roundToInt() / 20f
                    onSelectSpeed(snapped.coerceIn(0.25f, 4.0f))
                },
                valueRange = 0.25f..4.0f,
                modifier = Modifier.testTag("playback_speed_slider")
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { preset ->
                    FilterChip(
                        selected = kotlin.math.abs(currentSpeed - preset) < 0.03f,
                        onClick = { onSelectSpeed(preset) },
                        label = { Text("${preset}x") }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioTracksSheet(
    tracks: List<AudioTrackInfo>,
    onSelectTrack: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.Audiotrack, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.audio_tracks), style = MaterialTheme.typography.titleLarge)
            }
            if (tracks.isEmpty()) {
                Text(
                    "Single default audio stream active.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                tracks.forEach { track ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (track.isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSelectTrack(track.groupIndex, track.trackIndex)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.label, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${track.language} • ${track.codec} • ${track.channelCount}ch",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (track.isSelected) {
                                Icon(Icons.Default.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtitleControlSheet(
    tracks: List<SubtitleTrackInfo>,
    externalSubtitleName: String?,
    styleConfig: SubtitleStyleConfig,
    onSelectEmbedded: (Int?, Int?) -> Unit,
    onPickExternalSubtitle: () -> Unit,
    onUpdateStyle: (SubtitleStyleConfig) -> Unit,
    onDismiss: () -> Unit
) {
    val colorOptions = listOf(
        0xFFFFFFFFL to "White",
        0xFFFFEB3BL to "Yellow",
        0xFF00E5FFL to "Cyan",
        0xFF69F0AEL to "Green"
    )

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.ClosedCaption, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.subtitles), style = MaterialTheme.typography.titleLarge)
            }

            FilledTonalButton(
                onClick = onPickExternalSubtitle,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("load_external_subtitle_button")
            ) {
                Icon(Icons.Default.FileOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.load_external_subtitle))
            }

            if (externalSubtitleName != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "External: $externalSubtitleName",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Default.Check, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectEmbedded(null, null) }
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.subtitle_off), modifier = Modifier.weight(1f))
                    if (externalSubtitleName == null && tracks.none { it.isSelected }) {
                        Icon(Icons.Default.Check, contentDescription = "Off", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            tracks.forEach { sub ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (sub.isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectEmbedded(sub.groupIndex, sub.trackIndex) }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sub.label, style = MaterialTheme.typography.titleSmall)
                            Text(sub.language, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (sub.isSelected) {
                            Icon(Icons.Default.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            HorizontalDivider()

            // Subtitle Synchronization (±ms)
            Text(
                "${stringResource(R.string.subtitle_sync)}: ${if (styleConfig.syncOffsetMs >= 0) "+" else ""}${styleConfig.syncOffsetMs} ms",
                style = MaterialTheme.typography.titleMedium
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(-500L to "-0.5s", -100L to "-0.1s", 0L to "Reset", 100L to "+0.1s", 500L to "+0.5s").forEach { (delta, lbl) ->
                    OutlinedButton(
                        onClick = {
                            val next = if (delta == 0L) 0L else (styleConfig.syncOffsetMs + delta).coerceIn(-15_000L, 15_000L)
                            onUpdateStyle(styleConfig.copy(syncOffsetMs = next))
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Text(lbl, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Subtitle Size & Opacity
            Text("${stringResource(R.string.subtitle_size)}: ${styleConfig.fontSizeSp.toInt()}sp", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = styleConfig.fontSizeSp,
                onValueChange = { onUpdateStyle(styleConfig.copy(fontSizeSp = it)) },
                valueRange = 12f..36f
            )

            Text(
                "${stringResource(R.string.subtitle_bg_opacity)}: ${(styleConfig.backgroundOpacity * 100).toInt()}%",
                style = MaterialTheme.typography.titleSmall
            )
            Slider(
                value = styleConfig.backgroundOpacity,
                onValueChange = { onUpdateStyle(styleConfig.copy(backgroundOpacity = it)) },
                valueRange = 0f..1f
            )

            // Subtitle Text Color
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Color", style = MaterialTheme.typography.titleSmall)
                colorOptions.forEach { (argb, _) ->
                    val selected = styleConfig.textColorArgb == argb
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(argb.toInt()))
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray,
                                shape = CircleShape
                            )
                            .clickable { onUpdateStyle(styleConfig.copy(textColorArgb = argb)) }
                    )
                }
            }

            // Edge Style
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SubtitleEdgeStyle.entries.forEach { edge ->
                    FilterChip(
                        selected = styleConfig.edgeStyle == edge,
                        onClick = { onUpdateStyle(styleConfig.copy(edgeStyle = edge)) },
                        label = { Text(edge.name.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
