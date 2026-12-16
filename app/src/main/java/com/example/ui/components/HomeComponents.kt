package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.PlaylistEntity
import com.example.data.model.HomeTab
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.ui.theme.JitPlayBlue
import com.example.ui.theme.PillInactiveDark
import com.example.ui.theme.PillInactiveLight
import com.example.ui.theme.PillInactiveTextDark
import com.example.ui.theme.PillInactiveTextLight
import com.example.util.FormatUtils

private data class HomeTabSpec(
    val tab: HomeTab,
    val labelRes: Int,
    @DrawableRes val iconRes: Int
)

/**
 * Horizontal rounded pill navigation tabs: Videos, Songs, Playlists, Folders.
 * Displays glossy full-color 3D transparent icons in both selected and unselected states;
 * selected tab uses JitPlay Blue with white text while inactive tabs use a sleek dark surface
 * with muted gray text. Adapts gracefully to compact phones, large fonts, and wide tablets
 * without clipping or overlapping.
 */
@Composable
fun HomePillTabBar(
    selectedTab: HomeTab,
    onSelectTab: (HomeTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = remember {
        listOf(
            HomeTabSpec(HomeTab.VIDEOS, R.string.nav_videos, R.drawable.img_nav_videos_3d),
            HomeTabSpec(HomeTab.SONGS, R.string.nav_songs, R.drawable.img_nav_songs_3d),
            HomeTabSpec(HomeTab.PLAYLISTS, R.string.tab_playlists, R.drawable.img_nav_playlists_3d),
            HomeTabSpec(HomeTab.FOLDERS, R.string.tab_folders, R.drawable.img_nav_folders_3d)
        )
    }

    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val inactiveBg = if (isDarkTheme) PillInactiveDark else PillInactiveLight
    val inactiveFg = if (isDarkTheme) PillInactiveTextDark else PillInactiveTextLight

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        val compactScreen = maxWidth < 380.dp
        val pillHorizontalPadding = if (compactScreen) 8.dp else 11.dp
        val tabSpacing = if (compactScreen) 5.dp else 7.dp
        val iconSize = if (compactScreen) 18.dp else 20.dp
        val labelSize = if (compactScreen) 12.sp else 13.sp

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
                .widthIn(min = (maxWidth - 24.dp).coerceAtLeast(0.dp)),
            horizontalArrangement = Arrangement.spacedBy(tabSpacing, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { spec ->
                val selected = selectedTab == spec.tab
                val bgColor by animateColorAsState(
                    targetValue = if (selected) JitPlayBlue else inactiveBg,
                    animationSpec = tween(durationMillis = 200),
                    label = "pill_bg_${spec.tab.name}"
                )
                val fgColor by animateColorAsState(
                    targetValue = if (selected) Color.White else inactiveFg,
                    animationSpec = tween(durationMillis = 200),
                    label = "pill_fg_${spec.tab.name}"
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.08f else 1.0f,
                    animationSpec = tween(durationMillis = 200),
                    label = "pill_icon_scale_${spec.tab.name}"
                )

                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(bgColor)
                        .clickable { onSelectTab(spec.tab) }
                        .padding(horizontal = pillHorizontalPadding, vertical = 8.dp)
                        .testTag("home_tab_${spec.tab.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compactScreen) 5.dp else 6.dp)
                ) {
                    Image(
                        painter = painterResource(id = spec.iconRes),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(iconSize)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                    )
                    Text(
                        text = stringResource(spec.labelRes),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = labelSize,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = fgColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Horizontally scrollable, text-only folder filter bar displayed directly beneath the main
 * navigation tabs inside the Videos and Songs tabs.
 */
@Composable
fun FolderFilterBar(
    folders: List<String>,
    selectedFolder: String?,
    onSelectFolder: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val allLabel = stringResource(R.string.tab_all)
    val listState = rememberLazyListState()
    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

    LaunchedEffect(selectedFolder, folders) {
        if (selectedFolder == null) {
            listState.animateScrollToItem(0)
        }
    }

    LazyRow(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .testTag("folder_filter_bar"),
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item(key = "folder_all", contentType = "folder_chip") {
            FolderFilterChip(
                label = allLabel,
                selected = selectedFolder == null,
                isDarkTheme = isDarkTheme,
                onClick = { onSelectFolder(null) },
                modifier = Modifier.testTag("folder_chip_all")
            )
        }

        items(
            items = folders,
            key = { "folder_${it.lowercase()}" },
            contentType = { "folder_chip" }
        ) { folderName ->
            val isSelected = selectedFolder != null && selectedFolder.equals(folderName, ignoreCase = true)
            FolderFilterChip(
                label = folderName,
                selected = isSelected,
                isDarkTheme = isDarkTheme,
                onClick = { onSelectFolder(folderName) },
                modifier = Modifier.testTag("folder_chip_${folderName.lowercase()}")
            )
        }
    }
}

@Composable
private fun FolderFilterChip(
    label: String,
    selected: Boolean,
    isDarkTheme: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inactiveBg = if (isDarkTheme) PillInactiveDark else PillInactiveLight
    val inactiveFg = if (isDarkTheme) PillInactiveTextDark else PillInactiveTextLight
    val inactiveBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDarkTheme) 0.7f else 0.9f)

    val bgColor by animateColorAsState(
        targetValue = if (selected) JitPlayBlue else inactiveBg,
        animationSpec = tween(durationMillis = 180),
        label = "folder_chip_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) JitPlayBlue else inactiveBorder,
        animationSpec = tween(durationMillis = 180),
        label = "folder_chip_border"
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) Color.White else inactiveFg,
        animationSpec = tween(durationMillis = 180),
        label = "folder_chip_fg"
    )

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(bgColor)
                .border(width = 1.dp, color = borderColor, shape = CircleShape)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = fgColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaActionBottomSheet(
    item: MediaItemModel,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayBackgroundAudio: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onMoveToVault: () -> Unit,
    onDelete: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                MediaThumbnail(
                    item = item,
                    cornerRadius = 10.dp,
                    requestWidthPx = if (item.mediaType == MediaType.VIDEO) 480 else 240,
                    requestHeightPx = if (item.mediaType == MediaType.VIDEO) 270 else 240,
                    modifier = Modifier.size(48.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            item.resolution.takeIf { it.isNotBlank() },
                            item.sizeBytes.takeIf { it > 0L }?.let { FormatUtils.formatFileSize(it) },
                            item.folderName.takeIf { it.isNotBlank() }
                        ).joinToString(" • ").ifBlank { item.displayName },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            SheetActionItem(Icons.Rounded.PlayArrow, "Play") {
                onDismiss()
                onPlay()
            }
            if (item.mediaType == MediaType.VIDEO) {
                SheetActionItem(Icons.Rounded.Headphones, stringResource(R.string.background_play)) {
                    onDismiss()
                    onPlayBackgroundAudio()
                }
            }
            SheetActionItem(
                icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                label = if (isFavorite) "Remove from Favorites" else "Add to Favorites"
            ) {
                onToggleFavorite()
                onDismiss()
            }
            SheetActionItem(Icons.AutoMirrored.Rounded.PlaylistAdd, stringResource(R.string.add_to_playlist)) {
                onDismiss()
                onAddToPlaylist()
            }
            SheetActionItem(Icons.Rounded.DriveFileRenameOutline, stringResource(R.string.rename)) {
                onDismiss()
                onRename()
            }
            SheetActionItem(Icons.Rounded.Share, stringResource(R.string.share)) {
                onDismiss()
                onShare()
            }
            SheetActionItem(Icons.Rounded.Lock, stringResource(R.string.move_to_vault)) {
                onMoveToVault()
                onDismiss()
            }
            SheetActionItem(Icons.Rounded.DeleteOutline, stringResource(R.string.delete), isDestructive = true) {
                onDismiss()
                onDelete()
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun SheetActionItem(
    icon: ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

@Composable
fun RenameMediaDialog(
    item: MediaItemModel,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(item) { mutableStateOf(item.title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("New name") }
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(text) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
fun DeleteMediaDialog(
    item: MediaItemModel,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete)) },
        text = { Text("Permanently delete \"${item.displayName}\"?") },
        confirmButton = {
            Button(onClick = onConfirm) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
fun CreatePlaylistDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.create_playlist)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Playlist name") }
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(name) }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
fun AddToPlaylistDialog(
    playlists: List<PlaylistEntity>,
    onSelectPlaylist: (PlaylistEntity) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_to_playlist)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (playlists.isEmpty()) {
                    Text("No playlists yet. Create one first.")
                } else {
                    playlists.forEach { pl ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPlaylist(pl) }
                        ) {
                            Text(
                                text = pl.name,
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCreateNew) { Text(stringResource(R.string.create_playlist)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        }
    )
}
