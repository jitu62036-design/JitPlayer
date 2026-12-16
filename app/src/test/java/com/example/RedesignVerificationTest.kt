package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.model.HomeTab
import com.example.data.model.MediaType
import com.example.ui.ROUTE_HOME
import com.example.ui.ROUTE_SETTINGS
import com.example.ui.ROUTE_VAULT
import com.example.util.ArtworkPaletteExtractor
import com.example.util.MediaThumbnailFetcher
import com.example.util.MediaThumbnailRequest
import com.example.util.MiniPlayerPalette
import org.junit.Assert.assertEquals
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
    fun artworkPalette_adaptsToArtworkColorAndMaintainsReadableContrast() {
        val brightYellowPixels = IntArray(64) { 0xFFFFEE55.toInt() }
        val vividCrimsonPixels = IntArray(64) { 0xFFE11D48.toInt() }
        val deepCyanPixels = IntArray(64) { 0xFF06B6D4.toInt() }
        val monochromeWhitePixels = IntArray(64) { 0xFFFFFFFF.toInt() }

        val palettes = listOf(
            ArtworkPaletteExtractor.extractFromPixels(brightYellowPixels),
            ArtworkPaletteExtractor.extractFromPixels(vividCrimsonPixels),
            ArtworkPaletteExtractor.extractFromPixels(deepCyanPixels),
            ArtworkPaletteExtractor.extractFromPixels(monochromeWhitePixels)
        )

        palettes.forEach { palette ->
            val contrast = ArtworkPaletteExtractor.contrastRatio(palette.containerColor, palette.contentColor)
            assertTrue("Expected contrast >= 4.5 for readability, got $contrast", contrast >= 4.5)
            assertEquals(Color.White, palette.contentColor)
        }

        // Distinct artwork colors must produce distinct dynamic container backgrounds
        assertNotEquals(palettes[1].containerColor, palettes[2].containerColor)
    }

    @Test
    fun artworkPalette_emptyOrTransparentPixelsFallbackSafely() {
        assertEquals(MiniPlayerPalette.Default, ArtworkPaletteExtractor.extractFromPixels(IntArray(0)))
        assertEquals(MiniPlayerPalette.Default, ArtworkPaletteExtractor.extractFromPixels(IntArray(16) { 0x00000000 }))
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
    fun appIdentityAndUpdateConfig_remainUnchanged() {
        assertEquals("com.aistudio.auraplay.vqkrmx", BuildConfig.APPLICATION_ID)
        assertEquals(2, BuildConfig.VERSION_CODE)
        assertEquals("1.1", BuildConfig.VERSION_NAME)
        assertEquals("jitu62036-design", BuildConfig.UPDATE_GITHUB_OWNER)
    }
}
