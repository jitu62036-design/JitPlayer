package com.example.updater

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import java.net.URI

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

data class ReleaseNoteImage(
    val url: String,
    val contentDescription: String = "Release preview"
)

data class ParsedReleaseNotes(
    val blocks: List<ReleaseNoteBlock>,
    val images: List<ReleaseNoteImage>
)

/**
 * Sanitizes and parses GitHub Release descriptions supporting both Markdown and safe HTML
 * formatting (headings, bold, italic, inline code, lists, quotes, links, and embedded GitHub
 * images / user-attachments), while stripping scripts and technical build metadata.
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

    private val technicalDetailsIndicatorRegex = Regex(
        """build\s*(?:&amp;|&|and)\s*verification\s*metadata|application\s*id\s*:|signing\s*certificate\s*sha-?256|source\s*commit\s*sha|versioncode\s*:""",
        RegexOption.IGNORE_CASE
    )

    private val genericChangelogHeadingRegex = Regex(
        """^(?:what'?s\s+new|changelog|release\s+notes|highlights)\s*:?\s*$""",
        RegexOption.IGNORE_CASE
    )

    // Dangerous HTML & comment stripping (no script, style, iframe, object, embed, svg, event handlers)
    private val dangerousPairedTagRegex = Regex(
        """<(script|style|iframe|object|embed|svg|noscript|form)\b[^>]*>.*?</\1\s*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val dangerousSelfClosingTagRegex = Regex(
        """</?(?:script|style|iframe|object|embed|svg|noscript|form|input|button|meta|link|base)\b[^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val htmlCommentRegex = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)

    // Image extraction patterns
    private val linkedMarkdownImageRegex = Regex(
        """\[!\[([^\]]*)\]\(\s*<?([^)>\s]+)>?(?:\s+"[^"]*")?\s*\)\]\([^)]+\)"""
    )
    private val markdownImageRegex = Regex(
        """!\[([^\]]*)\]\(\s*<?([^)>\s]+)>?(?:\s+"[^"]*")?\s*\)"""
    )
    private val htmlImgTagRegex = Regex(
        """<img\b([^>]*)/?>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val htmlAttrRegex = Regex(
        """([a-zA-Z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))"""
    )
    private val standaloneImageUrlLineRegex = Regex(
        """^\s*<?(https://(?:github\.com/user-attachments/assets/[^\s<>"]+|(?:user-images|private-user-images|camo|raw)\.githubusercontent\.com/[^\s<>"]+|github\.com/[^/\s<>"]+/[^/\s<>"]+/assets/\d+/[^\s<>"]+|[^\s<>"]+\.(?:png|jpe?g|webp|gif|bmp)(?:\?[^\s<>"]*)?))>?\s*$""",
        RegexOption.IGNORE_CASE
    )

    // Safe HTML -> structured Markdown normalization patterns
    private val htmlHeadingRegex = Regex(
        """<h([1-6])\b[^>]*>(.*?)</h\1\s*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val htmlBlockquoteRegex = Regex(
        """<blockquote\b[^>]*>(.*?)</blockquote>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val htmlOrderedListRegex = Regex(
        """<ol\b[^>]*>(.*?)</ol>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val htmlListItemRegex = Regex(
        """<li\b[^>]*>(.*?)</li>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val htmlStrongRegex = Regex(
        """<(strong|b)\b[^>]*>(.*?)</\1\s*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val htmlEmphasisRegex = Regex(
        """<(em|i)\b[^>]*>(.*?)</\1\s*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val htmlCodeRegex = Regex(
        """<code\b[^>]*>(.*?)</code>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val htmlStrikeRegex = Regex(
        """<(del|s|strike)\b[^>]*>(.*?)</\1\s*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val htmlAnchorRegex = Regex(
        """<a\b([^>]*)>(.*?)</a>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val htmlBreakRegex = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val htmlHrRegex = Regex("""<hr\s*/?>""", RegexOption.IGNORE_CASE)
    private val htmlBlockBoundaryRegex = Regex(
        """</?(?:ul|ol|p|div|section|article|header|footer|figure|figcaption|center|table|thead|tbody|tr|td|th|pre|details|summary)\b[^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val anyRemainingHtmlTagRegex = Regex("""</?[a-zA-Z!][^>]*>""")

    // Markdown block patterns
    private val headingRegex = Regex("""^(#{1,6})\s+(.+)$""")
    private val bulletRegex = Regex("""^\s*[-*+•]\s+(.+)$""")
    private val numberedRegex = Regex("""^\s*(\d+)[.)]\s+(.+)$""")
    private val quoteRegex = Regex("""^\s*>\s?(.*)$""")
    private val horizontalRuleRegex = Regex("""^\s*(?:[-*_]\s*){3,}$""")

    /**
     * Extracts a concise user-facing version label (e.g. "v1.6") without technical build codes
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
        return rawTag.ifBlank { release.title.trim() }.ifBlank { "Latest" }
    }

    /**
     * Full parser returning cleaned formatted [ReleaseNoteBlock]s plus extracted safe release
     * [ReleaseNoteImage] items. Falls back to a friendly default bullet only when both text and
     * images are absent.
     */
    fun parseReleaseNotes(rawNotes: String): ParsedReleaseNotes {
        val sanitized = sanitizeAndPrepare(rawNotes)
        val extractedImages = mutableListOf<ReleaseNoteImage>()
        val seenImageUrls = linkedSetOf<String>()

        data class MatchedImage(
            val range: IntRange,
            val url: String,
            val alt: String
        )

        val matchedImages = mutableListOf<MatchedImage>()
        fun overlapsExisting(range: IntRange): Boolean =
            matchedImages.any { existing ->
                range.first <= existing.range.last && range.last >= existing.range.first
            }

        // 1. Linked Markdown images [![alt](img)](link)
        for (match in linkedMarkdownImageRegex.findAll(sanitized)) {
            if (!overlapsExisting(match.range)) {
                matchedImages.add(
                    MatchedImage(
                        range = match.range,
                        url = match.groupValues[2],
                        alt = match.groupValues[1]
                    )
                )
            }
        }

        // 2. Markdown images ![alt](url)
        for (match in markdownImageRegex.findAll(sanitized)) {
            if (!overlapsExisting(match.range)) {
                matchedImages.add(
                    MatchedImage(
                        range = match.range,
                        url = match.groupValues[2],
                        alt = match.groupValues[1]
                    )
                )
            }
        }

        // 3. HTML <img src="..." alt="..." /> tags (supports multi-line & any attribute order)
        for (match in htmlImgTagRegex.findAll(sanitized)) {
            if (!overlapsExisting(match.range)) {
                val attrs = parseHtmlAttributes(match.groupValues[1])
                matchedImages.add(
                    MatchedImage(
                        range = match.range,
                        url = attrs["src"].orEmpty(),
                        alt = attrs["alt"].orEmpty()
                    )
                )
            }
        }

        // 4. Standalone GitHub attachment / image URLs pasted on their own line
        val standaloneMultilineRegex = Regex(
            standaloneImageUrlLineRegex.pattern,
            setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
        )
        for (match in standaloneMultilineRegex.findAll(sanitized)) {
            if (!overlapsExisting(match.range)) {
                matchedImages.add(
                    MatchedImage(
                        range = match.range,
                        url = match.groupValues[1],
                        alt = ""
                    )
                )
            }
        }

        // Sort strictly in document appearance order and strip image syntax from text body
        matchedImages.sortBy { it.range.first }
        val textBuilder = StringBuilder(sanitized.length)
        var cursor = 0
        for (item in matchedImages) {
            if (item.range.first > cursor) {
                textBuilder.append(sanitized, cursor, item.range.first)
            }
            val cleanUrl = decodeHtmlEntities(item.url).trim()
            if (isSafeImageUrl(cleanUrl) && seenImageUrls.add(cleanUrl)) {
                val cleanAlt = decodeHtmlEntities(item.alt)
                    .replace(anyRemainingHtmlTagRegex, "")
                    .trim()
                    .ifBlank { "Release preview" }
                extractedImages.add(ReleaseNoteImage(url = cleanUrl, contentDescription = cleanAlt))
            }
            cursor = item.range.last + 1
        }
        if (cursor < sanitized.length) {
            textBuilder.append(sanitized, cursor, sanitized.length)
        }
        val textOnly = textBuilder.toString()

        // 5. Convert remaining safe HTML formatting tags into structured Markdown & strip raw tags
        val normalized = normalizeSafeHtmlToMarkdown(textOnly)
        val filteredText = filterTechnicalAndBoilerplateLines(normalized)
        val blocks = parseMarkdownBlocks(filteredText)

        val finalBlocks = if (blocks.isEmpty() && extractedImages.isEmpty()) {
            listOf(ReleaseNoteBlock.BulletItem(parseInlineMarkdown(DEFAULT_FALLBACK_NOTE)))
        } else {
            blocks
        }

        return ParsedReleaseNotes(
            blocks = finalBlocks,
            images = extractedImages
        )
    }

    /**
     * Parses [rawNotes] into user-friendly [ReleaseNoteBlock] items, stripping all technical
     * metadata, raw HTML, and image URLs. Returns a clean fallback item when empty.
     */
    fun parseChangelogOrFallback(rawNotes: String): List<ReleaseNoteBlock> {
        val parsed = parseReleaseNotes(rawNotes)
        return parsed.blocks.ifEmpty {
            listOf(ReleaseNoteBlock.BulletItem(parseInlineMarkdown(DEFAULT_FALLBACK_NOTE)))
        }
    }

    /**
     * Parses [rawNotes] into cleaned [ReleaseNoteBlock] items without a fallback.
     */
    fun parseChangelogBlocks(rawNotes: String): List<ReleaseNoteBlock> {
        val sanitized = sanitizeAndPrepare(rawNotes)
        var textOnly = linkedMarkdownImageRegex.replace(sanitized, "")
        textOnly = markdownImageRegex.replace(textOnly, "")
        textOnly = htmlImgTagRegex.replace(textOnly, "")
        textOnly = textOnly.lines().joinToString("\n") { line ->
            if (standaloneImageUrlLineRegex.matches(line)) "" else line
        }
        val normalized = normalizeSafeHtmlToMarkdown(textOnly)
        val filtered = filterTechnicalAndBoilerplateLines(normalized)
        return parseMarkdownBlocks(filtered)
    }

    /**
     * Removes separated technical metadata, scripts, and boilerplate lines.
     */
    fun stripTechnicalMetadata(rawNotes: String): String {
        val sanitized = sanitizeAndPrepare(rawNotes)
        return filterTechnicalAndBoilerplateLines(sanitized)
    }

    /**
     * Extracts a single clean plain-text line for notification previews without raw Markdown,
     * raw HTML tags, image URLs, or technical metadata.
     */
    fun extractPlainSummary(release: GitHubReleaseInfo): String {
        val parsed = parseReleaseNotes(release.releaseNotes)
        val firstBlock = parsed.blocks.firstOrNull()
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

    private fun sanitizeAndPrepare(rawNotes: String): String {
        if (rawNotes.isBlank()) return ""
        var working = rawNotes.replace("\r\n", "\n")

        // Truncate everything starting at the explicit metadata marker if present
        val markerIdx = working.indexOf(METADATA_MARKER, ignoreCase = true)
        if (markerIdx >= 0) {
            working = working.substring(0, markerIdx)
        }

        // Remove collapsible <details> blocks that contain technical build metadata
        working = working.replace(
            Regex("""<details\b[^>]*>.*?</details>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        ) { match ->
            if (technicalDetailsIndicatorRegex.containsMatchIn(match.value)) "" else match.value
        }

        // Strip dangerous HTML elements (<script>, <style>, <iframe>, <object>, <embed>, <svg>) and comments
        working = working.replace(dangerousPairedTagRegex, "")
        working = working.replace(dangerousSelfClosingTagRegex, "")
        working = working.replace(htmlCommentRegex, "")

        return working
    }

    private fun normalizeSafeHtmlToMarkdown(input: String): String {
        if (input.isBlank()) return ""
        var working = input

        working = working.replace(htmlBreakRegex, "\n")
        working = working.replace(htmlHrRegex, "\n---\n")

        // Headings: <h1>..<h6> -> #..######
        working = htmlHeadingRegex.replace(working) { match ->
            val level = (match.groupValues[1].toIntOrNull() ?: 3).coerceIn(1, 6)
            val content = match.groupValues[2].replace(htmlBreakRegex, " ").trim()
            if (content.isBlank()) "\n" else "\n${"#".repeat(level)} $content\n"
        }

        // Blockquotes
        working = htmlBlockquoteRegex.replace(working) { match ->
            val innerLines = match.groupValues[1]
                .replace(htmlBreakRegex, "\n")
                .lines()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .joinToString("\n") { "> $it" }
            "\n$innerLines\n"
        }

        // Ordered lists: <ol><li>...</li></ol> -> 1. ..., 2. ...
        working = htmlOrderedListRegex.replace(working) { olMatch ->
            var idx = 0
            val converted = htmlListItemRegex.replace(olMatch.groupValues[1]) { liMatch ->
                idx++
                val content = liMatch.groupValues[1].replace(htmlBreakRegex, " ").trim()
                if (content.isBlank()) "" else "\n$idx. $content\n"
            }
            "\n$converted\n"
        }

        // Remaining list items -> bullet items
        working = htmlListItemRegex.replace(working) { liMatch ->
            val content = liMatch.groupValues[1].replace(htmlBreakRegex, " ").trim()
            if (content.isBlank()) "" else "\n- $content\n"
        }

        // Inline formatting tags (convert innermost-safe passes cleanly)
        working = htmlStrongRegex.replace(working) { match ->
            val inner = match.groupValues[2].trim()
            if (inner.isBlank()) "" else " **$inner** "
        }
        working = htmlEmphasisRegex.replace(working) { match ->
            val inner = match.groupValues[2].trim()
            if (inner.isBlank()) "" else " *$inner* "
        }
        working = htmlCodeRegex.replace(working) { match ->
            val inner = match.groupValues[1].trim()
            if (inner.isBlank()) "" else " `$inner` "
        }
        working = htmlStrikeRegex.replace(working) { match ->
            val inner = match.groupValues[2].trim()
            if (inner.isBlank()) "" else " ~~$inner~~ "
        }

        // Links: <a href="...">label</a> -> [label](url) if safe URL, else plain label
        working = htmlAnchorRegex.replace(working) { match ->
            val attrs = parseHtmlAttributes(match.groupValues[1])
            val href = decodeHtmlEntities(attrs["href"].orEmpty()).trim()
            val label = match.groupValues[2].replace(anyRemainingHtmlTagRegex, "").trim()
            when {
                label.isBlank() && isSafeExternalLinkUrl(href) -> " [$href]($href) "
                label.isBlank() -> ""
                isSafeExternalLinkUrl(href) -> " [$label]($href) "
                else -> " $label "
            }
        }

        // Strip remaining container boundaries and any unrecognized HTML tags
        working = working.replace(htmlBlockBoundaryRegex, "\n")
        working = working.replace(anyRemainingHtmlTagRegex, "")

        // Collapse excessive spaces created around inline conversions without breaking indentation
        working = working.lines().joinToString("\n") { line ->
            line.replace(Regex("""[ \t]{2,}"""), " ").trimEnd()
        }

        return working.trim()
    }

    private fun filterTechnicalAndBoilerplateLines(input: String): String {
        if (input.isBlank()) return ""
        val filteredLines = mutableListOf<String>()
        for (line in input.lines()) {
            val trimmed = line.trim()
            val unformattedForCheck = decodeHtmlEntities(trimmed)
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .trim()

            if (technicalFieldRegex.matches(unformattedForCheck)) continue
            if (boilerplateLineRegex.matches(unformattedForCheck.removePrefix("#").trim())) continue

            filteredLines.add(trimmed)
        }
        return filteredLines.joinToString("\n").trim()
    }

    private fun parseMarkdownBlocks(cleanedText: String): List<ReleaseNoteBlock> {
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
                if (blocks.isEmpty() && genericChangelogHeadingRegex.matches(decodeHtmlEntities(content))) {
                    continue
                }
                if (content.isNotBlank()) {
                    blocks.add(ReleaseNoteBlock.Heading(parseInlineMarkdown(content), level))
                }
                continue
            }

            if (blocks.isEmpty() && genericChangelogHeadingRegex.matches(decodeHtmlEntities(trimmed))) {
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

    private val inlineTokenRegex = Regex(
        """(\*\*\*[^*]+?\*\*\*|___[^_]+?___|\*\*[^*]+?\*\*|__[^_]+?__|~~[^~]+?~~|`[^`]+?`|\[[^\]]+?]\([^)]+?\)|https?://[^\s<>")]+|\*[^*\s][^*]*?\*|_[^_\s][^_]*?_)"""
    )

    fun parseInlineMarkdown(text: String): List<InlineRun> {
        if (text.isEmpty()) return emptyList()
        val runs = mutableListOf<InlineRun>()
        var cursor = 0

        for (match in inlineTokenRegex.findAll(text)) {
            if (match.range.first > cursor) {
                runs.add(InlineRun.Plain(decodeHtmlEntities(text.substring(cursor, match.range.first))))
            }
            val token = match.value
            val run = when {
                (token.startsWith("***") && token.endsWith("***") && token.length > 6) ->
                    InlineRun.BoldItalic(decodeHtmlEntities(token.substring(3, token.length - 3)))
                (token.startsWith("___") && token.endsWith("___") && token.length > 6) ->
                    InlineRun.BoldItalic(decodeHtmlEntities(token.substring(3, token.length - 3)))
                (token.startsWith("**") && token.endsWith("**") && token.length > 4) ->
                    InlineRun.Bold(decodeHtmlEntities(token.substring(2, token.length - 2)))
                (token.startsWith("__") && token.endsWith("__") && token.length > 4) ->
                    InlineRun.Bold(decodeHtmlEntities(token.substring(2, token.length - 2)))
                (token.startsWith("~~") && token.endsWith("~~") && token.length > 4) ->
                    InlineRun.Strikethrough(decodeHtmlEntities(token.substring(2, token.length - 2)))
                (token.startsWith("`") && token.endsWith("`") && token.length > 2) ->
                    InlineRun.Code(decodeHtmlEntities(token.substring(1, token.length - 1)))
                token.startsWith("[") -> {
                    val closeBracket = token.indexOf("](")
                    if (closeBracket > 0 && token.endsWith(")")) {
                        val label = decodeHtmlEntities(token.substring(1, closeBracket))
                        val url = decodeHtmlEntities(token.substring(closeBracket + 2, token.length - 1).trim())
                        if (isSafeExternalLinkUrl(url)) {
                            InlineRun.Link(label, url)
                        } else {
                            InlineRun.Plain(label)
                        }
                    } else {
                        InlineRun.Plain(decodeHtmlEntities(token))
                    }
                }
                token.startsWith("http://", ignoreCase = true) || token.startsWith("https://", ignoreCase = true) -> {
                    val cleanUrl = token.trimEnd('.', ',', ';', '!', '?')
                    val trailing = token.substring(cleanUrl.length)
                    if (isSafeExternalLinkUrl(cleanUrl)) {
                        runs.add(InlineRun.Link(cleanUrl, cleanUrl))
                        if (trailing.isNotEmpty()) {
                            runs.add(InlineRun.Plain(trailing))
                        }
                        cursor = match.range.last + 1
                        continue
                    } else {
                        InlineRun.Plain(token)
                    }
                }
                (token.startsWith("*") && token.endsWith("*") && token.length > 2) ->
                    InlineRun.Italic(decodeHtmlEntities(token.substring(1, token.length - 1)))
                (token.startsWith("_") && token.endsWith("_") && token.length > 2) ->
                    InlineRun.Italic(decodeHtmlEntities(token.substring(1, token.length - 1)))
                else -> InlineRun.Plain(decodeHtmlEntities(token))
            }
            runs.add(run)
            cursor = match.range.last + 1
        }

        if (cursor < text.length) {
            runs.add(InlineRun.Plain(decodeHtmlEntities(text.substring(cursor))))
        }
        return runs
    }

    fun toAnnotatedString(
        runs: List<InlineRun>,
        normalColor: Color,
        strongColor: Color,
        accentColor: Color,
        codeBackgroundColor: Color,
        onLinkClick: ((String) -> Unit)? = null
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
                is InlineRun.Link -> {
                    val linkStyle = TextLinkStyles(
                        style = SpanStyle(
                            color = accentColor,
                            fontWeight = FontWeight.Medium,
                            textDecoration = TextDecoration.Underline
                        )
                    )
                    val annotation = LinkAnnotation.Url(
                        url = run.url,
                        styles = linkStyle,
                        linkInteractionListener = { onLinkClick?.invoke(run.url) }
                    )
                    withLink(annotation) {
                        append(run.text)
                    }
                }
            }
        }
    }

    private fun parseHtmlAttributes(rawAttrs: String): Map<String, String> {
        val result = linkedMapOf<String, String>()
        for (match in htmlAttrRegex.findAll(rawAttrs)) {
            val key = match.groupValues[1].lowercase()
            val value = match.groupValues[2].ifEmpty {
                match.groupValues[3].ifEmpty { match.groupValues[4] }
            }
            if (key.isNotEmpty()) {
                result[key] = value
            }
        }
        return result
    }

    internal fun isSafeImageUrl(url: String): Boolean {
        return runCatching {
            val uri = URI(url.trim())
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            scheme == "https" && host.isNotBlank()
        }.getOrDefault(false)
    }

    internal fun isSafeExternalLinkUrl(url: String): Boolean {
        return runCatching {
            val trimmed = url.trim()
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase() ?: return false
            when (scheme) {
                "https", "http" -> !uri.host.isNullOrBlank()
                "mailto" -> trimmed.length > 7
                else -> false
            }
        }.getOrDefault(false)
    }

    internal fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        var decoded = input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")

        decoded = Regex("""&#(\d+);""").replace(decoded) { match ->
            val code = match.groupValues[1].toIntOrNull()
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else match.value
        }
        decoded = Regex("""&#x([0-9a-fA-F]+);""").replace(decoded) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else match.value
        }
        return decoded
    }
}
