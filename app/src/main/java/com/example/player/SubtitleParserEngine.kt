package com.example.player

import android.content.Context
import android.net.Uri
import com.example.data.model.SubtitleCue
import java.io.BufferedReader
import java.io.InputStreamReader

object SubtitleParserEngine {

    fun parseFromUri(context: Context, uri: Uri, fileNameHint: String = ""): List<SubtitleCue> {
        val raw = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
            }
        }.getOrNull() ?: return emptyList()

        val text = raw.removePrefix("\uFEFF")
        val lower = (fileNameHint.ifBlank { uri.lastPathSegment.orEmpty() }).lowercase()

        return when {
            lower.endsWith(".ass") || lower.endsWith(".ssa") || text.contains("[Events]", ignoreCase = true) ->
                parseAssSsa(text)
            lower.endsWith(".vtt") || text.trimStart().startsWith("WEBVTT", ignoreCase = true) ->
                parseSrtOrVtt(text)
            else -> parseSrtOrVtt(text)
        }.sortedBy { it.startMs }
    }

    fun activeCuesAt(cues: List<SubtitleCue>, positionMs: Long, syncOffsetMs: Long): String {
        if (cues.isEmpty()) return ""
        val effectivePos = positionMs - syncOffsetMs
        val matched = cues.filter { effectivePos in it.startMs..it.endMs }
        return matched.joinToString("\n") { it.text }.trim()
    }

    private fun parseSrtOrVtt(content: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        val normalized = content.replace("\r\n", "\n").replace("\r", "\n")
        val blocks = normalized.split(Regex("\n\\s*\n"))

        val timeRegex = Regex(
            """(\d{1,2}:)?(\d{2}):(\d{2})[.,](\d{2,3})\s*-->\s*(\d{1,2}:)?(\d{2}):(\d{2})[.,](\d{2,3})"""
        )

        for (block in blocks) {
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            val timeLineIndex = lines.indexOfFirst { it.contains("-->") }
            if (timeLineIndex == -1) continue

            val match = timeRegex.find(lines[timeLineIndex]) ?: continue
            val startMs = parseTimestamp(
                hours = match.groupValues[1].removeSuffix(":").toLongOrNull() ?: 0L,
                minutes = match.groupValues[2].toLongOrNull() ?: 0L,
                seconds = match.groupValues[3].toLongOrNull() ?: 0L,
                millisRaw = match.groupValues[4]
            )
            val endMs = parseTimestamp(
                hours = match.groupValues[5].removeSuffix(":").toLongOrNull() ?: 0L,
                minutes = match.groupValues[6].toLongOrNull() ?: 0L,
                seconds = match.groupValues[7].toLongOrNull() ?: 0L,
                millisRaw = match.groupValues[8]
            )
            val captionLines = lines.drop(timeLineIndex + 1)
            val cleaned = cleanMarkup(captionLines.joinToString("\n"))
            if (cleaned.isNotBlank() && endMs >= startMs) {
                cues.add(SubtitleCue(startMs, endMs, cleaned))
            }
        }
        return cues
    }

    private fun parseAssSsa(content: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        val lines = content.replace("\r\n", "\n").lines()
        var startIdx = 1
        var endIdx = 2
        var textIdx = 9

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.startsWith("Format:", ignoreCase = true)) {
                val cols = line.substringAfter(":").split(",").map { it.trim().lowercase() }
                val s = cols.indexOf("start")
                val e = cols.indexOf("end")
                val t = cols.indexOf("text")
                if (s >= 0) startIdx = s
                if (e >= 0) endIdx = e
                if (t >= 0) textIdx = t
            } else if (line.startsWith("Dialogue:", ignoreCase = true)) {
                val payload = line.substringAfter(":").trim()
                val parts = payload.split(",", limit = textIdx + 1)
                if (parts.size <= maxOf(startIdx, endIdx, textIdx)) continue
                val startMs = parseAssTime(parts[startIdx].trim()) ?: continue
                val endMs = parseAssTime(parts[endIdx].trim()) ?: continue
                val rawText = parts[textIdx]
                    .replace("\\N", "\n")
                    .replace("\\n", "\n")
                    .replace("\\h", " ")
                val cleaned = cleanMarkup(rawText)
                if (cleaned.isNotBlank() && endMs >= startMs) {
                    cues.add(SubtitleCue(startMs, endMs, cleaned))
                }
            }
        }
        return cues
    }

    private fun parseAssTime(value: String): Long? {
        val m = Regex("""(\d+):(\d{2}):(\d{2})[.,](\d{1,3})""").find(value) ?: return null
        val h = m.groupValues[1].toLongOrNull() ?: 0L
        val min = m.groupValues[2].toLongOrNull() ?: 0L
        val sec = m.groupValues[3].toLongOrNull() ?: 0L
        val frac = m.groupValues[4]
        val ms = when (frac.length) {
            1 -> (frac.toLongOrNull() ?: 0L) * 100
            2 -> (frac.toLongOrNull() ?: 0L) * 10
            else -> frac.take(3).toLongOrNull() ?: 0L
        }
        return ((h * 3600 + min * 60 + sec) * 1000) + ms
    }

    private fun parseTimestamp(hours: Long, minutes: Long, seconds: Long, millisRaw: String): Long {
        val ms = when (millisRaw.length) {
            2 -> (millisRaw.toLongOrNull() ?: 0L) * 10
            else -> millisRaw.take(3).toLongOrNull() ?: 0L
        }
        return ((hours * 3600 + minutes * 60 + seconds) * 1000) + ms
    }

    private fun cleanMarkup(input: String): String {
        return input
            .replace(Regex("""\{[^}]*\}"""), "") // Strip ASS/SSA override tags
            .replace(Regex("""<[^>]*>"""), "")   // Strip HTML/WebVTT tags
            .trim()
    }
}
