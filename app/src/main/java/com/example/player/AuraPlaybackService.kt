package com.example.player

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.AuraPlayApplication
import com.example.MainActivity
import com.example.R

/**
 * Background playback & lock-screen control service backed by Media3 [MediaSessionService].
 *
 * Foreground promotion is managed automatically by Media3's [DefaultMediaNotificationProvider]
 * whenever playback transitions to active play state, preventing Android 12-16
 * ForegroundServiceDidNotStartInTimeException and ForegroundServiceStartNotAllowedException.
 */
@OptIn(UnstableApi::class)
class AuraPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as? AuraPlayApplication
        if (app == null) {
            stopSelf()
            return
        }

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(PLAYBACK_CHANNEL_ID)
            .setChannelName(R.string.app_name)
            .build()
        setMediaNotificationProvider(notificationProvider)

        val controller = app.playbackController
        val player = controller.getOrCreatePlayer()
        val sessionIntent = PendingIntent.getActivity(
            this,
            SESSION_ACTIVITY_REQUEST_CODE,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = runCatching {
            MediaSession.Builder(this, player)
                .setId(SESSION_ID)
                .setSessionActivity(sessionIntent)
                .build()
        }.onFailure { err ->
            Log.e(TAG, "Failed to build MediaSession: ${err.message}", err)
        }.getOrNull()

        mediaSession?.let { controller.bindMediaSession(it) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val app = application as? AuraPlayApplication
        val controller = app?.playbackController
        val player = mediaSession?.player
        val keepRunning = player != null &&
            player.playWhenReady &&
            player.mediaItemCount > 0 &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE &&
            controller?.shouldContinueInBackground() == true

        if (!keepRunning) {
            runCatching { player?.pause() }
            stopSelf()
        }
    }

    override fun onDestroy() {
        val controller = (application as? AuraPlayApplication)?.playbackController
        controller?.bindMediaSession(null)
        runCatching { mediaSession?.release() }
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AuraPlaybackService"
        private const val SESSION_ID = "auraplay_media_session"
        private const val PLAYBACK_CHANNEL_ID = "auraplay_media_playback"
        private const val SESSION_ACTIVITY_REQUEST_CODE = 1001
    }
}
