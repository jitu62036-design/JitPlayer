package com.example

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.exoplayer.SeekParameters
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AuraDatabase
import com.example.data.prefs.UserPreferencesRepository
import com.example.player.HoldGestureMode
import com.example.player.PlaybackController
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.theme.AuraPlayTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VideoPlayerGestureTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AuraDatabase
    private lateinit var prefs: UserPreferencesRepository
    private lateinit var controller: PlaybackController

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AuraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = UserPreferencesRepository(context)
        controller = PlaybackController(context, db.auraDao(), prefs)
    }

    @After
    fun tearDown() {
        controller.release()
        ShadowLooper.idleMainLooper()
        db.close()
    }

    @Test
    fun portraitMode_controlsHiddenAndVisible_longPressWorksWithJitterAndRestoresState() {
        val player = controller.getOrCreatePlayer()
        controller.setPlaybackSpeed(1.25f)

        composeRule.setContent {
            AuraPlayTheme {
                Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                    VideoPlayerScreen(
                        controller = controller,
                        isInPipMode = false,
                        onBack = {},
                        onSwitchToBackgroundAudio = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // A. Controls VISIBLE: hold RIGHT side with tiny natural thumb jitter (must NOT trigger swipe seek)
        composeRule.onNodeWithTag("video_play_pause_button").assertIsDisplayed()
        composeRule.onNodeWithTag("video_gesture_surface").performTouchInput {
            down(Offset(width * 0.80f, height * 0.35f))
            moveBy(Offset(6f, -5f))
        }
        composeRule.mainClock.advanceTimeBy(460L)
        ShadowLooper.idleMainLooper(460L, TimeUnit.MILLISECONDS)
        composeRule.waitForIdle()

        assertEquals(HoldGestureMode.FORWARD_2X, controller.uiState.value.holdGestureMode)
        assertEquals(2.0f, player.playbackParameters.speed, 0.01f)
        composeRule.onNodeWithTag("hold_forward_indicator").assertIsDisplayed()
        composeRule.onNodeWithText("⏩ 2× Forward").assertIsDisplayed()

        // Release immediately cancels and restores speed
        composeRule.onNodeWithTag("video_gesture_surface").performTouchInput {
            up()
        }
        composeRule.mainClock.advanceTimeBy(50L)
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()

        assertEquals(HoldGestureMode.NONE, controller.uiState.value.holdGestureMode)
        assertEquals(1.25f, player.playbackParameters.speed, 0.01f)
        composeRule.onNodeWithTag("hold_forward_indicator").assertDoesNotExist()
        // Controls must still be visible (releasing hold must not trigger single-tap toggle)
        composeRule.onNodeWithTag("video_play_pause_button").assertIsDisplayed()

        // B. Tap to hide controls, verify hidden
        composeRule.onNodeWithTag("video_gesture_surface").performTouchInput {
            down(Offset(width * 0.25f, height * 0.30f))
            advanceEventTime(50L)
            up()
        }
        composeRule.mainClock.advanceTimeBy(400L)
        ShadowLooper.idleMainLooper(400L, TimeUnit.MILLISECONDS)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("video_play_pause_button").assertDoesNotExist()

        // C. Controls HIDDEN: long-press LEFT side -> 2x Rewind
        composeRule.onNodeWithTag("video_gesture_surface").performTouchInput {
            down(Offset(width * 0.20f, height * 0.50f))
            moveBy(Offset(-4f, 5f))
        }
        composeRule.mainClock.advanceTimeBy(460L)
        ShadowLooper.idleMainLooper(460L, TimeUnit.MILLISECONDS)
        composeRule.waitForIdle()

        assertEquals(HoldGestureMode.REWIND_2X, controller.uiState.value.holdGestureMode)
        assertFalse(player.playWhenReady)
        composeRule.onNodeWithTag("hold_rewind_indicator").assertIsDisplayed()
        composeRule.onNodeWithText("⏪ 2× Rewind").assertIsDisplayed()

        composeRule.onNodeWithTag("video_gesture_surface").performTouchInput {
            up()
        }
        composeRule.mainClock.advanceTimeBy(50L)
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()

        assertEquals(HoldGestureMode.NONE, controller.uiState.value.holdGestureMode)
        assertEquals(1.25f, player.playbackParameters.speed, 0.01f)
        composeRule.onNodeWithTag("hold_rewind_indicator").assertDoesNotExist()
        composeRule.onNodeWithTag("video_play_pause_button").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w800dp-h360dp-land")
    fun landscapeMode_leftAndRightHalves_doubleTapAndLockWorkWithoutConflicts() {
        val player = controller.getOrCreatePlayer()

        composeRule.setContent {
            AuraPlayTheme {
                Box(modifier = Modifier.size(width = 800.dp, height = 360.dp)) {
                    VideoPlayerScreen(
                        controller = controller,
                        isInPipMode = false,
                        onBack = {},
                        onSwitchToBackgroundAudio = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Landscape right half (x = 75% of 800dp = 600dp, well right of portrait width 360dp!)
        composeRule.onNodeWithTag("video_gesture_surface").performTouchInput {
            down(Offset(width * 0.78f, height * 0.50f))
        }
        composeRule.mainClock.advanceTimeBy(460L)
        ShadowLooper.idleMainLooper(460L, TimeUnit.MILLISECONDS)
        composeRule.waitForIdle()

        assertEquals(HoldGestureMode.FORWARD_2X, controller.uiState.value.holdGestureMode)
        assertEquals(2.0f, player.playbackParameters.speed, 0.01f)
        composeRule.onNodeWithTag("hold_forward_indicator").assertIsDisplayed()

        composeRule.onNodeWithTag("video_gesture_surface").performTouchInput {
            up()
        }
        composeRule.mainClock.advanceTimeBy(50L)
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()
        assertEquals(HoldGestureMode.NONE, controller.uiState.value.holdGestureMode)

        // Landscape left half
        composeRule.onNodeWithTag("video_gesture_surface").performTouchInput {
            down(Offset(width * 0.22f, height * 0.50f))
        }
        composeRule.mainClock.advanceTimeBy(460L)
        ShadowLooper.idleMainLooper(460L, TimeUnit.MILLISECONDS)
        composeRule.waitForIdle()

        assertEquals(HoldGestureMode.REWIND_2X, controller.uiState.value.holdGestureMode)
        composeRule.onNodeWithTag("hold_rewind_indicator").assertIsDisplayed()

        composeRule.onNodeWithTag("video_gesture_surface").performTouchInput {
            up()
        }
        composeRule.mainClock.advanceTimeBy(50L)
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()
        assertEquals(HoldGestureMode.NONE, controller.uiState.value.holdGestureMode)

        // Double tap still works cleanly in landscape without activating hold
        composeRule.onNodeWithTag("video_gesture_surface").performTouchInput {
            down(Offset(width * 0.80f, height * 0.50f))
            advanceEventTime(40L)
            up()
            advanceEventTime(90L)
            down(Offset(width * 0.80f, height * 0.50f))
            advanceEventTime(40L)
            up()
        }
        composeRule.mainClock.advanceTimeBy(120L)
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("+10s").assertIsDisplayed()
        assertEquals(HoldGestureMode.NONE, controller.uiState.value.holdGestureMode)

        // Lock screen disables long-press hold gestures completely
        composeRule.onNodeWithTag("lock_screen_button").performTouchInput {
            down(center)
            advanceEventTime(40L)
            up()
        }
        composeRule.mainClock.advanceTimeBy(100L)
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("video_gesture_surface").performTouchInput {
            down(Offset(width * 0.80f, height * 0.50f))
        }
        composeRule.mainClock.advanceTimeBy(500L)
        ShadowLooper.idleMainLooper(500L, TimeUnit.MILLISECONDS)
        composeRule.waitForIdle()
        assertEquals(HoldGestureMode.NONE, controller.uiState.value.holdGestureMode)
        composeRule.onNodeWithTag("hold_forward_indicator").assertDoesNotExist()
    }

    @Test
    fun realExoPlayer_forward2xAndContinuousRewind2xChangeActualPlaybackPositionAndRestore() {
        val wavFile = createSilentWavFile(File(context.cacheDir, "sample_20s.wav"), durationSeconds = 20)
        val player = controller.getOrCreatePlayer()
        // Prepare real ExoPlayer directly with the local 20s WAV item so Robolectric avoids unmocked Service bind
        player.setMediaItem(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(wavFile)))
        player.prepare()
        player.playWhenReady = true

        // Wait for ExoPlayer to prepare the local media item
        waitUntil(timeoutMs = 3_000L) {
            ShadowLooper.idleMainLooper(50L, TimeUnit.MILLISECONDS)
            player.playbackState == Player.STATE_READY
        }
        assertEquals(Player.STATE_READY, player.playbackState)

        // Seek to 12,000ms (12s) and set baseline speed to 1.0x
        controller.seekTo(12_000L)
        controller.setPlaybackSpeed(1.0f)
        ShadowLooper.idleMainLooper(150L, TimeUnit.MILLISECONDS)
        val posBeforeRewind = player.currentPosition
        assertTrue("Expected player near 12s before rewind, was $posBeforeRewind", posBeforeRewind >= 10_500L)

        // Start 2x REWIND and let real wall-clock + looper run ~800ms -> should rewind ~1,600ms
        controller.startTemporaryHoldGesture(HoldGestureMode.REWIND_2X)
        assertEquals(HoldGestureMode.REWIND_2X, controller.uiState.value.holdGestureMode)
        assertFalse(player.playWhenReady)
        assertEquals(SeekParameters.CLOSEST_SYNC, player.seekParameters)

        repeat(6) {
            Thread.sleep(150L)
            ShadowLooper.idleMainLooper(150L, TimeUnit.MILLISECONDS)
        }

        val rewoundUiPos = controller.uiState.value.positionMs
        val rewoundPlayerPos = player.currentPosition
        assertTrue(
            "Expected continuous 2x rewind to move UI position backward (< ${posBeforeRewind - 700L}), got $rewoundUiPos",
            rewoundUiPos < posBeforeRewind - 700L
        )
        assertTrue(
            "Expected continuous 2x rewind to seek ExoPlayer backward (< $posBeforeRewind), got $rewoundPlayerPos",
            rewoundPlayerPos < posBeforeRewind
        )

        // Stop 2x REWIND -> restores SeekParameters.DEFAULT, playbackSpeed 1.0f, and playWhenReady = true
        controller.stopTemporaryHoldGesture()
        ShadowLooper.idleMainLooper(100L, TimeUnit.MILLISECONDS)
        assertEquals(HoldGestureMode.NONE, controller.uiState.value.holdGestureMode)
        assertEquals(SeekParameters.DEFAULT, player.seekParameters)
        assertEquals(1.0f, player.playbackParameters.speed, 0.01f)
        assertTrue(player.playWhenReady)

        // Pause playback, then hold RIGHT (2x FORWARD) -> plays at 2.0f and moves forward, then re-pauses on release
        controller.pause()
        ShadowLooper.idleMainLooper(100L, TimeUnit.MILLISECONDS)
        val posBeforeForward = player.currentPosition

        controller.startTemporaryHoldGesture(HoldGestureMode.FORWARD_2X)
        assertEquals(HoldGestureMode.FORWARD_2X, controller.uiState.value.holdGestureMode)
        assertEquals(2.0f, player.playbackParameters.speed, 0.01f)
        assertTrue(player.playWhenReady)

        repeat(6) {
            Thread.sleep(120L)
            ShadowLooper.idleMainLooper(120L, TimeUnit.MILLISECONDS)
        }
        val forwardedPos = player.currentPosition
        assertTrue(
            "Expected 2x forward to advance actual ExoPlayer position (> $posBeforeForward), got $forwardedPos",
            forwardedPos > posBeforeForward
        )

        controller.stopTemporaryHoldGesture()
        ShadowLooper.idleMainLooper(100L, TimeUnit.MILLISECONDS)
        assertEquals(HoldGestureMode.NONE, controller.uiState.value.holdGestureMode)
        assertEquals(1.0f, player.playbackParameters.speed, 0.01f)
        assertFalse("Original paused state should be restored on release", player.playWhenReady)
    }

    private fun waitUntil(timeoutMs: Long, predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (predicate()) return
            Thread.sleep(25L)
        }
    }

    private fun createSilentWavFile(target: File, durationSeconds: Int): File {
        val sampleRate = 8_000
        val channels = 1
        val bitsPerSample = 16
        val numSamples = sampleRate * durationSeconds
        val dataSize = numSamples * channels * (bitsPerSample / 8)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(sampleRate * channels * (bitsPerSample / 8))
            putShort((channels * (bitsPerSample / 8)).toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray())
            putInt(dataSize)
        }.array()

        FileOutputStream(target).use { out ->
            out.write(header)
            out.write(ByteArray(dataSize))
        }
        return target
    }
}
