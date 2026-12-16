package com.example

import androidx.media3.common.PlaybackException
import com.example.data.model.DecoderMode
import com.example.player.AudioEffectsManager
import com.example.player.PlaybackController
import com.example.player.SubtitleParserEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStabilityTest {

    @Test
    fun sixtyMinuteContinuousSubtitleAndTimelineStability() {
        // Generate 2,400 SRT cues spanning 75 minutes (4,500 seconds)
        val srtBuilder = StringBuilder(128_000)
        for (i in 0 until 2400) {
            val startSec = i * 2L
            val endSec = startSec + 1L
            srtBuilder.append(i + 1).append('\n')
            srtBuilder.append(formatSrtTime(startSec * 1000L))
                .append(" --> ")
                .append(formatSrtTime(endSec * 1000L + 500L))
                .append('\n')
            srtBuilder.append("Line ${i + 1} continuous playback caption\n\n")
        }

        val cues = SubtitleParserEngine.parseFromText(srtBuilder.toString(), "movie.srt")
        assertEquals(2400, cues.size)

        // Simulate 60 continuous minutes of 250ms playback ticks (14,400 ticks = 3,600,000 ms)
        val sixtyMinutesMs = 60L * 60L * 1000L
        var matchedTicks = 0
        var posMs = 0L
        while (posMs <= sixtyMinutesMs) {
            val active = SubtitleParserEngine.activeCuesAt(cues, posMs, syncOffsetMs = 0L)
            if (active.isNotEmpty()) matchedTicks++
            posMs += 250L
        }

        assertTrue("Expected continuous subtitle matches across 60 minutes", matchedTicks > 10_000)

        // Verify exact binary-search cue accuracy at minute 0, minute 30, and minute 60
        assertEquals("Line 1 continuous playback caption", SubtitleParserEngine.activeCuesAt(cues, 500L, 0L))
        assertEquals("Line 901 continuous playback caption", SubtitleParserEngine.activeCuesAt(cues, 1_800_500L, 0L))
        assertEquals("Line 1801 continuous playback caption", SubtitleParserEngine.activeCuesAt(cues, 3_600_500L, 0L))
        assertEquals("Line 901 continuous playback caption", SubtitleParserEngine.activeCuesAt(cues, 1_801_000L, 500L))
    }

    @Test
    fun assAndVttSubtitlesParseAndStripMarkupCleanly() {
        val assContent = """
            [Script Info]
            Title: Stability Test
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:05.50,Default,,0,0,0,,{\pos(320,240)}Hello\NWorld
            Dialogue: 0,1:00:00.00,1:00:04.00,Default,,0,0,0,,Sixty minute mark
        """.trimIndent()

        val cues = SubtitleParserEngine.parseFromText(assContent, "anime.ass")
        assertEquals(2, cues.size)
        assertEquals("Hello\nWorld", SubtitleParserEngine.activeCuesAt(cues, 2_000L, 0L))
        assertEquals("Sixty minute mark", SubtitleParserEngine.activeCuesAt(cues, 3_601_000L, 0L))
    }

    @Test
    fun corruptedAndUnsupportedSubtitlesFailGracefullyWithoutCrashing() {
        val binaryGarbage = ByteArray(16_384) { (it * 31).toByte() }.toString(Charsets.ISO_8859_1)
        val parsed = SubtitleParserEngine.parseFromText(binaryGarbage, "corrupted.mkv")
        assertTrue(parsed.isEmpty())
        assertEquals("", SubtitleParserEngine.activeCuesAt(parsed, 12_000L, 0L))
    }

    @Test
    fun decoderFallbackChainIsBoundedAndErrorsAreFriendly() {
        assertEquals(DecoderMode.HW_PLUS, PlaybackController.nextFallbackDecoder(DecoderMode.HW))
        assertEquals(DecoderMode.SW, PlaybackController.nextFallbackDecoder(DecoderMode.HW_PLUS))
        assertNull(PlaybackController.nextFallbackDecoder(DecoderMode.SW))

        val unsupportedMsg = PlaybackController.formatFriendlyErrorCode(
            errorCode = PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            errorCodeName = "ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED",
            fallbackMessage = "Unsupported container",
            decoderMode = DecoderMode.HW_PLUS
        )
        assertTrue(unsupportedMsg.contains("Unsupported", ignoreCase = true))

        val decoderMsg = PlaybackController.formatFriendlyErrorCode(
            errorCode = PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            errorCodeName = "ERROR_CODE_DECODER_INIT_FAILED",
            fallbackMessage = "Codec init failed",
            decoderMode = DecoderMode.HW
        )
        assertTrue(decoderMsg.contains("HW+", ignoreCase = true))

        val missingMsg = PlaybackController.formatFriendlyErrorCode(
            errorCode = PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            errorCodeName = "ERROR_CODE_IO_FILE_NOT_FOUND",
            fallbackMessage = "File missing",
            decoderMode = DecoderMode.SW
        )
        assertTrue(missingMsg.contains("missing", ignoreCase = true))
    }

    @Test
    fun audioEffectsManagerStaysSafeAcrossLazyAttachAndDisable() {
        val fx = AudioEffectsManager()
        // Disabled by default: attaching session defers native audiofx allocation safely
        fx.attachToSession(42)
        assertFalse(fx.state.value.enabled)
        assertTrue(fx.state.value.minLevelMb < fx.state.value.maxLevelMb)

        fx.applyPreset("Cinema")
        assertEquals("Cinema", fx.state.value.presetName)

        fx.setBassBoost(750)
        assertEquals(750, fx.state.value.bassBoostStrength)

        fx.setVirtualizer(600)
        assertEquals(600, fx.state.value.virtualizerStrength)

        fx.setBandLevel(0, 99999)
        assertEquals(fx.state.value.maxLevelMb, fx.state.value.bands.first().levelMb)

        // Rapid session churn & clean teardown must not throw
        repeat(60) { idx ->
            fx.attachToSession(100 + idx)
            fx.setBassBoost((idx * 15).coerceAtMost(1000))
            fx.detachActiveEffects()
        }
        fx.setEnabled(false)
        fx.release()
    }

    @Test
    fun appVersionAndPackageIdentityRemainConsistent() {
        assertEquals(10, BuildConfig.VERSION_CODE)
        assertEquals("1.9", BuildConfig.VERSION_NAME)
        assertEquals("com.aistudio.auraplay.vqkrmx", BuildConfig.APPLICATION_ID)
    }

    @Test
    fun longPressRewindAndForwardBoundaryMathStaySafe() {
        assertEquals(2.0f, PlaybackController.HOLD_SPEED_MULTIPLIER, 0.001f)

        // Continuous 2x rewind subtracts 2x elapsed time and clamps cleanly at 0ms
        assertEquals(8_000L, PlaybackController.computeContinuousRewindPositionMs(10_000L, 1_000L))
        assertEquals(0L, PlaybackController.computeContinuousRewindPositionMs(300L, 500L))
        assertEquals(0L, PlaybackController.computeContinuousRewindPositionMs(0L, 250L))

        // Forward 2x pauses safely just before EOF without hitting STATE_ENDED / skipping track
        assertFalse(PlaybackController.shouldHoldPauseAtEnd(58_000L, 60_000L))
        assertTrue(PlaybackController.shouldHoldPauseAtEnd(59_700L, 60_000L))
        assertFalse(PlaybackController.shouldHoldPauseAtEnd(500L, 800L))

        val clamped = PlaybackController.clampForwardHoldPositionMs(60_500L, 60_000L)
        assertTrue("Expected safe clamped position < duration, got $clamped", clamped in 59_000L until 60_000L)
    }

    private fun formatSrtTime(ms: Long): String {
        val totalSec = ms / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        val remMs = ms % 1000L
        return String.format("%02d:%02d:%02d,%03d", h, m, s, remMs)
    }
}
