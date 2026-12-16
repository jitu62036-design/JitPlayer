package com.example.player

import android.content.Context
import android.net.Uri
import com.example.data.model.SubtitleCue
import java.io.ByteArrayOutputStream

object SubtitleParserEngine {

    private const val MAX_SUBTITLE_BYTES = 5 * 1024 * 1024 // 5 MB OOM protection guard
    private const val MAX_CUES = 25_000

    private val SRT_VTT_TIME_REGEX = Regex(
        """(\d{1,2}:)?(\d{2}):(\d{2})[.,](\d{2,3})\s*-->\s*(\d{1,2}:)?(\d{2}):(\d{2})[.,](\d{2,3})"""
    )
    private val ASS_TIME_REGEX = Regex("""(\d+):(\d{2}):(\d{2})[.,](\d{1,3})""")
    private val BLOCK_SPLIT_REGEX = Regex("""\n\s*\n""")
    private val ASS_TAG_REGEX = Regex("""\{[^}]*\}""")
    private val HTML_TAG_REGEX = Regex("""<[^>]*>""")

    fun parseFromUri(context: Context, uri: Uri, fileNameHint: String = ""): List<SubtitleCue> {
        val raw = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8 * 1024)
                var total = 0
                while (total < MAX_SUBTITLE_BYTES) {
                    val toRead = minOf(buf.size, MAX_SUBTITLE_BYTES - total)
                    val read = stream.read(buf, 0, toRead)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    total += read
                }
                out.toString(Charsets.UTF_8.name())
            }
        }.getOrNull() ?: return emptyList()

        return parseFromText(raw, fileNameHint.ifBlank { uri.lastPathSegment.orEmpty() })
    }

    fun parseFromText(raw: String, fileNameHint: String = ""): List<SubtitleCue> {
        if (raw.isBlank()) return emptyList()
        val text = raw.removePrefix("\uFEFF")
        val lower = fileNameHint.lowercase()

        return when {
            lower.endsWith(".ass") || lower.endsWith(".ssa") || text.contains("[Events]", ignoreCase = true) ->
                parseAssSsa(text)
            lower.endsWith(".vtt") || text.trimStart().startsWith("WEBVTT", ignoreCase = true) ->
                parseSrtOrVtt(text)
            else -> parseSrtOrVtt(text)
        }.sortedBy { it.startMs }
    }

    /**
     * Binary-searches sorted cues by [SubtitleCue.startMs] and checks a tight local window,
     * avoiding O(N) full-list filtering allocations 4x/sec during 60+ minute movies.
     */
    fun activeCuesAt(cues: List<SubtitleCue>, positionMs: Long, syncOffsetMs: Long): String {
        if (cues.isEmpty()) return ""
        val effectivePos = positionMs - syncOffsetMs
        if (effectivePos < cues.first().startMs) return ""

        // Find rightmost cue whose startMs <= effectivePos
        var low = 0
        var high = cues.lastIndex
        var rightmost = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (cues[mid].startMs <= effectivePos) {
                rightmost = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        if (rightmost < 0) return ""

        // Scan backward within a bounded window to capture any overlapping cues (e.g. dual speakers / ASS signs)
        val scanStart = (rightmost - 12).coerceAtLeast(0)
        var builder: StringBuilder? = null
        for (i in scanStart..rightmost) {
            val cue = cues[i]
            if (effectivePos >= cue.startMs && effectivePos <= cue.endMs) {
                val sb = builder ?: StringBuilder().also { builder = it }
                if (sb.isNotEmpty()) sb.append('\n')
                sb.append(cue.text)
            }
        }
        return builder?.toString()?.trim().orEmpty()
    }

    private fun parseSrtOrVtt(content: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        val normalized = content.replace("\r\n", "\n").replace("\r", "\n")
        val blocks = normalized.split(BLOCK_SPLIT_REGEX)

        for (block in blocks) {
            if (cues.size >= MAX_CUES) break
            val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            val timeLineIndex = lines.indexOfFirst { it.contains("-->") }
            if (timeLineIndex == -1) continue

            val match = SRT_VTT_TIME_REGEX.find(lines[timeLineIndex]) ?: continue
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
            if (cues.size >= MAX_CUES) break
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
        val m = ASS_TIME_REGEX.find(value) ?: return null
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
            .replace(ASS_TAG_REGEX, "")
            .replace(HTML_TAG_REGEX, "")
            .trim()
    }
}
