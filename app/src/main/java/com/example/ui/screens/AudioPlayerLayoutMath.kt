package com.example.ui.screens

import android.util.LruCache

internal data class AdaptiveAudioLayout(
    val artworkWidthDp: Float,
    val artworkHeightDp: Float,
    val gapTopToArtDp: Float,
    val gapArtToInfoDp: Float,
    val gapInfoToSeekDp: Float,
    val gapSeekToControlsDp: Float,
    val gapControlsToQuickDp: Float,
    val gapQuickToUpNextDp: Float,
    val gapUpNextToVolumeDp: Float,
    val bottomPaddingDp: Float,
    val isCompact: Boolean,
    val needsScroll: Boolean
)

/**
 * Computes exact aspect-ratio-preserving artwork dimensions and evenly distributed responsive
 * section spacing for the full-screen audio player across rectangular, square, and portrait
 * thumbnails on any screen height.
 */
internal object AudioPlayerLayoutMath {
    const val MIN_ASPECT_RATIO = 0.55f
    const val MAX_ASPECT_RATIO = 2.35f

    private val aspectRatioCache = LruCache<String, Float>(64)

    fun getCachedAspectRatio(key: String): Float? {
        if (key.isEmpty()) return null
        return synchronized(aspectRatioCache) { aspectRatioCache.get(key) }
    }

    fun putCachedAspectRatio(key: String, ratio: Float) {
        if (key.isEmpty() || !ratio.isFinite() || ratio <= 0.1f) return
        val clamped = ratio.coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)
        synchronized(aspectRatioCache) { aspectRatioCache.put(key, clamped) }
    }

    fun compute(
        screenWidthDp: Float,
        screenHeightDp: Float,
        horizontalPaddingDp: Float,
        rawAspectRatio: Float,
        hasNextItem: Boolean
    ): AdaptiveAudioLayout {
        val safeAspectRatio = (if (rawAspectRatio.isFinite() && rawAspectRatio > 0.1f) rawAspectRatio else 1f)
            .coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)
        val isCompact = screenHeightDp < 700f
        val availableWidth = (screenWidthDp - horizontalPaddingDp * 2f).coerceAtLeast(180f)

        val topBarDp = 50f
        val infoDp = if (isCompact) 52f else 58f
        val seekDp = 54f
        val controlsDp = if (isCompact) 62f else 70f
        val quickDp = if (isCompact) 54f else 60f
        val upNextDp = if (hasNextItem) (if (isCompact) 70f else 76f) else 0f
        val volumeDp = 46f
        val fixedContentDp = topBarDp + infoDp + seekDp + controlsDp + quickDp + upNextDp + volumeDp

        val minTopToArt = 4f
        val minArtToInfo = 10f
        val minInfoToSeek = 4f
        val minSeekToControls = 4f
        val minControlsToQuick = 8f
        val minQuickToUpNext = if (hasNextItem) 8f else 0f
        val minUpNextToVolume = 8f
        val minBottom = 10f
        val totalMinGaps = minTopToArt + minArtToInfo + minInfoToSeek + minSeekToControls +
            minControlsToQuick + minQuickToUpNext + minUpNextToVolume + minBottom

        val artworkBudget = (screenHeightDp - fixedContentDp - totalMinGaps).coerceAtLeast(120f)
        val maxRatioFraction = if (hasNextItem) 0.37f else 0.44f
        val maxArtworkHeight = minOf(artworkBudget, screenHeightDp * maxRatioFraction).coerceAtLeast(120f)

        val heightIfFullWidth = availableWidth / safeAspectRatio
        val artworkWidth: Float
        val artworkHeight: Float
        if (heightIfFullWidth <= maxArtworkHeight) {
            artworkWidth = availableWidth
            artworkHeight = heightIfFullWidth.coerceAtLeast(100f)
        } else {
            artworkHeight = maxArtworkHeight
            artworkWidth = (maxArtworkHeight * safeAspectRatio).coerceAtMost(availableWidth)
        }

        val rawRemaining = screenHeightDp - fixedContentDp - artworkHeight - totalMinGaps
        val needsScroll = rawRemaining < -1f
        val extra = rawRemaining.coerceAtLeast(0f)

        val extraTop = (extra * 0.11f).coerceAtMost(18f)
        val extraArtToInfo = (extra * 0.21f).coerceAtMost(28f)
        val extraInfoToSeek = (extra * 0.12f).coerceAtMost(16f)
        val extraSeekToControls = (extra * 0.10f).coerceAtMost(14f)
        val extraControlsToQuick = (extra * 0.19f).coerceAtMost(22f)
        val extraQuickToUpNext = if (hasNextItem) (extra * 0.12f).coerceAtMost(16f) else 0f
        val extraUpNextToVolume = (extra * 0.09f).coerceAtMost(14f)
        val extraBottom = (extra * 0.06f).coerceAtMost(12f)

        val distributed = extraTop + extraArtToInfo + extraInfoToSeek + extraSeekToControls +
            extraControlsToQuick + extraQuickToUpNext + extraUpNextToVolume + extraBottom
        val leftover = (extra - distributed).coerceAtLeast(0f)

        return AdaptiveAudioLayout(
            artworkWidthDp = artworkWidth,
            artworkHeightDp = artworkHeight,
            gapTopToArtDp = minTopToArt + extraTop + leftover * 0.45f,
            gapArtToInfoDp = minArtToInfo + extraArtToInfo + leftover * 0.55f,
            gapInfoToSeekDp = minInfoToSeek + extraInfoToSeek,
            gapSeekToControlsDp = minSeekToControls + extraSeekToControls,
            gapControlsToQuickDp = minControlsToQuick + extraControlsToQuick,
            gapQuickToUpNextDp = minQuickToUpNext + extraQuickToUpNext,
            gapUpNextToVolumeDp = minUpNextToVolume + extraUpNextToVolume,
            bottomPaddingDp = minBottom + extraBottom,
            isCompact = isCompact,
            needsScroll = needsScroll
        )
    }
}
