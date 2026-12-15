package com.example.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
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
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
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
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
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
    val isBackgroundAudioMode: Boolean = false
)

@OptIn(UnstableApi::class)
class PlaybackController(
    private val context: Context,
    private val dao: AuraDao,
    private val prefs: UserPreferencesRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val audioEffects = AudioEffectsManager()

    private var exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private var progressJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var externalCues: List<SubtitleCue> = emptyList()
    private var embeddedCueText: String = ""
    private var currentDecoderMode: DecoderMode = DecoderMode.HW_PLUS
    private var resumeEnabled: Boolean = true
    private var backgroundEnabled: Boolean = true
    private var smbServerCache: Map<Long, SmbServerEntity> = emptyMap()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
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
                smbServerCache = servers.associateBy { it.id }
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
    }

    fun getOrCreatePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        return buildExoPlayer(currentDecoderMode).also {
            exoPlayer = it
            startProgressTicker()
        }
    }

    private fun buildExoPlayer(mode: DecoderMode): ExoPlayer {
        val renderersFactory = AuraRenderersFactory(context, mode)

        // Optimized RAM & battery load control
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 8_000,
                /* maxBufferMs = */ 35_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent("AuraPlay/1.0 (Android; Media3)")

        val defaultFactory = DefaultDataSource.Factory(context, httpFactory)
        val smbFactory = SmbDataSource.Factory { id ->
            smbServerCache[id] ?: runBlocking(Dispatchers.IO) { dao.getSmbServerById(id) }
        }

        val routingDataSourceFactory = DataSource.Factory {
            RoutingDataSource(defaultFactory, smbFactory)
        }

        val mediaSourceFactory = DefaultMediaSourceFactory(context)
            .setDataSourceFactory(routingDataSourceFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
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
            if (!isPlaying) {
                persistCurrentPosition()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _uiState.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = exoPlayer?.duration?.coerceAtLeast(0L) ?: it.durationMs
                )
            }
            if (playbackState == Player.STATE_READY) {
                exoPlayer?.audioSessionId?.takeIf { id -> id > 0 }?.let {
                    audioEffects.attachToSession(it)
                }
                refreshTracks()
            } else if (playbackState == Player.STATE_ENDED) {
                if (_uiState.value.sleepAfterCurrentTrack) {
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
                externalCues = emptyList()
                embeddedCueText = ""
                _uiState.update {
                    it.copy(
                        currentItem = nextModel,
                        currentQueueIndex = idx,
                        externalSubtitleName = null,
                        activeSubtitleText = "",
                        errorMessage = null
                    )
                }
                refreshTracks()
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshTracks()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _uiState.update {
                it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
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
            val hint = when (error.errorCode) {
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED ->
                    "Decoder error (${currentDecoderMode.shortLabel}). Try switching decoder to HW+ or SW."
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "Network connection failed. Verify the stream URL or LAN connection."
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
                    "Container or codec unsupported on this device."
                else -> error.localizedMessage ?: "Playback failed (${error.errorCodeName})"
            }
            _uiState.update { it.copy(errorMessage = hint, isBuffering = false, isPlaying = false) }
        }
    }

    fun playMedia(
        item: MediaItemModel,
        queue: List<MediaItemModel> = listOf(item),
        startAsBackgroundAudio: Boolean = false
    ) {
        scope.launch {
            ensureServiceStarted()
            val player = getOrCreatePlayer()
            val effectiveQueue = if (queue.any { it.uri == item.uri }) queue else listOf(item)
            val startIndex = effectiveQueue.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)

            val savedPosition = if (resumeEnabled && !item.isPrivate && !item.isNetwork) {
                val history = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    dao.getHistoryByUri(item.uri)
                }
                if (history != null && history.durationMs > 0 && history.lastPositionMs < history.durationMs - 5_000L) {
                    history.lastPositionMs
                } else 0L
            } else 0L

            externalCues = emptyList()
            embeddedCueText = ""

            val mediaItems = effectiveQueue.map { toMedia3Item(it) }
            player.setMediaItems(mediaItems, startIndex, savedPosition)
            player.prepare()
            player.playWhenReady = true

            _uiState.update {
                it.copy(
                    currentItem = item,
                    queue = effectiveQueue,
                    currentQueueIndex = startIndex,
                    positionMs = savedPosition,
                    durationMs = item.durationMs,
                    externalSubtitleName = null,
                    activeSubtitleText = "",
                    errorMessage = null,
                    isBackgroundAudioMode = startAsBackgroundAudio || item.mediaType == MediaType.AUDIO
                )
            }
            persistCurrentPosition()
        }
    }

    fun playQueueIndex(index: Int) {
        val player = exoPlayer ?: return
        if (index in _uiState.value.queue.indices) {
            player.seekToDefaultPosition(index)
            player.playWhenReady = true
        }
    }

    fun switchDecoderMode(newMode: DecoderMode) {
        if (newMode == currentDecoderMode && exoPlayer != null) return
        val previous = exoPlayer
        val wasPlaying = previous?.isPlaying ?: false
        val currentPos = previous?.currentPosition ?: _uiState.value.positionMs
        val currentIdx = previous?.currentMediaItemIndex ?: _uiState.value.currentQueueIndex.coerceAtLeast(0)
        val speed = _uiState.value.playbackSpeed
        val queue = _uiState.value.queue

        currentDecoderMode = newMode
        _uiState.update { it.copy(decoderMode = newMode, errorMessage = null) }

        previous?.removeListener(playerListener)
        previous?.release()

        val rebuilt = buildExoPlayer(newMode)
        exoPlayer = rebuilt
        mediaSession?.player = rebuilt

        if (queue.isNotEmpty()) {
            rebuilt.setMediaItems(queue.map { toMedia3Item(it) }, currentIdx.coerceIn(0, queue.lastIndex), currentPos)
            rebuilt.playbackParameters = PlaybackParameters(speed)
            rebuilt.prepare()
            rebuilt.playWhenReady = wasPlaying
        }
    }

    fun togglePlayPause() {
        val player = exoPlayer ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.play()
        }
    }

    fun pause() {
        exoPlayer?.pause()
    }

    fun seekTo(positionMs: Long) {
        val player = exoPlayer ?: return
        val maxDur = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, maxDur)
        player.seekTo(target)
        _uiState.update { it.copy(positionMs = target) }
        updateRenderedSubtitle()
    }

    fun seekBy(deltaMs: Long) {
        val current = exoPlayer?.currentPosition ?: _uiState.value.positionMs
        seekTo(current + deltaMs)
    }

    fun skipNext() {
        val player = exoPlayer ?: return
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
        }
    }

    fun skipPrevious() {
        val player = exoPlayer ?: return
        if (player.currentPosition > 3_500L) {
            player.seekTo(0L)
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        exoPlayer?.playbackParameters = PlaybackParameters(clamped)
        _uiState.update { it.copy(playbackSpeed = clamped) }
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
        exoPlayer?.shuffleModeEnabled = next
        _uiState.update { it.copy(shuffleEnabled = next) }
    }

    fun cycleRepeatMode() {
        val next = when (_uiState.value.repeatMode) {
            RepeatModeState.OFF -> RepeatModeState.ALL
            RepeatModeState.ALL -> RepeatModeState.ONE
            RepeatModeState.ONE -> RepeatModeState.OFF
        }
        exoPlayer?.repeatMode = when (next) {
            RepeatModeState.OFF -> Player.REPEAT_MODE_OFF
            RepeatModeState.ONE -> Player.REPEAT_MODE_ONE
            RepeatModeState.ALL -> Player.REPEAT_MODE_ALL
        }
        _uiState.update { it.copy(repeatMode = next) }
    }

    fun setBackgroundAudioMode(enabled: Boolean) {
        _uiState.update { it.copy(isBackgroundAudioMode = enabled) }
    }

    fun onVideoScreenClosed() {
        persistCurrentPosition()
        val state = _uiState.value
        if (!backgroundEnabled && state.currentItem?.mediaType == MediaType.VIDEO && !state.isBackgroundAudioMode) {
            exoPlayer?.pause()
        }
    }

    fun selectAudioTrack(groupIndex: Int, trackIndex: Int) {
        val player = exoPlayer ?: return
        val groups = player.currentTracks.groups
        val group = groups.getOrNull(groupIndex) ?: return
        val override = TrackSelectionOverride(group.mediaTrackGroup, listOf(trackIndex))
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setOverrideForType(override)
            .build()
        refreshTracks()
    }

    fun selectEmbeddedSubtitle(groupIndex: Int?, trackIndex: Int?) {
        val player = exoPlayer ?: return
        externalCues = emptyList()
        _uiState.update { it.copy(externalSubtitleName = null) }

        val builder = player.trackSelectionParameters.buildUpon()
        if (groupIndex == null || trackIndex == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            embeddedCueText = ""
        } else {
            val group = player.currentTracks.groups.getOrNull(groupIndex)
            if (group != null) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(trackIndex)))
            }
        }
        player.trackSelectionParameters = builder.build()
        refreshTracks()
        updateRenderedSubtitle()
    }

    fun loadExternalSubtitle(uri: Uri, displayName: String) {
        scope.launch(Dispatchers.IO) {
            val parsed = SubtitleParserEngine.parseFromUri(context, uri, displayName)
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                externalCues = parsed
                embeddedCueText = ""
                exoPlayer?.let { p ->
                    p.trackSelectionParameters = p.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                }
                _uiState.update {
                    it.copy(
                        externalSubtitleName = if (parsed.isNotEmpty()) displayName else "No cues found in $displayName"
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
                exoPlayer?.pause()
                _uiState.update { it.copy(sleepTimerRemainingSec = null) }
            }
        }
    }

    fun setSleepAfterCurrentTrack(enabled: Boolean) {
        sleepTimerJob?.cancel()
        _uiState.update { it.copy(sleepTimerRemainingSec = null, sleepAfterCurrentTrack = enabled) }
    }

    fun stopAndClear() {
        persistCurrentPosition()
        sleepTimerJob?.cancel()
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()
        externalCues = emptyList()
        embeddedCueText = ""
        _uiState.update {
            PlaybackUiState(
                decoderMode = currentDecoderMode,
                subtitleStyle = it.subtitleStyle
            )
        }
    }

    private fun refreshTracks() {
        val player = exoPlayer ?: return
        val audioList = mutableListOf<AudioTrackInfo>()
        val subList = mutableListOf<SubtitleTrackInfo>()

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

        _uiState.update { it.copy(audioTracks = audioList, subtitleTracks = subList) }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            var persistTick = 0
            while (isActive) {
                val p = exoPlayer
                if (p != null) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.coerceAtLeast(0L)
                    val buf = p.bufferedPosition.coerceAtLeast(0L)
                    _uiState.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = if (dur > 0) dur else it.durationMs,
                            bufferedPositionMs = buf
                        )
                    }
                    updateRenderedSubtitle(pos)
                    if (p.isPlaying) {
                        persistTick++
                        if (persistTick >= 10) { // ~2.5s interval
                            persistTick = 0
                            persistCurrentPosition()
                        }
                    }
                }
                delay(250L)
            }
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
        val dur = exoPlayer?.duration?.takeIf { it > 0 } ?: item.durationMs
        scope.launch(Dispatchers.IO) {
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

    private fun ensureServiceStarted() {
        runCatching {
            val intent = Intent(context, AuraPlaybackService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }
    }

    fun release() {
        persistCurrentPosition()
        progressJob?.cancel()
        sleepTimerJob?.cancel()
        audioEffects.release()
        exoPlayer?.release()
        exoPlayer = null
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
        active?.close()
        active = null
    }
}
