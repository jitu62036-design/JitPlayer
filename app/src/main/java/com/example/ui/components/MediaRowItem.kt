package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.MediaFolder
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.ui.theme.JitPlayBlue
import com.example.util.FolderIconResolver
import com.example.util.FormatUtils

/**
 * Compact, borderless media row designed for AMOLED black surfaces.
 * Displays actual video frame thumbnails (16:9) or embedded audio artwork (1:1) with rounded corners,
 * crisp metadata, active-playing indicator, and accessible 48.dp options trigger.
 */
@Composable
fun CompactMediaRow(
    item: MediaItemModel,
    isFavorite: Boolean,
    isCurrentlyPlaying: Boolean = false,
    progressFraction: Float = 0f,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    moreIcon: ImageVector = Icons.Rounded.MoreVert,
    moreContentDescription: String = "Options",
    modifier: Modifier = Modifier
) {
    val isVideo = item.mediaType == MediaType.VIDEO

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Rounded high-res video preview thumbnail or embedded audio album artwork
        MediaThumbnail(
            item = item,
            cornerRadius = 10.dp,
            requestWidthPx = if (isVideo) 640 else 280,
            requestHeightPx = if (isVideo) 360 else 280,
            fallbackIconSize = if (isVideo) 24.dp else 22.dp,
            modifier = if (isVideo) {
                Modifier.size(width = 106.dp, height = 60.dp)
            } else {
                Modifier.size(50.dp)
            }
        ) {
            if (isVideo && item.durationMs > 0L) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = FormatUtils.formatDuration(item.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (isVideo && progressFraction > 0.02f) {
                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = JitPlayBlue,
                    trackColor = Color.White.copy(alpha = 0.22f)
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        // Title & compact metadata
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isCurrentlyPlaying) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Now playing",
                        tint = JitPlayBlue,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isCurrentlyPlaying) JitPlayBlue else MaterialTheme.colorScheme.onBackground,
                    maxLines = if (isVideo) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val metaText = remember(
                item.uri,
                isVideo,
                item.artist,
                item.durationMs,
                item.sizeBytes,
                item.resolution,
                item.folderName
            ) {
                buildList {
                    if (!isVideo) {
                        if (item.artist.isNotBlank()) add(item.artist)
                        if (item.durationMs > 0L) add(FormatUtils.formatDuration(item.durationMs))
                        if (item.sizeBytes > 0L) add(FormatUtils.formatFileSize(item.sizeBytes))
                    } else {
                        if (item.resolution.isNotBlank()) add(item.resolution)
                        if (item.sizeBytes > 0L) add(FormatUtils.formatFileSize(item.sizeBytes))
                        if (item.folderName.isNotBlank()) add(item.folderName)
                    }
                }.joinToString(" • ")
            }

            if (metaText.isNotEmpty()) {
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isFavorite) {
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = "Favorite",
                tint = JitPlayBlue,
                modifier = Modifier
                    .padding(end = 2.dp)
                    .size(15.dp)
            )
        }

        IconButton(onClick = onMoreClick) {
            Icon(
                imageVector = moreIcon,
                contentDescription = moreContentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun CompactFolderRow(
    folder: MediaFolder,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val countLabel = remember(folder.name, folder.itemCount, folder.totalSizeBytes, folder.items) {
        val videoItems = folder.items.filter { it.mediaType == MediaType.VIDEO }
        val videoCount = videoItems.size
        val videoSizeBytes = videoItems.sumOf { it.sizeBytes }
        buildList {
            if (videoCount > 0) add("$videoCount ${if (videoCount == 1) "video" else "videos"}")
            if (videoSizeBytes > 0L) add(FormatUtils.formatFileSize(videoSizeBytes))
        }.joinToString(" • ")
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val iconRes = remember(folder.name, folder.path, folder.items) {
            FolderIconResolver.resolveFolderIconRes(folder)
        }
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = "${folder.name} folder",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(48.dp)
                .testTag("folder_row_icon_${folder.name.trim().lowercase()}")
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = folder.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = countLabel.ifBlank { "0 videos" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

@Composable
fun CompactPlaylistRow(
    title: String,
    subtitle: String,
    coverItem: MediaItemModel? = null,
    leadingIcon: ImageVector = Icons.AutoMirrored.Rounded.QueueMusic,
    iconTint: Color = JitPlayBlue,
    onClick: () -> Unit,
    onDeleteClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = if (onDeleteClick != null) 6.dp else 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (coverItem != null) {
            MediaThumbnail(
                item = coverItem,
                cornerRadius = 10.dp,
                requestWidthPx = 240,
                requestHeightPx = 240,
                fallbackIconSize = 22.dp,
                modifier = Modifier.size(48.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(23.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onDeleteClick != null) {
            IconButton(onClick = onDeleteClick) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete playlist",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}
