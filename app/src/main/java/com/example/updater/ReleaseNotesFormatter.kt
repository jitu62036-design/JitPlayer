package com.example.updater

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle

sealed interface InlineRun {
    val text: String

    data class Plain(override val text: String) : InlineRun
    data class Bold(override val text: String) : InlineRun
    data class Italic(override val text: String) : InlineRun
    data class BoldItalic(override val text: String) : InlineRun
    data class Code(override val text: String) : InlineRun
    data class Strikethrough(override val text: String) : InlineRun
    data class Link(override val text: String, val url: String) : InlineRun
}

sealed interface ReleaseNoteBlock {
    data class Heading(val runs: List<InlineRun>, val level: Int) : ReleaseNoteBlock
    data class BulletItem(val runs: List<InlineRun>) : ReleaseNoteBlock
    data class NumberedItem(val number: String, val runs: List<InlineRun>) : ReleaseNoteBlock
    data class Quote(val runs: List<InlineRun>) : ReleaseNoteBlock
    data class Paragraph(val runs: List<InlineRun>) : ReleaseNoteBlock
}

/**
 * Separates user-facing changelog entries from GitHub Release technical build metadata
 * and parses common GitHub Markdown syntax into structured UI blocks without exposing raw tokens.
 */
object ReleaseNotesFormatter {

    private const val METADATA_MARKER = "<!-- jitplay-build-metadata -->"
    private const val DEFAULT_FALLBACK_NOTE =
        "Performance improvements, stability enhancements, and bug fixes."

    private val technicalFieldRegex = Regex(
        """^\s*(?:[-*+]\s*)?(?:\*\*|__)?(?:version\s*name|version\s*code|versioncode|application\s*id|package\s*(?:name|id)|source\s*commit\s*sha|commit\s*(?:sha|hash)|apk\s*file(?:name)?|signing\s*certificate(?:\s*sha-?256)?|signer\s*sha-?256|sha-?256|build\s*(?:channel|number|run)|release\s*tag)(?:\*\*|__)?\s*[:=].*$""",
        RegexOption.IGNORE_CASE
    )

    private val boilerplateLineRegex = Regex(
        """^\s*(?:stable\s+release\s+apk\s+for\b.*|signed\s+with\s+the\s+permanent\s+jitplay\s+release\s+keystore.*|build\s*(?:&|and)\s*verification\s*(?:details|metadata).*|technical\s*(?:build\s*)?metadata.*|verification\s*metadata.*)\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val genericChangelogHeadingRegex = Regex(
        """^(?:what'?s\s+new|changelog|release\s+notes|highlights)\s*:?\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val htmlTagLineRegex = Regex("""^\s*</?(?:details|summary|div|p|br|hr)[^>]*>.*$""", RegexOption.IGNORE_CASE)
    private val htmlInlineTagRegex = Regex("""</?(?:details|summary|br|p|div|span|code|strong|em|b|i)\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val htmlCommentRegex = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)

    private val headingRegex = Regex("""^(#{1,6})\s+(.+)$""")
    private val bulletRegex = Regex("""^\s*[-*+•]\s+(.+)$""")
    private val numberedRegex = Regex("""^\s*(\d+)[.)]\s+(.+)$""")
    private val quoteRegex = Regex("""^\s*>\s?(.*)$""")
    private val horizontalRuleRegex = Regex("""^\s*(?:[-*_]\s*){3,}$""")

    /**
     * Extracts a concise user-facing version label (e.g. "v1.5") without technical build codes
     * or commit suffixes.
     */
    fun formatDisplayVersion(release: GitHubReleaseInfo): String {
        val rawTag = release.tagName.trim()
        val semver = Regex("""^v?(\d+\.\d+(?:\.\d+)?)""").find(rawTag)?.groupValues?.getOrNull(1)
        if (!semver.isNullOrBlank()) {
            return "v$semver"
        }
        val titleSemver = Regex("""v?(\d+\.\d+(?:\.\d+)?)""").find(release.title)?.groupValues?.getOrNull(1)
        if (!titleSemver.isNullOrBlank()) {
            return "v$titleSemver"
        }
        val cleaned = rawTag.ifBlank { release.title.trim() }.ifBlank { "Latest" }
        return cleaned
    }

    /**
     * Parses [rawNotes] into user-friendly [ReleaseNoteBlock] items, stripping all technical
     * metadata and HTML blocks. Returns a clean fallback item when only metadata was present.
     */
    fun parseChangelogOrFallback(rawNotes: String): List<ReleaseNoteBlock> {
        val parsed = parseChangelogBlocks(rawNotes)
        return parsed.ifEmpty {
            listOf(ReleaseNoteBlock.BulletItem(parseInlineMarkdown(DEFAULT_FALLBACK_NOTE)))
        }
    }

    /**
     * Parses [rawNotes] into cleaned [ReleaseNoteBlock] items without a fallback.
     */
    fun parseChangelogBlocks(rawNotes: String): List<ReleaseNoteBlock> {
        val cleanedText = stripTechnicalMetadata(rawNotes)
        if (cleanedText.isBlank()) return emptyList()

        val blocks = mutableListOf<ReleaseNoteBlock>()
        val paragraphBuffer = mutableListOf<String>()
        var inFencedCodeBlock = false

        fun flushParagraph() {
            if (paragraphBuffer.isNotEmpty()) {
                val joined = paragraphBuffer.joinToString(" ").trim()
                if (joined.isNotBlank()) {
                    blocks.add(ReleaseNoteBlock.Paragraph(parseInlineMarkdown(joined)))
                }
                paragraphBuffer.clear()
            }
        }

        for (rawLine in cleanedText.lines()) {
            val trimmed = rawLine.trim()

            if (trimmed.startsWith("```")) {
                flushParagraph()
                inFencedCodeBlock = !inFencedCodeBlock
                continue
            }
            if (inFencedCodeBlock) {
                continue
            }

            if (trimmed.isBlank() || horizontalRuleRegex.matches(trimmed)) {
                flushParagraph()
                continue
            }

            val headingMatch = headingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                flushParagraph()
                val level = headingMatch.groupValues[1].length
                val content = headingMatch.groupValues[2].trim()
                if (blocks.isEmpty() && genericChangelogHeadingRegex.matches(content)) {
                    continue
                }
                if (content.isNotBlank()) {
                    blocks.add(ReleaseNoteBlock.Heading(parseInlineMarkdown(content), level))
                }
                continue
            }

            if (blocks.isEmpty() && genericChangelogHeadingRegex.matches(trimmed)) {
                continue
            }

            val bulletMatch = bulletRegex.matchEntire(rawLine)
            if (bulletMatch != null) {
                flushParagraph()
                val content = bulletMatch.groupValues[1].trim()
                if (content.isNotBlank()) {
                    blocks.add(ReleaseNoteBlock.BulletItem(parseInlineMarkdown(content)))
                }
                continue
            }

            val numberedMatch = numberedRegex.matchEntire(rawLine)
            if (numberedMatch != null) {
                flushParagraph()
                val num = numberedMatch.groupValues[1]
                val content = numberedMatch.groupValues[2].trim()
                if (content.isNotBlank()) {
                    blocks.add(ReleaseNoteBlock.NumberedItem(num, parseInlineMarkdown(content)))
                }
                continue
            }

            val quoteMatch = quoteRegex.matchEntire(rawLine)
            if (quoteMatch != null) {
                flushParagraph()
                val content = quoteMatch.groupValues[1].trim()
                if (content.isNotBlank()) {
                    blocks.add(ReleaseNoteBlock.Quote(parseInlineMarkdown(content)))
                }
                continue
            }

            paragraphBuffer.add(trimmed)
        }

        flushParagraph()
        return blocks
    }

    /**
     * Removes the separated build metadata block, collapsible HTML details, technical key-value
     * lines (Application ID, versionCode, commit SHA, APK filename, signing SHA-256), and
     * boilerplate release footer lines.
     */
    fun stripTechnicalMetadata(rawNotes: String): String {
        if (rawNotes.isBlank()) return ""

        var working = rawNotes.replace("\r\n", "\n")

        // Truncate everything starting at the explicit metadata marker if present
        val markerIdx = working.indexOf(METADATA_MARKER, ignoreCase = true)
        if (markerIdx >= 0) {
            working = working.substring(0, markerIdx)
        }

        // Remove any <details>...</details> metadata blocks and HTML comments
        working = working.replace(
            Regex("""<details\b[^>]*>.*?</details>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)),
            ""
        )
        working = working.replace(htmlCommentRegex, "")

        val filteredLines = mutableListOf<String>()
        for (line in working.lines()) {
            val trimmed = line.trim()
            if (htmlTagLineRegex.matches(trimmed)) continue

            val plainLine = trimmed
                .replace(htmlInlineTagRegex, "")
                .trim()

            // Strip any technical line whether wrapped in Markdown bold/code or plain text
            val unformattedForCheck = plainLine
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .trim()

            if (technicalFieldRegex.matches(unformattedForCheck)) continue
            if (boilerplateLineRegex.matches(unformattedForCheck.removePrefix("#").trim())) continue

            filteredLines.add(plainLine.replace(htmlInlineTagRegex, ""))
        }

        return filteredLines.joinToString("\n").trim()
    }

    /**
     * Extracts a single clean plain-text line for notification previews without raw Markdown
     * tokens or technical metadata.
     */
    fun extractPlainSummary(release: GitHubReleaseInfo): String {
        val firstBlock = parseChangelogBlocks(release.releaseNotes).firstOrNull()
        val raw = when (firstBlock) {
            is ReleaseNoteBlock.Heading -> firstBlock.runs.joinToString("") { it.text }
            is ReleaseNoteBlock.BulletItem -> firstBlock.runs.joinToString("") { it.text }
            is ReleaseNoteBlock.NumberedItem -> firstBlock.runs.joinToString("") { it.text }
            is ReleaseNoteBlock.Quote -> firstBlock.runs.joinToString("") { it.text }
            is ReleaseNoteBlock.Paragraph -> firstBlock.runs.joinToString("") { it.text }
            null -> ""
        }.trim()

        return raw.ifBlank {
            "JitPlay ${formatDisplayVersion(release)} is ready to download."
        }
    }

    private val inlineTokenRegex = Regex(
        """(\*\*\*[^*]+?\*\*\*|___[^_]+?___|\*\*[^*]+?\*\*|__[^_]+?__|~~[^~]+?~~|`[^`]+?`|\[[^\]]+?]\([^)]+?\)|\*[^*\s][^*]*?\*|_[^_\s][^_]*?_)"""
    )

    fun parseInlineMarkdown(text: String): List<InlineRun> {
        if (text.isEmpty()) return emptyList()
        val runs = mutableListOf<InlineRun>()
        var cursor = 0

        for (match in inlineTokenRegex.findAll(text)) {
            if (match.range.first > cursor) {
                runs.add(InlineRun.Plain(text.substring(cursor, match.range.first)))
            }
            val token = match.value
            val run = when {
                (token.startsWith("***") && token.endsWith("***") && token.length > 6) ->
                    InlineRun.BoldItalic(token.substring(3, token.length - 3))
                (token.startsWith("___") && token.endsWith("___") && token.length > 6) ->
                    InlineRun.BoldItalic(token.substring(3, token.length - 3))
                (token.startsWith("**") && token.endsWith("**") && token.length > 4) ->
                    InlineRun.Bold(token.substring(2, token.length - 2))
                (token.startsWith("__") && token.endsWith("__") && token.length > 4) ->
                    InlineRun.Bold(token.substring(2, token.length - 2))
                (token.startsWith("~~") && token.endsWith("~~") && token.length > 4) ->
                    InlineRun.Strikethrough(token.substring(2, token.length - 2))
                (token.startsWith("`") && token.endsWith("`") && token.length > 2) ->
                    InlineRun.Code(token.substring(1, token.length - 1))
                token.startsWith("[") -> {
                    val closeBracket = token.indexOf("](")
                    if (closeBracket > 0 && token.endsWith(")")) {
                        val label = token.substring(1, closeBracket)
                        val url = token.substring(closeBracket + 2, token.length - 1)
                        InlineRun.Link(label, url)
                    } else {
                        InlineRun.Plain(token)
                    }
                }
                (token.startsWith("*") && token.endsWith("*") && token.length > 2) ->
                    InlineRun.Italic(token.substring(1, token.length - 1))
                (token.startsWith("_") && token.endsWith("_") && token.length > 2) ->
                    InlineRun.Italic(token.substring(1, token.length - 1))
                else -> InlineRun.Plain(token)
            }
            runs.add(run)
            cursor = match.range.last + 1
        }

        if (cursor < text.length) {
            runs.add(InlineRun.Plain(text.substring(cursor)))
        }
        return runs
    }

    fun toAnnotatedString(
        runs: List<InlineRun>,
        normalColor: Color,
        strongColor: Color,
        accentColor: Color,
        codeBackgroundColor: Color
    ): AnnotatedString = buildAnnotatedString {
        for (run in runs) {
            when (run) {
                is InlineRun.Plain -> append(run.text)
                is InlineRun.Bold -> withStyle(
                    SpanStyle(fontWeight = FontWeight.SemiBold, color = strongColor)
                ) { append(run.text) }
                is InlineRun.Italic -> withStyle(
                    SpanStyle(fontStyle = FontStyle.Italic, color = normalColor)
                ) { append(run.text) }
                is InlineRun.BoldItalic -> withStyle(
                    SpanStyle(
                        fontWeight = FontWeight.SemiBold,
                        fontStyle = FontStyle.Italic,
                        color = strongColor
                    )
                ) { append(run.text) }
                is InlineRun.Code -> withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        color = accentColor,
                        background = codeBackgroundColor
                    )
                ) { append(" ${run.text} ") }
                is InlineRun.Strikethrough -> withStyle(
                    SpanStyle(
                        textDecoration = TextDecoration.LineThrough,
                        color = normalColor.copy(alpha = 0.7f)
                    )
                ) { append(run.text) }
                is InlineRun.Link -> withStyle(
                    SpanStyle(
                        color = accentColor,
                        fontWeight = FontWeight.Medium
                    )
                ) { append(run.text) }
            }
        }
    }
}
