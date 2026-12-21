package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.data.model.RepeatModeState
import com.example.data.model.ThemeMode
import com.example.player.PlaybackController
import com.example.player.RemovedQueueEntry
import com.example.ui.screens.QueueSheetContent
import com.example.ui.screens.assignUniqueQueueKeys
import com.example.ui.theme.AuraPlayTheme
import com.example.util.ArtworkColorPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpNextQueueTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun song(id: String, title: String = "Song $id", durationMs: Long = 180_000L): MediaItemModel {
        return MediaItemModel(
            id = id,
            uri = "content://media/audio/$id",
            title = title,
            displayName = "$title.mp3",
            mediaType = MediaType.AUDIO,
            artist = "Artist $id",
            durationMs = durationMs
        )
    }

    @Test
    fun moveQueueItemInList_reordersUpAndDownAndKeepsActiveSongLocked() {
        val initial = listOf(song("A"), song("B"), song("C"), song("D"), song("E"))

        // Move E (4) upward directly after active song B (1 -> index 2)
        val movedUp = PlaybackController.moveQueueItemInList(initial, activeIndex = 1, fromIndex = 4, toIndex = 2)
        assertNotNull(movedUp)
        assertEquals(listOf("A", "B", "E", "C", "D"), movedUp!!.queue.map { it.id })
        assertEquals(1, movedUp.activeIndex)
        assertEquals("B", movedUp.queue[movedUp.activeIndex].id)
        // Next song must now reflect modified order (E, not C)
        val nextIdx = PlaybackController.resolveNextQueueIndex(movedUp.queue.size, movedUp.activeIndex, RepeatModeState.OFF)
        assertEquals("E", movedUp.queue[nextIdx!!].id)

        // Move E (2) upward across activeIndex (1) to index 0 -> activeIndex shifts from 1 to 2 (still B!)
        val movedAcrossUp = PlaybackController.moveQueueItemInList(movedUp.queue, activeIndex = 1, fromIndex = 2, toIndex = 0)
        assertNotNull(movedAcrossUp)
        assertEquals(listOf("E", "A", "B", "C", "D"), movedAcrossUp!!.queue.map { it.id })
        assertEquals(2, movedAcrossUp.activeIndex)
        assertEquals("B", movedAcrossUp.queue[movedAcrossUp.activeIndex].id)

        // Move A (1) downward across activeIndex (2) to index 4 -> activeIndex shifts from 2 to 1 (still B!)
        val movedAcrossDown = PlaybackController.moveQueueItemInList(movedAcrossUp.queue, activeIndex = 2, fromIndex = 1, toIndex = 4)
        assertNotNull(movedAcrossDown)
        assertEquals(listOf("E", "B", "C", "D", "A"), movedAcrossDown!!.queue.map { it.id })
        assertEquals(1, movedAcrossDown.activeIndex)
        assertEquals("B", movedAcrossDown.queue[movedAcrossDown.activeIndex].id)

        // No-op & out-of-bounds guards
        assertNull(PlaybackController.moveQueueItemInList(initial, activeIndex = 0, fromIndex = 2, toIndex = 2))
        assertNull(PlaybackController.moveQueueItemInList(initial, activeIndex = 0, fromIndex = -1, toIndex = 2))
        assertNull(PlaybackController.moveQueueItemInList(initial, activeIndex = 0, fromIndex = 1, toIndex = 99))
    }

    @Test
    fun removeAndRestoreQueueItem_protectsActiveTrackAndRestoresExactPosition() {
        val initial = listOf(song("A"), song("B"), song("C"), song("D"))

        // Refuses to remove the currently playing song
        assertNull(PlaybackController.removeQueueItemFromList(initial, activeIndex = 1, removeIndex = 1))

        // Removing an upcoming song AFTER active keeps activeIndex intact
        val removedAfter = PlaybackController.removeQueueItemFromList(initial, activeIndex = 1, removeIndex = 2)
        assertNotNull(removedAfter)
        assertEquals("C", removedAfter!!.removedItem.id)
        assertEquals(2, removedAfter.removedIndex)
        assertEquals(listOf("A", "B", "D"), removedAfter.queue.map { it.id })
        assertEquals(1, removedAfter.activeIndex)

        // Undo restores C back to index 2
        val restoredAfter = PlaybackController.restoreQueueItemInList(
            queue = removedAfter.queue,
            activeIndex = removedAfter.activeIndex,
            item = removedAfter.removedItem,
            originalIndex = removedAfter.removedIndex
        )
        assertEquals(listOf("A", "B", "C", "D"), restoredAfter.queue.map { it.id })
        assertEquals(1, restoredAfter.activeIndex)

        // Removing a song BEFORE active shifts activeIndex down by 1; Undo shifts it back up by 1
        val removedBefore = PlaybackController.removeQueueItemFromList(initial, activeIndex = 2, removeIndex = 0)
        assertNotNull(removedBefore)
        assertEquals(listOf("B", "C", "D"), removedBefore!!.queue.map { it.id })
        assertEquals(1, removedBefore.activeIndex)
        assertEquals("C", removedBefore.queue[removedBefore.activeIndex].id)

        val restoredBefore = PlaybackController.restoreQueueItemInList(
            queue = removedBefore.queue,
            activeIndex = removedBefore.activeIndex,
            item = removedBefore.removedItem,
            originalIndex = removedBefore.removedIndex
        )
        assertEquals(listOf("A", "B", "C", "D"), restoredBefore.queue.map { it.id })
        assertEquals(2, restoredBefore.activeIndex)
        assertEquals("C", restoredBefore.queue[restoredBefore.activeIndex].id)
    }

    @Test
    fun assignUniqueQueueKeys_keepsKeysUniqueForDuplicateSongs() {
        val dup = song("dup1", "Repeated Track")
        val keyed = assignUniqueQueueKeys(listOf(dup, song("other"), dup, dup))
        assertEquals(4, keyed.map { it.key }.toSet().size)
    }

    @Test
    fun queueSheetContent_showsHandlesOnlyForUpcomingTracks_andSupportsRemoveWithUndo() {
        val palette = ArtworkColorPalette.AmoledDefault.copy(
            accentColor = androidx.compose.ui.graphics.Color(0xFFA87CFF)
        )
        var queue by mutableStateOf(listOf(song("1", "Track One"), song("2", "Track Two"), song("3", "Track Three"), song("4", "Track Four")))
        var activeIdx by mutableIntStateOf(0)

        composeRule.setContent {
            AuraPlayTheme(themeMode = ThemeMode.AMOLED) {
                QueueSheetContent(
                    queue = queue,
                    activeIndex = activeIdx,
                    palette = palette,
                    onPlayIndex = { activeIdx = it },
                    onMoveItem = { from, to ->
                        PlaybackController.moveQueueItemInList(queue, activeIdx, from, to)?.let {
                            queue = it.queue
                            activeIdx = it.activeIndex
                        }
                    },
                    onRemoveItem = { idx ->
                        val res = PlaybackController.removeQueueItemFromList(queue, activeIdx, idx)
                        if (res != null) {
                            queue = res.queue
                            activeIdx = res.activeIndex
                            RemovedQueueEntry(res.removedItem, res.removedIndex)
                        } else {
                            null
                        }
                    },
                    onUndoRemove = { entry ->
                        val restored = PlaybackController.restoreQueueItemInList(queue, activeIdx, entry.item, entry.originalIndex)
                        queue = restored.queue
                        activeIdx = restored.activeIndex
                    }
                )
            }
        }

        // Initial header & controls visibility
        composeRule.onNodeWithText("Up Next (4)").assertIsDisplayed()
        composeRule.onNodeWithTag("queue_remove_button_0", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("queue_drag_handle_0", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("queue_remove_button_1").assertIsDisplayed()
        composeRule.onNodeWithTag("queue_drag_handle_1").assertIsDisplayed()

        // Pause autoAdvance so the 4.5s auto-dismiss coroutine doesn't expire before we assert & tap Undo
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithTag("queue_remove_button_1").performClick()
        composeRule.mainClock.advanceTimeBy(300L)
        composeRule.onNodeWithText("Up Next (3)").assertIsDisplayed()
        composeRule.onNodeWithText("Removed from queue").assertIsDisplayed()
        composeRule.onNodeWithTag("queue_undo_button").assertIsDisplayed()
        assertEquals(listOf("1", "3", "4"), queue.map { it.id })

        // Tap Undo -> Track Two is restored at its exact original position (index 1)
        composeRule.onNodeWithTag("queue_undo_button").performClick()
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Up Next (4)").assertIsDisplayed()
        composeRule.onNodeWithTag("queue_undo_banner").assertDoesNotExist()
        assertEquals(listOf("1", "2", "3", "4"), queue.map { it.id })
        assertTrue(queue.any { it.title == "Track Two" })
    }
}
