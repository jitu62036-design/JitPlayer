package com.example.util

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
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Typed Coil image request model for local video preview frames and embedded/MediaStore audio artwork.
 */
data class MediaThumbnailRequest(
    val uri: String,
    val mediaType: MediaType,
    val albumArtUri: String? = null,
    val widthPx: Int = 320,
    val heightPx: Int = 180
) {
    val cacheKey: String
        get() = "${mediaType.name}|$uri|${albumArtUri.orEmpty()}|${widthPx}x$heightPx"
}

class MediaThumbnailKeyer : Keyer<MediaThumbnailRequest> {
    override fun key(data: MediaThumbnailRequest, options: Options): String = data.cacheKey
}

/**
 * Custom Coil [Fetcher] that extracts real local video preview frames and embedded audio album artwork
 * with an efficient bounded disk thumbnail cache, strict RGB_565 downsampling, and safe resource cleanup.
 */
class MediaThumbnailFetcher(
    private val context: Context,
    private val data: MediaThumbnailRequest
) : Fetcher {

    override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
        val cacheDir = thumbnailCacheDir(context)
        val cacheFile = File(cacheDir, "${sha256Short(data.cacheKey)}.jpg")

        // 1. Fast path: bounded disk thumbnail cache hit
        if (cacheFile.exists() && cacheFile.length() > 0L) {
            val cachedBitmap = decodeSampledFile(cacheFile, data.widthPx, data.heightPx)
            if (cachedBitmap != null) {
                cacheFile.setLastModified(System.currentTimeMillis())
                return@withContext DrawableResult(
                    drawable = BitmapDrawable(context.resources, cachedBitmap),
                    isSampled = true,
                    dataSource = DataSource.DISK
                )
            }
        }

        // 2. Extract fresh thumbnail / embedded artwork
        val extracted: Bitmap = when (data.mediaType) {
            MediaType.VIDEO -> extractVideoThumbnail(context, data.uri, data.widthPx, data.heightPx)
            MediaType.AUDIO -> extractAudioArtwork(context, data.uri, data.albumArtUri, data.widthPx, data.heightPx)
        } ?: return@withContext null

        // 3. Persist compact JPEG to bounded disk cache for instant reloads
        saveThumbnailToCache(cacheDir, cacheFile, extracted)

        DrawableResult(
            drawable = BitmapDrawable(context.resources, extracted),
            isSampled = true,
            dataSource = DataSource.DISK
        )
    }

    class Factory(private val appContext: Context) : Fetcher.Factory<MediaThumbnailRequest> {
        override fun create(
            data: MediaThumbnailRequest,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher = MediaThumbnailFetcher(appContext, data)
    }

    companion object {
        private const val MAX_DISK_CACHE_BYTES = 25L * 1024L * 1024L // 25 MB thumbnail cache ceiling
        private const val TRIM_TARGET_BYTES = 18L * 1024L * 1024L

        /**
         * Loads a downsampled thumbnail bitmap through Coil's shared memory & disk cache so
         * callers (such as the Mini Player palette extractor) reuse already-decoded artwork.
         */
        suspend fun loadThumbnailBitmap(
            context: Context,
            request: MediaThumbnailRequest
        ): Bitmap? = withContext(Dispatchers.IO) {
            runCatching {
                val imageRequest = ImageRequest.Builder(context)
                    .data(request)
                    .allowHardware(false) // Software bitmap needed for getPixels palette extraction
                    .size(request.widthPx, request.heightPx)
                    .build()
                val result = Coil.imageLoader(context).execute(imageRequest)
                if (result is SuccessResult) {
                    (result.drawable as? BitmapDrawable)?.bitmap
                } else {
                    null
                }
            }.getOrNull()
        }

        fun clearDiskCache(context: Context) {
            runCatching {
                thumbnailCacheDir(context).listFiles()?.forEach { it.delete() }
            }
        }

        private fun thumbnailCacheDir(context: Context): File {
            return File(context.cacheDir, "jitplay_thumbs").apply {
                if (!exists()) mkdirs()
            }
        }

        private fun extractVideoThumbnail(
            context: Context,
            rawUri: String,
            widthPx: Int,
            heightPx: Int
        ): Bitmap? {
            val uri = runCatching { Uri.parse(rawUri) }.getOrNull() ?: return null

            // Fast native MediaStore / ContentResolver thumbnail on Android 10+
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
                val nativeThumb = runCatching {
                    context.contentResolver.loadThumbnail(
                        uri,
                        Size(widthPx.coerceAtLeast(160), heightPx.coerceAtLeast(90)),
                        null
                    )
                }.getOrNull()
                if (nativeThumb != null) {
                    return scaleDownIfNeeded(nativeThumb, widthPx, heightPx)
                }
            }

            // Fallback: MediaMetadataRetriever (works for file://, Vault, SAF, MKV/AVI/MOV/WebM, API 24-28)
            val retriever = MediaMetadataRetriever()
            return try {
                if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                    retriever.setDataSource(uri.path)
                } else {
                    retriever.setDataSource(context, uri)
                }
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val targetUs = when {
                    durationMs >= 10_000L -> (durationMs / 10L) * 1000L // 10% into video to avoid black frames
                    durationMs >= 2_000L -> 1_000_000L
                    else -> 0L
                }

                val frame = retrieveScaledVideoFrame(retriever, targetUs, widthPx, heightPx)
                    ?: if (targetUs > 0L) retrieveScaledVideoFrame(retriever, 0L, widthPx, heightPx) else null

                frame?.let { scaleDownIfNeeded(it, widthPx, heightPx) }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }

        private fun retrieveScaledVideoFrame(
            retriever: MediaMetadataRetriever,
            timeUs: Long,
            widthPx: Int,
            heightPx: Int
        ): Bitmap? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                runCatching {
                    retriever.getScaledFrameAtTime(
                        timeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        widthPx.coerceAtLeast(160),
                        heightPx.coerceAtLeast(90)
                    )
                }.getOrNull()
            } else {
                runCatching {
                    retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }.getOrNull()
            }
        }

        private fun extractAudioArtwork(
            context: Context,
            rawUri: String,
            albumArtUri: String?,
            widthPx: Int,
            heightPx: Int
        ): Bitmap? {
            val uri = runCatching { Uri.parse(rawUri) }.getOrNull()

            // 1. Prefer original embedded album artwork inside the audio file (ID3, MP4, FLAC, OGG)
            if (uri != null) {
                val embedded = extractEmbeddedAudioPicture(context, uri, widthPx, heightPx)
                if (embedded != null) return embedded
            }

            // 2. Android 10+ native audio thumbnail loader
            if (uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme == "content") {
                val nativeArt = runCatching {
                    context.contentResolver.loadThumbnail(
                        uri,
                        Size(widthPx.coerceAtLeast(128), heightPx.coerceAtLeast(128)),
                        null
                    )
                }.getOrNull()
                if (nativeArt != null) return scaleDownIfNeeded(nativeArt, widthPx, heightPx)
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
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }

        private fun decodeSampledFile(file: File, reqW: Int, reqH: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH)
                inPreferredConfig = Bitmap.Config.RGB_565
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

        private fun scaleDownIfNeeded(bitmap: Bitmap, maxW: Int, maxH: Int): Bitmap {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= maxW && h <= maxH) return bitmap
            val ratio = minOf(maxW.toFloat() / w.toFloat(), maxH.toFloat() / h.toFloat())
            val dstW = (w * ratio).toInt().coerceAtLeast(1)
            val dstH = (h * ratio).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(bitmap, dstW, dstH, true)
            if (scaled !== bitmap && !bitmap.isRecycled) {
                bitmap.recycle()
            }
            return scaled
        }

        private fun saveThumbnailToCache(cacheDir: File, targetFile: File, bitmap: Bitmap) {
            runCatching {
                val temp = File(cacheDir, "${targetFile.name}.tmp")
                FileOutputStream(temp).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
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
