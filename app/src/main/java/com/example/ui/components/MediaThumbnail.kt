package com.example.ui.components

import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.example.R
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.util.MediaThumbnailRequest

/**
 * Renders a rounded local video preview frame or embedded audio album artwork via Coil with
 * [FilterQuality.High] scaling, falling back cleanly to a minimal default icon or bundled
 * default music artwork when unavailable.
 */
@Composable
fun MediaThumbnail(
    item: MediaItemModel,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    requestWidthPx: Int = if (item.mediaType == MediaType.VIDEO) 640 else 280,
    requestHeightPx: Int = if (item.mediaType == MediaType.VIDEO) 360 else 280,
    fallbackIconSize: Dp = 24.dp,
    contentScale: ContentScale = ContentScale.Crop,
    useDefaultArtworkImageFallback: Boolean = false,
    onAspectRatioResolved: ((Float) -> Unit)? = null,
    onArtworkDrawableLoaded: ((Drawable?) -> Unit)? = null,
    overlayContent: @Composable BoxScope.() -> Unit = {}
) {
    val context = LocalContext.current
    var loadedSuccessfully by remember(item.uri, item.albumArtUri) { mutableStateOf(false) }

    val model = remember(item.uri, item.mediaType, item.albumArtUri, requestWidthPx, requestHeightPx) {
        ImageRequest.Builder(context)
            .data(
                MediaThumbnailRequest(
                    uri = item.uri,
                    mediaType = item.mediaType,
                    albumArtUri = item.albumArtUri,
                    widthPx = requestWidthPx,
                    heightPx = requestHeightPx
                )
            )
            .precision(Precision.INEXACT)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .crossfade(100)
            .build()
    }

    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val fallbackBg = remember(item.mediaType) {
        if (item.mediaType == MediaType.VIDEO) {
            Brush.linearGradient(listOf(Color(0xFF171E31), Color(0xFF0E121D)))
        } else {
            Brush.linearGradient(listOf(Color(0xFF1B1F34), Color(0xFF101320)))
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(fallbackBg),
        contentAlignment = Alignment.Center
    ) {
        if (!loadedSuccessfully) {
            if (useDefaultArtworkImageFallback) {
                Image(
                    painter = painterResource(R.drawable.img_default_audio_art_1797374224652),
                    contentDescription = "Default music artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = if (item.mediaType == MediaType.VIDEO) {
                        Icons.Rounded.PlayArrow
                    } else {
                        Icons.Rounded.MusicNote
                    },
                    contentDescription = null,
                    tint = Color(0xFF6B7B9C),
                    modifier = Modifier.size(fallbackIconSize)
                )
            }
        }

        AsyncImage(
            model = model,
            contentDescription = item.title,
            contentScale = contentScale,
            filterQuality = FilterQuality.High,
            onSuccess = { state ->
                if (!loadedSuccessfully) loadedSuccessfully = true
                val drawable = state.result.drawable
                if (onAspectRatioResolved != null) {
                    val unwrapped = com.example.util.ArtworkPaletteExtractor.unwrapDrawable(drawable)
                    val resolvedRatio = when (unwrapped) {
                        is BitmapDrawable -> {
                            val bmp = unwrapped.bitmap
                            if (bmp != null && bmp.width > 0 && bmp.height > 0) {
                                bmp.width.toFloat() / bmp.height.toFloat()
                            } else null
                        }
                        else -> {
                            val intrinsic = state.painter.intrinsicSize
                            if (intrinsic.width.isFinite() && intrinsic.height.isFinite() &&
                                intrinsic.width > 1f && intrinsic.height > 1f
                            ) {
                                intrinsic.width / intrinsic.height
                            } else null
                        }
                    }
                    if (resolvedRatio != null && resolvedRatio.isFinite() && resolvedRatio > 0.1f) {
                        onAspectRatioResolved(resolvedRatio)
                    }
                }
                onArtworkDrawableLoaded?.invoke(drawable)
            },
            onError = {
                if (loadedSuccessfully) loadedSuccessfully = false
                onArtworkDrawableLoaded?.invoke(null)
            },
            modifier = Modifier.fillMaxSize()
        )

        overlayContent()
    }
}
