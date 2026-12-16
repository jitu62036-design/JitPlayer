package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.model.HomeTab
import com.example.data.model.MediaType
import com.example.ui.ROUTE_HOME
import com.example.ui.ROUTE_SETTINGS
import com.example.ui.ROUTE_VAULT
import com.example.util.ArtworkColorPalette
import com.example.util.ArtworkPaletteExtractor
import com.example.util.MediaThumbnailFetcher
import com.example.util.MediaThumbnailRequest
import com.example.util.MiniPlayerPalette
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
    fun thumbnailDownsampling_calculatesMemorySafeSampleSize() {
        val sampleLarge = MediaThumbnailFetcher.calculateInSampleSize(4000, 3000, 320, 180)
        assertTrue("Large artwork should be downsampled (inSampleSize >= 8), got $sampleLarge", sampleLarge >= 8)

        val sampleSmall = MediaThumbnailFetcher.calculateInSampleSize(180, 180, 220, 220)
        assertEquals(1, sampleSmall)
    }

    @Test
    fun thumbnailRequest_generatesUniqueCacheKeys() {
        val videoReq = MediaThumbnailRequest("content://media/external/video/1", MediaType.VIDEO, null, 320, 180)
        val audioReq = MediaThumbnailRequest("content://media/external/audio/1", MediaType.AUDIO, "content://art/1", 180, 180)
        assertNotEquals(videoReq.cacheKey, audioReq.cacheKey)
    }

    @Test
    fun appIdentityAndV1_2ReleaseConfig_areConsistent() {
        assertEquals("com.aistudio.auraplay.vqkrmx", BuildConfig.APPLICATION_ID)
        assertEquals(3, BuildConfig.VERSION_CODE)
        assertEquals("1.2", BuildConfig.VERSION_NAME)
        assertEquals("v1.2", BuildConfig.RELEASE_TAG)
        assertEquals("jitu62036-design", BuildConfig.UPDATE_GITHUB_OWNER)
    }
}
