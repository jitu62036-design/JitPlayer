package com.example.player

import android.content.ComponentName
import android.content.ComponentCallbacks2
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionToken
import com.example.data.local.AuraDao
import com.example.data.local.PlaybackHistoryEntity
import com.example.data.local.SmbServerEntity
import com.example.data.model.AspectRatioMode
import com.example.data.model.AudioTrackInfo
import com.example.data.model.DecoderMode
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.data.model.RepeatModeState
import com.example.data.model.SubtitleCue
import com.example.data.model.SubtitleStyleConfig
import com.example.data.model.SubtitleTrackInfo
import com.example.data.network.SmbDataSource
import com.example.data.prefs.UserPreferencesRepository
import com.example.util.CrashDiagnostics
import com.example.util.SeekBarMath
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.abs
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class PlaybackUiState(
    val currentItem: MediaItemModel? = null,
    val queue: List<MediaItemModel> = emptyList(),
    val currentQueueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val decoderMode: DecoderMode = DecoderMode.HW_PLUS,
    val playerRevision: Int = 0,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeState = RepeatModeState.OFF,
    val audioTracks: List<AudioTrackInfo> = emptyList(),
    val subtitleTracks: List<SubtitleTrackInfo> = emptyList(),
    val externalSubtitleName: String? = null,
    val activeSubtitleText: String = "",
    val subtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig(),
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val sleepTimerRemainingSec: Int? = null,
    val sleepAfterCurrentTrack: Boolean = false,
    val errorMessage: String? = null,
    val isBackgroundAudioMode: Boolean = false,
    val holdGestureMode: HoldGestureMode = HoldGestureMode.NONE,
    val nextItem: MediaItemModel? = null
)

enum class HoldGestureMode {
    NONE,
    REWIND_2X,
    FORWARD_2X
}

data class QueueMoveResult(
    val queue: List<MediaItemModel>,
    val activeIndex: Int
)

data class QueueRemovalResult(
    val queue: List<MediaItemModel>,
    val activeIndex: Int,
    val removedItem: MediaItemModel,
    val removedIndex: Int
)

data class RemovedQueueEntry(
    val item: MediaItemModel,
    val originalIndex: Int
)

@OptIn(UnstableApi::class)
class PlaybackController(
    private val context: Context,
    private val dao: AuraDao,
    private val prefs: UserPreferencesRepository
) {
    private val appContext: Context = context.applicationContext

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        CrashDiagnostics.recordNonFatal(appContext, "PlaybackController", throwable)
        _uiState.update {
            it.copy(
                errorMessage = throwable.localizedMessage ?: "An unexpected playback error occurred.",
                isBuffering = false,
                isPlaying = false
            )
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + exceptionHandler)

    val audioEffects = AudioEffectsManager()

    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var mediaControllerFuture: ListenableFuture<MediaController>? = null
    private var progressJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var externalCues: List<SubtitleCue> = emptyList()
    private var embeddedCueText: String = ""
    private var currentDecoderMode: DecoderMode = DecoderMode.HW_PLUS
    private var resumeEnabled: Boolean = true
    private var backgroundEnabled: Boolean = true
    private val smbServerCache = ConcurrentHashMap<Long, SmbServerEntity>()

    // Bounded automatic error recovery counters (reset per media item)
    private var decoderFallbackAttemptedForUri: String? = null
    private var decoderFallbackCount: Int = 0
    private var liveWindowRecoveryCount: Int = 0

    // Stabilizes displayed position immediately after seekTo() until ExoPlayer converges
    private var pendingSeekTargetMs: Long? = null
    private var pendingSeekDeadlineMs: Long = 0L

    // Temporary long-press 2x forward / continuous 2x rewind gesture state
    private var activeHoldMode: HoldGestureMode = HoldGestureMode.NONE
    private var holdGestureJob: Job? = null
    private var holdOriginalSpeed: Float = 1.0f
    private var holdOriginalPlayWhenReady: Boolean = false
    private var holdOriginalSeekParameters: SeekParameters = SeekParameters.DEFAULT

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .connectionPool(ConnectionPool(4, 2, TimeUnit.MINUTES))
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            prefs.settingsFlow.collect { settings ->
                resumeEnabled = settings.resumePlayback
                backgroundEnabled = settings.backgroundPlayback
                _uiState.update { it.copy(subtitleStyle = settings.subtitleStyle) }
                if (_uiState.value.currentItem == null) {
                    currentDecoderMode = settings.defaultDecoder
                    _uiState.update { it.copy(decoderMode = settings.defaultDecoder) }
                }
            }
        }
        scope.launch(Dispatchers.IO) {
            dao.observeSmbServers().collect { servers ->
                smbServerCache.clear()
                servers.forEach { smbServerCache[it.id] = it }
            }
        }
        scope.launch {
            val initial = prefs.settingsFlow.first()
            audioEffects.restoreSaved(
                enabled = initial.eqEnabled,
                preset = initial.eqPreset,
                bass = initial.bassBoost,
                virt = initial.virtualizer
            )
        }
    }

    fun bindMediaSession(session: MediaSession?) {
        mediaSession = session
        val currentPlayer = exoPlayer
        if (session != null && currentPlayer != null && session.player !== currentPlayer) {
            runCatching { session.player = currentPlayer }
        }
    }

    fun shouldContinueInBackground(): Boolean {
        val state = _uiState.value
        val item = state.currentItem ?: return false
        return backgroundEnabled || state.isBackgroundAudioMode || item.mediaType == MediaType.AUDIO
    }

    fun onAppBackgrounded(isInPipMode: Boolean) {
        persistCurrentPosition()
        if (isInPipMode) return
        val state = _uiState.value
        val item = state.currentItem ?: return
        if (!shouldContinueInBackground() && item.mediaType == MediaType.VIDEO && state.isPlaying) {
            pause()
        }
    }

    fun onTrimMemory(level: Int) {
        val state = _uiState.value
        if (!state.isPlaying && !state.isBuffering && level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            if (state.currentItem == null) {
                externalCues = emptyList()
                embeddedCueText = ""
                releaseIdlePlayer()
            }
            runCatching { okHttpClient.connectionPool.evictAll() }
        }
    }

    fun getOrCreatePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        return buildExoPlayer(currentDecoderMode).also {
            exoPlayer = it
            _uiState.update { state -> state.copy(playerRevision = state.playerRevision + 1) }
        }
    }

    private fun buildExoPlayer(mode: DecoderMode): ExoPlayer {
        val renderersFactory = AuraRenderersFactory(appContext, mode)

        // Balanced RAM & battery load control for 60+ minute playback stability
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 10_000,
                /* maxBufferMs = */ 30_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_000
            )
            .setTargetBufferBytes(24 * 1024 * 1024) // Cap video/audio sample buffer RAM at 24 MB
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()

        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent("JitPlay/${com.example.BuildConfig.VERSION_NAME} (Android; Media3)")

        val defaultFactory = DefaultDataSource.Factory(appContext, httpFactory)
        val smbFactory = SmbDataSource.Factory { id ->
            smbServerCache[id]
        }

        val routingDataSourceFactory = DataSource.Factory {
            RoutingDataSource(defaultFactory, smbFactory)
        }

        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)

        val mediaSourceFactory = DefaultMediaSourceFactory(appContext, extractorsFactory)
            .setDataSourceFactory(routingDataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .apply {
                addListener(playerListener)
                val sessionId = audioSessionId
                if (sessionId > 0) {
                    audioEffects.attachToSession(sessionId)
                }
            }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                ensureProgressTickerRunning()
            } else {
                stopProgressTickerIfIdle()
                persistCurrentPosition()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val isBuf = playbackState == Player.STATE_BUFFERING
            val safeDuration = exoPlayer?.duration?.takeIf { it != C.TIME_UNSET && it > 0L }
            _uiState.update {
                it.copy(
                    isBuffering = isBuf,
                    durationMs = safeDuration ?: it.durationMs
                )
            }
            if (isBuf || exoPlayer?.isPlaying == true) {
                ensureProgressTickerRunning()
            } else {
                stopProgressTickerIfIdle()
            }

            if (playbackState == Player.STATE_READY) {
                // Playback succeeded — reset live recovery counter
                liveWindowRecoveryCount = 0
                exoPlayer?.audioSessionId?.takeIf { id -> id > 0 }?.let {
                    audioEffects.attachToSession(it)
                }
                refreshTracks()
            } else if (playbackState == Player.STATE_ENDED) {
                persistCurrentPosition()
                if (activeHoldMode == HoldGestureMode.NONE && _uiState.value.sleepAfterCurrentTrack) {
                    _uiState.update { it.copy(sleepAfterCurrentTrack = false) }
                    exoPlayer?.pause()
                }
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (audioSessionId > 0) {
                audioEffects.attachToSession(audioSessionId)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val idx = exoPlayer?.currentMediaItemIndex ?: -1
            val queue = _uiState.value.queue
            val nextModel = queue.getOrNull(idx)
            if (nextModel != null) {
                if (_uiState.value.sleepAfterCurrentTrack && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    exoPlayer?.pause()
                    _uiState.update { it.copy(sleepAfterCurrentTrack = false) }
                }
                resetRecoveryCounters(nextModel.uri)
                if (activeHoldMode != HoldGestureMode.NONE) {
                    stopTemporaryHoldGesture()
                }
                pendingSeekTargetMs = null
                externalCues = emptyList()
                embeddedCueText = ""
                _uiState.update {
                    it.copy(
                        currentItem = nextModel,
                        currentQueueIndex = idx,
                        positionMs = 0L,
                        durationMs = nextModel.durationMs,
                        externalSubtitleName = null,
                        activeSubtitleText = "",
                        errorMessage = null,
                        nextItem = computeNextItem(queue, idx, it.shuffleEnabled, it.repeatMode)
                    )
                }
                refreshTracks()
                persistCurrentPosition()
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshTracks()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                _uiState.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }
        }

        override fun onCues(cueGroup: CueGroup) {
            embeddedCueText = cueGroup.cues
                .mapNotNull { it.text?.toString() }
                .joinToString("\n")
                .trim()
            updateRenderedSubtitle()
        }

        override fun onPlayerError(error: PlaybackException) {
            CrashDiagnostics.recordNonFatal(appContext, "ExoPlayer.${error.errorCodeName}", error)

            // 1. Standard Media3 recovery for live HLS/DASH/RTSP streams falling behind live window
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && liveWindowRecoveryCount < 2) {
                liveWindowRecoveryCount++
                runCatching {
                    exoPlayer?.seekToDefaultPosition()
                    exoPlayer?.prepare()
                    exoPlayer?.playWhenReady = true
                }
                return
            }

            // 2. Automatic graceful decoder fallback (HW -> HW+ -> SW) on codec/decoder errors
            val isDecoderError = error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES

            val currentUri = _uiState.value.currentItem?.uri
            if (isDecoderError && currentUri != null) {
                val nextMode = nextFallbackDecoder(currentDecoderMode)
                if (nextMode != null && decoderFallbackCount < 2) {
                    decoderFallbackAttemptedForUri = currentUri
                    decoderFallbackCount++
                    Log.w(TAG, "Auto-switching decoder from $currentDecoderMode to $nextMode after ${error.errorCodeName}")
                    switchDecoderMode(nextMode, autoResume = true)
                    return
                }
            }

            stopProgressTickerIfIdle()
            val hint = formatFriendlyError(error, currentDecoderMode)
            _uiState.update { it.copy(errorMessage = hint, isBuffering = false, isPlaying = false) }
        }
    }

    fun playMedia(
        item: MediaItemModel,
        queue: List<MediaItemModel> = listOf(item),
        startAsBackgroundAudio: Boolean = false
    ) {
        scope.launch {
            if (item.uri.isBlank()) {
                _uiState.update {
                    it.copy(
                        currentItem = item,
                        errorMessage = "Invalid or empty media path.",
                        isBuffering = false,
                        isPlaying = false
                    )
                }
                return@launch
            }

            // Preload SMB server config asynchronously before ExoPlayer opens the SMB stream (no runBlocking!)
            item.smbConfigId?.let { smbId ->
                if (!smbServerCache.containsKey(smbId)) {
                    withContext(Dispatchers.IO) {
                        dao.getSmbServerById(smbId)?.let { smbServerCache[smbId] = it }
                    }
                }
            }

            val player = getOrCreatePlayer()
            ensureServiceConnected()

            val effectiveQueue = if (queue.any { it.uri == item.uri }) queue else listOf(item)
            val startIndex = effectiveQueue.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)

            val savedPosition = if (resumeEnabled && !item.isPrivate && !item.isNetwork) {
                val history = runCatching {
                    withContext(Dispatchers.IO) { dao.getHistoryByUri(item.uri) }
                }.getOrNull()
                if (history != null && history.durationMs > 0 && history.lastPositionMs < history.durationMs - 5_000L) {
                    history.lastPositionMs.coerceAtLeast(0L)
                } else 0L
            } else 0L

            resetRecoveryCounters(item.uri)
            if (activeHoldMode != HoldGestureMode.NONE) {
                stopTemporaryHoldGesture()
            }
            pendingSeekTargetMs = null
            externalCues = emptyList()
            embeddedCueText = ""

            val prepared = runCatching {
                val mediaItems = effectiveQueue.map { toMedia3Item(it) }
                player.setMediaItems(mediaItems, startIndex, savedPosition)
                player.prepare()
                player.playWhenReady = true
            }

            if (prepared.isFailure) {
                val err = prepared.exceptionOrNull()
                if (err != null) CrashDiagnostics.recordNonFatal(appContext, "playMedia", err)
                _uiState.update {
                    it.copy(
                        currentItem = item,
                        queue = effectiveQueue,
                        currentQueueIndex = startIndex,
                        errorMessage = "Unable to open media: ${err?.localizedMessage ?: "Unsupported or inaccessible file."}",
                        isBuffering = false,
                        isPlaying = false
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    currentItem = item,
                    queue = effectiveQueue,
                    currentQueueIndex = startIndex,
                    positionMs = savedPosition,
                    durationMs = item.durationMs.coerceAtLeast(0L),
                    externalSubtitleName = null,
                    activeSubtitleText = "",
                    errorMessage = null,
                    isBackgroundAudioMode = startAsBackgroundAudio || item.mediaType == MediaType.AUDIO,
                    nextItem = computeNextItem(effectiveQueue, startIndex, it.shuffleEnabled, it.repeatMode)
                )
            }
            ensureProgressTickerRunning()
            persistCurrentPosition()
        }
    }

    fun playQueueIndex(index: Int) {
        val player = exoPlayer ?: return
        if (index in _uiState.value.queue.indices) {
            pendingSeekTargetMs = null
            runCatching {
                player.seekToDefaultPosition(index)
                player.playWhenReady = true
            }
        }
    }

    /**
     * Reorders an item inside the live playback queue using Media3's native [Player.moveMediaItem]
     * so the currently playing track continues without interruption or position change.
     */
    fun moveQueueItem(fromIndex: Int, toIndex: Int): Boolean {
        val state = _uiState.value
        val result = moveQueueItemInList(
            queue = state.queue,
            activeIndex = state.currentQueueIndex,
            fromIndex = fromIndex,
            toIndex = toIndex
        ) ?: return false

        val player = exoPlayer
        if (player != null && player.mediaItemCount == state.queue.size) {
            runCatching { player.moveMediaItem(fromIndex, toIndex) }
                .onFailure { err ->
                    CrashDiagnostics.recordNonFatal(appContext, "moveQueueItem", err)
                }
        }

        _uiState.update { current ->
            current.copy(
                queue = result.queue,
                currentQueueIndex = result.activeIndex,
                nextItem = computeNextItem(
                    queue = result.queue,
                    currentIndex = result.activeIndex,
                    shuffleEnabled = current.shuffleEnabled,
                    repeatMode = current.repeatMode
                )
            )
        }
        return true
    }

    /**
     * Removes an upcoming song from the current Up Next queue ONLY. Never deletes the audio file,
     * never touches Room library/favorites/playlists, and refuses to remove the active playing track.
     */
    fun removeQueueItem(index: Int): RemovedQueueEntry? {
        val state = _uiState.value
        val result = removeQueueItemFromList(
            queue = state.queue,
            activeIndex = state.currentQueueIndex,
            removeIndex = index
        ) ?: return null

        val player = exoPlayer
        if (player != null && player.mediaItemCount == state.queue.size && index in 0 until player.mediaItemCount) {
            runCatching { player.removeMediaItem(index) }
                .onFailure { err ->
                    CrashDiagnostics.recordNonFatal(appContext, "removeQueueItem", err)
                }
        }

        _uiState.update { current ->
            current.copy(
                queue = result.queue,
                currentQueueIndex = result.activeIndex,
                nextItem = computeNextItem(
                    queue = result.queue,
                    currentIndex = result.activeIndex,
                    shuffleEnabled = current.shuffleEnabled,
                    repeatMode = current.repeatMode
                )
            )
        }
        return RemovedQueueEntry(item = result.removedItem, originalIndex = result.removedIndex)
    }

    /**
     * Restores a previously removed queue song back to its original queue position without
     * interrupting the currently playing track.
     */
    fun undoRemoveQueueItem(entry: RemovedQueueEntry): Boolean {
        val state = _uiState.value
        val insertIndex = entry.originalIndex.coerceIn(0, state.queue.size)
        val result = restoreQueueItemInList(
            queue = state.queue,
            activeIndex = state.currentQueueIndex,
            item = entry.item,
            originalIndex = insertIndex
        )

        val player = exoPlayer
        if (player != null && player.mediaItemCount == state.queue.size) {
            runCatching { player.addMediaItem(insertIndex, toMedia3Item(entry.item)) }
                .onFailure { err ->
                    CrashDiagnostics.recordNonFatal(appContext, "undoRemoveQueueItem", err)
                }
        }

        _uiState.update { current ->
            current.copy(
                queue = result.queue,
                currentQueueIndex = result.activeIndex,
                nextItem = computeNextItem(
                    queue = result.queue,
                    currentIndex = result.activeIndex,
                    shuffleEnabled = current.shuffleEnabled,
                    repeatMode = current.repeatMode
                )
            )
        }
        return true
    }

    fun switchDecoderMode(newMode: DecoderMode, autoResume: Boolean? = null) {
        if (newMode == currentDecoderMode && exoPlayer != null && _uiState.value.errorMessage == null) return
        val previous = exoPlayer
        val wasPlaying = autoResume ?: (previous?.isPlaying ?: false)
        val currentPos = previous?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.positionMs
        val currentIdx = previous?.currentMediaItemIndex?.takeIf { it >= 0 }
            ?: _uiState.value.currentQueueIndex.coerceAtLeast(0)
        val speed = _uiState.value.playbackSpeed
        val repeat = _uiState.value.repeatMode
        val shuffle = _uiState.value.shuffleEnabled
        val queue = _uiState.value.queue

        currentDecoderMode = newMode
        _uiState.update { it.copy(decoderMode = newMode, errorMessage = null) }

        if (previous != null) {
            runCatching {
                previous.removeListener(playerListener)
                previous.clearVideoSurface()
                previous.release()
            }
        }

        val rebuilt = buildExoPlayer(newMode)
        exoPlayer = rebuilt
        rebuilt.shuffleModeEnabled = shuffle
        rebuilt.repeatMode = toMedia3RepeatMode(repeat)
        runCatching { mediaSession?.player = rebuilt }
        _uiState.update { it.copy(playerRevision = it.playerRevision + 1) }

        if (queue.isNotEmpty()) {
            runCatching {
                rebuilt.setMediaItems(
                    queue.map { toMedia3Item(it) },
                    currentIdx.coerceIn(0, queue.lastIndex),
                    currentPos
                )
                rebuilt.playbackParameters = PlaybackParameters(speed)
                rebuilt.prepare()
                rebuilt.playWhenReady = wasPlaying
            }.onFailure { err ->
                CrashDiagnostics.recordNonFatal(appContext, "switchDecoderMode", err)
                _uiState.update { it.copy(errorMessage = "Unable to switch decoder: ${err.localizedMessage}") }
            }
        }
    }

    fun togglePlayPause() {
        val player = exoPlayer ?: return
        runCatching {
            if (player.isPlaying) {
                player.pause()
            } else {
                if (player.playbackState == Player.STATE_ENDED) {
                    player.seekTo(0L)
                } else if (player.playbackState == Player.STATE_IDLE && _uiState.value.queue.isNotEmpty()) {
                    player.prepare()
                }
                player.play()
            }
        }
    }

    fun pause() {
        runCatching { exoPlayer?.pause() }
    }

    fun seekTo(positionMs: Long) {
        val player = exoPlayer ?: return
        val state = _uiState.value
        val effectiveDurationMs = SeekBarMath.resolveEffectiveDurationMs(
            playerDurationMs = player.duration,
            stateDurationMs = state.durationMs,
            itemDurationMs = state.currentItem?.durationMs ?: 0L
        )
        val target = if (effectiveDurationMs > 0L) {
            SeekBarMath.clampSeekTargetMs(
                targetMs = positionMs,
                durationMs = effectiveDurationMs,
                preventImmediateCompletion = true
            )
        } else {
            positionMs.coerceAtLeast(0L)
        }

        val wasPlaying = player.playWhenReady || player.isPlaying
        pendingSeekTargetMs = target
        pendingSeekDeadlineMs = System.currentTimeMillis() + 1_200L

        runCatching {
            player.seekTo(target)
            if (player.playWhenReady != wasPlaying) {
                player.playWhenReady = wasPlaying
            }
        }
        _uiState.update {
            it.copy(
                positionMs = target,
                durationMs = if (effectiveDurationMs > 0L) effectiveDurationMs else it.durationMs
            )
        }
        updateRenderedSubtitle(target)
        if (wasPlaying || player.playbackState == Player.STATE_BUFFERING) {
            ensureProgressTickerRunning()
        }
    }

    fun seekBy(deltaMs: Long) {
        val current = pendingSeekTargetMs
            ?: exoPlayer?.currentPosition?.coerceAtLeast(0L)
            ?: _uiState.value.positionMs
        seekTo(current + deltaMs)
    }

    fun skipNext() {
        val player = exoPlayer ?: return
        runCatching {
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
            }
        }
    }

    fun skipPrevious() {
        val player = exoPlayer ?: return
        runCatching {
            if (player.currentPosition > 3_500L) {
                player.seekTo(0L)
            } else if (player.hasPreviousMediaItem()) {
                player.seekToPreviousMediaItem()
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        if (activeHoldMode != HoldGestureMode.NONE) {
            holdOriginalSpeed = clamped
            _uiState.update { it.copy(playbackSpeed = clamped) }
            return
        }
        runCatching { exoPlayer?.playbackParameters = PlaybackParameters(clamped) }
        _uiState.update { it.copy(playbackSpeed = clamped) }
    }

    /**
     * Temporarily fast-forwards at 2x speed or continuously seeks backward at 2x rate while the
     * user holds the right or left half of the video player. Restores previous speed and play/pause
     * state via [stopTemporaryHoldGesture].
     */
    fun startTemporaryHoldGesture(mode: HoldGestureMode) {
        if (mode == HoldGestureMode.NONE) {
            stopTemporaryHoldGesture()
            return
        }
        val player = exoPlayer ?: return

        if (activeHoldMode == HoldGestureMode.NONE) {
            holdOriginalSpeed = _uiState.value.playbackSpeed
            holdOriginalPlayWhenReady = player.playWhenReady || player.isPlaying
            holdOriginalSeekParameters = runCatching { player.seekParameters }.getOrDefault(SeekParameters.DEFAULT)
        }

        holdGestureJob?.cancel()
        holdGestureJob = null
        activeHoldMode = mode
        _uiState.update { it.copy(holdGestureMode = mode) }

        val stateSnapshot = _uiState.value
        val effectiveDur = SeekBarMath.resolveEffectiveDurationMs(
            playerDurationMs = player.duration,
            stateDurationMs = stateSnapshot.durationMs,
            itemDurationMs = stateSnapshot.currentItem?.durationMs ?: 0L
        )

        when (mode) {
            HoldGestureMode.FORWARD_2X -> {
                val currentPos = (pendingSeekTargetMs ?: player.currentPosition).coerceAtLeast(0L)
                if (shouldHoldPauseAtEnd(currentPos, effectiveDur) || player.playbackState == Player.STATE_ENDED) {
                    val safeEnd = clampForwardHoldPositionMs(currentPos, effectiveDur)
                    pendingSeekTargetMs = safeEnd
                    pendingSeekDeadlineMs = System.currentTimeMillis() + 1_200L
                    runCatching {
                        player.playWhenReady = false
                        player.seekTo(safeEnd)
                    }
                    _uiState.update { it.copy(positionMs = safeEnd) }
                    updateRenderedSubtitle(safeEnd)
                    return
                }

                pendingSeekTargetMs = null
                runCatching {
                    player.setSeekParameters(holdOriginalSeekParameters)
                    if (player.playbackState == Player.STATE_IDLE && stateSnapshot.queue.isNotEmpty()) {
                        player.prepare()
                    }
                    player.playbackParameters = PlaybackParameters(HOLD_SPEED_MULTIPLIER)
                    player.playWhenReady = true
                }
                ensureProgressTickerRunning()

                holdGestureJob = scope.launch {
                    while (isActive && activeHoldMode == HoldGestureMode.FORWARD_2X) {
                        val p = exoPlayer ?: break
                        val dur = SeekBarMath.resolveEffectiveDurationMs(
                            playerDurationMs = p.duration,
                            stateDurationMs = _uiState.value.durationMs,
                            itemDurationMs = _uiState.value.currentItem?.durationMs ?: 0L
                        )
                        val pos = p.currentPosition.coerceAtLeast(0L)

                        if (shouldHoldPauseAtEnd(pos, dur) || p.playbackState == Player.STATE_ENDED) {
                            val safeEnd = clampForwardHoldPositionMs(pos, dur)
                            pendingSeekTargetMs = safeEnd
                            pendingSeekDeadlineMs = System.currentTimeMillis() + 1_200L
                            runCatching {
                                p.playWhenReady = false
                                p.seekTo(safeEnd)
                            }
                            _uiState.update { it.copy(positionMs = safeEnd) }
                            updateRenderedSubtitle(safeEnd)
                            break
                        } else {
                            val clampedPos = if (dur > 0L) pos.coerceIn(0L, dur) else pos
                            _uiState.update { it.copy(positionMs = clampedPos) }
                            if (externalCues.isNotEmpty()) {
                                updateRenderedSubtitle(clampedPos)
                            }
                        }
                        delay(HOLD_FORWARD_MONITOR_MS)
                    }
                }
            }

            HoldGestureMode.REWIND_2X -> {
                // Media3/ExoPlayer does not support negative playback speeds, so pause normal
                // playback and issue continuous backward seeks at 2x wall-clock speed using
                // CLOSEST_SYNC for fast, stutter-free scrubbing frames.
                val startPos = (pendingSeekTargetMs ?: player.currentPosition).coerceAtLeast(0L)
                runCatching {
                    player.playWhenReady = false
                    player.playbackParameters = PlaybackParameters(holdOriginalSpeed)
                    player.setSeekParameters(SeekParameters.CLOSEST_SYNC)
                }

                var virtualPosMs = startPos
                var lastIssuedSeekMs = startPos
                var lastTickRealMs = SystemClock.elapsedRealtime()

                holdGestureJob = scope.launch {
                    delay(HOLD_REWIND_INITIAL_DELAY_MS)
                    while (isActive && activeHoldMode == HoldGestureMode.REWIND_2X) {
                        val p = exoPlayer ?: break
                        val now = SystemClock.elapsedRealtime()
                        val elapsed = (now - lastTickRealMs).coerceIn(1L, 350L)
                        lastTickRealMs = now

                        val nextPos = computeContinuousRewindPositionMs(
                            currentPosMs = virtualPosMs,
                            elapsedMs = elapsed,
                            multiplier = HOLD_SPEED_MULTIPLIER
                        )
                        virtualPosMs = nextPos

                        if (nextPos != lastIssuedSeekMs) {
                            lastIssuedSeekMs = nextPos
                            pendingSeekTargetMs = nextPos
                            pendingSeekDeadlineMs = System.currentTimeMillis() + 1_200L
                            runCatching { p.seekTo(nextPos) }
                            _uiState.update { it.copy(positionMs = nextPos) }
                            updateRenderedSubtitle(nextPos)
                        }

                        delay(HOLD_REWIND_TICK_MS)
                    }
                }
            }

            HoldGestureMode.NONE -> Unit
        }
    }

    /**
     * Immediately cancels any active hold-speed/rewind gesture and restores the user's prior
     * playback speed and play/pause state.
     */
    fun stopTemporaryHoldGesture() {
        holdGestureJob?.cancel()
        holdGestureJob = null
        val previousMode = activeHoldMode
        val wasActive = previousMode != HoldGestureMode.NONE
        activeHoldMode = HoldGestureMode.NONE

        if (!wasActive) {
            if (_uiState.value.holdGestureMode != HoldGestureMode.NONE) {
                _uiState.update { it.copy(holdGestureMode = HoldGestureMode.NONE) }
            }
            return
        }

        val restoredSpeed = holdOriginalSpeed.coerceIn(0.25f, 4.0f)
        val restoredPlayWhenReady = holdOriginalPlayWhenReady
        val restoredSeekParams = holdOriginalSeekParameters
        val player = exoPlayer
        if (player != null) {
            val currentPos = (pendingSeekTargetMs ?: player.currentPosition).coerceAtLeast(0L)
            runCatching {
                player.setSeekParameters(restoredSeekParams)
                if (previousMode == HoldGestureMode.REWIND_2X) {
                    // Land cleanly on the exact rewound timestamp after CLOSEST_SYNC scrubbing
                    player.seekTo(currentPos)
                }
                player.playbackParameters = PlaybackParameters(restoredSpeed)
                player.playWhenReady = restoredPlayWhenReady
            }
            _uiState.update {
                it.copy(
                    playbackSpeed = restoredSpeed,
                    positionMs = currentPos,
                    holdGestureMode = HoldGestureMode.NONE
                )
            }
            if (restoredPlayWhenReady || player.playbackState == Player.STATE_BUFFERING) {
                ensureProgressTickerRunning()
            } else {
                stopProgressTickerIfIdle()
            }
        } else {
            _uiState.update {
                it.copy(
                    playbackSpeed = restoredSpeed,
                    holdGestureMode = HoldGestureMode.NONE
                )
            }
        }
    }

    fun cycleAspectRatio() {
        val values = AspectRatioMode.entries
        val next = values[(_uiState.value.aspectRatioMode.ordinal + 1) % values.size]
        _uiState.update { it.copy(aspectRatioMode = next) }
    }

    fun setAspectRatio(mode: AspectRatioMode) {
        _uiState.update { it.copy(aspectRatioMode = mode) }
    }

    fun toggleShuffle() {
        val next = !_uiState.value.shuffleEnabled
        runCatching { exoPlayer?.shuffleModeEnabled = next }
        _uiState.update {
            it.copy(
                shuffleEnabled = next,
                nextItem = computeNextItem(it.queue, it.currentQueueIndex, next, it.repeatMode)
            )
        }
    }

    fun cycleRepeatMode() {
        val next = when (_uiState.value.repeatMode) {
            RepeatModeState.OFF -> RepeatModeState.ALL
            RepeatModeState.ALL -> RepeatModeState.ONE
            RepeatModeState.ONE -> RepeatModeState.OFF
        }
        runCatching { exoPlayer?.repeatMode = toMedia3RepeatMode(next) }
        _uiState.update {
            it.copy(
                repeatMode = next,
                nextItem = computeNextItem(it.queue, it.currentQueueIndex, it.shuffleEnabled, next)
            )
        }
    }

    private fun computeNextItem(
        queue: List<MediaItemModel>,
        currentIndex: Int,
        shuffleEnabled: Boolean,
        repeatMode: RepeatModeState
    ): MediaItemModel? {
        if (queue.size <= 1 || currentIndex !in queue.indices) return null
        val playerNextIdx = runCatching {
            val player = exoPlayer ?: return@runCatching C.INDEX_UNSET
            if (player.mediaItemCount != queue.size || player.currentTimeline.isEmpty) {
                return@runCatching C.INDEX_UNSET
            }
            val nextWindow = player.nextMediaItemIndex
            if (nextWindow != C.INDEX_UNSET && nextWindow in queue.indices && nextWindow != currentIndex) {
                nextWindow
            } else {
                C.INDEX_UNSET
            }
        }.getOrDefault(C.INDEX_UNSET)

        val resolvedIdx = if (playerNextIdx != C.INDEX_UNSET) {
            playerNextIdx
        } else {
            resolveNextQueueIndex(
                queueSize = queue.size,
                currentIndex = currentIndex,
                repeatMode = repeatMode,
                shuffleEnabled = shuffleEnabled
            )
        }
        return resolvedIdx?.let { queue.getOrNull(it) }
    }

    fun setBackgroundAudioMode(enabled: Boolean) {
        _uiState.update { it.copy(isBackgroundAudioMode = enabled) }
    }

    fun onVideoScreenClosed() {
        stopTemporaryHoldGesture()
        persistCurrentPosition()
        val state = _uiState.value
        if (!backgroundEnabled && state.currentItem?.mediaType == MediaType.VIDEO && !state.isBackgroundAudioMode) {
            pause()
        }
    }

    fun selectAudioTrack(groupIndex: Int, trackIndex: Int) {
        val player = exoPlayer ?: return
        runCatching {
            val groups = player.currentTracks.groups
            val group = groups.getOrNull(groupIndex) ?: return
            if (trackIndex !in 0 until group.length) return
            val override = TrackSelectionOverride(group.mediaTrackGroup, listOf(trackIndex))
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setOverrideForType(override)
                .build()
            refreshTracks()
        }
    }

    fun selectEmbeddedSubtitle(groupIndex: Int?, trackIndex: Int?) {
        val player = exoPlayer ?: return
        externalCues = emptyList()
        _uiState.update { it.copy(externalSubtitleName = null) }

        runCatching {
            val builder = player.trackSelectionParameters.buildUpon()
            if (groupIndex == null || trackIndex == null) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                embeddedCueText = ""
            } else {
                val group = player.currentTracks.groups.getOrNull(groupIndex)
                if (group != null && trackIndex in 0 until group.length) {
                    builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(trackIndex)))
                }
            }
            player.trackSelectionParameters = builder.build()
            refreshTracks()
            updateRenderedSubtitle()
        }
    }

    fun loadExternalSubtitle(uri: Uri, displayName: String) {
        scope.launch(Dispatchers.IO) {
            val parsed = SubtitleParserEngine.parseFromUri(appContext, uri, displayName)
            withContext(Dispatchers.Main) {
                externalCues = parsed
                embeddedCueText = ""
                runCatching {
                    exoPlayer?.let { p ->
                        p.trackSelectionParameters = p.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                    }
                }
                _uiState.update {
                    it.copy(
                        externalSubtitleName = if (parsed.isNotEmpty()) displayName else "No valid cues found in $displayName"
                    )
                }
                refreshTracks()
                updateRenderedSubtitle()
            }
        }
    }

    fun updateSubtitleStyle(style: SubtitleStyleConfig) {
        _uiState.update { it.copy(subtitleStyle = style) }
        updateRenderedSubtitle()
        scope.launch { prefs.updateSubtitleStyle(style) }
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _uiState.update { it.copy(sleepTimerRemainingSec = null, sleepAfterCurrentTrack = false) }
            return
        }
        _uiState.update { it.copy(sleepTimerRemainingSec = minutes * 60, sleepAfterCurrentTrack = false) }
        sleepTimerJob = scope.launch {
            var remaining = minutes * 60
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining--
                _uiState.update { it.copy(sleepTimerRemainingSec = remaining) }
            }
            if (isActive) {
                pause()
                _uiState.update { it.copy(sleepTimerRemainingSec = null) }
            }
        }
    }

    fun setSleepAfterCurrentTrack(enabled: Boolean) {
        sleepTimerJob?.cancel()
        _uiState.update { it.copy(sleepTimerRemainingSec = null, sleepAfterCurrentTrack = enabled) }
    }

    fun stopAndClear() {
        stopTemporaryHoldGesture()
        persistCurrentPosition()
        sleepTimerJob?.cancel()
        progressJob?.cancel()
        progressJob = null
        audioEffects.detachActiveEffects()
        runCatching {
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
        }
        externalCues = emptyList()
        embeddedCueText = ""
        pendingSeekTargetMs = null
        resetRecoveryCounters(null)
        _uiState.update {
            PlaybackUiState(
                decoderMode = currentDecoderMode,
                playerRevision = it.playerRevision,
                subtitleStyle = it.subtitleStyle
            )
        }
    }

    private fun refreshTracks() {
        val player = exoPlayer ?: return
        val audioList = mutableListOf<AudioTrackInfo>()
        val subList = mutableListOf<SubtitleTrackInfo>()

        runCatching {
            player.currentTracks.groups.forEachIndexed { gIdx, group ->
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> {
                        for (tIdx in 0 until group.length) {
                            val fmt = group.getTrackFormat(tIdx)
                            val lang = fmt.language?.uppercase() ?: "UND"
                            val label = fmt.label ?: "Audio ${audioList.size + 1} ($lang)"
                            audioList.add(
                                AudioTrackInfo(
                                    groupIndex = gIdx,
                                    trackIndex = tIdx,
                                    label = label,
                                    language = lang,
                                    channelCount = fmt.channelCount.coerceAtLeast(1),
                                    codec = fmt.sampleMimeType?.substringAfter("/")?.uppercase() ?: "AUDIO",
                                    isSelected = group.isTrackSelected(tIdx)
                                )
                            )
                        }
                    }

                    C.TRACK_TYPE_TEXT -> {
                        for (tIdx in 0 until group.length) {
                            val fmt = group.getTrackFormat(tIdx)
                            val lang = fmt.language?.uppercase() ?: "UND"
                            val label = fmt.label ?: "Subtitle ${subList.size + 1} ($lang)"
                            subList.add(
                                SubtitleTrackInfo(
                                    groupIndex = gIdx,
                                    trackIndex = tIdx,
                                    label = label,
                                    language = lang,
                                    isSelected = externalCues.isEmpty() && group.isTrackSelected(tIdx)
                                )
                            )
                        }
                    }
                }
            }
        }

        _uiState.update { it.copy(audioTracks = audioList, subtitleTracks = subList) }
    }

    /**
     * Demand-driven progress ticker: only runs while actively playing or buffering so paused/idle
     * states consume zero ticker CPU and trigger zero Compose recompositions.
     */
    private fun ensureProgressTickerRunning() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            var persistTick = 0
            while (isActive) {
                val p = exoPlayer ?: break
                val playing = p.isPlaying
                val buffering = p.playbackState == Player.STATE_BUFFERING
                val rawPos = p.currentPosition.coerceAtLeast(0L)
                val rawDur = p.duration
                val currentState = _uiState.value
                val effectiveDur = SeekBarMath.resolveEffectiveDurationMs(
                    playerDurationMs = rawDur,
                    stateDurationMs = currentState.durationMs,
                    itemDurationMs = currentState.currentItem?.durationMs ?: 0L
                )

                if (activeHoldMode == HoldGestureMode.REWIND_2X) {
                    delay(PROGRESS_TICK_MS)
                    continue
                }

                val pending = pendingSeekTargetMs
                val pos = if (pending != null) {
                    val settled = abs(rawPos - pending) <= 1_500L && p.playbackState != Player.STATE_BUFFERING
                    val expired = System.currentTimeMillis() > pendingSeekDeadlineMs
                    if (settled || expired) {
                        pendingSeekTargetMs = null
                        if (effectiveDur > 0L) rawPos.coerceIn(0L, effectiveDur) else rawPos
                    } else {
                        pending
                    }
                } else {
                    if (effectiveDur > 0L) rawPos.coerceIn(0L, effectiveDur) else rawPos
                }

                val buf = p.bufferedPosition.coerceAtLeast(0L)

                _uiState.update { state ->
                    val nextDur = if (effectiveDur > 0L) effectiveDur else state.durationMs
                    if (state.positionMs == pos && state.durationMs == nextDur && state.bufferedPositionMs == buf) {
                        state
                    } else {
                        state.copy(
                            positionMs = pos,
                            durationMs = nextDur,
                            bufferedPositionMs = buf
                        )
                    }
                }
                if (externalCues.isNotEmpty()) {
                    updateRenderedSubtitle(pos)
                }

                if (playing) {
                    persistTick++
                    if (persistTick >= PERSIST_TICKS_INTERVAL) { // ~10s interval while playing
                        persistTick = 0
                        persistCurrentPosition()
                    }
                } else if (!buffering) {
                    break
                }

                delay(PROGRESS_TICK_MS)
            }
        }
    }

    private fun stopProgressTickerIfIdle() {
        val p = exoPlayer
        if (p == null || (!p.isPlaying && p.playbackState != Player.STATE_BUFFERING)) {
            progressJob?.cancel()
            progressJob = null
        }
    }

    private fun updateRenderedSubtitle(posMs: Long = _uiState.value.positionMs) {
        val text = if (externalCues.isNotEmpty()) {
            SubtitleParserEngine.activeCuesAt(externalCues, posMs, _uiState.value.subtitleStyle.syncOffsetMs)
        } else {
            embeddedCueText
        }
        if (text != _uiState.value.activeSubtitleText) {
            _uiState.update { it.copy(activeSubtitleText = text) }
        }
    }

    private fun persistCurrentPosition() {
        val item = _uiState.value.currentItem ?: return
        if (item.isPrivate) return // Never log private vault items to recent history
        val pos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _uiState.value.positionMs
        val rawDur = exoPlayer?.duration ?: C.TIME_UNSET
        val dur = if (rawDur != C.TIME_UNSET && rawDur > 0L) rawDur else item.durationMs
        scope.launch(Dispatchers.IO) {
            runCatching {
                dao.upsertHistory(
                    PlaybackHistoryEntity(
                        uri = item.uri,
                        title = item.title,
                        mediaType = item.mediaType.name,
                        lastPositionMs = pos,
                        durationMs = dur,
                        lastPlayedAt = System.currentTimeMillis(),
                        artist = item.artist,
                        album = item.album,
                        albumArtUri = item.albumArtUri,
                        isNetwork = item.isNetwork
                    )
                )
            }
        }
    }

    private fun toMedia3Item(item: MediaItemModel): MediaItem {
        val metaBuilder = MediaMetadata.Builder()
            .setTitle(item.title)
            .setArtist(item.artist.ifBlank { item.folderName })
            .setAlbumTitle(item.album)
        item.albumArtUri?.let {
            runCatching { metaBuilder.setArtworkUri(Uri.parse(it)) }
        }
        return MediaItem.Builder()
            .setMediaId(item.id)
            .setUri(Uri.parse(item.uri))
            .setMediaMetadata(metaBuilder.build())
            .build()
    }

    /**
     * Binds [AuraPlaybackService] cleanly via Media3 [MediaController] instead of calling raw
     * startForegroundService(). MediaSessionService automatically promotes to a foreground service
     * with its media notification ONLY when playback starts, avoiding Android 8-16 foreground
     * service timeouts and background-launch exceptions.
     */
    private fun ensureServiceConnected() {
        if (mediaControllerFuture != null) return
        runCatching {
            val token = SessionToken(
                appContext,
                ComponentName(appContext, AuraPlaybackService::class.java)
            )
            val future = MediaController.Builder(appContext, token).buildAsync()
            mediaControllerFuture = future
            future.addListener(
                {
                    runCatching { future.get() }.onFailure { err ->
                        Log.w(TAG, "MediaController bind warning: ${err.message}")
                        mediaControllerFuture = null
                    }
                },
                ContextCompat.getMainExecutor(appContext)
            )
        }.onFailure { err ->
            Log.w(TAG, "Could not connect AuraPlaybackService: ${err.message}")
            mediaControllerFuture = null
        }
    }

    private fun resetRecoveryCounters(uri: String?) {
        decoderFallbackAttemptedForUri = uri
        decoderFallbackCount = 0
        liveWindowRecoveryCount = 0
    }

    private fun toMedia3RepeatMode(mode: RepeatModeState): Int = when (mode) {
        RepeatModeState.OFF -> Player.REPEAT_MODE_OFF
        RepeatModeState.ONE -> Player.REPEAT_MODE_ONE
        RepeatModeState.ALL -> Player.REPEAT_MODE_ALL
    }

    private fun releaseIdlePlayer() {
        progressJob?.cancel()
        progressJob = null
        audioEffects.detachActiveEffects()
        runCatching {
            exoPlayer?.removeListener(playerListener)
            exoPlayer?.clearVideoSurface()
            exoPlayer?.release()
        }
        exoPlayer = null
    }

    fun release() {
        stopTemporaryHoldGesture()
        persistCurrentPosition()
        progressJob?.cancel()
        progressJob = null
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        mediaControllerFuture?.let { future ->
            runCatching { MediaController.releaseFuture(future) }
        }
        mediaControllerFuture = null
        audioEffects.release()
        runCatching {
            exoPlayer?.removeListener(playerListener)
            exoPlayer?.clearVideoSurface()
            exoPlayer?.release()
        }
        exoPlayer = null
    }

    companion object {
        private const val TAG = "PlaybackController"
        private const val PROGRESS_TICK_MS = 250L
        private const val PERSIST_TICKS_INTERVAL = 40 // 40 * 250ms = 10 seconds
        internal const val HOLD_SPEED_MULTIPLIER = 2.0f
        private const val HOLD_FORWARD_MONITOR_MS = 80L
        private const val HOLD_REWIND_INITIAL_DELAY_MS = 30L
        private const val HOLD_REWIND_TICK_MS = 140L
        private const val HOLD_END_STOP_MARGIN_MS = 400L

        internal fun computeContinuousRewindPositionMs(
            currentPosMs: Long,
            elapsedMs: Long,
            multiplier: Float = HOLD_SPEED_MULTIPLIER
        ): Long {
            if (currentPosMs <= 0L) return 0L
            val safeElapsed = elapsedMs.coerceAtLeast(0L)
            val delta = (safeElapsed.toDouble() * multiplier.toDouble()).toLong().coerceAtLeast(0L)
            return (currentPosMs - delta).coerceAtLeast(0L)
        }

        internal fun shouldHoldPauseAtEnd(currentPosMs: Long, durationMs: Long): Boolean {
            if (durationMs <= 1_000L) return false
            return currentPosMs >= (durationMs - HOLD_END_STOP_MARGIN_MS)
        }

        internal fun clampForwardHoldPositionMs(currentPosMs: Long, durationMs: Long): Long {
            return if (durationMs > 0L) {
                SeekBarMath.clampSeekTargetMs(
                    targetMs = currentPosMs,
                    durationMs = durationMs,
                    preventImmediateCompletion = true
                )
            } else {
                currentPosMs.coerceAtLeast(0L)
            }
        }

        internal fun resolveNextQueueIndex(
            queueSize: Int,
            currentIndex: Int,
            repeatMode: RepeatModeState,
            shuffleEnabled: Boolean = false
        ): Int? {
            if (queueSize <= 1 || currentIndex !in 0 until queueSize) return null
            if (currentIndex + 1 < queueSize) return currentIndex + 1
            return if (repeatMode == RepeatModeState.ALL) 0 else null
        }

        internal fun moveQueueItemInList(
            queue: List<MediaItemModel>,
            activeIndex: Int,
            fromIndex: Int,
            toIndex: Int
        ): QueueMoveResult? {
            if (fromIndex !in queue.indices || toIndex !in queue.indices || fromIndex == toIndex) {
                return null
            }
            val mutable = queue.toMutableList()
            val moved = mutable.removeAt(fromIndex)
            mutable.add(toIndex, moved)
            val newActive = when {
                activeIndex !in queue.indices -> activeIndex
                fromIndex == activeIndex -> toIndex
                fromIndex < activeIndex && toIndex >= activeIndex -> activeIndex - 1
                fromIndex > activeIndex && toIndex <= activeIndex -> activeIndex + 1
                else -> activeIndex
            }
            return QueueMoveResult(queue = mutable, activeIndex = newActive)
        }

        internal fun removeQueueItemFromList(
            queue: List<MediaItemModel>,
            activeIndex: Int,
            removeIndex: Int
        ): QueueRemovalResult? {
            if (removeIndex !in queue.indices || removeIndex == activeIndex) {
                return null
            }
            val mutable = queue.toMutableList()
            val removed = mutable.removeAt(removeIndex)
            val newActive = when {
                activeIndex !in queue.indices -> activeIndex
                removeIndex < activeIndex -> activeIndex - 1
                else -> activeIndex
            }
            return QueueRemovalResult(
                queue = mutable,
                activeIndex = newActive,
                removedItem = removed,
                removedIndex = removeIndex
            )
        }

        internal fun restoreQueueItemInList(
            queue: List<MediaItemModel>,
            activeIndex: Int,
            item: MediaItemModel,
            originalIndex: Int
        ): QueueMoveResult {
            val insertAt = originalIndex.coerceIn(0, queue.size)
            val mutable = queue.toMutableList()
            mutable.add(insertAt, item)
            val newActive = if (activeIndex >= 0 && insertAt <= activeIndex) {
                activeIndex + 1
            } else {
                activeIndex
            }
            return QueueMoveResult(queue = mutable, activeIndex = newActive)
        }

        internal fun nextFallbackDecoder(current: DecoderMode): DecoderMode? = when (current) {
            DecoderMode.HW -> DecoderMode.HW_PLUS
            DecoderMode.HW_PLUS -> DecoderMode.SW
            DecoderMode.SW -> null
        }

        internal fun formatFriendlyError(error: PlaybackException, decoderMode: DecoderMode): String {
            return formatFriendlyErrorCode(
                errorCode = error.errorCode,
                errorCodeName = error.errorCodeName,
                fallbackMessage = error.localizedMessage,
                decoderMode = decoderMode
            )
        }

        internal fun formatFriendlyErrorCode(
            errorCode: Int,
            errorCodeName: String,
            fallbackMessage: String?,
            decoderMode: DecoderMode
        ): String {
            return when (errorCode) {
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                    "Decoder error (${decoderMode.shortLabel}). This codec or resolution may exceed device hardware capabilities. Try HW+ or SW."
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                    "Network stream unreachable ($errorCodeName). Check the URL or Wi-Fi connection."
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
                PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                    "Media file is missing or storage permission was revoked."
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                    "Unsupported or corrupted media format on this device."
                else -> fallbackMessage ?: "Playback failed ($errorCodeName)"
            }
        }
    }
}

@OptIn(UnstableApi::class)
private class RoutingDataSource(
    private val defaultFactory: DataSource.Factory,
    private val smbFactory: DataSource.Factory
) : DataSource {
    private var active: DataSource? = null
    private val listeners = mutableListOf<androidx.media3.datasource.TransferListener>()

    override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
        listeners.add(transferListener)
        active?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
        val source = if (dataSpec.uri.scheme.equals("smb", ignoreCase = true)) {
            smbFactory.createDataSource()
        } else {
            defaultFactory.createDataSource()
        }
        listeners.forEach { source.addTransferListener(it) }
        active = source
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        return active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
    }

    override fun getUri(): Uri? = active?.uri

    override fun close() {
        runCatching { active?.close() }
        active = null
    }
}
