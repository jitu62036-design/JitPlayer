package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.PlaylistEntity
import com.example.data.model.LibraryTab
import com.example.data.model.MediaFolder
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.data.model.SortField
import com.example.util.FormatUtils
import com.example.viewmodel.AuraViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    mediaType: MediaType,
    viewModel: AuraViewModel,
    hasMediaPermission: Boolean,
    onRequestMediaPermission: () -> Unit,
    onOpenFilePicker: () -> Unit,
    onOpenFolderPicker: () -> Unit,
    onPlayMedia: (MediaItemModel, List<MediaItemModel>, Boolean) -> Unit,
    onShareMedia: (MediaItemModel) -> Unit
) {
    val allItems by (if (mediaType == MediaType.VIDEO) viewModel.allVideosCombined else viewModel.allAudioCombined)
        .collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val sortField by viewModel.sortField.collectAsStateWithLifecycle()
    val sortAsc by viewModel.sortAscending.collectAsStateWithLifecycle()
    val selectedTab by (if (mediaType == MediaType.VIDEO) viewModel.videoTab else viewModel.audioTab)
        .collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
    val favoriteUris by viewModel.favoriteUris.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val allPlaylistItems by viewModel.allPlaylistItems.collectAsStateWithLifecycle()

    var selectedFolder by remember(mediaType) { mutableStateOf<MediaFolder?>(null) }
    var selectedPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var actionTargetItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var renameTargetItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var deleteTargetItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var addToPlaylistItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = selectedFolder != null || selectedPlaylist != null) {
        selectedFolder = null
        selectedPlaylist = null
    }

    val historyByUri = remember(recentHistory) { recentHistory.associateBy { it.uri } }

    val filteredItems = remember(allItems, searchQuery, sortField, sortAsc) {
        viewModel.filterAndSort(allItems, searchQuery, sortField, sortAsc)
    }

    val displayedItems = remember(selectedTab, filteredItems, recentHistory, favoriteUris, mediaType) {
        when (selectedTab) {
            LibraryTab.ALL -> filteredItems
            LibraryTab.FAVORITES -> filteredItems.filter { it.uri in favoriteUris }
            LibraryTab.RECENT -> recentHistory
                .filter { it.mediaType == mediaType.name }
                .map { h ->
                    allItems.firstOrNull { it.uri == h.uri } ?: MediaItemModel(
                        id = "rec_${h.uri.hashCode()}",
                        uri = h.uri,
                        title = h.title,
                        displayName = h.title,
                        mediaType = mediaType,
                        durationMs = h.durationMs,
                        artist = h.artist,
                        album = h.album,
                        albumArtUri = h.albumArtUri,
                        isNetwork = h.isNetwork
                    )
                }
            else -> filteredItems
        }
    }

    val folders = remember(filteredItems) { viewModel.groupByFolders(filteredItems) }

    val tabs = remember(mediaType) {
        if (mediaType == MediaType.VIDEO) {
            listOf(LibraryTab.ALL, LibraryTab.FOLDERS, LibraryTab.RECENT, LibraryTab.FAVORITES)
        } else {
            listOf(LibraryTab.ALL, LibraryTab.FOLDERS, LibraryTab.RECENT, LibraryTab.FAVORITES, LibraryTab.PLAYLISTS)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header + Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectedFolder != null || selectedPlaylist != null) {
                IconButton(onClick = { selectedFolder = null; selectedPlaylist = null }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = selectedFolder?.name ?: selectedPlaylist?.name.orEmpty(),
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_jitplay_icon),
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "• ${if (mediaType == MediaType.VIDEO) stringResource(R.string.nav_videos) else stringResource(R.string.nav_audio)}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "${allItems.size} items • ${folders.size} folders",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            IconButton(onClick = onOpenFilePicker, modifier = Modifier.testTag("open_file_saf_button")) {
                Icon(Icons.Default.FileOpen, contentDescription = stringResource(R.string.open_file_saf))
            }
            IconButton(onClick = onOpenFolderPicker, modifier = Modifier.testTag("add_folder_saf_button")) {
                Icon(Icons.Default.CreateNewFolder, contentDescription = stringResource(R.string.add_folder_saf))
            }
            Box {
                IconButton(onClick = { showSortMenu = true }, modifier = Modifier.testTag("sort_media_button")) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort")
                }
                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                    listOf(
                        SortField.NAME to stringResource(R.string.sort_name),
                        SortField.DATE to stringResource(R.string.sort_date),
                        SortField.SIZE to stringResource(R.string.sort_size),
                        SortField.DURATION to stringResource(R.string.sort_duration)
                    ).forEach { (field, label) ->
                        DropdownMenuItem(
                            text = {
                                val arrow = if (sortField == field) (if (sortAsc) " ↑" else " ↓") else ""
                                Text("$label$arrow")
                            },
                            onClick = {
                                val nextAsc = if (sortField == field) !sortAsc else (field == SortField.NAME)
                                viewModel.setSort(field, nextAsc)
                                showSortMenu = false
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.rescan_library)) },
                        leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                        onClick = {
                            viewModel.refreshLibrary()
                            showSortMenu = false
                        }
                    )
                }
            }
        }

        // Search Field
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { viewModel.setSearchQuery(it) },
            placeholder = { Text(stringResource(R.string.search_media)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { viewModel.setSearchQuery("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("library_search_input")
        )

        Spacer(Modifier.height(10.dp))

        // Filter Chips Row
        if (selectedFolder == null && selectedPlaylist == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEach { tab ->
                    val label = when (tab) {
                        LibraryTab.ALL -> stringResource(R.string.tab_all)
                        LibraryTab.FOLDERS -> stringResource(R.string.tab_folders)
                        LibraryTab.RECENT -> stringResource(R.string.tab_recent)
                        LibraryTab.FAVORITES -> stringResource(R.string.tab_favorites)
                        LibraryTab.PLAYLISTS -> stringResource(R.string.tab_playlists)
                    }
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = {
                            if (mediaType == MediaType.VIDEO) viewModel.setVideoTab(tab) else viewModel.setAudioTab(tab)
                        },
                        label = { Text(label) },
                        modifier = Modifier.testTag("library_tab_${tab.name.lowercase()}")
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }

        if (isScanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }

        // Permission Card if media access not yet granted
        if (!hasMediaPermission) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.permission_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.permission_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onRequestMediaPermission,
                            modifier = Modifier.testTag("grant_media_permission_button")
                        ) {
                            Text(stringResource(R.string.grant_access))
                        }
                        OutlinedButton(onClick = onOpenFilePicker) {
                            Text(stringResource(R.string.open_file_saf))
                        }
                    }
                }
            }
        }

        // Main Content Area
        when {
            selectedFolder != null -> {
                val items = selectedFolder!!.items
                MediaListContent(
                    items = items,
                    favoriteUris = favoriteUris,
                    historyByUri = historyByUri,
                    onPlay = { item -> onPlayMedia(item, items, false) },
                    onMore = { actionTargetItem = it }
                )
            }

            selectedPlaylist != null -> {
                val pItems = allPlaylistItems.filter { it.playlistId == selectedPlaylist!!.id }
                val models = pItems.map { pi ->
                    MediaItemModel(
                        id = "pl_${pi.id}",
                        uri = pi.uri,
                        title = pi.title,
                        displayName = pi.title,
                        mediaType = runCatching { MediaType.valueOf(pi.mediaType) }.getOrDefault(MediaType.AUDIO),
                        folderName = selectedPlaylist!!.name,
                        durationMs = pi.durationMs,
                        artist = pi.artist,
                        albumArtUri = pi.albumArtUri
                    )
                }
                if (models.isEmpty()) {
                    EmptyLibraryCard(
                        title = "Empty Playlist",
                        desc = "Open the menu on any audio track and tap \"Add to Playlist\".",
                        onOpenFile = onOpenFilePicker
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(pItems, key = { it.id }) { pi ->
                            val model = models.first { it.id == "pl_${pi.id}" }
                            MediaRowCard(
                                item = model,
                                isFavorite = model.uri in favoriteUris,
                                progressFraction = 0f,
                                onClick = { onPlayMedia(model, models, false) },
                                onMoreClick = { viewModel.removePlaylistItem(pi.id) },
                                moreIcon = Icons.Default.Delete
                            )
                        }
                    }
                }
            }

            selectedTab == LibraryTab.FOLDERS -> {
                if (folders.isEmpty()) {
                    EmptyLibraryCard(
                        title = if (mediaType == MediaType.VIDEO) stringResource(R.string.empty_videos_title) else stringResource(R.string.empty_audio_title),
                        desc = if (mediaType == MediaType.VIDEO) stringResource(R.string.empty_videos_desc) else stringResource(R.string.empty_audio_desc),
                        onOpenFile = onOpenFilePicker
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(folders, key = { it.name + it.path }) { folder ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedFolder = folder }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(folder.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${folder.itemCount} files • ${FormatUtils.formatFileSize(folder.totalSizeBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            selectedTab == LibraryTab.PLAYLISTS -> {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        FilledTonalButton(
                            onClick = { showCreatePlaylistDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("create_playlist_button")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.create_playlist))
                        }
                    }
                    items(playlists, key = { it.id }) { pl ->
                        val count = allPlaylistItems.count { it.playlistId == pl.id }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedPlaylist = pl }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.secondaryContainer),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.PlaylistPlay, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, style = MaterialTheme.typography.titleMedium)
                                    Text("$count tracks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { viewModel.deletePlaylist(pl.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete playlist", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                if (displayedItems.isEmpty()) {
                    EmptyLibraryCard(
                        title = if (mediaType == MediaType.VIDEO) stringResource(R.string.empty_videos_title) else stringResource(R.string.empty_audio_title),
                        desc = if (mediaType == MediaType.VIDEO) stringResource(R.string.empty_videos_desc) else stringResource(R.string.empty_audio_desc),
                        onOpenFile = onOpenFilePicker
                    )
                } else {
                    MediaListContent(
                        items = displayedItems,
                        favoriteUris = favoriteUris,
                        historyByUri = historyByUri,
                        onPlay = { item -> onPlayMedia(item, displayedItems, false) },
                        onMore = { actionTargetItem = it }
                    )
                }
            }
        }
    }

    // Item Action Sheet
    actionTargetItem?.let { item ->
        ModalBottomSheet(onDismissRequest = { actionTargetItem = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${item.displayName} • ${FormatUtils.formatFileSize(item.sizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))

                SheetActionRow(Icons.Default.PlayArrow, "Play") {
                    actionTargetItem = null
                    onPlayMedia(item, displayedItems, false)
                }
                if (item.mediaType == MediaType.VIDEO) {
                    SheetActionRow(Icons.Default.Headphones, stringResource(R.string.background_play)) {
                        actionTargetItem = null
                        onPlayMedia(item, displayedItems, true)
                    }
                }
                SheetActionRow(
                    if (item.uri in favoriteUris) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    if (item.uri in favoriteUris) "Remove from Favorites" else "Add to Favorites"
                ) {
                    viewModel.toggleFavorite(item)
                    actionTargetItem = null
                }
                SheetActionRow(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.add_to_playlist)) {
                    addToPlaylistItem = item
                    actionTargetItem = null
                }
                if (!item.isNetwork) {
                    SheetActionRow(Icons.Default.DriveFileRenameOutline, stringResource(R.string.rename)) {
                        renameTargetItem = item
                        actionTargetItem = null
                    }
                    SheetActionRow(Icons.Default.Share, stringResource(R.string.share)) {
                        actionTargetItem = null
                        onShareMedia(item)
                    }
                    SheetActionRow(Icons.Default.Lock, stringResource(R.string.move_to_vault)) {
                        viewModel.moveItemToVault(item)
                        actionTargetItem = null
                    }
                    SheetActionRow(Icons.Default.Delete, stringResource(R.string.delete), isDestructive = true) {
                        deleteTargetItem = item
                        actionTargetItem = null
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Rename Dialog
    renameTargetItem?.let { item ->
        var text by remember(item) { mutableStateOf(item.title) }
        AlertDialog(
            onDismissRequest = { renameTargetItem = null },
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
                Button(onClick = {
                    viewModel.renameMedia(item, text)
                    renameTargetItem = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { renameTargetItem = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    // Delete Confirmation Dialog
    deleteTargetItem?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteTargetItem = null },
            title = { Text(stringResource(R.string.delete)) },
            text = { Text("Permanently delete \"${item.displayName}\"?") },
            confirmButton = {
                Button(onClick = {
                    viewModel.deleteMedia(item)
                    deleteTargetItem = null
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargetItem = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    // Create Playlist Dialog
    if (showCreatePlaylistDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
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
                Button(onClick = {
                    viewModel.createPlaylist(name)
                    showCreatePlaylistDialog = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }

    // Add to Playlist Picker
    addToPlaylistItem?.let { item ->
        AlertDialog(
            onDismissRequest = { addToPlaylistItem = null },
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
                                    .clickable {
                                        viewModel.addItemToPlaylist(pl.id, item)
                                        addToPlaylistItem = null
                                    }
                            ) {
                                Text(pl.name, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    addToPlaylistItem = null
                    showCreatePlaylistDialog = true
                }) { Text(stringResource(R.string.create_playlist)) }
            },
            dismissButton = {
                TextButton(onClick = { addToPlaylistItem = null }) { Text(stringResource(R.string.close)) }
            }
        )
    }
}

@Composable
private fun MediaListContent(
    items: List<MediaItemModel>,
    favoriteUris: Set<String>,
    historyByUri: Map<String, com.example.data.local.PlaybackHistoryEntity>,
    onPlay: (MediaItemModel) -> Unit,
    onMore: (MediaItemModel) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(items, key = { it.id + it.uri }) { item ->
            val hist = historyByUri[item.uri]
            val progress = if (hist != null && hist.durationMs > 0) {
                (hist.lastPositionMs.toFloat() / hist.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
            MediaRowCard(
                item = item,
                isFavorite = item.uri in favoriteUris,
                progressFraction = progress,
                onClick = { onPlay(item) },
                onMoreClick = { onMore(item) }
            )
        }
    }
}

@Composable
fun MediaRowCard(
    item: MediaItemModel,
    isFavorite: Boolean,
    progressFraction: Float,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    moreIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Default.MoreVert
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Thumbnail / Artwork
            Box(
                modifier = Modifier
                    .size(width = if (item.mediaType == MediaType.VIDEO) 84.dp else 56.dp, height = 56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                if (item.mediaType == MediaType.AUDIO) {
                    Image(
                        painter = painterResource(R.drawable.img_default_audio_art_1797374224652),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (!item.albumArtUri.isNullOrBlank()) {
                        AsyncImage(
                            model = item.albumArtUri,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Default.VideoFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                if (item.durationMs > 0L) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.72f))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = FormatUtils.formatDuration(item.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = androidx.compose.ui.graphics.Color.White
                        )
                    }
                }

                if (progressFraction > 0.02f && item.mediaType == MediaType.VIDEO) {
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                val subtitle = buildList {
                    if (item.mediaType == MediaType.AUDIO && item.artist.isNotBlank()) add(item.artist)
                    if (item.resolution.isNotBlank()) add(item.resolution)
                    if (item.sizeBytes > 0) add(FormatUtils.formatFileSize(item.sizeBytes))
                    if (item.folderName.isNotBlank()) add(item.folderName)
                }.joinToString(" • ")
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isFavorite) {
                Icon(
                    Icons.Default.Favorite,
                    contentDescription = "Favorite",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }

            IconButton(onClick = onMoreClick) {
                Icon(moreIcon, contentDescription = "Options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun EmptyLibraryCard(
    title: String,
    desc: String,
    onOpenFile: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp)
                )
            }
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(
                desc,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            FilledTonalButton(onClick = onOpenFile) {
                Icon(Icons.Default.FileOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.open_file_saf))
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
