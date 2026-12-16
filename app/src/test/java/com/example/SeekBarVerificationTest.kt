package com.example

import com.example.util.SeekBarMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekBarVerificationTest {

    @Test
    fun audioSeekAt25_50_75Percent_calculatesExactMilliseconds() {
        val songDurationMs = 240_000L // 4:00 song

        val pos25 = SeekBarMath.fractionToPositionMs(0.25f, songDurationMs)
        val pos50 = SeekBarMath.fractionToPositionMs(0.50f, songDurationMs)
        val pos75 = SeekBarMath.fractionToPositionMs(0.75f, songDurationMs)

        assertEquals(60_000L, pos25)
        assertEquals(120_000L, pos50)
        assertEquals(180_000L, pos75)

        assertEquals(0.25f, SeekBarMath.positionToFraction(pos25, songDurationMs), 0.0001f)
        assertEquals(0.50f, SeekBarMath.positionToFraction(pos50, songDurationMs), 0.0001f)
        assertEquals(0.75f, SeekBarMath.positionToFraction(pos75, songDurationMs), 0.0001f)
    }

    @Test
    fun videoSeekAt25_50_75Percent_handlesLongMediaWithoutFloatDrift() {
        val movieDurationMs = 7_200_000L // 2:00:00 video

        val pos25 = SeekBarMath.fractionToPositionMs(0.25f, movieDurationMs)
        val pos50 = SeekBarMath.fractionToPositionMs(0.50f, movieDurationMs)
        val pos75 = SeekBarMath.fractionToPositionMs(0.75f, movieDurationMs)

        assertEquals(1_800_000L, pos25)
        assertEquals(3_600_000L, pos50)
        assertEquals(5_400_000L, pos75)
    }

    @Test
    fun forwardAndBackwardSeeking_mapsBetweenTrackEdgesAccurately() {
        val durationMs = 300_000L
        val trackWidthPx = 1012f
        val thumbRadiusPx = 6f // Inner track spans [6f..1006f] = 1000f px

        val frac75 = SeekBarMath.touchXToFraction(xPx = 756f, widthPx = trackWidthPx, thumbRadiusPx = thumbRadiusPx)
        assertEquals(0.75f, frac75, 0.001f)
        val forwardTarget = SeekBarMath.fractionToPositionMs(frac75, durationMs)
        assertEquals(225_000L, forwardTarget)

        val frac25 = SeekBarMath.touchXToFraction(xPx = 256f, widthPx = trackWidthPx, thumbRadiusPx = thumbRadiusPx)
        assertEquals(0.25f, frac25, 0.001f)
        val backwardTarget = SeekBarMath.fractionToPositionMs(frac25, durationMs)
        assertEquals(75_000L, backwardTarget)
        assertTrue(backwardTarget < forwardTarget)

        val frac50 = SeekBarMath.touchXToFraction(xPx = 506f, widthPx = trackWidthPx, thumbRadiusPx = thumbRadiusPx)
        assertEquals(0.50f, frac50, 0.001f)
        assertEquals(150_000L, SeekBarMath.fractionToPositionMs(frac50, durationMs))
    }

    @Test
    fun seekingAtEndPreventsPrematureCompletionAndTrackSkip() {
        val durationMs = 180_000L
        val targetAt100Percent = SeekBarMath.fractionToPositionMs(1.0f, durationMs, preventImmediateCompletion = true)
        assertTrue("Target near EOF must stay strictly before durationMs", targetAt100Percent < durationMs)
        assertEquals(179_750L, targetAt100Percent)

        val targetBeyondEnd = SeekBarMath.clampSeekTargetMs(250_000L, durationMs, preventImmediateCompletion = true)
        assertEquals(179_750L, targetBeyondEnd)

        val negativeTarget = SeekBarMath.clampSeekTargetMs(-5_000L, durationMs)
        assertEquals(0L, negativeTarget)
    }

    @Test
    fun unknownAndTimeUnsetDurations_resolveAndSeekSafelyWithoutEofJump() {
        val media3TimeUnset = Long.MIN_VALUE + 1L

        // Falls back cleanly to UI state or item metadata when ExoPlayer reports TIME_UNSET
        assertEquals(
            185_000L,
            SeekBarMath.resolveEffectiveDurationMs(
                playerDurationMs = media3TimeUnset,
                stateDurationMs = 185_000L,
                itemDurationMs = 180_000L
            )
        )
        assertEquals(
            180_000L,
            SeekBarMath.resolveEffectiveDurationMs(
                playerDurationMs = media3TimeUnset,
                stateDurationMs = -1L,
                itemDurationMs = 180_000L
            )
        )
        assertEquals(
            0L,
            SeekBarMath.resolveEffectiveDurationMs(
                playerDurationMs = media3TimeUnset,
                stateDurationMs = 0L,
                itemDurationMs = -500L
            )
        )

        // Unknown durations produce 0f progress and 0L target instead of NaN or Long.MAX_VALUE
        assertEquals(0f, SeekBarMath.positionToFraction(45_000L, 0L), 0f)
        assertEquals(0L, SeekBarMath.fractionToPositionMs(0.5f, 0L))
        assertEquals(0L, SeekBarMath.fractionToPositionMs(Float.NaN, 120_000L))
        assertEquals(0f, SeekBarMath.touchXToFraction(Float.NaN, 500f, 6f), 0f)
        assertEquals(0f, SeekBarMath.touchXToFraction(100f, 0f, 6f), 0f)
    }
}
