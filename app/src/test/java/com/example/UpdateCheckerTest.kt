package com.example

import com.example.updater.ApkVerifier
import com.example.updater.GitHubReleaseInfo
import com.example.updater.GitHubReleaseUpdater
import com.example.updater.InlineRun
import com.example.updater.ReleaseNoteBlock
import com.example.updater.ReleaseNotesFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun permanentGitHubOwnerAndAppIdentityArePreservedForV2_4() {
        assertEquals("jitu62036-design", BuildConfig.UPDATE_GITHUB_OWNER)
        assertEquals("jitu62036-design/JitPlayer", BuildConfig.UPDATE_GITHUB_REPO)
        assertEquals("com.aistudio.auraplay.vqkrmx", BuildConfig.APPLICATION_ID)
        assertEquals(15, BuildConfig.VERSION_CODE)
        assertEquals("2.4", BuildConfig.VERSION_NAME)
        assertEquals("v2.4", BuildConfig.RELEASE_TAG)
    }

    @Test
    fun apkVerifierStrictlyEnforcesMatchingSigningCertificates() {
        val permanentCert = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"
        val temporaryCert = "11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00"

        // Same permanent keystore across builds -> in-place update permitted
        assertEquals(
            permanentCert,
            ApkVerifier.findMatchingSignerSha256(setOf(permanentCert), setOf(permanentCert))
        )

        // Different keystore -> strictly rejected (never bypassed)
        assertNull(ApkVerifier.findMatchingSignerSha256(setOf(permanentCert), setOf(temporaryCert)))
        assertNull(ApkVerifier.findMatchingSignerSha256(emptySet(), setOf(permanentCert)))
        assertNull(ApkVerifier.findMatchingSignerSha256(setOf(permanentCert), emptySet()))
    }

    @Test
    fun semverAndGitHubActionsBuildTagsEvaluateNewerAccurately() {
        val releaseV1_2 = releaseWith(tag = "v1.2")
        val releaseV1_3 = releaseWith(tag = "v1.3")
        val releaseV1_4 = releaseWith(tag = "v1.4")
        val releaseV1_5 = releaseWith(tag = "v1.5")
        val releaseV1_6 = releaseWith(tag = "v1.6")
        val releaseV1_7 = releaseWith(tag = "v1.7")
        val releaseV1_8 = releaseWith(tag = "v1.8")
        val releaseV1_9 = releaseWith(tag = "v1.9")
        val releaseV2_0 = releaseWith(tag = "v2.0")
        val releaseV2_1 = releaseWith(tag = "v2.1")
        val releaseV2_2 = releaseWith(tag = "v2.2")
        val releaseV2_3 = releaseWith(tag = "v2.3")
        val releaseV2_4 = releaseWith(tag = "v2.4")
        val releaseV1_1 = releaseWith(tag = "v1.1")

        // Users on 1.1 (versionCode 2) must detect v1.2 as a newer official release
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_2, installedVersionCode = 2, installedVersionName = "1.1"))

        // Users on 1.9 (versionCode 10) must see v1.9 and older as up-to-date and v2.0+ as newer
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_2, installedVersionCode = 10, installedVersionName = "1.9"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_3, installedVersionCode = 10, installedVersionName = "1.9"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_4, installedVersionCode = 10, installedVersionName = "1.9"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_5, installedVersionCode = 10, installedVersionName = "1.9"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_6, installedVersionCode = 10, installedVersionName = "1.9"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_7, installedVersionCode = 10, installedVersionName = "1.9"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_8, installedVersionCode = 10, installedVersionName = "1.9"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_9, installedVersionCode = 10, installedVersionName = "1.9"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_1, installedVersionCode = 10, installedVersionName = "1.9"))
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_0, installedVersionCode = 10, installedVersionName = "1.9"))
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_1, installedVersionCode = 10, installedVersionName = "1.9"))
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_2, installedVersionCode = 10, installedVersionName = "1.9"))

        // Users on 2.0 (versionCode 11) must detect v2.1 and v2.2 as newer and v2.0 as up-to-date
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_0, installedVersionCode = 11, installedVersionName = "2.0"))
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_1, installedVersionCode = 11, installedVersionName = "2.0"))
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_2, installedVersionCode = 11, installedVersionName = "2.0"))

        // Users on 2.1 (versionCode 12) must detect v2.2 as newer and v2.1 as up-to-date
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_1, installedVersionCode = 12, installedVersionName = "2.1"))
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_2, installedVersionCode = 12, installedVersionName = "2.1"))

        // Users already on 2.2 (versionCode 13) must detect v2.3 as newer and v2.2 as up-to-date
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_2, installedVersionCode = 13, installedVersionName = "2.2"))
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_3, installedVersionCode = 13, installedVersionName = "2.2"))

        // Users already on 2.3 (versionCode 14) must detect v2.4 as newer and v2.3 as up-to-date
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_3, installedVersionCode = 14, installedVersionName = "2.3"))
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_4, installedVersionCode = 14, installedVersionName = "2.3"))

        // Users already on 2.4 (versionCode 15) must see v2.4 as up-to-date
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV2_4, installedVersionCode = 15, installedVersionName = "2.4"))

        val actionsRun6 = releaseWith(tag = "debug-apk-build-6-1")
        val actionsRun5 = releaseWith(tag = "debug-apk-build-5-1")
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(actionsRun6, installedVersionCode = 3, installedVersionName = "1.2", installedBuildRunNumber = 5L))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(actionsRun5, installedVersionCode = 3, installedVersionName = "1.2", installedBuildRunNumber = 5L))

        val explicitCodeNewer = releaseWith(tag = "release-next", notes = "Bug fixes\nversionCode: 4")
        val explicitCodeSame = releaseWith(tag = "release-same", notes = "versionCode: 3")
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(explicitCodeNewer, installedVersionCode = 3, installedVersionName = "1.2"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(explicitCodeSame, installedVersionCode = 3, installedVersionName = "1.2"))
    }

    @Test
    fun releaseDownloadUrlsStrictlyEnforceHttpsGitHubHosts() {
        assertTrue(
            GitHubReleaseUpdater.isTrustedReleaseUrl(
                "https://github.com/jitu62036-design/jitplay/releases/download/v1.2/jitplay-v1.2.apk"
            )
        )
        assertTrue(
            GitHubReleaseUpdater.isTrustedReleaseUrl(
                "https://objects.githubusercontent.com/github-production-release-asset-2e65be/app.apk"
            )
        )
        assertFalse(
            GitHubReleaseUpdater.isTrustedReleaseUrl(
                "http://github.com/jitu62036-design/jitplay/releases/download/v1.2/app.apk"
            )
        )
        assertFalse(
            GitHubReleaseUpdater.isTrustedReleaseUrl(
                "https://evil.example.com/app.apk"
            )
        )
    }

    @Test
    fun repoSlugValidationWorks() {
        assertTrue(GitHubReleaseUpdater.isValidRepoSlug("jitu62036-design/JitPlay"))
        assertFalse(GitHubReleaseUpdater.isValidRepoSlug("jitu62036-design"))
        assertFalse(GitHubReleaseUpdater.isValidRepoSlug("https://github.com/jitu62036-design/JitPlay"))
    }

    @Test
    fun releaseNotesFormatter_stripsTechnicalMetadataAndRendersMarkdownCleanly() {
        val separatedNotes = """
            ## What's New

            ### Player Improvements
            - Redesigned the **Update Available** dialog with smooth animations
            - Fixed *seekbar* accuracy across `audio` and [video player](https://github.com/jitu62036-design/JitPlayer)

            1. Faster library loading

            ---

            <!-- jitplay-build-metadata -->
            <details>
            <summary>Build &amp; Verification Metadata</summary>

            - **Version Name:** 1.5
            - **versionCode:** 6
            - **Application ID:** `com.aistudio.auraplay.vqkrmx`
            - **Source Commit SHA:** `abcdef1234567890`
            - **APK Filename:** `jitplay-v1.5.apk`
            - **Signing Certificate SHA-256:** `08:7C:11:22:33`

            Signed with the permanent JitPlay release keystore so all future updates install in-place without losing user data.
            </details>
        """.trimIndent()

        val blocks = ReleaseNotesFormatter.parseChangelogOrFallback(separatedNotes)
        val renderedText = blocks.joinToString("\n") { block ->
            when (block) {
                is ReleaseNoteBlock.Heading -> block.runs.joinToString("") { it.text }
                is ReleaseNoteBlock.BulletItem -> block.runs.joinToString("") { it.text }
                is ReleaseNoteBlock.NumberedItem -> block.runs.joinToString("") { it.text }
                is ReleaseNoteBlock.Quote -> block.runs.joinToString("") { it.text }
                is ReleaseNoteBlock.Paragraph -> block.runs.joinToString("") { it.text }
            }
        }

        // User-facing Markdown parsed into clean structured blocks without raw markers
        assertTrue(blocks.first() is ReleaseNoteBlock.Heading)
        assertTrue(renderedText.contains("Player Improvements"))
        assertTrue(renderedText.contains("Redesigned the Update Available dialog with smooth animations"))
        assertTrue(renderedText.contains("Fixed seekbar accuracy across audio and video player"))
        assertTrue(renderedText.contains("Faster library loading"))
        assertFalse(renderedText.contains("**"))
        assertFalse(renderedText.contains("###"))
        assertFalse(renderedText.contains("`"))

        // All technical metadata completely excluded from user-facing dialog
        assertFalse(renderedText.contains("com.aistudio.auraplay.vqkrmx"))
        assertFalse(renderedText.contains("versionCode", ignoreCase = true))
        assertFalse(renderedText.contains("abcdef1234567890"))
        assertFalse(renderedText.contains("jitplay-v1.5.apk"))
        assertFalse(renderedText.contains("08:7C:11:22:33"))
        assertFalse(renderedText.contains("Signing Certificate", ignoreCase = true))

        // Verify inline Markdown token parsing preserves bold, italic, code, and links
        val bullet = blocks[1] as ReleaseNoteBlock.BulletItem
        assertTrue(bullet.runs.any { it is InlineRun.Bold && it.text == "Update Available" })
        val bullet2 = blocks[2] as ReleaseNoteBlock.BulletItem
        assertTrue(bullet2.runs.any { it is InlineRun.Italic && it.text == "seekbar" })
        assertTrue(bullet2.runs.any { it is InlineRun.Code && it.text == "audio" })
        assertTrue(bullet2.runs.any { it is InlineRun.Link && it.text == "video player" })

        // Raw body still retains versionCode so GitHubReleaseUpdater evaluation keeps working
        val release = releaseWith(tag = "v1.5", notes = separatedNotes)
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(release, installedVersionCode = 5, installedVersionName = "1.4"))
        assertEquals("v1.5", ReleaseNotesFormatter.formatDisplayVersion(release))
        assertEquals("Player Improvements", ReleaseNotesFormatter.extractPlainSummary(release))
    }

    @Test
    fun releaseNotesFormatter_stripsLegacyMixedMetadataAndFallsBackGracefully() {
        val legacyOnlyMetadata = """
            Stable release APK for **JitPlay v1.4**.

            - **Version Name:** 1.4
            - **versionCode:** 5
            - **Application ID:** `com.aistudio.auraplay.vqkrmx`
            - **Source Commit SHA:** 9988776655
            - **APK Filename:** `jitplay-v1.4.apk`
            - **Signing Certificate SHA-256:** `AA:BB:CC`

            Signed with the permanent JitPlay release keystore so all future updates install in-place without losing user data.
        """.trimIndent()

        assertTrue(ReleaseNotesFormatter.parseChangelogBlocks(legacyOnlyMetadata).isEmpty())
        val fallback = ReleaseNotesFormatter.parseChangelogOrFallback(legacyOnlyMetadata)
        assertEquals(1, fallback.size)
        val fallbackText = (fallback.first() as ReleaseNoteBlock.BulletItem).runs.joinToString("") { it.text }
        assertTrue(fallbackText.contains("Performance improvements", ignoreCase = true))
        assertFalse(fallbackText.contains("com.aistudio.auraplay.vqkrmx"))
    }

    @Test
    fun releaseNotesFormatter_parsesHtmlAndMarkdownImagesAndSanitizesScripts() {
        val githubAttachment1 = "https://github.com/user-attachments/assets/a1b2c3d4-e5f6-7890-abcd-ef1234567890"
        val githubAttachment2 = "https://github.com/user-attachments/assets/99887766-5544-3322-1100-aabbccddeeff"
        val githubUserImage = "https://user-images.githubusercontent.com/12345/preview.png"

        val richGitHubReleaseNotes = """
            <h2>What's New</h2>
            <h3>Player &amp; UI Highlights</h3>
            <ul>
              <li>Added <strong>HTML &amp; Markdown</strong> rendering with <em>clickable</em> <a href="https://github.com/jitu62036-design/JitPlayer">release links</a></li>
              <li>Improved <code>seekTo()</code> stability</li>
            </ul>
            <ol>
              <li>Step one</li>
              <li>Step two</li>
            </ol>
            <blockquote>Enjoy crisp thumbnails and smoother playback.</blockquote>

            <p align="center">
              <img width="1080" height="2400" alt="Home Screen Preview" src="$githubAttachment1" />
            </p>

            ![Player Preview]($githubAttachment2)
            $githubUserImage
            ![Duplicate]($githubAttachment1)

            <script>alert('xss')</script>
            <iframe src="https://evil.example.com/frame"></iframe>
            <img src="javascript:alert(1)" alt="Malicious" />
            <a href="javascript:alert(2)">Safe Label Only</a>

            ---

            <!-- jitplay-build-metadata -->
            <details>
            <summary>Build &amp; Verification Metadata</summary>

            - **Version Name:** 1.6
            - **versionCode:** 7
            - **Application ID:** `com.aistudio.auraplay.vqkrmx`
            - **Source Commit SHA:** `fedcba0987654321`
            - **APK Filename:** `jitplay-v1.6.apk`
            - **Signing Certificate SHA-256:** `11:22:33:44`
            </details>
        """.trimIndent()

        val parsed = ReleaseNotesFormatter.parseReleaseNotes(richGitHubReleaseNotes)

        // All 3 valid HTTPS images extracted in order, deduplicated, unsafe javascript: image rejected
        assertEquals(3, parsed.images.size)
        assertEquals(githubAttachment1, parsed.images[0].url)
        assertEquals("Home Screen Preview", parsed.images[0].contentDescription)
        assertEquals(githubAttachment2, parsed.images[1].url)
        assertEquals("Player Preview", parsed.images[1].contentDescription)
        assertEquals(githubUserImage, parsed.images[2].url)

        val renderedText = parsed.blocks.joinToString("\n") { block ->
            when (block) {
                is ReleaseNoteBlock.Heading -> block.runs.joinToString("") { it.text }
                is ReleaseNoteBlock.BulletItem -> block.runs.joinToString("") { it.text }
                is ReleaseNoteBlock.NumberedItem -> "${block.number}. " + block.runs.joinToString("") { it.text }
                is ReleaseNoteBlock.Quote -> block.runs.joinToString("") { it.text }
                is ReleaseNoteBlock.Paragraph -> block.runs.joinToString("") { it.text }
            }
        }

        // Clean formatted content preserved without raw HTML tags, scripts, image URLs, or technical metadata
        assertTrue(renderedText.contains("Player & UI Highlights"))
        assertTrue(renderedText.contains("Added HTML & Markdown rendering with clickable release links"))
        assertTrue(renderedText.contains("1. Step one"))
        assertTrue(renderedText.contains("2. Step two"))
        assertTrue(renderedText.contains("Enjoy crisp thumbnails and smoother playback."))
        assertTrue(renderedText.contains("Safe Label Only"))

        assertFalse(renderedText.contains("<img", ignoreCase = true))
        assertFalse(renderedText.contains("<ul>", ignoreCase = true))
        assertFalse(renderedText.contains("<a ", ignoreCase = true))
        assertFalse(renderedText.contains("<script", ignoreCase = true))
        assertFalse(renderedText.contains("alert(", ignoreCase = true))
        assertFalse(renderedText.contains("iframe", ignoreCase = true))
        assertFalse(renderedText.contains(githubAttachment1))
        assertFalse(renderedText.contains(githubAttachment2))
        assertFalse(renderedText.contains(githubUserImage))
        assertFalse(renderedText.contains("com.aistudio.auraplay.vqkrmx"))
        assertFalse(renderedText.contains("fedcba0987654321"))

        // Verify safe link preserved and unsafe javascript: link downgraded to plain text
        val allLinks = parsed.blocks.flatMap { block ->
            when (block) {
                is ReleaseNoteBlock.Heading -> block.runs
                is ReleaseNoteBlock.BulletItem -> block.runs
                is ReleaseNoteBlock.NumberedItem -> block.runs
                is ReleaseNoteBlock.Quote -> block.runs
                is ReleaseNoteBlock.Paragraph -> block.runs
            }
        }.filterIsInstance<InlineRun.Link>()
        assertEquals(1, allLinks.size)
        assertEquals("release links", allLinks.first().text)
        assertEquals("https://github.com/jitu62036-design/JitPlayer", allLinks.first().url)
    }

    private fun releaseWith(tag: String, notes: String = ""): GitHubReleaseInfo = GitHubReleaseInfo(
        tagName = tag,
        title = "JitPlay $tag",
        releaseNotes = notes,
        htmlUrl = "https://github.com/jitu62036-design/jitplay/releases/tag/$tag",
        publishedAt = "2026-12-15T16:50:00Z",
        apkFileName = "jitplay-$tag.apk",
        apkDownloadUrl = "https://github.com/jitu62036-design/jitplay/releases/download/$tag/jitplay.apk",
        apkSizeBytes = 12_000_000L
    )
}
