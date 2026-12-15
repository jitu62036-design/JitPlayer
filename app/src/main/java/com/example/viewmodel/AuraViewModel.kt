package com.example.viewmodel

import android.app.Application
import android.content.IntentSender
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.AuraPlayApplication
import com.example.data.local.FavoriteEntity
import com.example.data.local.NetworkBookmarkEntity
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistItemEntity
import com.example.data.local.SmbServerEntity
import com.example.data.model.AccentPreset
import com.example.data.model.AppLanguage
import com.example.data.model.CodecCapabilityInfo
import com.example.data.model.DecoderMode
import com.example.data.model.DlnaDevice
import com.example.data.model.DlnaMediaEntry
import com.example.data.model.LibraryTab
import com.example.data.model.MediaFolder
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.data.model.SmbFileEntry
import com.example.data.model.SortField
import com.example.data.model.ThemeMode
import com.example.data.network.DlnaClient
import com.example.data.network.SmbClientManager
import com.example.data.prefs.UserSettings
import com.example.player.CodecCapabilityInspector
import com.example.updater.ApkVerificationResult
import com.example.updater.GitHubReleaseInfo
import com.example.updater.UpdateNotificationManager
import com.example.updater.UpdateUiState
import com.example.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class NetworkUiState(
    val isScanningDlna: Boolean = false,
    val dlnaDevices: List<DlnaDevice> = emptyList(),
    val activeDlnaDevice: DlnaDevice? = null,
    val dlnaBreadcrumb: List<Pair<String, String>> = emptyList(), // objectId to title
    val dlnaEntries: List<DlnaMediaEntry> = emptyList(),
    val isBrowsingDlna: Boolean = false,
    val activeSmbServer: SmbServerEntity? = null,
    val smbCurrentPath: String = "",
    val smbEntries: List<SmbFileEntry> = emptyList(),
    val isBrowsingSmb: Boolean = false,
    val networkStatusMessage: String? = null
)

class AuraViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AuraPlayApplication
    private val dao = app.database.auraDao()
    private val prefs = app.preferences
    private val scanner = app.mediaScanner
    private val vaultRepo = app.vaultRepository
    private val updater = app.releaseUpdater
    val playbackController = app.playbackController

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    val settings: StateFlow<UserSettings> = prefs.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UserSettings()
    )

    private val _videos = MutableStateFlow<List<MediaItemModel>>(emptyList())
    val videos: StateFlow<List<MediaItemModel>> = _videos.asStateFlow()

    private val _audio = MutableStateFlow<List<MediaItemModel>>(emptyList())
    val audio: StateFlow<List<MediaItemModel>> = _audio.asStateFlow()

    private val _safMedia = MutableStateFlow<List<MediaItemModel>>(emptyList())

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortField = MutableStateFlow(SortField.DATE)
    val sortField: StateFlow<SortField> = _sortField.asStateFlow()

    private val _sortAscending = MutableStateFlow(false)
    val sortAscending: StateFlow<Boolean> = _sortAscending.asStateFlow()

    private val _videoTab = MutableStateFlow(LibraryTab.ALL)
    val videoTab: StateFlow<LibraryTab> = _videoTab.asStateFlow()

    private val _audioTab = MutableStateFlow(LibraryTab.ALL)
    val audioTab: StateFlow<LibraryTab> = _audioTab.asStateFlow()

    val recentHistory: StateFlow<List<PlaybackHistoryEntity>> = dao.observeRecentHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteUris: StateFlow<Set<String>> = dao.observeFavorites()
        .combine(MutableStateFlow(Unit)) { list, _ -> list.map { it.uri }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val playlists: StateFlow<List<PlaylistEntity>> = dao.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allPlaylistItems: StateFlow<List<PlaylistItemEntity>> = dao.observeAllPlaylistItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val vaultItems: StateFlow<List<MediaItemModel>> = vaultRepo.vaultItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val networkBookmarks: StateFlow<List<NetworkBookmarkEntity>> = dao.observeNetworkBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val smbServers: StateFlow<List<SmbServerEntity>> = dao.observeSmbServers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _vaultUnlocked = MutableStateFlow(false)
    val vaultUnlocked: StateFlow<Boolean> = _vaultUnlocked.asStateFlow()

    private val _vaultError = MutableStateFlow<String?>(null)
    val vaultError: StateFlow<String?> = _vaultError.asStateFlow()

    private val _networkState = MutableStateFlow(NetworkUiState())
    val networkState: StateFlow<NetworkUiState> = _networkState.asStateFlow()

    private val _codecCapabilities = MutableStateFlow<List<CodecCapabilityInfo>>(emptyList())
    val codecCapabilities: StateFlow<List<CodecCapabilityInfo>> = _codecCapabilities.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private val _pendingDeleteSender = MutableSharedFlow<IntentSender>(extraBufferCapacity = 2)
    val pendingDeleteSender: SharedFlow<IntentSender> = _pendingDeleteSender.asSharedFlow()

    val allVideosCombined: StateFlow<List<MediaItemModel>> = combine(_videos, _safMedia) { scanned, saf ->
        (scanned + saf.filter { it.mediaType == MediaType.VIDEO }).distinctBy { it.uri }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allAudioCombined: StateFlow<List<MediaItemModel>> = combine(_audio, _safMedia) { scanned, saf ->
        (scanned + saf.filter { it.mediaType == MediaType.AUDIO }).distinctBy { it.uri }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch(Dispatchers.Default) {
            _codecCapabilities.value = CodecCapabilityInspector.inspectDeviceCapabilities()
        }
        refreshLibrary()
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            _isScanning.value = true
            val v = scanner.scanVideos()
            val a = scanner.scanAudio()
            _videos.value = v
            _audio.value = a
            _isScanning.value = false
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSort(field: SortField, ascending: Boolean) {
        _sortField.value = field
        _sortAscending.value = ascending
    }

    fun setVideoTab(tab: LibraryTab) {
        _videoTab.value = tab
    }

    fun setAudioTab(tab: LibraryTab) {
        _audioTab.value = tab
    }

    fun filterAndSort(items: List<MediaItemModel>, query: String, sort: SortField, asc: Boolean): List<MediaItemModel> {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) items else {
            items.filter {
                it.title.lowercase().contains(q) ||
                    it.folderName.lowercase().contains(q) ||
                    it.artist.lowercase().contains(q) ||
                    it.album.lowercase().contains(q)
            }
        }
        val comparator = when (sort) {
            SortField.NAME -> compareBy<MediaItemModel> { it.title.lowercase() }
            SortField.DATE -> compareBy<MediaItemModel> { it.dateAddedSec }
            SortField.SIZE -> compareBy<MediaItemModel> { it.sizeBytes }
            SortField.DURATION -> compareBy<MediaItemModel> { it.durationMs }
        }
        return if (asc) filtered.sortedWith(comparator) else filtered.sortedWith(comparator.reversed())
    }

    fun groupByFolders(items: List<MediaItemModel>): List<MediaFolder> {
        return items.groupBy { it.folderName.ifBlank { "Storage" } }
            .map { (name, list) ->
                MediaFolder(
                    name = name,
                    path = list.firstOrNull()?.folderPath.orEmpty(),
                    itemCount = list.size,
                    totalSizeBytes = list.sumOf { it.sizeBytes },
                    items = list
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    fun importAndPlayUri(uri: Uri, fallbackType: MediaType = MediaType.VIDEO, onReady: (MediaItemModel) -> Unit) {
        viewModelScope.launch {
            val model = scanner.inspectSingleUri(uri, fallbackType)
            _safMedia.update { current -> (listOf(model) + current).distinctBy { it.uri } }
            onReady(model)
        }
    }

    fun addSafFolder(treeUri: Uri) {
        viewModelScope.launch {
            _isScanning.value = true
            val found = scanner.scanSafFolder(treeUri)
            _safMedia.update { current -> (found + current).distinctBy { it.uri } }
            _isScanning.value = false
            _snackbarMessages.tryEmit("Added ${found.size} media files from folder")
        }
    }

    fun toggleFavorite(item: MediaItemModel) {
        viewModelScope.launch(Dispatchers.IO) {
            if (favoriteUris.value.contains(item.uri)) {
                dao.removeFavorite(item.uri)
            } else {
                dao.addFavorite(FavoriteEntity(uri = item.uri, mediaType = item.mediaType.name))
            }
        }
    }

    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            dao.insertPlaylist(PlaylistEntity(name = name.trim()))
            _snackbarMessages.tryEmit("Playlist \"${name.trim()}\" created")
        }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deletePlaylist(id)
        }
    }

    fun addItemToPlaylist(playlistId: Long, item: MediaItemModel) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.insertPlaylistItem(
                PlaylistItemEntity(
                    playlistId = playlistId,
                    uri = item.uri,
                    title = item.title,
                    artist = item.artist,
                    durationMs = item.durationMs,
                    mediaType = item.mediaType.name,
                    albumArtUri = item.albumArtUri
                )
            )
            _snackbarMessages.tryEmit("Added to playlist")
        }
    }

    fun removePlaylistItem(itemId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deletePlaylistItem(itemId)
        }
    }

    fun renameMedia(item: MediaItemModel, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            if (item.isPrivate) {
                vaultRepo.renameVaultItem(item, newName.trim())
                _snackbarMessages.tryEmit("Renamed in Private Vault")
            } else {
                scanner.renameMedia(item, newName.trim())
                    .onSuccess {
                        _snackbarMessages.tryEmit("Renamed successfully")
                        refreshLibrary()
                    }
                    .onFailure {
                        _snackbarMessages.tryEmit(it.message ?: "Rename failed")
                    }
            }
        }
    }

    fun deleteMedia(item: MediaItemModel) {
        viewModelScope.launch {
            if (item.isPrivate) {
                vaultRepo.deleteVaultItem(item)
                _snackbarMessages.tryEmit("Removed from Private Vault")
            } else {
                scanner.buildDeleteRequestOrDelete(item)
                    .onSuccess { sender ->
                        if (sender != null) {
                            _pendingDeleteSender.tryEmit(sender)
                        } else {
                            dao.deleteHistory(item.uri)
                            _snackbarMessages.tryEmit("Deleted ${item.title}")
                            refreshLibrary()
                        }
                    }
                    .onFailure {
                        _snackbarMessages.tryEmit(it.message ?: "Unable to delete file")
                    }
            }
        }
    }

    fun createShareIntent(item: MediaItemModel) = scanner.createShareIntent(item)

    fun moveItemToVault(item: MediaItemModel) {
        viewModelScope.launch {
            vaultRepo.importFromUri(Uri.parse(item.uri))
                .onSuccess {
                    _snackbarMessages.tryEmit("Copied \"${item.title}\" securely to Private Vault")
                }
                .onFailure {
                    _snackbarMessages.tryEmit("Import failed: ${it.message}")
                }
        }
    }

    fun importUriToVault(uri: Uri) {
        viewModelScope.launch {
            vaultRepo.importFromUri(uri)
                .onSuccess {
                    _snackbarMessages.tryEmit("Imported securely into Private Vault")
                }
                .onFailure {
                    _snackbarMessages.tryEmit("Import failed: ${it.message}")
                }
        }
    }

    // Vault Authentication
    fun setupVaultPin(pin: String) {
        viewModelScope.launch {
            vaultRepo.setPasscode(pin)
            _vaultUnlocked.value = true
            _vaultError.value = null
            _snackbarMessages.tryEmit("Private Vault passcode created")
        }
    }

    fun unlockVault(pin: String) {
        viewModelScope.launch {
            val ok = vaultRepo.verifyPasscode(pin)
            if (ok) {
                _vaultUnlocked.value = true
                _vaultError.value = null
            } else {
                _vaultError.value = "wrong_pin"
            }
        }
    }

    fun lockVault() {
        _vaultUnlocked.value = false
        _vaultError.value = null
    }

    // Network Playback & Bookmarks
    fun playDirectStream(rawUrl: String, titleInput: String = "", onOpenPlayer: (MediaItemModel) -> Unit) {
        val url = rawUrl.trim()
        if (url.isBlank()) return
        val protocol = FormatUtils.detectProtocol(url)
        val title = titleInput.trim().ifBlank {
            Uri.parse(url).lastPathSegment?.substringBefore('?')?.ifBlank { "$protocol Stream" } ?: "$protocol Stream"
        }
        val lower = url.lowercase()
        val isAudioOnly = lower.endsWith(".mp3") || lower.endsWith(".aac") || lower.endsWith(".flac") ||
            lower.endsWith(".ogg") || lower.endsWith(".wav") || lower.endsWith(".m4a")
        val item = MediaItemModel(
            id = "net_${url.hashCode()}",
            uri = url,
            title = title,
            displayName = title,
            mediaType = if (isAudioOnly) MediaType.AUDIO else MediaType.VIDEO,
            folderName = protocol,
            isNetwork = true
        )
        viewModelScope.launch(Dispatchers.IO) {
            dao.insertNetworkBookmark(
                NetworkBookmarkEntity(title = title, url = url, protocol = protocol)
            )
        }
        onOpenPlayer(item)
    }

    fun deleteNetworkBookmark(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteNetworkBookmark(id)
        }
    }

    // SMB Shares
    fun saveSmbServer(
        name: String,
        host: String,
        port: Int,
        shareName: String,
        username: String,
        password: String,
        domain: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.upsertSmbServer(
                SmbServerEntity(
                    name = name.trim().ifBlank { "$host/$shareName" },
                    host = host.trim(),
                    port = port,
                    shareName = shareName.trim(),
                    username = username.trim(),
                    password = password,
                    domain = domain.trim()
                )
            )
            _snackbarMessages.tryEmit("Saved SMB share")
        }
    }

    fun deleteSmbServer(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteSmbServer(id)
        }
    }

    fun browseSmb(server: SmbServerEntity, relativePath: String = "") {
        viewModelScope.launch {
            _networkState.update {
                it.copy(
                    activeSmbServer = server,
                    smbCurrentPath = relativePath,
                    isBrowsingSmb = true,
                    networkStatusMessage = null
                )
            }
            SmbClientManager.listDirectory(server, relativePath)
                .onSuccess { entries ->
                    _networkState.update {
                        it.copy(smbEntries = entries, isBrowsingSmb = false)
                    }
                }
                .onFailure { err ->
                    _networkState.update {
                        it.copy(
                            isBrowsingSmb = false,
                            smbEntries = emptyList(),
                            networkStatusMessage = "SMB error: ${err.message ?: "Unable to connect to ${server.host}"}"
                        )
                    }
                }
        }
    }

    fun closeSmbBrowser() {
        _networkState.update {
            it.copy(activeSmbServer = null, smbCurrentPath = "", smbEntries = emptyList(), networkStatusMessage = null)
        }
    }

    fun buildSmbMediaItem(server: SmbServerEntity, entry: SmbFileEntry): MediaItemModel {
        val ext = entry.name.substringAfterLast('.', "").lowercase()
        val isAudio = ext in setOf("mp3", "aac", "flac", "wav", "ogg", "m4a", "opus", "wma")
        return MediaItemModel(
            id = "smb_${server.id}_${entry.path.hashCode()}",
            uri = SmbClientManager.buildSmbUri(server.id, entry.path),
            title = entry.name.substringBeforeLast('.'),
            displayName = entry.name,
            mediaType = if (isAudio) MediaType.AUDIO else MediaType.VIDEO,
            folderName = "SMB • ${server.name}",
            sizeBytes = entry.sizeBytes,
            isNetwork = true,
            smbConfigId = server.id
        )
    }

    // DLNA Discovery & Browsing
    fun scanDlnaDevices() {
        viewModelScope.launch {
            _networkState.update { it.copy(isScanningDlna = true, networkStatusMessage = null) }
            val devices = DlnaClient.discoverMediaServers(getApplication())
            _networkState.update {
                it.copy(
                    isScanningDlna = false,
                    dlnaDevices = devices,
                    networkStatusMessage = if (devices.isEmpty()) {
                        "No DLNA/UPnP MediaServers responded on this Wi-Fi network."
                    } else null
                )
            }
        }
    }

    fun browseDlna(device: DlnaDevice, objectId: String = "0", title: String = device.friendlyName) {
        viewModelScope.launch {
            _networkState.update { state ->
                val trail = if (objectId == "0") {
                    listOf("0" to device.friendlyName)
                } else {
                    val idx = state.dlnaBreadcrumb.indexOfFirst { it.first == objectId }
                    if (idx >= 0) state.dlnaBreadcrumb.take(idx + 1) else state.dlnaBreadcrumb + (objectId to title)
                }
                state.copy(
                    activeDlnaDevice = device,
                    dlnaBreadcrumb = trail,
                    isBrowsingDlna = true,
                    networkStatusMessage = null
                )
            }
            DlnaClient.browseContainer(device, objectId)
                .onSuccess { entries ->
                    _networkState.update { it.copy(dlnaEntries = entries, isBrowsingDlna = false) }
                }
                .onFailure { err ->
                    _networkState.update {
                        it.copy(
                            isBrowsingDlna = false,
                            dlnaEntries = emptyList(),
                            networkStatusMessage = "DLNA error: ${err.message}"
                        )
                    }
                }
        }
    }

    fun closeDlnaBrowser() {
        _networkState.update {
            it.copy(activeDlnaDevice = null, dlnaBreadcrumb = emptyList(), dlnaEntries = emptyList())
        }
    }

    // Settings & Audio FX persistence
    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefs.setThemeMode(mode) }
    fun setAccentPreset(preset: AccentPreset) = viewModelScope.launch { prefs.setAccentPreset(preset) }
    fun setUseDynamicColor(enabled: Boolean) = viewModelScope.launch { prefs.setUseDynamicColor(enabled) }
    fun setLanguage(lang: AppLanguage) = viewModelScope.launch { prefs.setLanguage(lang) }
    fun setDefaultDecoder(mode: DecoderMode) {
        viewModelScope.launch { prefs.setDefaultDecoder(mode) }
        playbackController.switchDecoderMode(mode)
    }
    fun setResumePlayback(enabled: Boolean) = viewModelScope.launch { prefs.setResumePlayback(enabled) }
    fun setBackgroundPlayback(enabled: Boolean) = viewModelScope.launch { prefs.setBackgroundPlayback(enabled) }

    fun persistAudioFx() {
        val fx = playbackController.audioEffects.state.value
        viewModelScope.launch {
            prefs.updateAudioFx(fx.enabled, fx.presetName, fx.bassBoostStrength, fx.virtualizerStrength)
        }
    }

    // Native GitHub Releases Automatic Updater
    fun setGithubRepo(rawRepo: String): Boolean {
        val clean = rawRepo.trim().removePrefix("https://github.com/").removeSuffix("/")
        if (clean.isNotEmpty() && !updater.isValidRepoFormat(clean)) {
            _snackbarMessages.tryEmit("Use owner/repo format (e.g. username/auraplay)")
            return false
        }
        viewModelScope.launch {
            prefs.setGithubRepo(clean)
            _snackbarMessages.tryEmit(
                if (clean.isEmpty()) "GitHub update repository cleared" else "Saved GitHub repo: $clean"
            )
        }
        return true
    }

    fun checkForUpdates(manual: Boolean, autoDownloadIfAvailable: Boolean = false) {
        viewModelScope.launch {
            val currentSettings = prefs.settingsFlow.first()
            val repo = currentSettings.githubRepo.trim()
            if (repo.isBlank()) {
                if (manual || autoDownloadIfAvailable) {
                    _updateState.value = UpdateUiState.Error(
                        message = "Configure your GitHub repository (owner/repo) in Settings -> App Updates to check for releases.",
                        showDialog = manual || autoDownloadIfAvailable
                    )
                }
                return@launch
            }

            _updateState.value = UpdateUiState.Checking
            val result = updater.fetchLatestRelease(repo)
            val now = System.currentTimeMillis()
            prefs.setLastUpdateCheckMs(now)

            result.onFailure { err ->
                if (manual || autoDownloadIfAvailable) {
                    _updateState.value = UpdateUiState.Error(
                        message = err.message ?: "Unable to reach GitHub Releases API.",
                        showDialog = true
                    )
                } else {
                    _updateState.value = UpdateUiState.Idle
                }
            }.onSuccess { release ->
                if (release == null || !updater.isReleaseNewer(release)) {
                    _updateState.value = UpdateUiState.UpToDate(now)
                    if (manual) {
                        _snackbarMessages.tryEmit("You are already on the latest version")
                    }
                    return@onSuccess
                }

                // Respect "Later" choice for silent startup checks
                if (!manual && !autoDownloadIfAvailable && release.tagName == currentSettings.dismissedUpdateTag) {
                    _updateState.value = UpdateUiState.Available(release, showDialog = false)
                    return@onSuccess
                }

                // Send notification if this is a brand-new release discovered on open
                if (!manual && release.tagName != currentSettings.lastNotifiedUpdateTag) {
                    UpdateNotificationManager.showUpdateAvailableNotification(getApplication(), release)
                    prefs.setLastNotifiedUpdateTag(release.tagName)
                }

                if (autoDownloadIfAvailable) {
                    startUpdateDownload(release)
                } else {
                    _updateState.value = UpdateUiState.Available(release, showDialog = true)
                }
            }
        }
    }

    fun startUpdateDownload(release: GitHubReleaseInfo) {
        UpdateNotificationManager.cancelNotification(getApplication())
        viewModelScope.launch {
            _updateState.value = UpdateUiState.Downloading(
                release = release,
                progress = 0f,
                downloadedBytes = 0L,
                totalBytes = release.apkSizeBytes
            )

            val downloadResult = updater.downloadApk(release) { downloaded, total ->
                val fraction = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                _updateState.value = UpdateUiState.Downloading(
                    release = release,
                    progress = fraction,
                    downloadedBytes = downloaded,
                    totalBytes = total
                )
            }

            downloadResult.onFailure { err ->
                _updateState.value = UpdateUiState.Error(
                    message = err.message ?: "Failed to download APK from GitHub Releases.",
                    release = release,
                    showDialog = true
                )
            }.onSuccess { apkFile ->
                _updateState.value = UpdateUiState.Verifying(release)
                val verification = withContext(Dispatchers.IO) {
                    updater.verifyApk(apkFile, release.apkSizeBytes)
                }
                when (verification) {
                    is ApkVerificationResult.Verified -> {
                        val needsPerm = !updater.canRequestPackageInstalls()
                        _updateState.value = UpdateUiState.ReadyToInstall(
                            release = release,
                            verifiedApk = verification,
                            needsInstallPermission = needsPerm
                        )
                    }
                    is ApkVerificationResult.Failed -> {
                        _updateState.value = UpdateUiState.Error(
                            message = verification.reason,
                            release = if (verification.isSignatureMismatch) null else release,
                            showDialog = true
                        )
                    }
                }
            }
        }
    }

    fun dismissUpdateLater(tagName: String) {
        UpdateNotificationManager.cancelNotification(getApplication())
        viewModelScope.launch {
            if (tagName.isNotBlank()) {
                prefs.setDismissedUpdateTag(tagName)
            }
        }
        val current = _updateState.value
        if (current is UpdateUiState.Available) {
            _updateState.value = current.copy(showDialog = false)
        } else {
            _updateState.value = UpdateUiState.Idle
        }
    }

    fun dismissUpdateDialog() {
        _updateState.value = UpdateUiState.Idle
    }

    fun refreshInstallPermissionState() {
        val current = _updateState.value
        if (current is UpdateUiState.ReadyToInstall) {
            _updateState.value = current.copy(
                needsInstallPermission = !updater.canRequestPackageInstalls()
            )
        }
    }

    fun buildInstallPermissionIntent() = updater.buildInstallPermissionIntent()
    fun buildInstallApkIntent(apkFile: java.io.File) = updater.buildInstallApkIntent(apkFile)
}
