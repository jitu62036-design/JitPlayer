package com.example.util

import kotlin.math.roundToLong

/**
 * Shared millisecond-precision seekbar calculation helpers used consistently across the
 * full-screen audio player, video player, gesture seek, and mini-player progress bar.
 */
object SeekBarMath {

    private const val MEDIA3_TIME_UNSET = Long.MIN_VALUE + 1L
    private const val END_GUARD_MARGIN_MS = 250L
    private const val MIN_GUARDED_DURATION_MS = 1_000L

    /**
     * Resolves a valid positive duration in milliseconds from live player state, UI state,
     * and item metadata, returning 0L safely when duration is unknown or unset.
     */
    fun resolveEffectiveDurationMs(
        playerDurationMs: Long,
        stateDurationMs: Long,
        itemDurationMs: Long
    ): Long {
        fun valid(value: Long): Long? =
            value.takeIf { it != MEDIA3_TIME_UNSET && it != Long.MIN_VALUE && it > 0L }

        return valid(playerDurationMs) ?: valid(stateDurationMs) ?: valid(itemDurationMs) ?: 0L
    }

    /**
     * Converts [positionMs] and [durationMs] into a normalized [0f..1f] slider progress value,
     * safely handling unknown (<= 0L) or out-of-range durations without NaN or jumping.
     */
    fun positionToFraction(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L) return 0f
        val safePos = positionMs.coerceIn(0L, durationMs)
        val raw = safePos.toDouble() / durationMs.toDouble()
        return raw.toFloat().coerceIn(0f, 1f)
    }

    /**
     * Converts a normalized [fraction] in [0f..1f] into an accurate millisecond seek target.
     * Uses Double arithmetic to prevent Float precision drift on multi-hour media and guards
     * against seeking directly onto the terminal frame when [preventImmediateCompletion] is true.
     */
    fun fractionToPositionMs(
        fraction: Float,
        durationMs: Long,
        preventImmediateCompletion: Boolean = true
    ): Long {
        if (durationMs <= 0L || !fraction.isFinite()) return 0L
        val clampedFraction = fraction.coerceIn(0f, 1f)
        val rawTargetMs = (clampedFraction.toDouble() * durationMs.toDouble()).roundToLong()
        return clampSeekTargetMs(
            targetMs = rawTargetMs,
            durationMs = durationMs,
            preventImmediateCompletion = preventImmediateCompletion
        )
    }

    /**
     * Clamps a millisecond seek target safely within `[0, maxSeekTarget]`. Leaving a small
     * safety margin below [durationMs] prevents Media3/ExoPlayer from immediately entering
     * STATE_ENDED and skipping tracks when dragging/tapping near the end.
     */
    fun clampSeekTargetMs(
        targetMs: Long,
        durationMs: Long,
        preventImmediateCompletion: Boolean = true
    ): Long {
        if (durationMs <= 0L) return targetMs.coerceAtLeast(0L)
        val maxTarget = if (preventImmediateCompletion && durationMs > MIN_GUARDED_DURATION_MS) {
            durationMs - END_GUARD_MARGIN_MS
        } else {
            durationMs
        }
        return targetMs.coerceIn(0L, maxTarget)
    }

    /**
     * Maps a touch X coordinate in pixels across a seekbar of [widthPx] (accounting for visual
     * [thumbRadiusPx] padding at both ends) into a normalized `[0f..1f]` progress fraction.
     */
    fun touchXToFraction(
        xPx: Float,
        widthPx: Float,
        thumbRadiusPx: Float = 0f
    ): Float {
        if (!xPx.isFinite() || !widthPx.isFinite() || widthPx <= 1f) return 0f
        val safeInset = thumbRadiusPx.coerceIn(0f, widthPx * 0.25f)
        val startX = safeInset
        val endX = (widthPx - safeInset).coerceAtLeast(startX + 1f)
        return ((xPx - startX) / (endX - startX)).coerceIn(0f, 1f)
    }
}
