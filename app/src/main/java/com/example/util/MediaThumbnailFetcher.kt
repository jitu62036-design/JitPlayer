package com.example.util

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Size
import coil.Coil
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.ImageRequest
import coil.request.Options
import coil.request.SuccessResult
import com.example.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import kotlin.math.roundToInt

/**
 * Typed Coil image request model for local video preview frames and embedded/MediaStore audio artwork.
 */
data class MediaThumbnailRequest(
    val uri: String,
    val mediaType: MediaType,
    val albumArtUri: String? = null,
    val widthPx: Int = if (mediaType == MediaType.VIDEO) 640 else 280,
    val heightPx: Int = if (mediaType == MediaType.VIDEO) 360 else 280
) {
    val cacheKey: String
        get() = "v2|${mediaType.name}|$uri|${albumArtUri.orEmpty()}|${widthPx}x$heightPx"
}

class MediaThumbnailKeyer : Keyer<MediaThumbnailRequest> {
    override fun key(data: MediaThumbnailRequest, options: Options): String = data.cacheKey
}

/**
 * Custom Coil [Fetcher] that generates high-resolution local video preview frames directly from
 * source files (minimum 480x270 for landscape videos when source permits, preserving original aspect
 * ratio for both landscape and portrait videos, and selecting clear non-black frames) as well as
 * sharp embedded audio album artwork with ARGB_8888 decoding and bounded memory/disk caching.
 */
class MediaThumbnailFetcher(
    private val context: Context,
    private val data: MediaThumbnailRequest
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val cacheDir = thumbnailCacheDir(context)
        val cacheFile = File(cacheDir, "${sha256Short(data.cacheKey)}.jpg")

        // 1. Fast path: bounded high-quality disk cache hit (no extraction semaphore needed)
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            val cachedBitmap = decodeSampledFile(cacheFile, data.widthPx, data.heightPx)
            if (cachedBitmap != null && !isUndersizedLegacyVideoThumb(cachedBitmap)) {
                cacheFile.setLastModified(System.currentTimeMillis())
                return@withContext DrawableResult(
                    drawable = BitmapDrawable(context.resources, cachedBitmap),
                    isSampled = false,
                    dataSource = DataSource.DISK
                )
            } else {
                cachedBitmap?.recycle()
                runCatching { cacheFile.delete() }
            }
        }

        // 2. Bounded extraction concurrency so visible items load first without CPU/RAM spikes
        val semaphore = getExtractionSemaphore(context)
        val extracted: Bitmap = semaphore.withPermit {
            // Re-check disk cache in case another request for the same item just finished
            if (cacheFile.exists() && cacheFile.length() > 0L) {
                val raceHit = decodeSampledFile(cacheFile, data.widthPx, data.heightPx)
                if (raceHit != null && !isUndersizedLegacyVideoThumb(raceHit)) {
                    return@withPermit raceHit
                }
                raceHit?.recycle()
            }

            when (data.mediaType) {
                MediaType.VIDEO -> extractVideoThumbnail(context, data.uri, data.widthPx, data.heightPx)
                MediaType.AUDIO -> extractAudioArtwork(context, data.uri, data.albumArtUri, data.widthPx, data.heightPx)
            }
        } ?: return@withContext null

        // 3. Persist high-quality thumbnail to bounded disk cache for instant reloads
        saveThumbnailToCache(cacheDir, cacheFile, extracted, data.mediaType)

        DrawableResult(
            drawable = BitmapDrawable(context.resources, extracted),
            isSampled = false,
            dataSource = DataSource.DISK
        )
    }

    private fun isUndersizedLegacyVideoThumb(bitmap: Bitmap): Boolean {
        if (data.mediaType != MediaType.VIDEO) return false
        val isLandscape = bitmap.width >= bitmap.height
        return if (isLandscape) {
            data.widthPx >= MIN_LANDSCAPE_WIDTH_PX && bitmap.width < MIN_LANDSCAPE_WIDTH_PX - 16
        } else {
            data.heightPx >= MIN_LANDSCAPE_WIDTH_PX && bitmap.height < MIN_LANDSCAPE_WIDTH_PX - 16
        }
    }

    class Factory(private val appContext: Context) : Fetcher.Factory<MediaThumbnailRequest> {
        override fun create(
            data: MediaThumbnailRequest,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = MediaThumbnailFetcher(appContext, data)
    }

    companion object {
        internal const val MIN_LANDSCAPE_WIDTH_PX = 480
        internal const val MIN_LANDSCAPE_HEIGHT_PX = 270
        private const val CACHE_DIR_NAME = "jitplay_thumbs_v2"
        private const val LEGACY_CACHE_DIR_NAME = "jitplay_thumbs"
        private const val MAX_DISK_CACHE_BYTES = 64L * 1024L * 1024L
        private const val TRIM_TARGET_BYTES = 48L * 1024L * 1024L

        @Volatile
        private var extractionSemaphore: Semaphore? = null

        private fun getExtractionSemaphore(context: Context): Semaphore {
            return extractionSemaphore ?: synchronized(this) {
                extractionSemaphore ?: run {
                    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                    val isLowRam = am?.isLowRamDevice == true
                    val cores = Runtime.getRuntime().availableProcessors()
                    val permits = when {
                        isLowRam -> 2
                        cores <= 4 -> 2
                        else -> 3
                    }
                    Semaphore(permits).also { extractionSemaphore = it }
                }
            }
        }

        /**
         * Loads a software bitmap through Coil's shared cache for palette extraction without
         * duplicating media file decoding when artwork is already cached.
         */
        suspend fun loadThumbnailBitmap(
            context: Context,
            request: MediaThumbnailRequest
        ): Bitmap? = withContext(Dispatchers.IO) {
            runCatching {
                val appCtx = context.applicationContext
                val imageRequest = ImageRequest.Builder(appCtx)
                    .data(request)
                    .allowHardware(false) // Software bitmap needed for getPixels palette extraction
                    .precision(coil.size.Precision.INEXACT)
                    .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                    .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                    .size(request.widthPx, request.heightPx)
                    .build()
                val result = Coil.imageLoader(appCtx).execute(imageRequest)
                if (result is SuccessResult) {
                    val resolved = ArtworkPaletteExtractor.unwrapDrawable(result.drawable)
                    val bmp = (resolved as? BitmapDrawable)?.bitmap
                    if (bmp != null && !bmp.isRecycled) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                            bmp.config == Bitmap.Config.HARDWARE
                        ) {
                            bmp.copy(Bitmap.Config.ARGB_8888, false)
                        } else {
                            bmp
                        }
                    } else {
                        null
                    }
                } else {
                    null
                }
            }.getOrNull()
        }

        /**
         * Removes legacy v1 low-resolution thumbnail cache directories so previously cached blurry
         * thumbnails are automatically regenerated at high quality.
         */
        fun purgeLegacyCachesIfNeeded(context: Context) {
            runCatching {
                val legacyThumbs = File(context.cacheDir, LEGACY_CACHE_DIR_NAME)
                if (legacyThumbs.exists()) {
                    legacyThumbs.deleteRecursively()
                }
                val legacyCoilCache = File(context.cacheDir, "image_cache")
                if (legacyCoilCache.exists()) {
                    legacyCoilCache.deleteRecursively()
                }
            }
        }

        fun clearDiskCache(context: Context) {
            runCatching {
                thumbnailCacheDir(context).listFiles()?.forEach { it.delete() }
            }
        }

        private fun thumbnailCacheDir(context: Context): File {
            return File(context.cacheDir, CACHE_DIR_NAME).apply {
                if (!exists()) mkdirs()
            }
        }

        private fun extractVideoThumbnail(
            context: Context,
            rawUri: String,
            reqW: Int,
            reqH: Int
        ): Bitmap? {
            val uri = runCatching { Uri.parse(rawUri) }.getOrNull() ?: return null

            // Primary: extract directly from the original video file to preserve aspect ratio,
            // enforce >= 480x270 resolution (where source permits), and avoid black/blank frames.
            val retriever = MediaMetadataRetriever()
            val directFrame = try {
                if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                    retriever.setDataSource(uri.path)
                } else {
                    retriever.setDataSource(context, uri)
                }

                val rawWidth = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                val rawHeight = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0
                val (effectiveW, effectiveH) = if (rotation == 90 || rotation == 270) {
                    rawHeight to rawWidth
                } else {
                    rawWidth to rawHeight
                }

                val (targetW, targetH) = computeTargetDimensions(
                    srcW = effectiveW,
                    srcH = effectiveH,
                    reqW = reqW,
                    reqH = reqH
                )

                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L

                selectBestVideoFrame(
                    retriever = retriever,
                    durationMs = durationMs,
                    targetW = targetW,
                    targetH = targetH
                )?.let { frame ->
                    scaleDownPreservingAspect(frame, targetW, targetH)
                }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }

            if (directFrame != null) return directFrame

            // Fallback: Android 10+ ContentResolver thumbnail if direct file access was blocked
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
                val fallbackW = maxOf(reqW, MIN_LANDSCAPE_WIDTH_PX)
                val fallbackH = maxOf(reqH, MIN_LANDSCAPE_HEIGHT_PX)
                val nativeThumb = runCatching {
                    context.contentResolver.loadThumbnail(uri, Size(fallbackW, fallbackH), null)
                }.getOrNull()
                if (nativeThumb != null) {
                    return scaleDownPreservingAspect(nativeThumb, fallbackW, fallbackH)
                }
            }

            return null
        }

        private fun selectBestVideoFrame(
            retriever: MediaMetadataRetriever,
            durationMs: Long,
            targetW: Int,
            targetH: Int
        ): Bitmap? {
            val candidateTimestampsUs = buildCandidateTimestampsUs(durationMs)
            var bestFrame: Bitmap? = null
            var bestScore = Double.NEGATIVE_INFINITY

            for (timeUs in candidateTimestampsUs) {
                val frame = retrieveScaledVideoFrame(retriever, timeUs, targetW, targetH) ?: continue
                val metrics = evaluateFrameClarity(frame)
                val score = metrics.clarityScore

                if (metrics.isClear) {
                    if (bestFrame != null && bestFrame !== frame && !bestFrame.isRecycled) {
                        bestFrame.recycle()
                    }
                    return frame
                }

                if (score > bestScore) {
                    if (bestFrame != null && bestFrame !== frame && !bestFrame.isRecycled) {
                        bestFrame.recycle()
                    }
                    bestFrame = frame
                    bestScore = score
                } else if (!frame.isRecycled) {
                    frame.recycle()
                }
            }

            return bestFrame
        }

        internal fun buildCandidateTimestampsUs(durationMs: Long): List<Long> {
            return when {
                durationMs >= 15_000L -> listOf(
                    (durationMs * 15L / 100L) * 1000L,
                    (durationMs * 35L / 100L) * 1000L,
                    (durationMs * 55L / 100L) * 1000L,
                    (durationMs * 8L / 100L) * 1000L,
                    2_000_000L
                )
                durationMs >= 3_000L -> listOf(
                    (durationMs * 25L / 100L) * 1000L,
                    (durationMs * 55L / 100L) * 1000L,
                    1_000_000L,
                    0L
                )
                durationMs > 0L -> listOf((durationMs / 2L) * 1000L, 0L)
                else -> listOf(0L)
            }.distinct()
        }

        internal data class FrameClarityMetrics(
            val isClear: Boolean,
            val clarityScore: Double
        )

        private fun evaluateFrameClarity(bitmap: Bitmap): FrameClarityMetrics {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return FrameClarityMetrics(false, -1.0)

            // Sample a fast 16x16 grid without allocating any temporary bitmap
            val steps = 16
            var sumLuma = 0.0
            var sumSq = 0.0
            var count = 0

            val stepX = (w / steps).coerceAtLeast(1)
            val stepY = (h / steps).coerceAtLeast(1)
            var y = stepY / 2
            while (y < h) {
                var x = stepX / 2
                while (x < w) {
                    val px = bitmap.getPixel(x, y)
                    val r = (px ushr 16) and 0xFF
                    val g = (px ushr 8) and 0xFF
                    val b = px and 0xFF
                    val luma = 0.2126 * r + 0.7152 * g + 0.0722 * b
                    sumLuma += luma
                    sumSq += luma * luma
                    count++
                    x += stepX
                }
                y += stepY
            }

            if (count == 0) return FrameClarityMetrics(false, -1.0)
            val mean = sumLuma / count
            val variance = (sumSq / count) - (mean * mean)
            return evaluateLumaAndVariance(mean, variance)
        }

        internal fun evaluateLumaAndVariance(meanLuma: Double, variance: Double): FrameClarityMetrics {
            val notBlackOrBlown = meanLuma in 18.0..244.0
            val hasDetail = variance >= 60.0
            val isClear = notBlackOrBlown && hasDetail
            val lumaBonus = when {
                meanLuma in 24.0..230.0 -> 800.0
                meanLuma >= 12.0 -> 200.0
                else -> 0.0
            }
            val score = variance.coerceAtMost(2500.0) + lumaBonus
            return FrameClarityMetrics(isClear = isClear, clarityScore = score)
        }

        private fun retrieveScaledVideoFrame(
            retriever: MediaMetadataRetriever,
            timeUs: Long,
            targetW: Int,
            targetH: Int
        ): Bitmap? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                runCatching {
                    retriever.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        targetW.coerceAtLeast(160),
                        targetH.coerceAtLeast(90)
                    )
                }.getOrNull() ?: runCatching {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }.getOrNull()
            } else {
                runCatching {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }.getOrNull()
            }
        }

        /**
         * Computes high-resolution thumbnail dimensions while strictly preserving original
         * landscape/portrait aspect ratio and guaranteeing >= 480x270 for landscape sources
         * whenever source resolution permits (never artificially upscaling low-res sources).
         */
        internal fun computeTargetDimensions(
            srcW: Int,
            srcH: Int,
            reqW: Int,
            reqH: Int
        ): Pair<Int, Int> {
            if (srcW <= 0 || srcH <= 0) {
                return maxOf(reqW, MIN_LANDSCAPE_WIDTH_PX) to maxOf(reqH, MIN_LANDSCAPE_HEIGHT_PX)
            }

            val isPortrait = srcH > srcW
            val desiredMaxW: Int
            val desiredMaxH: Int

            if (!isPortrait) {
                desiredMaxW = maxOf(reqW, MIN_LANDSCAPE_WIDTH_PX)
                desiredMaxH = maxOf(reqH, MIN_LANDSCAPE_HEIGHT_PX)
            } else {
                val longReq = maxOf(reqW, reqH, MIN_LANDSCAPE_WIDTH_PX)
                val shortReq = maxOf(minOf(reqW, reqH), MIN_LANDSCAPE_HEIGHT_PX)
                desiredMaxW = shortReq
                desiredMaxH = longReq
            }

            // Never upscale above original source dimensions
            if (srcW <= desiredMaxW && srcH <= desiredMaxH) {
                return srcW to srcH
            }

            val fitScale = minOf(
                desiredMaxW.toFloat() / srcW.toFloat(),
                desiredMaxH.toFloat() / srcH.toFloat()
            )
            var outW = (srcW * fitScale).roundToInt().coerceAtLeast(1)
            var outH = (srcH * fitScale).roundToInt().coerceAtLeast(1)

            // Guarantee >= 480x270 minimum for landscape videos when source permits
            if (!isPortrait && srcW >= MIN_LANDSCAPE_WIDTH_PX && srcH >= MIN_LANDSCAPE_HEIGHT_PX) {
                if (outW < MIN_LANDSCAPE_WIDTH_PX) {
                    val boost = MIN_LANDSCAPE_WIDTH_PX.toFloat() / srcW.toFloat()
                    outW = MIN_LANDSCAPE_WIDTH_PX
                    outH = (srcH * boost).roundToInt().coerceAtLeast(1)
                }
                if (outH < MIN_LANDSCAPE_HEIGHT_PX) {
                    val boost = MIN_LANDSCAPE_HEIGHT_PX.toFloat() / srcH.toFloat()
                    outH = MIN_LANDSCAPE_HEIGHT_PX
                    outW = (srcW * boost).roundToInt().coerceAtLeast(1)
                }
            } else if (isPortrait && srcH >= MIN_LANDSCAPE_WIDTH_PX && srcW >= MIN_LANDSCAPE_HEIGHT_PX) {
                if (outH < MIN_LANDSCAPE_WIDTH_PX) {
                    val boost = MIN_LANDSCAPE_WIDTH_PX.toFloat() / srcH.toFloat()
                    outH = MIN_LANDSCAPE_WIDTH_PX
                    outW = (srcW * boost).roundToInt().coerceAtLeast(1)
                }
            }

            return outW.coerceAtMost(srcW) to outH.coerceAtMost(srcH)
        }

        private fun extractAudioArtwork(
            context: Context,
            rawUri: String,
            albumArtUri: String?,
            widthPx: Int,
            heightPx: Int
        ): Bitmap? {
            val uri = runCatching { Uri.parse(rawUri) }.getOrNull()

            // 1. Prefer original high-resolution embedded album artwork (ID3, MP4, FLAC, OGG)
            if (uri != null) {
                val embedded = extractEmbeddedAudioPicture(context, uri, widthPx, heightPx)
                if (embedded != null) return embedded
            }

            // 2. Android 10+ native audio thumbnail loader
            if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
                val nativeArt = runCatching {
                    context.contentResolver.loadThumbnail(
                        uri,
                        Size(widthPx.coerceAtLeast(240), heightPx.coerceAtLeast(240)),
                        null
                    )
                }.getOrNull()
                if (nativeArt != null) return scaleDownPreservingAspect(nativeArt, widthPx, heightPx)
            }

            // 3. Fallback to MediaStore albumArtUri
            if (!albumArtUri.isNullOrBlank()) {
                val artUri = runCatching { Uri.parse(albumArtUri) }.getOrNull()
                if (artUri != null) {
                    val bytes = runCatching {
                        context.contentResolver.openInputStream(artUri)?.use { it.readBytes() }
                    }.getOrNull()
                    if (bytes != null && bytes.isNotEmpty()) {
                        return decodeSampledBytes(bytes, widthPx, heightPx)
                    }
                }
            }

            return null
        }

        private fun extractEmbeddedAudioPicture(
            context: Context,
            uri: Uri,
            widthPx: Int,
            heightPx: Int
        ): Bitmap? {
            val retriever = MediaMetadataRetriever()
            return try {
                if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                    retriever.setDataSource(uri.path)
                } else {
                    retriever.setDataSource(context, uri)
                }
                val bytes = retriever.embeddedPicture
                if (bytes != null && bytes.isNotEmpty()) {
                    decodeSampledBytes(bytes, widthPx, heightPx)
                } else {
                    null
                }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }

        private fun decodeSampledBytes(bytes: ByteArray, reqW: Int, reqH: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            return scaleDownPreservingAspect(decoded, reqW, reqH)
        }

        private fun decodeSampledFile(file: File, reqW: Int, reqH: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            return BitmapFactory.decodeFile(file.absolutePath, opts)
        }

        internal fun calculateInSampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
            var inSampleSize = 1
            val targetW = reqW.coerceAtLeast(64)
            val targetH = reqH.coerceAtLeast(64)
            if (srcH > targetH || srcW > targetW) {
                val halfH = srcH / 2
                val halfW = srcW / 2
                while ((halfH / inSampleSize) >= targetH && (halfW / inSampleSize) >= targetW) {
                    inSampleSize *= 2
                }
            }
            return inSampleSize
        }

        private fun scaleDownPreservingAspect(bitmap: Bitmap, maxW: Int, maxH: Int): Bitmap {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= maxW && h <= maxH) return bitmap
            val ratio = minOf(maxW.toFloat() / w.toFloat(), maxH.toFloat() / h.toFloat())
            val dstW = (w * ratio).roundToInt().coerceAtLeast(1)
            val dstH = (h * ratio).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bitmap, dstW, dstH, true)
            if (scaled !== bitmap && !bitmap.isRecycled) {
                bitmap.recycle()
            }
            return scaled
        }

        private fun saveThumbnailToCache(
            cacheDir: File,
            targetFile: File,
            bitmap: Bitmap,
            mediaType: MediaType
        ) {
            runCatching {
                val temp = File(cacheDir, "${targetFile.name}.tmp")
                val quality = if (mediaType == MediaType.AUDIO) 95 else 92
                FileOutputStream(temp).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                }
                if (temp.exists() && temp.length() > 0L) {
                    if (targetFile.exists()) targetFile.delete()
                    temp.renameTo(targetFile)
                }
                trimDiskCacheIfOversized(cacheDir)
            }
        }

        private fun trimDiskCacheIfOversized(cacheDir: File) {
            val files = cacheDir.listFiles()?.filter { it.isFile } ?: return
            var total = files.sumOf { it.length() }
            if (total <= MAX_DISK_CACHE_BYTES) return
            val oldestFirst = files.sortedBy { it.lastModified() }
            for (file in oldestFirst) {
                if (total <= TRIM_TARGET_BYTES) break
                val size = file.length()
                if (file.delete()) {
                    total -= size
                }
            }
        }

        private fun sha256Short(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
            return digest.take(12).joinToString("") { "%02x".format(it) }
        }
    }
}
