package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.PlaylistEntity
import com.example.data.model.HomeTab
import com.example.data.model.MediaFolder
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.data.model.SortField
import com.example.ui.components.AddToPlaylistDialog
import com.example.ui.components.CompactFolderRow
import com.example.ui.components.CompactMediaRow
import com.example.ui.components.CompactPlaylistRow
import com.example.ui.components.CreatePlaylistDialog
import com.example.ui.components.DeleteMediaDialog
import com.example.ui.components.FolderFilterBar
import com.example.ui.components.HomePillTabBar
import com.example.ui.components.MediaActionBottomSheet
import com.example.ui.components.RenameMediaDialog
import com.example.ui.theme.JitPlayBlue
import com.example.util.MediaThumbnailRequest
import com.example.util.RefreshRateManager
import com.example.viewmodel.AuraViewModel
import com.example.viewmodel.FolderFilterUtils
import coil.Coil
import coil.request.ImageRequest
import coil.size.Precision
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

private sealed interface CollectionDrillIn {
    data class Folder(val folder: MediaFolder) : CollectionDrillIn
    data class Playlist(val playlist: PlaylistEntity) : CollectionDrillIn
    data object Favorites : CollectionDrillIn
    data object Recent : CollectionDrillIn
}

@Composable
fun LibraryScreen(
    viewModel: AuraViewModel,
    currentlyPlayingUri: String?,
    hasMediaPermission: Boolean,
    permissionDenied: Boolean,
    onRequestMediaPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlayMedia: (MediaItemModel, List<MediaItemModel>, Boolean) -> Unit,
    onShareMedia: (MediaItemModel) -> Unit
) {
    val allVideos by viewModel.allVideosCombined.collectAsStateWithLifecycle()
    val allSongs by viewModel.allAudioCombined.collectAsStateWithLifecycle()
    val videoFolders by viewModel.videoFolders.collectAsStateWithLifecycle()
    val audioFolders by viewModel.audioFolders.collectAsStateWithLifecycle()
    val selectedVideoFolder by viewModel.selectedVideoFolder.collectAsStateWithLifecycle()
    val selectedAudioFolder by viewModel.selectedAudioFolder.collectAsStateWithLifecycle()
    val selectedTab by viewModel.homeTab.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val sortField by viewModel.sortField.collectAsStateWithLifecycle()
    val sortAsc by viewModel.sortAscending.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
    val favoriteUris by viewModel.favoriteUris.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val allPlaylistItems by viewModel.allPlaylistItems.collectAsStateWithLifecycle()

    var searchExpanded by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var drillIn by remember { mutableStateOf<CollectionDrillIn?>(null) }
    var actionTargetItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var actionQueue by remember { mutableStateOf<List<MediaItemModel>>(emptyList()) }
    var renameTargetItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var deleteTargetItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var addToPlaylistItem by remember { mutableStateOf<MediaItemModel?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }

    val videosListState = rememberLazyListState()
    val songsListState = rememberLazyListState()
    val playlistsListState = rememberLazyListState()
    val foldersListState = rememberLazyListState()

    var lastScrolledVideoFolder by remember { mutableStateOf(selectedVideoFolder) }
    LaunchedEffect(selectedVideoFolder) {
        if (lastScrolledVideoFolder != selectedVideoFolder) {
            lastScrolledVideoFolder = selectedVideoFolder
            videosListState.scrollToItem(0)
        }
    }
    var lastScrolledAudioFolder by remember { mutableStateOf(selectedAudioFolder) }
    LaunchedEffect(selectedAudioFolder) {
        if (lastScrolledAudioFolder != selectedAudioFolder) {
            lastScrolledAudioFolder = selectedAudioFolder
            songsListState.scrollToItem(0)
        }
    }

    BackHandler(enabled = drillIn != null || searchExpanded) {
        when {
            drillIn != null -> drillIn = null
            searchExpanded -> {
                searchExpanded = false
                viewModel.setSearchQuery("")
            }
        }
    }

    val historyByUri = remember(recentHistory) { recentHistory.associateBy { it.uri } }
    val allMediaCombined = remember(allVideos, allSongs) { (allVideos + allSongs).distinctBy { it.uri } }
    val allMediaByUri = remember(allMediaCombined) { allMediaCombined.associateBy { it.uri } }

    val filteredVideos = remember(allVideos, searchQuery, sortField, sortAsc) {
        viewModel.filterAndSort(allVideos, searchQuery, sortField, sortAsc)
    }
    val filteredSongs = remember(allSongs, searchQuery, sortField, sortAsc) {
        viewModel.filterAndSort(allSongs, searchQuery, sortField, sortAsc)
    }
    val folderFilteredVideos = remember(filteredVideos, selectedVideoFolder) {
        FolderFilterUtils.filterByFolder(filteredVideos, selectedVideoFolder)
    }
    val folderFilteredSongs = remember(filteredSongs, selectedAudioFolder) {
        FolderFilterUtils.filterByFolder(filteredSongs, selectedAudioFolder)
    }
    val filteredFolders = remember(filteredVideos) {
        viewModel.groupVideoFolders(filteredVideos)
    }
    val favoriteItems = remember(allMediaCombined, favoriteUris, searchQuery, sortField, sortAsc) {
        viewModel.filterAndSort(allMediaCombined.filter { it.uri in favoriteUris }, searchQuery, sortField, sortAsc)
    }
    val recentItems = remember(recentHistory, allMediaByUri) {
        recentHistory.map { h ->
            allMediaByUri[h.uri] ?: MediaItemModel(
                id = "rec_${h.uri.hashCode()}",
                uri = h.uri,
                title = h.title,
                displayName = h.title,
                mediaType = runCatching { MediaType.valueOf(h.mediaType) }.getOrDefault(MediaType.VIDEO),
                durationMs = h.durationMs,
                artist = h.artist,
                album = h.album,
                albumArtUri = h.albumArtUri
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Compact Top Bar: JitPlay Logo + Name | Search, Sort, Settings
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = if (drillIn != null) 4.dp else 16.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val activeDrill = drillIn
            if (activeDrill != null) {
                IconButton(onClick = { drillIn = null }, modifier = Modifier.testTag("home_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = when (activeDrill) {
                        is CollectionDrillIn.Folder -> activeDrill.folder.name
                        is CollectionDrillIn.Playlist -> activeDrill.playlist.name
                        CollectionDrillIn.Favorites -> stringResource(R.string.tab_favorites)
                        CollectionDrillIn.Recent -> stringResource(R.string.tab_recent)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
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
                            .size(32.dp)
                            .clip(RoundedCornerShape(9.dp))
                    )
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1
                    )
                }
            }

            IconButton(
                onClick = {
                    if (searchExpanded) {
                        searchExpanded = false
                        viewModel.setSearchQuery("")
                    } else {
                        searchExpanded = true
                    }
                },
                modifier = Modifier.testTag("top_search_button")
            ) {
                Icon(
                    imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                    contentDescription = "Search"
                )
            }

            Box {
                IconButton(
                    onClick = { showSortMenu = true },
                    modifier = Modifier.testTag("sort_media_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort")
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
                                Text(
                                    text = "$label$arrow",
                                    color = if (sortField == field) JitPlayBlue else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (sortField == field) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                val nextAsc = if (sortField == field) !sortAsc else (field == SortField.NAME)
                                viewModel.setSort(field, nextAsc)
                                showSortMenu = false
                            }
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.rescan_library)) },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                        onClick = {
                            viewModel.refreshLibrary()
                            showSortMenu = false
                        }
                    )
                }
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.testTag("top_settings_button")
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.nav_settings))
            }
        }

        // Expandable Inline Search Bar
        AnimatedVisibility(
            visible = searchExpanded,
            enter = expandVertically(tween(180)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(160)) + fadeOut(tween(160))
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { viewModel.setSearchQuery(it) },
                placeholder = { Text(stringResource(R.string.search_media), maxLines = 1) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = JitPlayBlue,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .testTag("library_search_input")
            )
        }

        // 4 Horizontal Rounded Pill Navigation Tabs (Videos, Songs, Playlists, Folders)
        if (drillIn == null) {
            HomePillTabBar(
                selectedTab = selectedTab,
                onSelectTab = { tab -> viewModel.setHomeTab(tab) }
            )

            // Horizontal Scrollable Text-Only Folder Filter Bar (Videos & Songs tabs only)
            val activeFolderOptions = when (selectedTab) {
                HomeTab.VIDEOS -> videoFolders
                HomeTab.SONGS -> audioFolders
                HomeTab.PLAYLISTS, HomeTab.FOLDERS -> emptyList()
            }
            val activeSelectedFolder = when (selectedTab) {
                HomeTab.VIDEOS -> selectedVideoFolder
                HomeTab.SONGS -> selectedAudioFolder
                HomeTab.PLAYLISTS, HomeTab.FOLDERS -> null
            }
            AnimatedVisibility(
                visible = (selectedTab == HomeTab.VIDEOS || selectedTab == HomeTab.SONGS) &&
                    activeFolderOptions.isNotEmpty(),
                enter = expandVertically(tween(180)) + fadeIn(tween(160)),
                exit = shrinkVertically(tween(150)) + fadeOut(tween(120))
            ) {
                FolderFilterBar(
                    folders = activeFolderOptions,
                    selectedFolder = activeSelectedFolder,
                    onSelectFolder = { folder ->
                        when (selectedTab) {
                            HomeTab.VIDEOS -> viewModel.selectVideoFolder(folder)
                            HomeTab.SONGS -> viewModel.selectAudioFolder(folder)
                            else -> Unit
                        }
                    }
                )
            }
        }

        if (isScanning) {
            LinearProgressIndicator(
                color = JitPlayBlue,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }

        // Compact Permission Banner when storage access not yet granted
        if (!hasMediaPermission) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.permission_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.permission_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onRequestMediaPermission,
                            colors = ButtonDefaults.buttonColors(containerColor = JitPlayBlue, contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("grant_media_permission_button")
                        ) {
                            Text(stringResource(R.string.grant_access), style = MaterialTheme.typography.labelLarge)
                        }
                        if (permissionDenied) {
                            OutlinedButton(
                                onClick = onOpenAppSettings,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("open_app_settings_button")
                            ) {
                                Text(stringResource(R.string.open_app_settings), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // Main Content Area
        val activeDrill = drillIn
        if (activeDrill != null) {
            when (activeDrill) {
                is CollectionDrillIn.Folder -> {
                    val liveFolder = filteredFolders.firstOrNull {
                        it.name == activeDrill.folder.name && it.path == activeDrill.folder.path
                    } ?: filteredFolders.firstOrNull {
                        it.name.equals(activeDrill.folder.name, ignoreCase = true)
                    }
                    LaunchedEffect(liveFolder, searchQuery) {
                        if (liveFolder == null && searchQuery.isBlank()) {
                            drillIn = null
                        }
                    }
                    val folderVideos = remember(liveFolder) {
                        liveFolder?.items?.filter { it.mediaType == MediaType.VIDEO }.orEmpty()
                    }
                    if (folderVideos.isEmpty()) {
                        EmptyTabState(
                            icon = Icons.Rounded.VideoLibrary,
                            title = stringResource(R.string.empty_videos_title),
                            desc = stringResource(R.string.empty_videos_granted_desc)
                        )
                    } else {
                        CompactMediaList(
                            items = folderVideos,
                            currentlyPlayingUri = currentlyPlayingUri,
                            favoriteUris = favoriteUris,
                            historyByUri = historyByUri,
                            onPlay = { item -> onPlayMedia(item, folderVideos, false) },
                            onMore = { item ->
                                actionTargetItem = item
                                actionQueue = folderVideos
                            }
                        )
                    }
                }

                is CollectionDrillIn.Playlist -> {
                    val pItems = allPlaylistItems.filter { it.playlistId == activeDrill.playlist.id }
                    val models = pItems.map { pi ->
                        allMediaByUri[pi.uri] ?: MediaItemModel(
                            id = "pl_${pi.id}",
                            uri = pi.uri,
                            title = pi.title,
                            displayName = pi.title,
                            mediaType = runCatching { MediaType.valueOf(pi.mediaType) }.getOrDefault(MediaType.AUDIO),
                            folderName = activeDrill.playlist.name,
                            durationMs = pi.durationMs,
                            artist = pi.artist,
                            albumArtUri = pi.albumArtUri
                        )
                    }
                    if (models.isEmpty()) {
                        EmptyTabState(
                            icon = Icons.Rounded.MusicNote,
                            title = "Empty Playlist",
                            desc = "Open the options menu on any video or song and tap \"Add to Playlist\"."
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(pItems, key = { it.id }) { pi ->
                                val model = models.first { it.uri == pi.uri }
                                CompactMediaRow(
                                    item = model,
                                    isFavorite = model.uri in favoriteUris,
                                    isCurrentlyPlaying = model.uri == currentlyPlayingUri,
                                    progressFraction = 0f,
                                    onClick = { onPlayMedia(model, models, false) },
                                    onMoreClick = { viewModel.removePlaylistItem(pi.id) },
                                    moreIcon = Icons.Rounded.DeleteOutline,
                                    moreContentDescription = "Remove from playlist"
                                )
                            }
                        }
                    }
                }

                CollectionDrillIn.Favorites -> {
                    if (favoriteItems.isEmpty()) {
                        EmptyTabState(
                            icon = Icons.Rounded.Favorite,
                            title = "No Favorites Yet",
                            desc = "Mark any video or song as a favorite from its menu or the player screen."
                        )
                    } else {
                        CompactMediaList(
                            items = favoriteItems,
                            currentlyPlayingUri = currentlyPlayingUri,
                            favoriteUris = favoriteUris,
                            historyByUri = historyByUri,
                            onPlay = { item -> onPlayMedia(item, favoriteItems, false) },
                            onMore = { item ->
                                actionTargetItem = item
                                actionQueue = favoriteItems
                            }
                        )
                    }
                }

                CollectionDrillIn.Recent -> {
                    if (recentItems.isEmpty()) {
                        EmptyTabState(
                            icon = Icons.Rounded.History,
                            title = "No Recently Played Media",
                            desc = "Videos and songs you play will appear here for quick resume."
                        )
                    } else {
                        CompactMediaList(
                            items = recentItems,
                            currentlyPlayingUri = currentlyPlayingUri,
                            favoriteUris = favoriteUris,
                            historyByUri = historyByUri,
                            onPlay = { item -> onPlayMedia(item, recentItems, false) },
                            onMore = { item ->
                                actionTargetItem = item
                                actionQueue = recentItems
                            }
                        )
                    }
                }
            }
        } else {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "home_tab_content",
                modifier = Modifier.weight(1f)
            ) { tab ->
                when (tab) {
                    HomeTab.VIDEOS -> {
                        if (folderFilteredVideos.isEmpty()) {
                            EmptyTabState(
                                icon = Icons.Rounded.VideoLibrary,
                                title = stringResource(R.string.empty_videos_title),
                                desc = if (hasMediaPermission) {
                                    stringResource(R.string.empty_videos_granted_desc)
                                } else {
                                    stringResource(R.string.empty_videos_desc)
                                },
                                actionLabel = if (!hasMediaPermission) {
                                    stringResource(R.string.grant_access)
                                } else {
                                    stringResource(R.string.rescan_library)
                                },
                                onAction = if (!hasMediaPermission) {
                                    onRequestMediaPermission
                                } else {
                                    { viewModel.refreshLibrary() }
                                },
                                secondaryActionLabel = if (!hasMediaPermission && permissionDenied) {
                                    stringResource(R.string.open_app_settings)
                                } else null,
                                onSecondaryAction = if (!hasMediaPermission && permissionDenied) onOpenAppSettings else null
                            )
                        } else {
                            CompactMediaList(
                                items = folderFilteredVideos,
                                listState = videosListState,
                                currentlyPlayingUri = currentlyPlayingUri,
                                favoriteUris = favoriteUris,
                                historyByUri = historyByUri,
                                onPlay = { item -> onPlayMedia(item, folderFilteredVideos, false) },
                                onMore = { item ->
                                    actionTargetItem = item
                                    actionQueue = folderFilteredVideos
                                }
                            )
                        }
                    }

                    HomeTab.SONGS -> {
                        if (folderFilteredSongs.isEmpty()) {
                            EmptyTabState(
                                icon = Icons.Rounded.MusicNote,
                                title = stringResource(R.string.empty_audio_title),
                                desc = if (hasMediaPermission) {
                                    stringResource(R.string.empty_audio_granted_desc)
                                } else {
                                    stringResource(R.string.empty_audio_desc)
                                },
                                actionLabel = if (!hasMediaPermission) {
                                    stringResource(R.string.grant_access)
                                } else {
                                    stringResource(R.string.rescan_library)
                                },
                                onAction = if (!hasMediaPermission) {
                                    onRequestMediaPermission
                                } else {
                                    { viewModel.refreshLibrary() }
                                },
                                secondaryActionLabel = if (!hasMediaPermission && permissionDenied) {
                                    stringResource(R.string.open_app_settings)
                                } else null,
                                onSecondaryAction = if (!hasMediaPermission && permissionDenied) onOpenAppSettings else null
                            )
                        } else {
                            CompactMediaList(
                                items = folderFilteredSongs,
                                listState = songsListState,
                                currentlyPlayingUri = currentlyPlayingUri,
                                favoriteUris = favoriteUris,
                                historyByUri = historyByUri,
                                onPlay = { item -> onPlayMedia(item, folderFilteredSongs, false) },
                                onMore = { item ->
                                    actionTargetItem = item
                                    actionQueue = folderFilteredSongs
                                }
                            )
                        }
                    }

                    HomeTab.PLAYLISTS -> {
                        LazyColumn(
                            state = playlistsListState,
                            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item(key = "create_playlist_action") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { showCreatePlaylistDialog = true }
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                        .testTag("create_playlist_button"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(JitPlayBlue),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = stringResource(R.string.create_playlist),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            }

                            item(key = "smart_favorites") {
                                CompactPlaylistRow(
                                    title = stringResource(R.string.tab_favorites),
                                    subtitle = "${favoriteItems.size} items",
                                    leadingIcon = Icons.Rounded.Favorite,
                                    iconTint = Color(0xFFEF4444),
                                    onClick = { drillIn = CollectionDrillIn.Favorites },
                                    modifier = Modifier.testTag("playlist_favorites_row")
                                )
                            }

                            item(key = "smart_recent") {
                                CompactPlaylistRow(
                                    title = stringResource(R.string.tab_recent),
                                    subtitle = "${recentItems.size} items",
                                    leadingIcon = Icons.Rounded.History,
                                    iconTint = Color(0xFF10B981),
                                    onClick = { drillIn = CollectionDrillIn.Recent },
                                    modifier = Modifier.testTag("playlist_recent_row")
                                )
                            }

                            items(playlists, key = { "pl_${it.id}" }) { pl ->
                                val itemsInPl = allPlaylistItems.filter { it.playlistId == pl.id }
                                val cover = itemsInPl.firstOrNull()?.let { first ->
                                    allMediaByUri[first.uri] ?: MediaItemModel(
                                        id = "cov_${first.id}",
                                        uri = first.uri,
                                        title = first.title,
                                        displayName = first.title,
                                        mediaType = runCatching { MediaType.valueOf(first.mediaType) }.getOrDefault(MediaType.AUDIO),
                                        albumArtUri = first.albumArtUri
                                    )
                                }
                                CompactPlaylistRow(
                                    title = pl.name,
                                    subtitle = "${itemsInPl.size} ${if (itemsInPl.size == 1) "track" else "tracks"}",
                                    coverItem = cover,
                                    onClick = { drillIn = CollectionDrillIn.Playlist(pl) },
                                    onDeleteClick = { viewModel.deletePlaylist(pl.id) }
                                )
                            }
                        }
                    }

                    HomeTab.FOLDERS -> {
                        if (filteredFolders.isEmpty()) {
                            EmptyTabState(
                                icon = Icons.Rounded.FolderOpen,
                                iconDrawableRes = R.drawable.img_folder_sky_blue_3d,
                                title = stringResource(R.string.empty_folders_title),
                                desc = if (hasMediaPermission) {
                                    stringResource(R.string.empty_folders_granted_desc)
                                } else {
                                    stringResource(R.string.empty_folders_desc)
                                },
                                actionLabel = if (!hasMediaPermission) {
                                    stringResource(R.string.grant_access)
                                } else {
                                    stringResource(R.string.rescan_library)
                                },
                                onAction = if (!hasMediaPermission) {
                                    onRequestMediaPermission
                                } else {
                                    { viewModel.refreshLibrary() }
                                },
                                secondaryActionLabel = if (!hasMediaPermission && permissionDenied) {
                                    stringResource(R.string.open_app_settings)
                                } else null,
                                onSecondaryAction = if (!hasMediaPermission && permissionDenied) onOpenAppSettings else null
                            )
                        } else {
                            LazyColumn(
                                state = foldersListState,
                                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(
                                    items = filteredFolders,
                                    key = { "${it.name}|${it.path}" },
                                    contentType = { "folder_row" }
                                ) { folder ->
                                    CompactFolderRow(
                                        folder = folder,
                                        onClick = { drillIn = CollectionDrillIn.Folder(folder) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Item Action Bottom Sheet
    actionTargetItem?.let { item ->
        MediaActionBottomSheet(
            item = item,
            isFavorite = item.uri in favoriteUris,
            onDismiss = { actionTargetItem = null },
            onPlay = { onPlayMedia(item, actionQueue.ifEmpty { listOf(item) }, false) },
            onPlayBackgroundAudio = { onPlayMedia(item, actionQueue.ifEmpty { listOf(item) }, true) },
            onToggleFavorite = { viewModel.toggleFavorite(item) },
            onAddToPlaylist = { addToPlaylistItem = item },
            onRename = { renameTargetItem = item },
            onShare = { onShareMedia(item) },
            onMoveToVault = { viewModel.moveItemToVault(item) },
            onDelete = { deleteTargetItem = item }
        )
    }

    renameTargetItem?.let { item ->
        RenameMediaDialog(
            item = item,
            onConfirm = { newName ->
                viewModel.renameMedia(item, newName)
                renameTargetItem = null
            },
            onDismiss = { renameTargetItem = null }
        )
    }

    deleteTargetItem?.let { item ->
        DeleteMediaDialog(
            item = item,
            onConfirm = {
                viewModel.deleteMedia(item)
                deleteTargetItem = null
            },
            onDismiss = { deleteTargetItem = null }
        )
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onConfirm = { name ->
                viewModel.createPlaylist(name)
                showCreatePlaylistDialog = false
            },
            onDismiss = { showCreatePlaylistDialog = false }
        )
    }

    addToPlaylistItem?.let { item ->
        AddToPlaylistDialog(
            playlists = playlists,
            onSelectPlaylist = { pl ->
                viewModel.addItemToPlaylist(pl.id, item)
                addToPlaylistItem = null
            },
            onCreateNew = {
                addToPlaylistItem = null
                showCreatePlaylistDialog = true
            },
            onDismiss = { addToPlaylistItem = null }
        )
    }
}

@Composable
private fun CompactMediaList(
    items: List<MediaItemModel>,
    currentlyPlayingUri: String?,
    favoriteUris: Set<String>,
    historyByUri: Map<String, PlaybackHistoryEntity>,
    onPlay: (MediaItemModel) -> Unit,
    onMore: (MediaItemModel) -> Unit,
    listState: LazyListState = rememberLazyListState()
) {
    val context = LocalContext.current
    val isPowerConstrained by RefreshRateManager.isPowerConstrained.collectAsStateWithLifecycle()

    // Prefetch only the next few upcoming items when idle so currently visible thumbnails get 100% priority
    LaunchedEffect(listState, items, isPowerConstrained) {
        if (items.isEmpty() || isPowerConstrained) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            listState.isScrollInProgress to lastVisible
        }
            .distinctUntilChanged()
            .collect { (scrolling, lastVisible) ->
                if (scrolling || lastVisible < 0) return@collect
                delay(120L)
                val endIdx = (lastVisible + 4).coerceAtMost(items.lastIndex)
                val loader = Coil.imageLoader(context)
                for (idx in (lastVisible + 1)..endIdx) {
                    val item = items[idx]
                    val isVideo = item.mediaType == MediaType.VIDEO
                    val req = ImageRequest.Builder(context)
                        .data(
                            MediaThumbnailRequest(
                                uri = item.uri,
                                mediaType = item.mediaType,
                                albumArtUri = item.albumArtUri,
                                widthPx = if (isVideo) 640 else 280,
                                heightPx = if (isVideo) 360 else 280
                            )
                        )
                        .precision(Precision.INEXACT)
                        .build()
                    loader.enqueue(req)
                }
            }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(
            items = items,
            key = { it.id + it.uri },
            contentType = { it.mediaType.name }
        ) { item ->
            val hist = historyByUri[item.uri]
            val progress = if (hist != null && hist.durationMs > 0L) {
                (hist.lastPositionMs.toFloat() / hist.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f

            CompactMediaRow(
                item = item,
                isFavorite = item.uri in favoriteUris,
                isCurrentlyPlaying = item.uri == currentlyPlayingUri,
                progressFraction = progress,
                onClick = { onPlay(item) },
                onMoreClick = { onMore(item) }
            )
        }
    }
}

@Composable
private fun EmptyTabState(
    icon: ImageVector,
    title: String,
    desc: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    iconDrawableRes: Int? = null
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (iconDrawableRes != null) {
                Image(
                    painter = painterResource(id = iconDrawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(64.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(JitPlayBlue.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = JitPlayBlue,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onAction,
                        colors = ButtonDefaults.buttonColors(containerColor = JitPlayBlue, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(actionLabel)
                    }
                    if (secondaryActionLabel != null && onSecondaryAction != null) {
                        OutlinedButton(
                            onClick = onSecondaryAction,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(secondaryActionLabel)
                        }
                    }
                }
            }
        }
    }
}
