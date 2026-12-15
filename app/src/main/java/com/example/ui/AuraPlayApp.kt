package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.AppLanguage
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.ui.components.UpdateDialog
import com.example.ui.screens.AudioPlayerScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NetworkScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.AuraPlayTheme
import com.example.viewmodel.AuraViewModel
import java.util.Locale

const val ROUTE_VIDEOS = "videos"
const val ROUTE_AUDIO = "audio"
const val ROUTE_NETWORK = "network"
const val ROUTE_VAULT = "vault"
const val ROUTE_SETTINGS = "settings"

private data class NavDestinationItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private enum class ActiveFullScreenPlayer {
    NONE,
    VIDEO,
    AUDIO
}

@Composable
fun AuraPlayApp(
    viewModel: AuraViewModel,
    isInPipMode: Boolean,
    incomingExternalUri: Uri?,
    onExternalUriConsumed: () -> Unit,
    triggerUpdateNowFromNotification: Boolean = false,
    onUpdateTriggerConsumed: () -> Unit = {}
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val baseContext = LocalContext.current

    val localizedContext = remember(baseContext, settings.language) {
        if (settings.language == AppLanguage.SYSTEM) {
            baseContext
        } else {
            val locale = Locale(settings.language.tag)
            val config = Configuration(baseContext.resources.configuration).apply {
                setLocale(locale)
            }
            baseContext.createConfigurationContext(config)
        }
    }

    CompositionLocalProvider(LocalContext provides localizedContext) {
        AuraPlayTheme(
            themeMode = settings.themeMode,
            accentPreset = settings.accentPreset,
            useDynamicColor = settings.useDynamicColor
        ) {
            AuraPlayRootContent(
                viewModel = viewModel,
                activityContext = baseContext,
                isInPipMode = isInPipMode,
                incomingExternalUri = incomingExternalUri,
                onExternalUriConsumed = onExternalUriConsumed,
                triggerUpdateNowFromNotification = triggerUpdateNowFromNotification,
                onUpdateTriggerConsumed = onUpdateTriggerConsumed
            )
        }
    }
}

@Composable
private fun AuraPlayRootContent(
    viewModel: AuraViewModel,
    activityContext: Context,
    isInPipMode: Boolean,
    incomingExternalUri: Uri?,
    onExternalUriConsumed: () -> Unit,
    triggerUpdateNowFromNotification: Boolean,
    onUpdateTriggerConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val playbackState by viewModel.playbackController.uiState.collectAsStateWithLifecycle()
    val favoriteUris by viewModel.favoriteUris.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    var activePlayer by remember { mutableStateOf(ActiveFullScreenPlayer.NONE) }
    var hasMediaPermission by remember { mutableStateOf(checkMediaPermissions(activityContext)) }

    val requiredPermissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_VIDEO)
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }.toTypedArray()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasMediaPermission = checkMediaPermissions(activityContext)
        if (hasMediaPermission) {
            viewModel.refreshLibrary()
        }
    }

    val openFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                activityContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.importAndPlayUri(uri) { model ->
                viewModel.playbackController.playMedia(model, listOf(model))
                activePlayer = if (model.mediaType == MediaType.VIDEO) {
                    ActiveFullScreenPlayer.VIDEO
                } else {
                    ActiveFullScreenPlayer.AUDIO
                }
            }
        }
    }

    val openFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                activityContext.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.addSafFolder(uri)
        }
    }

    val importVaultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importUriToVault(uri)
        }
    }

    val deleteSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) {
        viewModel.refreshLibrary()
    }

    val installPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshInstallPermissionState()
    }

    LaunchedEffect(Unit) {
        viewModel.checkForUpdates(manual = false)
    }

    LaunchedEffect(triggerUpdateNowFromNotification) {
        if (triggerUpdateNowFromNotification) {
            viewModel.checkForUpdates(manual = true, autoDownloadIfAvailable = true)
            onUpdateTriggerConsumed()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.pendingDeleteSender.collect { sender ->
            deleteSenderLauncher.launch(IntentSenderRequest.Builder(sender).build())
        }
    }

    LaunchedEffect(incomingExternalUri) {
        if (incomingExternalUri != null) {
            viewModel.importAndPlayUri(incomingExternalUri) { model ->
                viewModel.playbackController.playMedia(model, listOf(model))
                activePlayer = if (model.mediaType == MediaType.VIDEO) {
                    ActiveFullScreenPlayer.VIDEO
                } else {
                    ActiveFullScreenPlayer.AUDIO
                }
            }
            onExternalUriConsumed()
        }
    }

    val destinations = listOf(
        NavDestinationItem(ROUTE_VIDEOS, R.string.nav_videos, Icons.Filled.VideoLibrary, Icons.Outlined.VideoLibrary),
        NavDestinationItem(ROUTE_AUDIO, R.string.nav_audio, Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
        NavDestinationItem(ROUTE_NETWORK, R.string.nav_network, Icons.Filled.CloudQueue, Icons.Outlined.CloudQueue),
        NavDestinationItem(ROUTE_VAULT, R.string.nav_vault, Icons.Filled.Lock, Icons.Outlined.Lock),
        NavDestinationItem(ROUTE_SETTINGS, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
    )

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_VIDEOS

    fun launchPlayback(item: MediaItemModel, queue: List<MediaItemModel>, asBackgroundAudio: Boolean = false) {
        viewModel.playbackController.playMedia(item, queue, startAsBackgroundAudio = asBackgroundAudio)
        activePlayer = when {
            asBackgroundAudio -> ActiveFullScreenPlayer.AUDIO
            item.mediaType == MediaType.VIDEO -> ActiveFullScreenPlayer.VIDEO
            else -> ActiveFullScreenPlayer.AUDIO
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                contentWindowInsets = WindowInsets.navigationBars,
                bottomBar = {
                    if (!useRail) {
                        Column {
                            if (playbackState.currentItem != null && activePlayer == ActiveFullScreenPlayer.NONE) {
                                MiniPlayerBar(
                                    playbackState = playbackState,
                                    onExpand = {
                                        activePlayer = if (playbackState.currentItem?.mediaType == MediaType.VIDEO && !playbackState.isBackgroundAudioMode) {
                                            ActiveFullScreenPlayer.VIDEO
                                        } else {
                                            ActiveFullScreenPlayer.AUDIO
                                        }
                                    },
                                    onTogglePlay = { viewModel.playbackController.togglePlayPause() },
                                    onNext = { viewModel.playbackController.skipNext() },
                                    onClose = { viewModel.playbackController.stopAndClear() }
                                )
                            }
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                destinations.forEach { dest ->
                                    val selected = currentRoute == dest.route
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = {
                                            navController.navigate(dest.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                                contentDescription = stringResource(dest.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(dest.labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        modifier = Modifier.testTag("nav_${dest.route}")
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxHeight().statusBarsPadding()
                        ) {
                            Spacer(Modifier.height(12.dp))
                            destinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(dest.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .statusBarsPadding()
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = ROUTE_VIDEOS,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            composable(ROUTE_VIDEOS) {
                                LibraryScreen(
                                    mediaType = MediaType.VIDEO,
                                    viewModel = viewModel,
                                    hasMediaPermission = hasMediaPermission,
                                    onRequestMediaPermission = { permissionLauncher.launch(requiredPermissions) },
                                    onOpenFilePicker = { openFileLauncher.launch(arrayOf("video/*", "audio/*")) },
                                    onOpenFolderPicker = { openFolderLauncher.launch(null) },
                                    onPlayMedia = { item, queue, asBg -> launchPlayback(item, queue, asBg) },
                                    onShareMedia = { item ->
                                        runCatching {
                                            activityContext.startActivity(
                                                Intent.createChooser(viewModel.createShareIntent(item), item.title)
                                            )
                                        }
                                    }
                                )
                            }
                            composable(ROUTE_AUDIO) {
                                LibraryScreen(
                                    mediaType = MediaType.AUDIO,
                                    viewModel = viewModel,
                                    hasMediaPermission = hasMediaPermission,
                                    onRequestMediaPermission = { permissionLauncher.launch(requiredPermissions) },
                                    onOpenFilePicker = { openFileLauncher.launch(arrayOf("audio/*", "video/*")) },
                                    onOpenFolderPicker = { openFolderLauncher.launch(null) },
                                    onPlayMedia = { item, queue, asBg -> launchPlayback(item, queue, asBg) },
                                    onShareMedia = { item ->
                                        runCatching {
                                            activityContext.startActivity(
                                                Intent.createChooser(viewModel.createShareIntent(item), item.title)
                                            )
                                        }
                                    }
                                )
                            }
                            composable(ROUTE_NETWORK) {
                                NetworkScreen(
                                    viewModel = viewModel,
                                    onOpenPlayer = { item -> launchPlayback(item, listOf(item), false) }
                                )
                            }
                            composable(ROUTE_VAULT) {
                                VaultScreen(
                                    viewModel = viewModel,
                                    onImportMediaToVault = { importVaultLauncher.launch(arrayOf("video/*", "audio/*")) },
                                    onPlayVaultMedia = { item, queue -> launchPlayback(item, queue, false) }
                                )
                            }
                            composable(ROUTE_SETTINGS) {
                                SettingsScreen(viewModel = viewModel)
                            }
                        }

                        if (useRail && playbackState.currentItem != null && activePlayer == ActiveFullScreenPlayer.NONE) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(16.dp)
                            ) {
                                MiniPlayerBar(
                                    playbackState = playbackState,
                                    onExpand = {
                                        activePlayer = if (playbackState.currentItem?.mediaType == MediaType.VIDEO && !playbackState.isBackgroundAudioMode) {
                                            ActiveFullScreenPlayer.VIDEO
                                        } else {
                                            ActiveFullScreenPlayer.AUDIO
                                        }
                                    },
                                    onTogglePlay = { viewModel.playbackController.togglePlayPause() },
                                    onNext = { viewModel.playbackController.skipNext() },
                                    onClose = { viewModel.playbackController.stopAndClear() }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Full-Screen Video Player Overlay
        AnimatedVisibility(
            visible = activePlayer == ActiveFullScreenPlayer.VIDEO,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            VideoPlayerScreen(
                controller = viewModel.playbackController,
                isInPipMode = isInPipMode,
                onBack = { activePlayer = ActiveFullScreenPlayer.NONE },
                onSwitchToBackgroundAudio = { activePlayer = ActiveFullScreenPlayer.AUDIO }
            )
        }

        // Full-Screen Audio Player Overlay
        AnimatedVisibility(
            visible = activePlayer == ActiveFullScreenPlayer.AUDIO && !isInPipMode,
            enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
        ) {
            val currentItem = playbackState.currentItem
            AudioPlayerScreen(
                controller = viewModel.playbackController,
                isFavorite = currentItem?.uri in favoriteUris,
                onToggleFavorite = { currentItem?.let { viewModel.toggleFavorite(it) } },
                onPersistAudioFx = { viewModel.persistAudioFx() },
                onSwitchToVideo = {
                    viewModel.playbackController.setBackgroundAudioMode(false)
                    activePlayer = ActiveFullScreenPlayer.VIDEO
                },
                onCollapse = { activePlayer = ActiveFullScreenPlayer.NONE }
            )
        }

        // Native GitHub Releases Update Dialog
        UpdateDialog(
            state = updateState,
            onUpdateNow = { release -> viewModel.startUpdateDownload(release) },
            onLater = { tag -> viewModel.dismissUpdateLater(tag) },
            onOpenInstallPermission = {
                runCatching {
                    installPermissionLauncher.launch(viewModel.buildInstallPermissionIntent())
                }
            },
            onInstallApk = { apkFile ->
                runCatching {
                    activityContext.startActivity(viewModel.buildInstallApkIntent(apkFile))
                }
            },
            onDismiss = { viewModel.dismissUpdateDialog() }
        )
    }
}

@Composable
private fun MiniPlayerBar(
    playbackState: com.example.player.PlaybackUiState,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    val item = playbackState.currentItem ?: return
    val progress = if (playbackState.durationMs > 0) {
        (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("mini_player_bar")
            .clickable(onClick = onExpand)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                ) {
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
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        item.artist.ifBlank { item.folderName },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onTogglePlay, modifier = Modifier.testTag("mini_play_pause")) {
                    Icon(
                        imageVector = if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (playbackState.isPlaying) "Pause" else "Play"
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next")
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Stop", modifier = Modifier.size(18.dp))
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(2.5.dp),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun checkMediaPermissions(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
}
