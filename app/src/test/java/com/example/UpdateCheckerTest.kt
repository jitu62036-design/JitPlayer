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
    fun permanentGitHubOwnerAndAppIdentityArePreservedForV1_5() {
        assertEquals("jitu62036-design", BuildConfig.UPDATE_GITHUB_OWNER)
        assertEquals("jitu62036-design/JitPlayer", BuildConfig.UPDATE_GITHUB_REPO)
        assertEquals("com.aistudio.auraplay.vqkrmx", BuildConfig.APPLICATION_ID)
        assertEquals(6, BuildConfig.VERSION_CODE)
        assertEquals("1.5", BuildConfig.VERSION_NAME)
        assertEquals("v1.5", BuildConfig.RELEASE_TAG)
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
        val releaseV1_1 = releaseWith(tag = "v1.1")

        // Users on 1.1 (versionCode 2) must detect v1.2 as a newer official release
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_2, installedVersionCode = 2, installedVersionName = "1.1"))

        // Users on 1.4 (versionCode 5) must see v1.4 as up-to-date and v1.5 as newer
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_2, installedVersionCode = 5, installedVersionName = "1.4"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_3, installedVersionCode = 5, installedVersionName = "1.4"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_4, installedVersionCode = 5, installedVersionName = "1.4"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_1, installedVersionCode = 5, installedVersionName = "1.4"))
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_5, installedVersionCode = 5, installedVersionName = "1.4"))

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
