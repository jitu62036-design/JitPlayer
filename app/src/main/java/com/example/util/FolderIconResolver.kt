package com.example.util

import androidx.annotation.DrawableRes
import com.example.R
import com.example.data.model.MediaFolder
import com.example.data.model.MediaType

/**
 * Automatically maps media folder names and aliases to category-specific 3D folder icon assets.
 * More specific multi-word and app-media combinations (e.g., WhatsApp Video, SnapTube Audio,
 * Screen Recordings) are evaluated before broader category names.
 */
object FolderIconResolver {

    enum class FolderCategory(
        val key: String,
        @DrawableRes val iconRes: Int
    ) {
        SNAPTUBE_AUDIO("snaptube_audio", R.drawable.img_folder_snaptube_audio_3d),
        SNAPTUBE_VIDEO("snaptube_video", R.drawable.img_folder_snaptube_video_3d),
        WHATSAPP_VIDEO("whatsapp_video", R.drawable.img_folder_whatsapp_video_3d),
        WHATSAPP_AUDIO("whatsapp_audio", R.drawable.img_folder_whatsapp_audio_3d),
        SCREEN_RECORDINGS("screen_recordings", R.drawable.img_folder_screen_recordings_3d),
        SCREENSHOTS("screenshots", R.drawable.img_folder_screenshots_3d),
        WHATSAPP("whatsapp", R.drawable.img_folder_whatsapp_3d),
        INSTAGRAM("instagram", R.drawable.img_folder_instagram_3d),
        FACEBOOK("facebook", R.drawable.img_folder_facebook_3d),
        TELEGRAM("telegram", R.drawable.img_folder_telegram_3d),
        BLUETOOTH("bluetooth", R.drawable.img_folder_bluetooth_3d),
        CAMERA("camera", R.drawable.img_folder_camera_3d),
        DOWNLOAD("download", R.drawable.img_folder_download_3d),
        DOCUMENTS("documents", R.drawable.img_folder_documents_3d),
        MOVIES("movies", R.drawable.img_folder_movies_3d),
        MUSIC("music", R.drawable.img_folder_music_3d),
        DEFAULT("default", R.drawable.img_folder_default_3d)
    }

    private val genericSubfolderNames = setOf(
        "",
        "sent",
        "private",
        "media",
        "0",
        "internal storage",
        "files"
    )

    @DrawableRes
    fun resolveFolderIconRes(folder: MediaFolder): Int {
        return resolveFolderCategory(folder).iconRes
    }

    @DrawableRes
    fun resolveFolderIconRes(
        folderName: String,
        folderPath: String = "",
        primaryMediaType: MediaType? = null
    ): Int {
        return resolveFolderCategory(folderName, folderPath, primaryMediaType).iconRes
    }

    fun resolveFolderCategory(folder: MediaFolder): FolderCategory {
        val hasVideo = folder.items.any { it.mediaType == MediaType.VIDEO }
        val hasAudio = folder.items.any { it.mediaType == MediaType.AUDIO }
        val primaryType = when {
            hasVideo && !hasAudio -> MediaType.VIDEO
            hasAudio && !hasVideo -> MediaType.AUDIO
            else -> folder.items.firstOrNull()?.mediaType
        }
        return resolveFolderCategory(
            folderName = folder.name,
            folderPath = folder.path,
            primaryMediaType = primaryType
        )
    }

    fun resolveFolderCategory(
        folderName: String,
        folderPath: String = "",
        primaryMediaType: MediaType? = null
    ): FolderCategory {
        val normalizedName = normalize(folderName)
        if (normalizedName.isNotEmpty() && normalizedName !in genericSubfolderNames) {
            matchCategory(normalizedName, primaryMediaType)?.let { return it }
            return FolderCategory.DEFAULT
        }

        val normalizedPath = normalize(folderPath)
        if (normalizedPath.isNotEmpty()) {
            matchCategory(normalizedPath, primaryMediaType)?.let { return it }
        }
        return FolderCategory.DEFAULT
    }

    private fun matchCategory(
        text: String,
        primaryMediaType: MediaType?
    ): FolderCategory? {
        val compact = text.replace(" ", "")
        val tokens = text.split(" ").filter { it.isNotEmpty() }.toSet()

        // 1 & 2. SnapTube Audio vs SnapTube Video (before generic Audio/Video/Music)
        if ("snaptube" in compact || "snaptube" in text) {
            return if (
                "audio" in text ||
                "music" in text ||
                "mp3" in tokens ||
                "song" in text ||
                primaryMediaType == MediaType.AUDIO
            ) {
                FolderCategory.SNAPTUBE_AUDIO
            } else {
                FolderCategory.SNAPTUBE_VIDEO
            }
        }

        // 3 & 4. WhatsApp Video & WhatsApp Audio (before generic WhatsApp/Video/Audio)
        val isWhatsApp = "whatsapp" in compact || "comwhatsapp" in compact || "wa" in tokens
        if (isWhatsApp) {
            if ("video" in text || "gif" in text) {
                return FolderCategory.WHATSAPP_VIDEO
            }
            if ("audio" in text || "voice" in text || "music" in text || "song" in text) {
                return FolderCategory.WHATSAPP_AUDIO
            }
            return FolderCategory.WHATSAPP
        }

        // 5. Screen Recordings (before Screenshots & general Recordings/Videos)
        if (
            ("screen" in text && "record" in text) ||
            "screenrecord" in compact ||
            "azrecorder" in compact ||
            "xrecorder" in compact ||
            "mobizen" in compact
        ) {
            return FolderCategory.SCREEN_RECORDINGS
        }

        // 6. Screenshots
        if (
            "screenshot" in compact ||
            "screencapture" in compact ||
            ("screen" in tokens && ("shot" in tokens || "shots" in tokens || "capture" in tokens || "captures" in tokens))
        ) {
            return FolderCategory.SCREENSHOTS
        }

        // 7. Instagram
        if ("instagram" in compact || "insta" in tokens || "ig" in tokens || "reels" in tokens) {
            return FolderCategory.INSTAGRAM
        }

        // 8. Facebook
        if ("facebook" in compact || "fb" in tokens || "messenger" in tokens) {
            return FolderCategory.FACEBOOK
        }

        // 9. Telegram
        if ("telegram" in compact || "tg" in tokens) {
            return FolderCategory.TELEGRAM
        }

        // 10. Bluetooth
        if ("bluetooth" in compact || "bt" in tokens) {
            return FolderCategory.BLUETOOTH
        }

        // 11. Camera
        if (
            "camera" in text ||
            "dcim" in tokens ||
            "100andro" in compact ||
            "100media" in compact ||
            "opencamera" in compact ||
            "gcam" in tokens
        ) {
            return FolderCategory.CAMERA
        }

        // 12. Download
        if ("download" in text) {
            return FolderCategory.DOWNLOAD
        }

        // 13. Documents
        if (
            "document" in text ||
            "docs" in tokens ||
            "doc" in tokens ||
            "pdf" in tokens ||
            "pdfs" in tokens
        ) {
            return FolderCategory.DOCUMENTS
        }

        // 14. Movies / Video library folders
        if (
            "movie" in text ||
            "cinema" in text ||
            "film" in text ||
            "video" in tokens ||
            "videos" in tokens
        ) {
            return FolderCategory.MOVIES
        }

        // 15. Music / Audio folders
        if (
            "music" in text ||
            "audio" in text ||
            "song" in text ||
            "mp3" in tokens ||
            "podcast" in text ||
            "ringtone" in text ||
            "sound recording" in text ||
            "voice recorder" in text
        ) {
            return FolderCategory.MUSIC
        }

        return null
    }

    private fun normalize(raw: String): String {
        return raw
            .replace(Regex("[_\\-./\\\\]+"), " ")
            .lowercase()
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
