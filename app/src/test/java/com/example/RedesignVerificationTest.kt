package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.model.HomeTab
import com.example.data.model.MediaType
import com.example.ui.ROUTE_HOME
import com.example.ui.ROUTE_SETTINGS
import com.example.ui.ROUTE_VAULT
import com.example.util.ArtworkColorPalette
import com.example.util.ArtworkPaletteExtractor
import com.example.util.DisplayModeSpec
import com.example.util.MediaThumbnailFetcher
import com.example.util.MediaThumbnailRequest
import com.example.util.MiniPlayerPalette
import com.example.util.RefreshRateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RedesignVerificationTest {

    @Test
    fun homeTabs_matchExactRequiredFourTabs() {
        assertEquals(
            listOf(HomeTab.VIDEOS, HomeTab.SONGS, HomeTab.PLAYLISTS, HomeTab.FOLDERS),
            HomeTab.entries
        )
    }

    @Test
    fun navigationRoutes_preserveHomeSettingsVaultWithoutNetwork() {
        assertEquals("home", ROUTE_HOME)
        assertEquals("settings", ROUTE_SETTINGS)
        assertEquals("vault", ROUTE_VAULT)
    }

    @Test
    fun artworkPalette_adaptsToBrightDarkAndVibrantArtworkWithReadableContrast() {
        val brightYellowPixels = IntArray(64) { 0xFFFFEE55.toInt() }
        val vividCrimsonPixels = IntArray(64) { 0xFFE11D48.toInt() }
        val deepCyanPixels = IntArray(64) { 0xFF06B6D4.toInt() }
        val nearBlackPixels = IntArray(64) { 0xFF0B0B10.toInt() }
        val monochromeWhitePixels = IntArray(64) { 0xFFFFFFFF.toInt() }

        val palettes = listOf(
            ArtworkPaletteExtractor.extractFromPixels(brightYellowPixels),
            ArtworkPaletteExtractor.extractFromPixels(vividCrimsonPixels),
            ArtworkPaletteExtractor.extractFromPixels(deepCyanPixels),
            ArtworkPaletteExtractor.extractFromPixels(nearBlackPixels),
            ArtworkPaletteExtractor.extractFromPixels(monochromeWhitePixels)
        )

        palettes.forEach { palette ->
            val containerContrast = ArtworkPaletteExtractor.contrastRatio(palette.containerColor, palette.contentColor)
            val topBgContrast = ArtworkPaletteExtractor.contrastRatio(palette.backgroundTop, palette.contentColor)
            val bottomBgContrast = ArtworkPaletteExtractor.contrastRatio(palette.backgroundBottom, palette.contentColor)
            assertTrue("Expected container contrast >= 4.5, got $containerContrast", containerContrast >= 4.5)
            assertTrue("Expected top background contrast >= 4.5, got $topBgContrast", topBgContrast >= 4.5)
            assertTrue("Expected bottom background contrast >= 4.5, got $bottomBgContrast", bottomBgContrast >= 4.5)
            assertEquals(Color.White, palette.contentColor)
            assertTrue(palette.isArtworkDerived)
        }

        // Distinct artwork colors must produce distinct full-screen gradients and mini-player containers
        assertNotEquals(palettes[1].backgroundTop, palettes[2].backgroundTop)
        assertNotEquals(palettes[1].containerColor, palettes[2].containerColor)
        assertNotEquals(palettes[1].accentColor, palettes[2].accentColor)
    }

    @Test
    fun artworkPalette_emptyOrTransparentPixelsFallbackToAmoledBlack() {
        val emptyFallback = ArtworkPaletteExtractor.extractFromPixels(IntArray(0))
        val transparentFallback = ArtworkPaletteExtractor.extractFromPixels(IntArray(16) { 0x00000000 })
        assertEquals(ArtworkColorPalette.AmoledDefault, emptyFallback)
        assertEquals(MiniPlayerPalette.Default, transparentFallback)
        assertFalse(emptyFallback.isArtworkDerived)
        assertEquals(Color(0xFF000000), emptyFallback.backgroundBottom)
    }

    @Test
    fun videoThumbnailAccent_adaptsWithReadableContrastAndFallsBackToCyan() {
        val emptyAccent = ArtworkPaletteExtractor.extractVideoAccentFromPixels(IntArray(0))
        val transparentAccent = ArtworkPaletteExtractor.extractVideoAccentFromPixels(IntArray(16) { 0x00000000 })
        assertEquals(Color(0xFF00D1FF), emptyAccent)
        assertEquals(Color(0xFF00D1FF), transparentAccent)

        val crimsonPixels = IntArray(64) { 0xFFE11D48.toInt() }
        val emeraldPixels = IntArray(64) { 0xFF10B981.toInt() }
        val darkBluePixels = IntArray(64) { 0xFF0F172A.toInt() }
        val brightGoldPixels = IntArray(64) { 0xFFFDE047.toInt() }

        val scrim = Color(0xFF0A0C12)
        val crimsonAccent = ArtworkPaletteExtractor.extractVideoAccentFromPixels(crimsonPixels)
        val emeraldAccent = ArtworkPaletteExtractor.extractVideoAccentFromPixels(emeraldPixels)
        val darkBlueAccent = ArtworkPaletteExtractor.extractVideoAccentFromPixels(darkBluePixels)
        val brightGoldAccent = ArtworkPaletteExtractor.extractVideoAccentFromPixels(brightGoldPixels)

        listOf(crimsonAccent, emeraldAccent, darkBlueAccent, brightGoldAccent).forEach { accent ->
            val contrast = ArtworkPaletteExtractor.contrastRatio(scrim, accent)
            assertTrue("Expected video accent contrast >= 4.5 on dark scrim, got $contrast", contrast >= 4.5)
        }
        assertNotEquals(crimsonAccent, emeraldAccent)
    }

    @Test
    fun thumbnailDownsampling_calculatesMemorySafeSampleSize() {
        val sampleLarge = MediaThumbnailFetcher.calculateInSampleSize(4000, 3000, 320, 180)
        assertTrue("Large artwork should be downsampled (inSampleSize >= 8), got $sampleLarge", sampleLarge >= 8)

        val sampleSmall = MediaThumbnailFetcher.calculateInSampleSize(180, 180, 220, 220)
        assertEquals(1, sampleSmall)
    }

    @Test
    fun thumbnailRequest_generatesUniqueCacheKeys() {
        val videoReq = MediaThumbnailRequest("content://media/external/video/1", MediaType.VIDEO, null, 640, 360)
        val audioReq = MediaThumbnailRequest("content://media/external/audio/1", MediaType.AUDIO, "content://art/1", 280, 280)
        assertNotEquals(videoReq.cacheKey, audioReq.cacheKey)
        assertTrue(videoReq.cacheKey.startsWith("v2|"))
    }

    @Test
    fun videoThumbnailTargetDimensions_enforceMin480x270AndPreserveAspectRatio() {
        // 1080p landscape -> 640x360 (>= 480x270, exact 16:9)
        val (w16x9, h16x9) = MediaThumbnailFetcher.computeTargetDimensions(1920, 1080, 640, 360)
        assertTrue(w16x9 >= 480 && h16x9 >= 270)
        assertEquals(16f / 9f, w16x9.toFloat() / h16x9.toFloat(), 0.03f)

        // Portrait 1080x1920 -> preserves portrait aspect ratio (360x640), never stretched to landscape
        val (wPort, hPort) = MediaThumbnailFetcher.computeTargetDimensions(1080, 1920, 640, 360)
        assertTrue("Expected portrait height > width, got ${wPort}x$hPort", hPort > wPort)
        assertTrue(hPort >= 480)
        assertEquals(9f / 16f, wPort.toFloat() / hPort.toFloat(), 0.03f)

        // Low-res 320x180 source -> never artificially upscaled
        val (wLow, hLow) = MediaThumbnailFetcher.computeTargetDimensions(320, 180, 640, 360)
        assertEquals(320, wLow)
        assertEquals(180, hLow)
    }

    @Test
    fun videoFrameClarity_rejectsBlackAndBlankFramesAndSelectsClearFrames() {
        val blackFrame = MediaThumbnailFetcher.evaluateLumaAndVariance(meanLuma = 3.5, variance = 8.0)
        assertFalse(blackFrame.isClear)

        val flatBlankFrame = MediaThumbnailFetcher.evaluateLumaAndVariance(meanLuma = 128.0, variance = 10.0)
        assertFalse(flatBlankFrame.isClear)

        val detailedFrame = MediaThumbnailFetcher.evaluateLumaAndVariance(meanLuma = 96.0, variance = 1250.0)
        assertTrue(detailedFrame.isClear)
        assertTrue(detailedFrame.clarityScore > blackFrame.clarityScore)
        assertTrue(detailedFrame.clarityScore > flatBlankFrame.clarityScore)

        val candidates = MediaThumbnailFetcher.buildCandidateTimestampsUs(60_000L)
        assertTrue(candidates.size >= 3)
        assertFalse(candidates.first() == 0L)
    }

    @Test
    fun refreshRateSelector_picksHighestSupportedModeAndRespectsBatteryAndThermal() {
        val modes = listOf(
            DisplayModeSpec(modeId = 1, width = 1080, height = 2400, refreshRateHz = 60f),
            DisplayModeSpec(modeId = 2, width = 1080, height = 2400, refreshRateHz = 90f),
            DisplayModeSpec(modeId = 3, width = 1080, height = 2400, refreshRateHz = 120f),
            DisplayModeSpec(modeId = 4, width = 1440, height = 3200, refreshRateHz = 144f)
        )

        // Picks highest matching resolution refresh rate (120Hz -> modeId 3)
        assertEquals(
            3,
            RefreshRateManager.selectPreferredDisplayModeId(
                modes = modes,
                currentWidth = 1080,
                currentHeight = 2400,
                isBatterySaver = false,
                isThermalThrottled = false
            )
        )

        // Respects Battery Saver -> yields to system default (0)
        assertEquals(
            0,
            RefreshRateManager.selectPreferredDisplayModeId(
                modes = modes,
                currentWidth = 1080,
                currentHeight = 2400,
                isBatterySaver = true,
                isThermalThrottled = false
            )
        )

        // Respects Thermal Throttling -> yields to system default (0)
        assertEquals(
            0,
            RefreshRateManager.selectPreferredDisplayModeId(
                modes = modes,
                currentWidth = 1080,
                currentHeight = 2400,
                isBatterySaver = false,
                isThermalThrottled = true
            )
        )
    }

    @Test
    fun appIdentityAndV2_4ReleaseConfig_areConsistent() {
        assertEquals("com.aistudio.auraplay.vqkrmx", BuildConfig.APPLICATION_ID)
        assertEquals(15, BuildConfig.VERSION_CODE)
        assertEquals("2.4", BuildConfig.VERSION_NAME)
        assertEquals("v2.4", BuildConfig.RELEASE_TAG)
        assertEquals("jitu62036-design", BuildConfig.UPDATE_GITHUB_OWNER)
    }
}
