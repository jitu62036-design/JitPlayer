package com.example.data.model

import androidx.compose.ui.graphics.Color

enum class MediaType {
    VIDEO,
    AUDIO
}

enum class DecoderMode(val shortLabel: String) {
    HW("HW"),
    HW_PLUS("HW+"),
    SW("SW")
}

enum class AspectRatioMode {
    FIT,
    FILL,
    CROP,
    RATIO_16_9,
    RATIO_4_3
}

enum class ThemeMode {
    AMOLED,
    DARK,
    LIGHT
}

enum class AccentPreset(val displayName: String, val swatchColor: Color) {
    CYAN("Electric Cyan", Color(0xFF00D1FF)),
    AMBER("Amber Gold", Color(0xFFFFB300)),
    CRIMSON("Crimson Cinema", Color(0xFFFF3366)),
    EMERALD("Emerald Studio", Color(0xFF00E676)),
    VIOLET("Neon Violet", Color(0xFFA87CFF))
}

enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ENGLISH("en"),
    HINDI("hi")
}

enum class SortField {
    NAME,
    DATE,
    SIZE,
    DURATION
}

enum class HomeTab {
    VIDEOS,
    SONGS,
    PLAYLISTS,
    FOLDERS
}

enum class LibraryTab {
    ALL,
    FOLDERS,
    RECENT,
    FAVORITES,
    PLAYLISTS
}

enum class RepeatModeState {
    OFF,
    ONE,
    ALL
}

enum class SubtitleEdgeStyle {
    NONE,
    DROP_SHADOW,
    OUTLINE
}

data class MediaItemModel(
    val id: String,
    val uri: String,
    val title: String,
    val displayName: String,
    val mediaType: MediaType,
    val folderName: String = "Internal Storage",
    val folderPath: String = "",
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val dateAddedSec: Long = 0L,
    val mimeType: String = "",
    val resolution: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtUri: String? = null,
    val isPrivate: Boolean = false,
    val isNetwork: Boolean = false,
    val smbConfigId: Long? = null
)

data class MediaFolder(
    val name: String,
    val path: String,
    val itemCount: Int,
    val totalSizeBytes: Long,
    val items: List<MediaItemModel>
)

data class AudioTrackInfo(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String,
    val channelCount: Int,
    val codec: String,
    val isSelected: Boolean
)

data class SubtitleTrackInfo(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String,
    val isSelected: Boolean,
    val isExternal: Boolean = false
)

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class SubtitleStyleConfig(
    val fontSizeSp: Float = 18f,
    val textColorArgb: Long = 0xFFFFFFFF,
    val backgroundOpacity: Float = 0.65f,
    val edgeStyle: SubtitleEdgeStyle = SubtitleEdgeStyle.DROP_SHADOW,
    val syncOffsetMs: Long = 0L
)

data class EqualizerBandUi(
    val index: Int,
    val centerFreqHz: Int,
    val levelMb: Int
)

data class EqualizerState(
    val enabled: Boolean = false,
    val supported: Boolean = true,
    val minLevelMb: Int = -1500,
    val maxLevelMb: Int = 1500,
    val bands: List<EqualizerBandUi> = emptyList(),
    val presetName: String = "Flat",
    val bassBoostStrength: Int = 0, // 0..1000
    val virtualizerStrength: Int = 0 // 0..1000
)

data class DlnaDevice(
    val id: String,
    val friendlyName: String,
    val manufacturer: String,
    val locationUrl: String,
    val controlUrl: String
)

data class DlnaMediaEntry(
    val objectId: String,
    val parentId: String,
    val title: String,
    val isContainer: Boolean,
    val streamUrl: String = "",
    val mimeType: String = "",
    val durationLabel: String = "",
    val sizeBytes: Long = 0L
)

data class SmbFileEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L
)

data class CodecCapabilityInfo(
    val mimeType: String,
    val friendlyName: String,
    val hardwareDecoders: List<String>,
    val softwareDecoders: List<String>,
    val maxWidth: Int,
    val maxHeight: Int,
    val maxResolutionTier: String
)
