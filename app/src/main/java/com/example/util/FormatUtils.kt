package com.example.util

import java.util.Locale

object FormatUtils {

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return "00:00"
        val totalSeconds = ms / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatFrequency(hz: Int): String {
        return if (hz >= 1000) {
            val khz = hz / 1000f
            if (khz % 1f == 0f) "${khz.toInt()} kHz" else String.format(Locale.US, "%.1f kHz", khz)
        } else {
            "$hz Hz"
        }
    }

    fun detectProtocol(url: String): String {
        val lower = url.trim().lowercase()
        return when {
            lower.startsWith("rtsp://") -> "RTSP"
            lower.startsWith("smb://") -> "SMB"
            lower.contains(".m3u8") -> "HLS"
            lower.contains(".mpd") -> "DASH"
            lower.startsWith("https://") -> "HTTPS"
            lower.startsWith("http://") -> "HTTP"
            else -> "STREAM"
        }
    }

    fun formatCountdown(seconds: Int): String {
        val m = seconds / 60
        val s = seconds % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }
}
