package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.data.model.RepeatModeState
import com.example.data.model.ThemeMode
import com.example.player.PlaybackController
import com.example.ui.screens.AudioQuickControlsRow
import com.example.ui.screens.AudioVolumeSliderCard
import com.example.ui.screens.MediaVolumeController
import com.example.ui.screens.UpNextCard
import com.example.ui.screens.formatSpeedBadge
import com.example.ui.theme.AuraPlayTheme
import androidx.compose.ui.graphics.Color
import com.example.util.ArtworkColorPalette
import com.example.util.ArtworkPaletteExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AudioPlayerRedesignTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun resolveNextQueueIndex_handlesSingleEndRepeatOffRepeatAll() {
        // Empty or single-track queue -> no upcoming track
        assertNull(PlaybackController.resolveNextQueueIndex(queueSize = 0, currentIndex = 0, repeatMode = RepeatModeState.OFF))
        assertNull(PlaybackController.resolveNextQueueIndex(queueSize = 1, currentIndex = 0, repeatMode = RepeatModeState.OFF))
        assertNull(PlaybackController.resolveNextQueueIndex(queueSize = 1, currentIndex = 0, repeatMode = RepeatModeState.ALL))

        // Middle of queue -> next sequential item
        assertEquals(1, PlaybackController.resolveNextQueueIndex(queueSize = 3, currentIndex = 0, repeatMode = RepeatModeState.OFF))
        assertEquals(2, PlaybackController.resolveNextQueueIndex(queueSize = 3, currentIndex = 1, repeatMode = RepeatModeState.OFF))

        // End of queue -> null when OFF/ONE, wrap to 0 when ALL
        assertNull(PlaybackController.resolveNextQueueIndex(queueSize = 3, currentIndex = 2, repeatMode = RepeatModeState.OFF))
        assertNull(PlaybackController.resolveNextQueueIndex(queueSize = 3, currentIndex = 2, repeatMode = RepeatModeState.ONE))
        assertEquals(0, PlaybackController.resolveNextQueueIndex(queueSize = 3, currentIndex = 2, repeatMode = RepeatModeState.ALL))
    }

    @Test
    fun formatSpeedBadge_formatsCommonAndCustomSpeedsCleanly() {
        assertEquals("1.0×", formatSpeedBadge(1.0f))
        assertEquals("1.5×", formatSpeedBadge(1.5f))
        assertEquals("1.25×", formatSpeedBadge(1.25f))
        assertEquals("2.0×", formatSpeedBadge(2.0f))
    }

    @Test
    fun quickControlsRow_displaysAllFourControlsAndTriggersCallbacks() {
        var shuffleEnabled by mutableStateOf(false)
        var eqOpened by mutableStateOf(false)
        var sleepOpened by mutableStateOf(false)
        var speedOpened by mutableStateOf(false)
        var speed by mutableFloatStateOf(1.0f)

        composeRule.setContent {
            AuraPlayTheme(themeMode = ThemeMode.AMOLED) {
                Box(modifier = Modifier.size(width = 390.dp, height = 100.dp)) {
                    AudioQuickControlsRow(
                        shuffleEnabled = shuffleEnabled,
                        equalizerEnabled = true,
                        sleepTimerRemainingSec = null,
                        sleepAfterCurrentTrack = false,
                        playbackSpeed = speed,
                        palette = ArtworkColorPalette.AmoledDefault,
                        onToggleShuffle = { shuffleEnabled = !shuffleEnabled },
                        onOpenEqualizer = { eqOpened = true },
                        onOpenSleepTimer = { sleepOpened = true },
                        onOpenSpeed = { speedOpened = true }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("audio_quick_shuffle_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("audio_quick_equalizer_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("audio_quick_sleep_timer_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("audio_quick_speed_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("1.0×").assertIsDisplayed()
        composeRule.onNodeWithText("Shuffle").assertIsDisplayed()
        composeRule.onNodeWithText("Equalizer").assertIsDisplayed()
        composeRule.onNodeWithText("Sleep Timer").assertIsDisplayed()
        composeRule.onNodeWithText("Speed").assertIsDisplayed()

        assertTrue(shuffleEnabled)
        assertTrue(eqOpened)
        assertTrue(sleepOpened)
        assertTrue(speedOpened)
    }

    @Test
    fun volumeSliderCard_updatesPercentageAndSupportsMuteToggle() {
        val volumeController = MediaVolumeController(audioManager = null)
        volumeController.applyVolumeFraction(0.56f)

        composeRule.setContent {
            AuraPlayTheme(themeMode = ThemeMode.AMOLED) {
                Box(modifier = Modifier.size(width = 390.dp, height = 80.dp)) {
                    AudioVolumeSliderCard(
                        volumeController = volumeController,
                        palette = ArtworkColorPalette.AmoledDefault
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("audio_volume_slider").assertIsDisplayed()
        composeRule.onNodeWithText("56%").assertIsDisplayed()

        // Mute toggles volume to 0%
        composeRule.onNodeWithTag("audio_volume_mute_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("0%").assertIsDisplayed()

        // Unmute restores previous volume (56%)
        composeRule.onNodeWithTag("audio_volume_mute_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("56%").assertIsDisplayed()
    }

    @Test
    fun upNextCard_showsNextSongMetadataAndTriggersQueueClick() {
        var queueOpened = false
        val nextTrack = MediaItemModel(
            id = "aud_2",
            uri = "content://media/external/audio/media/2",
            title = "Dil Ke Paas",
            displayName = "Dil Ke Paas.mp3",
            mediaType = MediaType.AUDIO,
            artist = "Arijit Singh",
            album = "Hits",
            durationMs = 240_000L
        )

        composeRule.setContent {
            AuraPlayTheme(themeMode = ThemeMode.AMOLED) {
                Box(modifier = Modifier.size(width = 390.dp, height = 140.dp)) {
                    UpNextCard(
                        nextItem = nextTrack,
                        palette = ArtworkColorPalette.AmoledDefault,
                        onClick = { queueOpened = true }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("audio_up_next_card").assertIsDisplayed()
        composeRule.onNodeWithText("UP NEXT").assertIsDisplayed()
        composeRule.onNodeWithText("Dil Ke Paas").assertIsDisplayed()
        composeRule.onNodeWithText("Arijit Singh").assertIsDisplayed()

        composeRule.onNodeWithTag("audio_up_next_card").performClick()
        assertTrue(queueOpened)
    }

    @Test
    fun artworkPalette_adaptsPerTrackAndPreservesAmoledBlackBottom() {
        val warmRedPixels = IntArray(400) { 0xFFD9381E.toInt() }
        val coolTealPixels = IntArray(400) { 0xFF00A896.toInt() }

        val warmPalette = ArtworkPaletteExtractor.extractFromPixels(warmRedPixels)
        val coolPalette = ArtworkPaletteExtractor.extractFromPixels(coolTealPixels)

        assertTrue(warmPalette.isArtworkDerived)
        assertTrue(coolPalette.isArtworkDerived)
        assertEquals(Color.Black, warmPalette.backgroundBottom)
        assertEquals(Color.Black, coolPalette.backgroundBottom)
        assertNotEquals(warmPalette.accentColor, coolPalette.accentColor)
        assertNotEquals(warmPalette.accentColor, ArtworkColorPalette.AmoledDefault.accentColor)

        val customFallback = ArtworkPaletteExtractor.fromAccentColor(Color(0xFFE11D48))
        assertFalse(customFallback.isArtworkDerived)
        assertEquals(Color.Black, customFallback.backgroundBottom)
        assertNotEquals(customFallback.accentColor, ArtworkColorPalette.AmoledDefault.accentColor)
    }

    @Test
    fun artworkPalette_extractsVibrantSubjectOverDarkEdgesAndAvoidsBlueOnMonochrome() {
        // Dark edges + smaller vibrant amber/gold focal subject (typical song thumbnail)
        val pixels = IntArray(400) { idx ->
            if (idx % 4 == 0) 0xFFF59E0B.toInt() else 0xFF141414.toInt()
        }
        val palette = ArtworkPaletteExtractor.extractFromPixels(pixels)
        assertTrue(palette.isArtworkDerived)
        assertTrue("Expected warm amber/gold red > blue channel", palette.accentColor.red > palette.accentColor.blue)

        // Pure grayscale/monochrome artwork should stay neutral silver (not blue)
        val grayPixels = IntArray(400) { idx -> if (idx % 2 == 0) 0xFF222222.toInt() else 0xFFCCCCCC.toInt() }
        val monoPalette = ArtworkPaletteExtractor.extractFromPixels(grayPixels)
        assertTrue(monoPalette.isArtworkDerived)
        val channelSpread = maxOf(
            kotlin.math.abs(monoPalette.accentColor.red - monoPalette.accentColor.green),
            kotlin.math.abs(monoPalette.accentColor.green - monoPalette.accentColor.blue),
            kotlin.math.abs(monoPalette.accentColor.red - monoPalette.accentColor.blue)
        )
        assertTrue("Expected neutral monochrome accent without blue cast, spread=$channelSpread", channelSpread < 0.12f)
    }

    @Test
    fun adaptiveLayout_preservesAspectRatioAndDistributesSpaceEvenly() {
        val rect = com.example.ui.screens.AudioPlayerLayoutMath.compute(
            screenWidthDp = 390f,
            screenHeightDp = 780f,
            horizontalPaddingDp = 20f,
            rawAspectRatio = 16f / 9f,
            hasNextItem = true
        )
        val square = com.example.ui.screens.AudioPlayerLayoutMath.compute(
            screenWidthDp = 390f,
            screenHeightDp = 780f,
            horizontalPaddingDp = 20f,
            rawAspectRatio = 1f,
            hasNextItem = true
        )
        val portrait = com.example.ui.screens.AudioPlayerLayoutMath.compute(
            screenWidthDp = 390f,
            screenHeightDp = 780f,
            horizontalPaddingDp = 20f,
            rawAspectRatio = 0.75f,
            hasNextItem = true
        )

        // Exact aspect ratio preserved with zero cropping/stretching
        assertEquals(16f / 9f, rect.artworkWidthDp / rect.artworkHeightDp, 0.02f)
        assertEquals(1f, square.artworkWidthDp / square.artworkHeightDp, 0.02f)
        assertEquals(0.75f, portrait.artworkWidthDp / portrait.artworkHeightDp, 0.02f)

        // Rectangular artwork distributes extra vertical room across sections instead of one giant gap
        assertTrue(rect.gapArtToInfoDp > square.gapArtToInfoDp)
        assertTrue(rect.gapControlsToQuickDp > square.gapControlsToQuickDp)
        assertTrue(rect.gapControlsToQuickDp <= 32f)
        assertTrue(!rect.needsScroll)
        assertTrue(!square.needsScroll)
        assertTrue(!portrait.needsScroll)

        // Compact phone still fits cleanly without excessive dead space
        val compactRect = com.example.ui.screens.AudioPlayerLayoutMath.compute(
            screenWidthDp = 360f,
            screenHeightDp = 640f,
            horizontalPaddingDp = 16f,
            rawAspectRatio = 16f / 9f,
            hasNextItem = true
        )
        assertEquals(16f / 9f, compactRect.artworkWidthDp / compactRect.artworkHeightDp, 0.02f)
        assertTrue(compactRect.artworkHeightDp > 120f)
    }
}
