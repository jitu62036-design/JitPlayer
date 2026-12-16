package com.example

import com.example.updater.ApkVerifier
import com.example.updater.GitHubReleaseInfo
import com.example.updater.GitHubReleaseUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun permanentGitHubOwnerAndAppIdentityArePreservedForV1_4() {
        assertEquals("jitu62036-design", BuildConfig.UPDATE_GITHUB_OWNER)
        assertEquals("jitu62036-design/JitPlayer", BuildConfig.UPDATE_GITHUB_REPO)
        assertEquals("com.aistudio.auraplay.vqkrmx", BuildConfig.APPLICATION_ID)
        assertEquals(5, BuildConfig.VERSION_CODE)
        assertEquals("1.4", BuildConfig.VERSION_NAME)
        assertEquals("v1.4", BuildConfig.RELEASE_TAG)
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
        val releaseV1_1 = releaseWith(tag = "v1.1")

        // Users on 1.1 (versionCode 2) must detect v1.2 as a newer official release
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_2, installedVersionCode = 2, installedVersionName = "1.1"))

        // Users on 1.3 (versionCode 4) must see v1.3 as up-to-date and v1.4 as newer
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_2, installedVersionCode = 4, installedVersionName = "1.3"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_3, installedVersionCode = 4, installedVersionName = "1.3"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_1, installedVersionCode = 4, installedVersionName = "1.3"))
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(releaseV1_4, installedVersionCode = 4, installedVersionName = "1.3"))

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
