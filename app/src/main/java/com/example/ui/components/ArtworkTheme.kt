package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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

/**
 * Shared reactive composable that extracts, caches, and smoothly animates the active track's
 * [ArtworkColorPalette]. Sharing a single instance across the full-screen audio player, queue sheet,
 * and bottom mini player eliminates flicker, avoids duplicate bitmap decoding, and guarantees instant
 * visual synchronization whenever the song changes or Dynamic Artwork Colors is toggled.
 */
@Composable
fun rememberSynchronizedArtworkPalette(
    item: MediaItemModel?,
    dynamicArtworkColorsEnabled: Boolean,
    defaultAccentColor: Color = ArtworkColorPalette.AmoledDefault.accentColor
): ArtworkColorPalette {
    val context = LocalContext.current
    val cacheKey = if (item != null) "${item.uri}|${item.albumArtUri.orEmpty()}" else ""
    val fallbackPalette = remember(defaultAccentColor) {
        ArtworkPaletteExtractor.fromAccentColor(defaultAccentColor)
    }

    var targetPalette by remember(cacheKey, dynamicArtworkColorsEnabled, fallbackPalette) {
        val initial = if (!dynamicArtworkColorsEnabled || item == null) {
            fallbackPalette
        } else {
            ArtworkPaletteExtractor.getCached(cacheKey) ?: fallbackPalette
        }
        mutableStateOf(initial)
    }

    LaunchedEffect(cacheKey, dynamicArtworkColorsEnabled, fallbackPalette) {
        if (!dynamicArtworkColorsEnabled || item == null) {
            targetPalette = fallbackPalette
            return@LaunchedEffect
        }

        val cached = ArtworkPaletteExtractor.getCached(cacheKey)
        if (cached != null) {
            targetPalette = cached
            return@LaunchedEffect
        }

        val extracted = withContext(Dispatchers.Default) {
            val isVideo = item.mediaType == MediaType.VIDEO
            val bitmap = MediaThumbnailFetcher.loadThumbnailBitmap(
                context = context,
                request = MediaThumbnailRequest(
                    uri = item.uri,
                    mediaType = item.mediaType,
                    albumArtUri = item.albumArtUri,
                    widthPx = if (isVideo) 640 else 280,
                    heightPx = if (isVideo) 360 else 280
                )
            )
            if (bitmap != null) {
                ArtworkPaletteExtractor.extractFromBitmap(bitmap).takeIf { it.isArtworkDerived } ?: fallbackPalette
            } else {
                fallbackPalette
            }
        }

        if (extracted.isArtworkDerived) {
            ArtworkPaletteExtractor.putCached(cacheKey, extracted)
        }
        targetPalette = extracted
    }

    val animSpec = tween<Color>(durationMillis = 420)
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

    return ArtworkColorPalette(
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

    fun resolveCachedAccent(palette: ArtworkColorPalette?): Color {
        return if (palette != null && palette.isArtworkDerived) {
            ArtworkPaletteExtractor.ensureDarkScrimAccentContrast(palette.accentColor)
        } else {
            fallbackColor
        }
    }

    var targetAccent by remember(cacheKey, fallbackColor) {
        val cached = if (cacheKey.isNotEmpty()) ArtworkPaletteExtractor.getCached(cacheKey) else null
        mutableStateOf(resolveCachedAccent(cached))
    }

    LaunchedEffect(cacheKey, fallbackColor) {
        if (item == null) {
            targetAccent = fallbackColor
            return@LaunchedEffect
        }

        val cached = ArtworkPaletteExtractor.getCached(cacheKey)
        if (cached != null) {
            targetAccent = resolveCachedAccent(cached)
            return@LaunchedEffect
        }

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
            bitmap?.let { ArtworkPaletteExtractor.extractFromBitmap(it) }
        }

        if (extracted != null) {
            ArtworkPaletteExtractor.putCached(cacheKey, extracted)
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
