package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.HomeTab
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.data.model.ThemeMode
import com.example.data.repository.MediaScannerRepository
import com.example.ui.components.FolderFilterBar
import com.example.ui.screens.LibraryScreen
import com.example.ui.theme.AuraPlayTheme
import com.example.viewmodel.AuraViewModel
import com.example.viewmodel.FolderFilterUtils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FolderFilterBarTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var createdViewModel: AuraViewModel? = null

    @After
    fun tearDown() {
        createdViewModel?.playbackController?.release()
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun folderFilterUtils_extractsDynamicFoldersFiltersInPlaceAndResetsOnDeletion() {
        val videos = listOf(
            sampleVideo("1", "Clip One", "Camera"),
            sampleVideo("2", "Tutorial", "Download"),
            sampleVideo("3", "Status Video", "WhatsApp Video"),
            sampleVideo("4", "Music Video", "SnapTube Video"),
            sampleVideo("5", "Clip Two", "camera")
        )

        val folders = FolderFilterUtils.extractFolderNames(videos)
        assertEquals(listOf("Camera", "Download", "SnapTube Video", "WhatsApp Video"), folders)

        // All (null) returns all items
        assertEquals(5, FolderFilterUtils.filterByFolder(videos, null).size)

        // Filtering by a folder returns only items in that folder (case-insensitive match)
        val cameraVideos = FolderFilterUtils.filterByFolder(videos, "Camera")
        assertEquals(listOf("vid_1", "vid_5"), cameraVideos.map { it.id })

        val downloadVideos = FolderFilterUtils.filterByFolder(videos, "Download")
        assertEquals(listOf("vid_2"), downloadVideos.map { it.id })

        // Deleting all items from selected folder gracefully resets selection to null ("All")
        val afterDeletionFolders = FolderFilterUtils.extractFolderNames(
            videos.filterNot { it.folderName.equals("Download", ignoreCase = true) }
        )
        assertNull(FolderFilterUtils.resolveActiveFolder("Download", afterDeletionFolders))
        assertEquals("Camera", FolderFilterUtils.resolveActiveFolder("Camera", afterDeletionFolders))
    }

    @Test
    fun mediaScannerRepository_resolveFolderNameHandlesBucketRelPathAndLegacyData() {
        val context = ApplicationProvider.getApplicationContext<AuraPlayApplication>()
        val repo = MediaScannerRepository(context)

        assertEquals(
            "WhatsApp Video",
            repo.resolveFolderName("WhatsApp Video", "Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/", null, "Videos")
        )
        assertEquals(
            "SnapTube Video",
            repo.resolveFolderName("", "Movies/SnapTube Video/", null, "Videos")
        )
        assertEquals(
            "WhatsApp Audio",
            repo.resolveFolderName("", "", "/storage/emulated/0/WhatsApp/Media/WhatsApp Audio/AUD-01.opus", "Music")
        )
        assertEquals(
            "Music",
            repo.resolveFolderName(null, null, null, "Music")
        )
    }

    @Test
    fun folderFilterBar_isTextOnlyHorizontallyScrollableAndUpdatesSelection() {
        var selected by mutableStateOf<String?>(null)
        val folders = listOf("Camera", "Download", "Movies", "Recordings", "SnapTube Video", "WhatsApp Video", "ZetaClips")

        composeRule.setContent {
            AuraPlayTheme(themeMode = ThemeMode.LIGHT) {
                Box(modifier = Modifier.size(width = 360.dp, height = 100.dp)) {
                    FolderFilterBar(
                        folders = folders,
                        selectedFolder = selected,
                        onSelectFolder = { selected = it }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Default "All" is selected
        composeRule.onNodeWithTag("folder_chip_all")
            .assertIsDisplayed()
            .assertIsSelected()

        // No icons/images exist inside the filter bar chips (strictly text-only)
        composeRule.onNodeWithTag("folder_filter_bar").assert(
            !hasAnyDescendant(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
        )

        // Scroll horizontally to reach off-screen folder chip on narrow phone width
        composeRule.onNodeWithTag("folder_filter_bar")
            .performScrollToNode(hasTestTag("folder_chip_zetaclips"))
        composeRule.onNodeWithTag("folder_chip_zetaclips")
            .assertIsDisplayed()
            .assertIsNotSelected()
            .performClick()

        composeRule.waitForIdle()
        assertEquals("ZetaClips", selected)
        composeRule.onNodeWithTag("folder_chip_zetaclips").assertIsSelected()

        // Scroll back to "All", verify unselected before click, then select it
        composeRule.onNodeWithTag("folder_filter_bar")
            .performScrollToNode(hasTestTag("folder_chip_all"))
        composeRule.onNodeWithTag("folder_chip_all")
            .assertIsNotSelected()
            .performClick()
        composeRule.waitForIdle()
        assertNull(selected)
        composeRule.onNodeWithTag("folder_chip_all").assertIsSelected()
    }

    @Test
    fun libraryScreen_showsFolderFilterOnlyInVideosAndSongs_filtersInPlaceAndPreservesFoldersAndPlaylists() {
        val app = ApplicationProvider.getApplicationContext<AuraPlayApplication>()
        val viewModel = AuraViewModel(app).also { createdViewModel = it }

        val initialVideos = listOf(
            sampleVideo("v1", "Vacation Clip", "Camera"),
            sampleVideo("v2", "Lecture Recording", "Download"),
            sampleVideo("v3", "Comedy Reel", "WhatsApp Video")
        )
        val initialSongs = listOf(
            sampleAudio("a1", "Midnight Echo", "Music"),
            sampleAudio("a2", "Voice Note Song", "WhatsApp Audio"),
            sampleAudio("a3", "Podcast Track", "Download")
        )
        viewModel.updateMediaForTesting(initialVideos, initialSongs)
        viewModel.setHomeTab(HomeTab.VIDEOS)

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

        // 1. Videos tab shows folder filter bar directly below main navigation tabs with "All" selected
        composeRule.onNodeWithTag("folder_filter_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("folder_chip_all").assertIsSelected()
        composeRule.onNodeWithText("Vacation Clip").assertIsDisplayed()
        composeRule.onNodeWithText("Lecture Recording").assertIsDisplayed()
        composeRule.onNodeWithText("Comedy Reel").assertIsDisplayed()

        // Selecting "Download" filters Videos list in-place
        composeRule.onNodeWithTag("folder_chip_download").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_chip_download").assertIsSelected()
        composeRule.onNodeWithText("Lecture Recording").assertIsDisplayed()
        composeRule.onAllNodesWithText("Vacation Clip").assertCountEquals(0)
        composeRule.onAllNodesWithText("Comedy Reel").assertCountEquals(0)

        // Adding a new video in "SnapTube Video" automatically updates video filter chips
        viewModel.updateMediaForTesting(
            videos = initialVideos + sampleVideo("v4", "Downloaded MV", "SnapTube Video"),
            audio = initialSongs
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_filter_bar")
            .performScrollToNode(hasTestTag("folder_chip_snaptube video"))
        composeRule.onNodeWithTag("folder_chip_snaptube video").assertIsDisplayed()

        // Deleting all videos in currently selected "Download" folder resets selection back to "All"
        viewModel.updateMediaForTesting(
            videos = initialVideos.filterNot { it.folderName == "Download" },
            audio = initialSongs
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_chip_all").assertIsSelected()
        composeRule.onNodeWithText("Vacation Clip").assertIsDisplayed()
        composeRule.onNodeWithText("Comedy Reel").assertIsDisplayed()

        // 2. Switching to Songs tab shows audio folder chips and filters Songs in-place
        composeRule.onNodeWithTag("home_tab_songs").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_filter_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("folder_chip_all").assertIsSelected()
        composeRule.onNodeWithText("Midnight Echo").assertIsDisplayed()
        composeRule.onNodeWithText("Voice Note Song").assertIsDisplayed()

        composeRule.onNodeWithTag("folder_chip_whatsapp audio").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_chip_whatsapp audio").assertIsSelected()
        composeRule.onNodeWithText("Voice Note Song").assertIsDisplayed()
        composeRule.onAllNodesWithText("Midnight Echo").assertCountEquals(0)

        // 3. Playlists tab must NOT show folder filter bar and retains playlists UI
        composeRule.onNodeWithTag("home_tab_playlists").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_filter_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("create_playlist_button").assertIsDisplayed()

        // 4. Folders tab must NOT show folder filter bar and displays ONLY video folders (excluding audio-only folders)
        composeRule.onNodeWithTag("home_tab_folders").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_filter_bar").assertDoesNotExist()
        composeRule.onNodeWithText("Camera").assertIsDisplayed()
        composeRule.onNodeWithText("WhatsApp Video").assertIsDisplayed()
        composeRule.onAllNodesWithText("WhatsApp Audio").assertCountEquals(0)
        composeRule.onAllNodesWithText("Music").assertCountEquals(0)
        assertTrue(viewModel.homeTab.value == HomeTab.FOLDERS)
    }

    @Test
    fun foldersTab_displaysOnlyVideoFolders_excludesAudioFromMixedFolders_andHidesEmptyVideoFolders() {
        val app = ApplicationProvider.getApplicationContext<AuraPlayApplication>()
        val viewModel = AuraViewModel(app).also { createdViewModel = it }

        val mixedVideos = listOf(
            sampleVideo("v1", "Camera Clip", "Camera", sizeBytes = 10_000_000L),
            sampleVideo("v2", "Downloaded Movie", "Download", sizeBytes = 20_000_000L)
        )
        val audioTracks = listOf(
            sampleAudio("a1", "Audio Only Album Track", "Music"),
            sampleAudio("a2", "Voice Note", "WhatsApp Audio"),
            sampleAudio("a3", "Downloaded Song One", "Download"),
            sampleAudio("a4", "Downloaded Song Two", "Download")
        )

        // Unit check: groupVideoFolders excludes audio-only folders and excludes audio from mixed folders
        val grouped = viewModel.groupVideoFolders(mixedVideos + audioTracks)
        assertEquals(listOf("Camera", "Download"), grouped.map { it.name })
        val downloadGroup = grouped.first { it.name == "Download" }
        assertEquals(1, downloadGroup.itemCount)
        assertEquals(20_000_000L, downloadGroup.totalSizeBytes)
        assertEquals(listOf("vid_v2"), downloadGroup.items.map { it.id })

        viewModel.updateMediaForTesting(mixedVideos, audioTracks)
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

        // Audio-only folders are excluded completely
        composeRule.onAllNodesWithText("Music").assertCountEquals(0)
        composeRule.onAllNodesWithText("WhatsApp Audio").assertCountEquals(0)

        // Video folders appear with ONLY video counts & video sizes (never song counts)
        composeRule.onNodeWithText("Camera").assertIsDisplayed()
        composeRule.onNodeWithText("Download").assertIsDisplayed()
        composeRule.onNodeWithText("1 video • ${com.example.util.FormatUtils.formatFileSize(20_000_000L)}").assertIsDisplayed()

        // Open mixed "Download" folder -> shows ONLY the video, NOT the two songs in Download
        composeRule.onNodeWithText("Download").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Downloaded Movie").assertIsDisplayed()
        composeRule.onAllNodesWithText("Downloaded Song One").assertCountEquals(0)
        composeRule.onAllNodesWithText("Downloaded Song Two").assertCountEquals(0)

        // Deleting the last video from "Download" hides the folder and exits drill-in cleanly
        viewModel.updateMediaForTesting(
            videos = mixedVideos.filterNot { it.folderName == "Download" },
            audio = audioTracks
        )
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Download").assertCountEquals(0)
        composeRule.onNodeWithText("Camera").assertIsDisplayed()

        // Songs tab and its Download filter chip keep all audio files intact
        composeRule.onNodeWithTag("home_tab_songs").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("folder_chip_download").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Downloaded Song One").assertIsDisplayed()
        composeRule.onNodeWithText("Downloaded Song Two").assertIsDisplayed()
    }

    private fun sampleVideo(id: String, title: String, folderName: String, sizeBytes: Long = 12_000_000L) = MediaItemModel(
        id = "vid_$id",
        uri = "content://media/external/video/media/$id",
        title = title,
        displayName = "$title.mp4",
        mediaType = MediaType.VIDEO,
        folderName = folderName,
        folderPath = "$folderName/",
        durationMs = 45_000L,
        sizeBytes = sizeBytes,
        dateAddedSec = 1_700_000_000L + id.filter { it.isDigit() }.toLongOrNull().let { it ?: 0L }
    )

    private fun sampleAudio(id: String, title: String, folderName: String) = MediaItemModel(
        id = "aud_$id",
        uri = "content://media/external/audio/media/$id",
        title = title,
        displayName = "$title.mp3",
        mediaType = MediaType.AUDIO,
        folderName = folderName,
        folderPath = "$folderName/",
        durationMs = 180_000L,
        sizeBytes = 4_500_000L,
        artist = "Artist $id",
        dateAddedSec = 1_700_000_000L + id.filter { it.isDigit() }.toLongOrNull().let { it ?: 0L }
    )
}
