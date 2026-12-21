package com.example.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.UpdateDialog
import com.example.ui.components.rememberSynchronizedArtworkPaletteState
import com.example.ui.screens.AudioPlayerScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.AuraPlayTheme
import com.example.util.LocaleManagerHelper
import com.example.util.findActivity
import com.example.viewmodel.AuraViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private data class RootPlaybackSnapshot(
    val currentItem: MediaItemModel? = null,
    val isPlaying: Boolean = false,
    val repeatMode: com.example.data.model.RepeatModeState = com.example.data.model.RepeatModeState.OFF,
    val isBackgroundAudioMode: Boolean = false
)

const val ROUTE_HOME = "home"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_VAULT = "vault"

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
    val currentConfig = LocalConfiguration.current

    val (localizedContext, localizedConfig, targetLocale) = remember(
        baseContext,
        currentConfig,
        settings.language
    ) {
        LocaleManagerHelper.createLocalizedContextData(baseContext, settings.language)
    }
    val layoutDirection = remember(targetLocale) {
        if (LocaleManagerHelper.isRtlLocale(targetLocale)) LayoutDirection.Rtl else LayoutDirection.Ltr
    }

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedConfig,
        LocalLayoutDirection provides layoutDirection
    ) {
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
    val playbackSnapshot by remember(viewModel.playbackController) {
        viewModel.playbackController.uiState
            .map { state ->
                RootPlaybackSnapshot(
                    currentItem = state.currentItem,
                    isPlaying = state.isPlaying,
                    repeatMode = state.repeatMode,
                    isBackgroundAudioMode = state.isBackgroundAudioMode
                )
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = RootPlaybackSnapshot())
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val favoriteUris by viewModel.favoriteUris.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()

    val artworkPaletteState = rememberSynchronizedArtworkPaletteState(
        item = playbackSnapshot.currentItem,
        dynamicArtworkColorsEnabled = settings.dynamicArtworkColors,
        defaultAccentColor = settings.accentPreset.swatchColor
    )
    val artworkPalette = artworkPaletteState.palette

    var activePlayer by remember { mutableStateOf(ActiveFullScreenPlayer.NONE) }
    var hasMediaPermission by remember { mutableStateOf(checkMediaPermissions(activityContext)) }
    var hasDeniedPermissionInSession by remember { mutableStateOf(false) }
    var lastPermissionLaunchMs by remember { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val requiredPermissions = remember {
        buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                add(Manifest.permission.READ_MEDIA_VIDEO)
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_VIDEO)
                add(Manifest.permission.READ_MEDIA_AUDIO)
                add(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }.toTypedArray()
    }

    val localizedContext = LocalContext.current
    val permissionBlockedMessage = stringResourceOrFallback(
        localizedContext,
        com.example.R.string.permission_blocked_hint,
        "Media permission is blocked. Tap Open App Settings to allow access."
    )

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.markMediaPermissionPrompted()
        val granted = checkMediaPermissions(activityContext)
        hasMediaPermission = granted
        if (granted) {
            hasDeniedPermissionInSession = false
            viewModel.refreshLibrary(silent = false)
        } else {
            hasDeniedPermissionInSession = true
            val elapsedMs = System.currentTimeMillis() - lastPermissionLaunchMs
            if (elapsedMs in 0..300L && !shouldShowAnyMediaRationale(activityContext)) {
                viewModel.emitMessage(permissionBlockedMessage)
            }
        }
    }

    val openAppSettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", activityContext.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { activityContext.startActivity(intent) }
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

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val previouslyGranted = hasMediaPermission
                val nowGranted = checkMediaPermissions(activityContext)
                hasMediaPermission = nowGranted
                if (nowGranted) {
                    hasDeniedPermissionInSession = false
                    viewModel.refreshLibrary(silent = previouslyGranted)
                } else if (previouslyGranted) {
                    viewModel.refreshLibrary(silent = true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        val granted = checkMediaPermissions(activityContext)
        hasMediaPermission = granted
        if (granted) {
            viewModel.markMediaPermissionPrompted()
            viewModel.refreshLibrary(silent = false)
        } else if (viewModel.consumeFirstLaunchMediaPermissionPrompt()) {
            lastPermissionLaunchMs = System.currentTimeMillis()
            permissionLauncher.launch(requiredPermissions)
        }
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

    fun launchPlayback(item: MediaItemModel, queue: List<MediaItemModel>, asBackgroundAudio: Boolean = false) {
        viewModel.playbackController.playMedia(item, queue, startAsBackgroundAudio = asBackgroundAudio)
        activePlayer = when {
            asBackgroundAudio -> ActiveFullScreenPlayer.AUDIO
            item.mediaType == MediaType.VIDEO -> ActiveFullScreenPlayer.VIDEO
            else -> ActiveFullScreenPlayer.AUDIO
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.navigationBars,
            bottomBar = {
                val activeMiniItem = playbackSnapshot.currentItem
                val showMiniPlayer = activeMiniItem != null &&
                    activePlayer == ActiveFullScreenPlayer.NONE
                AnimatedVisibility(
                    visible = showMiniPlayer,
                    enter = slideInVertically(
                        animationSpec = tween(durationMillis = 220),
                        initialOffsetY = { it }
                    ) + fadeIn(animationSpec = tween(durationMillis = 160)),
                    exit = slideOutVertically(
                        animationSpec = tween(durationMillis = 180),
                        targetOffsetY = { it }
                    ) + fadeOut(animationSpec = tween(durationMillis = 140))
                ) {
                    if (activeMiniItem != null) {
                        MiniPlayerBar(
                            currentItem = activeMiniItem,
                            isPlaying = playbackSnapshot.isPlaying,
                            repeatMode = playbackSnapshot.repeatMode,
                            controller = viewModel.playbackController,
                            palette = artworkPalette,
                            onExpand = {
                                activePlayer = if (
                                    activeMiniItem.mediaType == MediaType.VIDEO &&
                                    !playbackSnapshot.isBackgroundAudioMode
                                ) {
                                    ActiveFullScreenPlayer.VIDEO
                                } else {
                                    ActiveFullScreenPlayer.AUDIO
                                }
                            },
                            onToggleRepeat = { viewModel.playbackController.cycleRepeatMode() },
                            onPrevious = { viewModel.playbackController.skipPrevious() },
                            onTogglePlay = { viewModel.playbackController.togglePlayPause() },
                            onNext = { viewModel.playbackController.skipNext() }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .statusBarsPadding()
            ) {
                NavHost(
                    navController = navController,
                    startDestination = ROUTE_HOME,
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable(ROUTE_HOME) {
                        LibraryScreen(
                            viewModel = viewModel,
                            currentlyPlayingUri = playbackSnapshot.currentItem?.uri,
                            hasMediaPermission = hasMediaPermission,
                            permissionDenied = !hasMediaPermission && (hasDeniedPermissionInSession || settings.hasPromptedMediaPermission),
                            onRequestMediaPermission = {
                                lastPermissionLaunchMs = System.currentTimeMillis()
                                permissionLauncher.launch(requiredPermissions)
                            },
                            onOpenAppSettings = openAppSettings,
                            onOpenSettings = {
                                navController.navigate(ROUTE_SETTINGS) {
                                    launchSingleTop = true
                                }
                            },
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

                    composable(ROUTE_SETTINGS) {
                        SettingsScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() },
                            onOpenPrivateFolder = {
                                navController.navigate(ROUTE_VAULT) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }

                    composable(ROUTE_VAULT) {
                        VaultScreen(
                            viewModel = viewModel,
                            currentlyPlayingUri = playbackSnapshot.currentItem?.uri,
                            onBack = { navController.popBackStack() },
                            onImportMediaToVault = { importVaultLauncher.launch(arrayOf("video/*", "audio/*")) },
                            onPlayVaultMedia = { item, queue -> launchPlayback(item, queue, false) }
                        )
                    }
                }
            }
        }

        // Full-Screen Video Player Overlay
        AnimatedVisibility(
            visible = activePlayer == ActiveFullScreenPlayer.VIDEO,
            enter = fadeIn(animationSpec = tween(durationMillis = 180)),
            exit = fadeOut(animationSpec = tween(durationMillis = 160))
        ) {
            VideoPlayerScreen(
                controller = viewModel.playbackController,
                isInPipMode = isInPipMode,
                onBack = { activePlayer = ActiveFullScreenPlayer.NONE },
                onSwitchToBackgroundAudio = { activePlayer = ActiveFullScreenPlayer.AUDIO }
            )
        }

        // Dedicated Full-Screen Audio Player Page (100% opaque, smooth slide open/minimize)
        AnimatedVisibility(
            visible = activePlayer == ActiveFullScreenPlayer.AUDIO && !isInPipMode,
            enter = slideInVertically(
                animationSpec = tween(durationMillis = 260),
                initialOffsetY = { it }
            ) + fadeIn(animationSpec = tween(durationMillis = 180)),
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = 220),
                targetOffsetY = { it }
            ) + fadeOut(animationSpec = tween(durationMillis = 150))
        ) {
            val currentItem = playbackSnapshot.currentItem
            AudioPlayerScreen(
                controller = viewModel.playbackController,
                palette = artworkPalette,
                dynamicArtworkColorsEnabled = settings.dynamicArtworkColors,
                onArtworkPaletteExtracted = artworkPaletteState.onArtworkPaletteExtracted,
                onArtworkUnavailable = artworkPaletteState.onArtworkUnavailable,
                isFavorite = currentItem?.uri in favoriteUris,
                playlists = playlists,
                onToggleFavorite = { currentItem?.let { viewModel.toggleFavorite(it) } },
                onAddToPlaylist = { playlistId, media -> viewModel.addItemToPlaylist(playlistId, media) },
                onCreatePlaylist = { name -> viewModel.createPlaylist(name) },
                onShareMedia = { item ->
                    runCatching {
                        activityContext.startActivity(
                            Intent.createChooser(viewModel.createShareIntent(item), item.title)
                        )
                    }
                },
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

private fun checkMediaPermissions(context: Context): Boolean {
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
        }
        else -> {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }
}

private fun shouldShowAnyMediaRationale(context: Context): Boolean {
    val activity = context.findActivity() ?: return false
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.READ_MEDIA_VIDEO) ||
            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.READ_MEDIA_AUDIO)
    } else {
        ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.READ_EXTERNAL_STORAGE)
    }
}

private fun stringResourceOrFallback(context: Context, resId: Int, fallback: String): String {
    return runCatching { context.getString(resId) }.getOrDefault(fallback)
}
