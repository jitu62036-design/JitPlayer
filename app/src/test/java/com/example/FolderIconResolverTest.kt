package com.example

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.HomeTab
import com.example.data.model.MediaFolder
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.data.model.ThemeMode
import com.example.ui.components.CompactFolderRow
import com.example.ui.screens.LibraryScreen
import com.example.ui.theme.AuraPlayTheme
import com.example.util.FolderIconResolver
import com.example.viewmodel.AuraViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FolderIconResolverTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var createdViewModel: AuraViewModel? = null

    @After
    fun tearDown() {
        createdViewModel?.playbackController?.release()
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun allFoldersResolveToUnifiedSkyBlue3dIconAsset() {
        val folderNames = listOf(
            "Camera",
            "Download",
            "Facebook",
            "Instagram",
            "Movies",
            "Screenshots",
            "SnapTube Audio",
            "SnapTube Video",
            "WhatsApp",
            "WhatsApp Video",
            "Telegram",
            "Bluetooth",
            "Documents",
            "Screen Recordings",
            "Family Vacation"
        )
        folderNames.forEach { name ->
            assertEquals(
                "Expected unified sky-blue 3D folder icon for $name",
                R.drawable.img_folder_sky_blue_3d,
                FolderIconResolver.resolveFolderIconRes(name)
            )
        }
        assertEquals(R.drawable.img_folder_sky_blue_3d, FolderIconResolver.DEFAULT_SKY_BLUE_ICON_RES)
    }

    @Test
    fun skyBlue3dFolderDrawableExistsAs512PxTransparentWebpAndDecodesCleanly() {
        val context = ApplicationProvider.getApplicationContext<AuraPlayApplication>()
        val bytes = context.resources.openRawResource(R.drawable.img_folder_sky_blue_3d).use { it.readBytes() }
        assertTrue("Empty sky-blue folder asset", bytes.size > 32)
        assertTrue("Expected compact optimized asset size < 100 KB, got ${bytes.size}", bytes.size < 100_000)

        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val webp = String(bytes, 8, 4, Charsets.US_ASCII)
        val chunk = String(bytes, 12, 4, Charsets.US_ASCII)
        assertEquals("RIFF", riff)
        assertEquals("WEBP", webp)
        val (width, height, hasAlpha) = when (chunk) {
            "VP8X" -> {
                val flags = bytes[20].toInt() and 0xFF
                val w = 1 + ((bytes[24].toInt() and 0xFF) or ((bytes[25].toInt() and 0xFF) shl 8) or ((bytes[26].toInt() and 0xFF) shl 16))
                val h = 1 + ((bytes[27].toInt() and 0xFF) or ((bytes[28].toInt() and 0xFF) shl 8) or ((bytes[29].toInt() and 0xFF) shl 16))
                Triple(w, h, (flags and 0x10) != 0)
            }
            "VP8L" -> {
                val b0 = bytes[21].toInt() and 0xFF
                val b1 = bytes[22].toInt() and 0xFF
                val b2 = bytes[23].toInt() and 0xFF
                val b3 = bytes[24].toInt() and 0xFF
                val bits = b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
                val w = (bits and 0x3FFF) + 1
                val h = ((bits ushr 14) and 0x3FFF) + 1
                val alpha = ((bits ushr 28) and 0x1) != 0
                Triple(w, h, alpha)
            }
            else -> error("Unexpected WebP chunk '$chunk'")
        }
        assertEquals(512, width)
        assertEquals(512, height)
        assertTrue("Expected alpha transparency", hasAlpha)

        val bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.img_folder_sky_blue_3d)
        assertNotNull(bitmap)
    }

    @Test
    fun compactFolderRow_andFoldersTab_renderSkyBlueFolderIconsAndKeepVideoOnlyCounts() {
        val app = ApplicationProvider.getApplicationContext<AuraPlayApplication>()
        val viewModel = AuraViewModel(app).also { createdViewModel = it }

        val videos = listOf(
            sampleVideo("1", "Camera Clip", "Camera"),
            sampleVideo("2", "WA Clip", "WhatsApp Video"),
            sampleVideo("3", "Trip Highlight", "Family Vacation")
        )
        viewModel.updateMediaForTesting(videos = videos, audio = emptyList())
        viewModel.setHomeTab(HomeTab.FOLDERS)

        composeRule.setContent {
            AuraPlayTheme(themeMode = ThemeMode.AMOLED) {
                Box(modifier = Modifier.size(width = 390.dp, height = 780.dp)) {
                    LibraryScreen(
                        viewModel = viewModel,
                        currentlyPlayingUri = null,
                        hasMediaPermission = true,
                        permissionDenied = false,
                        onRequestMediaPermission = {},
                        onOpenAppSettings = {},
                        onOpenSettings = {},
                        onPlayMedia = { _, _, _ -> },
                        onShareMedia = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("folder_row_icon_camera", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("folder_row_icon_whatsapp video", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("folder_row_icon_family vacation", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Camera folder", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("WhatsApp Video folder", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Camera").assertIsDisplayed()
        composeRule.onNodeWithText("WhatsApp Video").assertIsDisplayed()
        composeRule.onNodeWithText("Family Vacation").assertIsDisplayed()
        composeRule.onNodeWithTag("folder_filter_bar").assertDoesNotExist()
    }

    @Test
    fun compactFolderRow_worksInLightThemeAndPreservesVideoOnlyMetadata() {
        val folder = MediaFolder(
            name = "SnapTube Video",
            path = "SnapTube Video/",
            itemCount = 2,
            totalSizeBytes = 25_000_000L,
            items = listOf(
                sampleVideo("10", "Video 1", "SnapTube Video", sizeBytes = 10_000_000L),
                sampleVideo("11", "Video 2", "SnapTube Video", sizeBytes = 15_000_000L)
            )
        )

        composeRule.setContent {
            AuraPlayTheme(themeMode = ThemeMode.LIGHT) {
                CompactFolderRow(folder = folder, onClick = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("folder_row_icon_snaptube video", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("SnapTube Video").assertIsDisplayed()
        composeRule.onNodeWithText("2 videos • ${com.example.util.FormatUtils.formatFileSize(25_000_000L)}").assertIsDisplayed()
    }

    private fun sampleVideo(id: String, title: String, folderName: String, sizeBytes: Long = 10_000_000L) = MediaItemModel(
        id = "vid_$id",
        uri = "content://media/external/video/media/$id",
        title = title,
        displayName = "$title.mp4",
        mediaType = MediaType.VIDEO,
        folderName = folderName,
        folderPath = "$folderName/",
        durationMs = 30_000L,
        sizeBytes = sizeBytes,
        dateAddedSec = 1_700_000_000L + id.toLong()
    )
}
