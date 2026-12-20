package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.ui.theme.CyanPrimary
import com.example.util.ArtworkColorPalette
import com.example.util.ArtworkPaletteExtractor
import com.example.util.MediaThumbnailFetcher
import com.example.util.MediaThumbnailRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Stable
data class SynchronizedArtworkPaletteState(
    val palette: ArtworkColorPalette,
    val onArtworkPaletteExtracted: (cacheKey: String, palette: ArtworkColorPalette) -> Unit,
    val onArtworkUnavailable: (cacheKey: String) -> Unit
)

/**
 * Shared reactive palette state shared across the full-screen audio player, queue sheet, and
 * bottom mini player. Never flashes back to a hardcoded blue/cyan color on track changes, guards
 * all async results against stale song keys, and accepts direct extraction from Coil's displayed
 * artwork drawable for instant, exact color synchronization.
 */
@Composable
fun rememberSynchronizedArtworkPaletteState(
    item: MediaItemModel?,
    dynamicArtworkColorsEnabled: Boolean,
    defaultAccentColor: Color = ArtworkColorPalette.AmoledDefault.accentColor
): SynchronizedArtworkPaletteState {
    val context = LocalContext.current
    val cacheKey = if (item != null) "${item.uri}|${item.albumArtUri.orEmpty()}" else ""
    val fallbackPalette = remember(defaultAccentColor) {
        ArtworkPaletteExtractor.fromAccentColor(defaultAccentColor)
    }

    val currentCacheKey by rememberUpdatedState(cacheKey)
    val currentDynamicEnabled by rememberUpdatedState(dynamicArtworkColorsEnabled)
    val currentFallback by rememberUpdatedState(fallbackPalette)

    // Hold targetPalette across track changes (never reset to cyan/blue while new art loads)
    var targetPalette by remember {
        val initial = if (!dynamicArtworkColorsEnabled || item == null) {
            fallbackPalette
        } else {
            ArtworkPaletteExtractor.getCached(cacheKey) ?: fallbackPalette
        }
        mutableStateOf(initial)
    }
    var resolvedKey by remember { mutableStateOf(if (dynamicArtworkColorsEnabled && item != null && ArtworkPaletteExtractor.getCached(cacheKey) != null) cacheKey else "") }

    LaunchedEffect(cacheKey, dynamicArtworkColorsEnabled, fallbackPalette) {
        if (!dynamicArtworkColorsEnabled || item == null) {
            targetPalette = fallbackPalette
            resolvedKey = cacheKey
            return@LaunchedEffect
        }

        val cached = ArtworkPaletteExtractor.getCached(cacheKey)
        if (cached != null && cached.isArtworkDerived) {
            targetPalette = cached
            resolvedKey = cacheKey
            return@LaunchedEffect
        }

        val expectedKey = cacheKey
        val extracted = withContext(Dispatchers.IO) {
            val isVideo = item.mediaType == MediaType.VIDEO
            val bitmap = MediaThumbnailFetcher.loadThumbnailBitmap(
                context = context,
                request = MediaThumbnailRequest(
                    uri = item.uri,
                    mediaType = item.mediaType,
                    albumArtUri = item.albumArtUri,
                    widthPx = if (isVideo) 640 else 360,
                    heightPx = if (isVideo) 360 else 360
                )
            )
            if (bitmap != null) {
                ArtworkPaletteExtractor.extractFromBitmap(bitmap).takeIf { it.isArtworkDerived }
            } else {
                null
            }
        }

        // Guard against stale results from a previous song
        if (currentCacheKey != expectedKey || !currentDynamicEnabled) return@LaunchedEffect

        if (extracted != null && extracted.isArtworkDerived) {
            ArtworkPaletteExtractor.putCached(expectedKey, extracted)
            targetPalette = extracted
            resolvedKey = expectedKey
        } else if (resolvedKey != expectedKey) {
            // Only fall back when we have not already extracted a palette from the displayed artwork
            targetPalette = currentFallback
        }
    }

    val onExtracted = remember {
        { key: String, extracted: ArtworkColorPalette ->
            if (extracted.isArtworkDerived && key.isNotEmpty()) {
                ArtworkPaletteExtractor.putCached(key, extracted)
                if (currentDynamicEnabled && currentCacheKey == key) {
                    targetPalette = extracted
                    resolvedKey = key
                }
            }
        }
    }

    val onUnavailable = remember {
        { key: String ->
            if (currentDynamicEnabled && currentCacheKey == key && resolvedKey != key) {
                val cached = ArtworkPaletteExtractor.getCached(key)
                if (cached != null && cached.isArtworkDerived) {
                    targetPalette = cached
                    resolvedKey = key
                } else {
                    targetPalette = currentFallback
                }
            }
        }
    }

    val animSpec = tween<Color>(durationMillis = 380)
    val bgTop by animateColorAsState(targetPalette.backgroundTop, animSpec, label = "art_bg_top")
    val bgMid by animateColorAsState(targetPalette.backgroundMid, animSpec, label = "art_bg_mid")
    val bgBottom by animateColorAsState(targetPalette.backgroundBottom, animSpec, label = "art_bg_bottom")
    val elevated by animateColorAsState(targetPalette.surfaceElevated, animSpec, label = "art_elevated")
    val miniStart by animateColorAsState(targetPalette.containerColor, animSpec, label = "art_mini_start")
    val miniEnd by animateColorAsState(targetPalette.containerEndColor, animSpec, label = "art_mini_end")
    val accent by animateColorAsState(targetPalette.accentColor, animSpec, label = "art_accent")
    val compAccent by animateColorAsState(targetPalette.complementaryAccent, animSpec, label = "art_comp")
    val content by animateColorAsState(targetPalette.contentColor, animSpec, label = "art_content")
    val secondary by animateColorAsState(targetPalette.secondaryContentColor, animSpec, label = "art_secondary")

    val animatedPalette = ArtworkColorPalette(
        backgroundTop = bgTop,
        backgroundMid = bgMid,
        backgroundBottom = bgBottom,
        surfaceElevated = elevated,
        containerColor = miniStart,
        containerEndColor = miniEnd,
        accentColor = accent,
        complementaryAccent = compAccent,
        contentColor = content,
        secondaryContentColor = secondary,
        isArtworkDerived = targetPalette.isArtworkDerived
    )

    return SynchronizedArtworkPaletteState(
        palette = animatedPalette,
        onArtworkPaletteExtracted = onExtracted,
        onArtworkUnavailable = onUnavailable
    )
}

/**
 * Convenience wrapper for callers that only need the animated [ArtworkColorPalette].
 */
@Composable
fun rememberSynchronizedArtworkPalette(
    item: MediaItemModel?,
    dynamicArtworkColorsEnabled: Boolean,
    defaultAccentColor: Color = ArtworkColorPalette.AmoledDefault.accentColor
): ArtworkColorPalette {
    return rememberSynchronizedArtworkPaletteState(
        item = item,
        dynamicArtworkColorsEnabled = dynamicArtworkColorsEnabled,
        defaultAccentColor = defaultAccentColor
    ).palette
}

/**
 * Extracts, caches, and smoothly animates a high-contrast accent color from the currently playing
 * video's thumbnail (never per-frame during playback). Falls back cleanly to [CyanPrimary] when a
 * video thumbnail is unavailable.
 */
@Composable
fun rememberVideoThumbnailAccentColor(
    item: MediaItemModel?,
    fallbackColor: Color = CyanPrimary
): Color {
    val context = LocalContext.current
    val cacheKey = if (item != null) "${item.uri}|${item.albumArtUri.orEmpty()}" else ""
    val currentCacheKey by rememberUpdatedState(cacheKey)

    fun resolveCachedAccent(palette: ArtworkColorPalette?): Color {
        return if (palette != null && palette.isArtworkDerived) {
            ArtworkPaletteExtractor.ensureDarkScrimAccentContrast(palette.accentColor)
        } else {
            fallbackColor
        }
    }

    var targetAccent by remember {
        val cached = if (cacheKey.isNotEmpty()) ArtworkPaletteExtractor.getCached(cacheKey) else null
        mutableStateOf(resolveCachedAccent(cached))
    }

    LaunchedEffect(cacheKey, fallbackColor) {
        if (item == null) {
            targetAccent = fallbackColor
            return@LaunchedEffect
        }

        val cached = ArtworkPaletteExtractor.getCached(cacheKey)
        if (cached != null && cached.isArtworkDerived) {
            targetAccent = resolveCachedAccent(cached)
            return@LaunchedEffect
        }

        val expectedKey = cacheKey
        val extracted = withContext(Dispatchers.Default) {
            val bitmap = MediaThumbnailFetcher.loadThumbnailBitmap(
                context = context,
                request = MediaThumbnailRequest(
                    uri = item.uri,
                    mediaType = item.mediaType,
                    albumArtUri = item.albumArtUri,
                    widthPx = 640,
                    heightPx = 360
                )
            )
            bitmap?.let { ArtworkPaletteExtractor.extractFromBitmap(it).takeIf { p -> p.isArtworkDerived } }
        }

        if (currentCacheKey != expectedKey) return@LaunchedEffect

        if (extracted != null) {
            ArtworkPaletteExtractor.putCached(expectedKey, extracted)
            targetAccent = resolveCachedAccent(extracted)
        } else {
            targetAccent = fallbackColor
        }
    }

    val animatedAccent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(durationMillis = 380),
        label = "video_thumbnail_accent"
    )
    return animatedAccent
}
