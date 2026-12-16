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
import com.example.util.FolderIconResolver.FolderCategory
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
    fun resolvesAll17CategoriesAndAliasesWithCaseInsensitivityAndPriority() {
        // Exact & case-insensitive matches for all 17 categories
        assertEquals(R.drawable.img_folder_camera_3d, FolderIconResolver.resolveFolderIconRes("Camera"))
        assertEquals(R.drawable.img_folder_camera_3d, FolderIconResolver.resolveFolderIconRes("dcim"))
        assertEquals(R.drawable.img_folder_camera_3d, FolderIconResolver.resolveFolderIconRes("OpenCamera"))

        assertEquals(R.drawable.img_folder_download_3d, FolderIconResolver.resolveFolderIconRes("Download"))
        assertEquals(R.drawable.img_folder_download_3d, FolderIconResolver.resolveFolderIconRes("DOWNLOADS"))

        assertEquals(R.drawable.img_folder_facebook_3d, FolderIconResolver.resolveFolderIconRes("Facebook"))
        assertEquals(R.drawable.img_folder_facebook_3d, FolderIconResolver.resolveFolderIconRes("FB"))
        assertEquals(R.drawable.img_folder_facebook_3d, FolderIconResolver.resolveFolderIconRes("Messenger"))

        assertEquals(R.drawable.img_folder_instagram_3d, FolderIconResolver.resolveFolderIconRes("Instagram"))
        assertEquals(R.drawable.img_folder_instagram_3d, FolderIconResolver.resolveFolderIconRes("insta"))
        assertEquals(R.drawable.img_folder_instagram_3d, FolderIconResolver.resolveFolderIconRes("Reels"))

        assertEquals(R.drawable.img_folder_movies_3d, FolderIconResolver.resolveFolderIconRes("Movies"))
        assertEquals(R.drawable.img_folder_movies_3d, FolderIconResolver.resolveFolderIconRes("Cinema Clips"))

        assertEquals(R.drawable.img_folder_screenshots_3d, FolderIconResolver.resolveFolderIconRes("Screenshots"))
        assertEquals(R.drawable.img_folder_screenshots_3d, FolderIconResolver.resolveFolderIconRes("Screen Shot"))

        assertEquals(R.drawable.img_folder_snaptube_audio_3d, FolderIconResolver.resolveFolderIconRes("SnapTube Audio"))
        assertEquals(R.drawable.img_folder_snaptube_audio_3d, FolderIconResolver.resolveFolderIconRes("snaptube_music"))
        assertEquals(
            R.drawable.img_folder_snaptube_audio_3d,
            FolderIconResolver.resolveFolderIconRes("SnapTube", primaryMediaType = MediaType.AUDIO)
        )

        assertEquals(R.drawable.img_folder_snaptube_video_3d, FolderIconResolver.resolveFolderIconRes("SnapTube Video"))
        assertEquals(R.drawable.img_folder_snaptube_video_3d, FolderIconResolver.resolveFolderIconRes("snaptube"))

        assertEquals(R.drawable.img_folder_whatsapp_3d, FolderIconResolver.resolveFolderIconRes("WhatsApp"))
        assertEquals(R.drawable.img_folder_whatsapp_3d, FolderIconResolver.resolveFolderIconRes("WA Status"))

        assertEquals(R.drawable.img_folder_music_3d, FolderIconResolver.resolveFolderIconRes("Music"))
        assertEquals(R.drawable.img_folder_music_3d, FolderIconResolver.resolveFolderIconRes("Podcasts"))

        assertEquals(R.drawable.img_folder_whatsapp_video_3d, FolderIconResolver.resolveFolderIconRes("WhatsApp Video"))
        assertEquals(R.drawable.img_folder_whatsapp_video_3d, FolderIconResolver.resolveFolderIconRes("wa_videos"))

        assertEquals(R.drawable.img_folder_whatsapp_audio_3d, FolderIconResolver.resolveFolderIconRes("WhatsApp Audio"))
        assertEquals(R.drawable.img_folder_whatsapp_audio_3d, FolderIconResolver.resolveFolderIconRes("WhatsApp Voice Notes"))

        assertEquals(R.drawable.img_folder_screen_recordings_3d, FolderIconResolver.resolveFolderIconRes("Screen Recordings"))
        assertEquals(R.drawable.img_folder_screen_recordings_3d, FolderIconResolver.resolveFolderIconRes("ScreenRecorder"))

        assertEquals(R.drawable.img_folder_bluetooth_3d, FolderIconResolver.resolveFolderIconRes("Bluetooth"))
        assertEquals(R.drawable.img_folder_bluetooth_3d, FolderIconResolver.resolveFolderIconRes("BT"))

        assertEquals(R.drawable.img_folder_telegram_3d, FolderIconResolver.resolveFolderIconRes("Telegram"))
        assertEquals(R.drawable.img_folder_telegram_3d, FolderIconResolver.resolveFolderIconRes("Telegram Video"))
        assertEquals(R.drawable.img_folder_telegram_3d, FolderIconResolver.resolveFolderIconRes("TG"))

        assertEquals(R.drawable.img_folder_documents_3d, FolderIconResolver.resolveFolderIconRes("Documents"))
        assertEquals(R.drawable.img_folder_documents_3d, FolderIconResolver.resolveFolderIconRes("Docs"))

        // Unknown / custom folders fall back to golden yellow 3D default folder even if under Movies/
        assertEquals(
            R.drawable.img_folder_default_3d,
            FolderIconResolver.resolveFolderIconRes("Trip 2025", folderPath = "Movies/Trip 2025/")
        )
        assertEquals(R.drawable.img_folder_default_3d, FolderIconResolver.resolveFolderIconRes("My Custom Clips"))

        // Generic subfolders inherit parent app context from folderPath
        assertEquals(
            R.drawable.img_folder_whatsapp_video_3d,
            FolderIconResolver.resolveFolderIconRes("Sent", folderPath = "WhatsApp/Media/WhatsApp Video/Sent/")
        )

        // All 17 enum drawables are distinct
        assertEquals(17, FolderCategory.entries.map { it.iconRes }.toSet().size)
    }

    @Test
    fun all17Folder3dDrawablesExistAndDecodeWith512PxAndTransparency() {
        val context = ApplicationProvider.getApplicationContext<AuraPlayApplication>()
        FolderCategory.entries.forEach { category ->
            val bytes = context.resources.openRawResource(category.iconRes).use { it.readBytes() }
            assertTrue("Empty resource for ${category.key}", bytes.size > 32)
            // Verify RIFF WEBP container and 512x512 dimensions (VP8X canvas or VP8L lossless header)
            val riff = String(bytes, 0, 4, Charsets.US_ASCII)
            val webp = String(bytes, 8, 4, Charsets.US_ASCII)
            val chunk = String(bytes, 12, 4, Charsets.US_ASCII)
            assertEquals("Expected RIFF header for ${category.key}", "RIFF", riff)
            assertEquals("Expected WEBP signature for ${category.key}", "WEBP", webp)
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
                else -> error("Unexpected WebP chunk '$chunk' for ${category.key}")
            }
            assertEquals("Expected 512px width for ${category.key}", 512, width)
            assertEquals("Expected 512px height for ${category.key}", 512, height)
            assertTrue("Expected alpha transparency for ${category.key}", hasAlpha)

            val bitmap = BitmapFactory.decodeResource(context.resources, category.iconRes)
            assertNotNull("Failed to decode ${category.key}", bitmap)
        }
    }

    @Test
    fun compactFolderRow_andFoldersTab_render3dFolderIconsWithoutBreakingCountsOrTextFilterBar() {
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
