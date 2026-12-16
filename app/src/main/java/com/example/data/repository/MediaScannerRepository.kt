package com.example.data.repository

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class MediaScannerRepository(private val context: Context) {

    private val videoExtensions = setOf("mp4", "mkv", "avi", "mov", "webm", "flv", "ts", "m4v", "3gp", "mpg", "mpeg")
    private val audioExtensions = setOf("mp3", "aac", "flac", "wav", "ogg", "m4a", "opus", "wma")

    suspend fun scanVideos(): List<MediaItemModel> = withContext(Dispatchers.IO) {
        val list = mutableListOf<MediaItemModel>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.TITLE)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.MIME_TYPE)
            add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val displayName = cursor.getString(nameCol) ?: "Video_$id"
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: displayName.substringBeforeLast('.')
                    val uri = ContentUris.withAppendedId(collection, id).toString()
                    val w = cursor.getInt(widthCol)
                    val h = cursor.getInt(heightCol)
                    val res = if (w > 0 && h > 0) formatResolutionBadge(w, h) else ""
                    val folder = cursor.getString(bucketCol)?.takeIf { it.isNotBlank() } ?: "Videos"
                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else folder

                    list.add(
                        MediaItemModel(
                            id = "vid_$id",
                            uri = uri,
                            title = title,
                            displayName = displayName,
                            mediaType = MediaType.VIDEO,
                            folderName = folder,
                            folderPath = relPath,
                            durationMs = cursor.getLong(durCol).coerceAtLeast(0L),
                            sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L),
                            dateAddedSec = cursor.getLong(dateCol),
                            mimeType = cursor.getString(mimeCol).orEmpty(),
                            resolution = res
                        )
                    )
                }
            }
        }
        list
    }

    suspend fun scanAudio(): List<MediaItemModel> = withContext(Dispatchers.IO) {
        val list = mutableListOf<MediaItemModel>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val albumArtBase = Uri.parse("content://media/external/audio/albumart")

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} > 10000",
                null,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val bucketCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val displayName = cursor.getString(nameCol) ?: "Audio_$id"
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: displayName.substringBeforeLast('.')
                    val uri = ContentUris.withAppendedId(collection, id).toString()
                    val albumId = cursor.getLong(albumIdCol)
                    val artUri = if (albumId > 0L) ContentUris.withAppendedId(albumArtBase, albumId).toString() else null
                    val folder = if (bucketCol >= 0) cursor.getString(bucketCol).orEmpty().ifBlank { "Music" } else "Music"
                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else folder
                    val artist = cursor.getString(artistCol)?.takeUnless { it == "<unknown>" } ?: "Unknown Artist"
                    val album = cursor.getString(albumCol)?.takeUnless { it == "<unknown>" } ?: "Unknown Album"

                    list.add(
                        MediaItemModel(
                            id = "aud_$id",
                            uri = uri,
                            title = title,
                            displayName = displayName,
                            mediaType = MediaType.AUDIO,
                            folderName = folder,
                            folderPath = relPath,
                            durationMs = cursor.getLong(durCol).coerceAtLeast(0L),
                            sizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L),
                            dateAddedSec = cursor.getLong(dateCol),
                            mimeType = cursor.getString(mimeCol).orEmpty(),
                            artist = artist,
                            album = album,
                            albumArtUri = artUri
                        )
                    )
                }
            }
        }
        list
    }

    suspend fun inspectSingleUri(uri: Uri, fallbackType: MediaType = MediaType.VIDEO): MediaItemModel =
        withContext(Dispatchers.IO) {
            var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Media"
            var sizeBytes = 0L
            runCatching {
                context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = c.getString(nameIdx) ?: displayName
                        if (sizeIdx >= 0) sizeBytes = c.getLong(sizeIdx)
                    }
                }
            }

            val mime = context.contentResolver.getType(uri).orEmpty()
            val ext = displayName.substringAfterLast('.', "").lowercase()
            val mediaType = when {
                mime.startsWith("audio/") || ext in audioExtensions -> MediaType.AUDIO
                mime.startsWith("video/") || ext in videoExtensions -> MediaType.VIDEO
                else -> fallbackType
            }

            var durationMs = 0L
            var artist = ""
            var album = ""
            var resolution = ""

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                if (w > 0 && h > 0) resolution = formatResolutionBadge(w, h)
            } catch (_: Throwable) {
                // Unsupported or inaccessible metadata; fall back to ExoPlayer inspection at playback time
            } finally {
                runCatching { retriever.release() }
            }

            MediaItemModel(
                id = "saf_${uri.toString().hashCode()}",
                uri = uri.toString(),
                title = displayName.substringBeforeLast('.').ifBlank { displayName },
                displayName = displayName,
                mediaType = mediaType,
                folderName = "Imported",
                durationMs = durationMs,
                sizeBytes = sizeBytes,
                dateAddedSec = System.currentTimeMillis() / 1000L,
                mimeType = mime,
                resolution = resolution,
                artist = artist,
                album = album
            )
        }

    suspend fun scanSafFolder(treeUri: Uri): List<MediaItemModel> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        val folderName = root.name ?: "External Folder"
        val items = mutableListOf<MediaItemModel>()
        collectDocuments(root, folderName, items, depth = 0)
        items
    }

    private fun collectDocuments(
        dir: DocumentFile,
        folderName: String,
        out: MutableList<MediaItemModel>,
        depth: Int
    ) {
        if (depth > 2 || out.size >= MAX_SAF_ITEMS) return
        val children = runCatching { dir.listFiles() }.getOrDefault(emptyArray())
        for (doc in children) {
            if (out.size >= MAX_SAF_ITEMS) break
            if (doc.isDirectory) {
                collectDocuments(doc, doc.name ?: folderName, out, depth + 1)
            } else if (doc.isFile) {
                val name = doc.name ?: continue
                val ext = name.substringAfterLast('.', "").lowercase()
                val mime = doc.type.orEmpty()
                val type = when {
                    mime.startsWith("video/") || ext in videoExtensions -> MediaType.VIDEO
                    mime.startsWith("audio/") || ext in audioExtensions -> MediaType.AUDIO
                    else -> null
                } ?: continue

                out.add(
                    MediaItemModel(
                        id = "doc_${doc.uri.toString().hashCode()}",
                        uri = doc.uri.toString(),
                        title = name.substringBeforeLast('.'),
                        displayName = name,
                        mediaType = type,
                        folderName = folderName,
                        folderPath = folderName,
                        sizeBytes = doc.length(),
                        dateAddedSec = doc.lastModified() / 1000L,
                        mimeType = mime
                    )
                )
            }
        }
    }

    suspend fun renameMedia(item: MediaItemModel, newDisplayName: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(item.uri)
            val ext = item.displayName.substringAfterLast('.', "")
            val finalName = if (ext.isNotEmpty() && !newDisplayName.endsWith(".$ext", ignoreCase = true)) {
                "$newDisplayName.$ext"
            } else newDisplayName

            when (uri.scheme) {
                "file" -> {
                    val file = File(uri.path ?: error("Invalid file path"))
                    val target = File(file.parentFile, finalName)
                    if (!file.renameTo(target)) error("Could not rename file on storage")
                    Uri.fromFile(target).toString()
                }
                "content" -> {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
                    }
                    val updated = context.contentResolver.update(uri, values, null, null)
                    if (updated <= 0) {
                        val doc = DocumentFile.fromSingleUri(context, uri)
                        if (doc == null || !doc.renameTo(finalName)) {
                            error("Android scoped storage denied rename for external media")
                        }
                    }
                    item.uri
                }
                else -> error("Cannot rename network streams")
            }
        }
    }

    fun buildDeleteRequestOrDelete(item: MediaItemModel): Result<IntentSender?> {
        return runCatching {
            val uri = Uri.parse(item.uri)
            when (uri.scheme) {
                "file" -> {
                    val f = File(uri.path ?: error("Invalid file path"))
                    if (!f.delete()) error("Could not delete file")
                    null
                }
                "content" -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && uri.authority == MediaStore.AUTHORITY) {
                        MediaStore.createDeleteRequest(context.contentResolver, listOf(uri)).intentSender
                    } else {
                        val deleted = context.contentResolver.delete(uri, null, null)
                        if (deleted <= 0) {
                            val doc = DocumentFile.fromSingleUri(context, uri)
                            if (doc == null || !doc.delete()) error("Permission denied to delete this file")
                        }
                        null
                    }
                }
                else -> error("Cannot delete network stream")
            }
        }
    }

    fun createShareIntent(item: MediaItemModel): Intent {
        val rawUri = Uri.parse(item.uri)
        val shareUri = if (rawUri.scheme == "file" && rawUri.path != null) {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(rawUri.path!!))
        } else {
            rawUri
        }
        return Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType.ifBlank {
                if (item.mediaType == MediaType.VIDEO) "video/*" else "audio/*"
            }
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_SUBJECT, item.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun formatResolutionBadge(width: Int, height: Int): String {
        val longSide = maxOf(width, height)
        val shortSide = minOf(width, height)
        return when {
            longSide >= 7680 || shortSide >= 4320 -> "8K"
            longSide >= 3840 || shortSide >= 2160 -> "4K"
            longSide >= 2560 || shortSide >= 1440 -> "2K"
            longSide >= 1920 || shortSide >= 1080 -> "1080p"
            longSide >= 1280 || shortSide >= 720 -> "720p"
            else -> "${shortSide}p"
        }
    }

    companion object {
        private const val MAX_SAF_ITEMS = 5_000
    }
}
