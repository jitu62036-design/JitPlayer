package com.example

import com.example.updater.GitHubReleaseInfo
import com.example.updater.GitHubReleaseUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun permanentGitHubOwnerAndAppIdentityArePreserved() {
        assertEquals("jitu62036-design", BuildConfig.UPDATE_GITHUB_OWNER)
        assertEquals("com.aistudio.auraplay.vqkrmx", BuildConfig.APPLICATION_ID)
        assertEquals(2, BuildConfig.VERSION_CODE)
        assertEquals("1.1", BuildConfig.VERSION_NAME)
    }

    @Test
    fun semverAndGitHubActionsBuildTagsEvaluateNewerAccurately() {
        val semverNewer = releaseWith(tag = "v1.2.0")
        val semverSame = releaseWith(tag = "v1.1.0")
        val semverOlder = releaseWith(tag = "v1.0.9")

        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(semverNewer, installedVersionCode = 2, installedVersionName = "1.1"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(semverSame, installedVersionCode = 2, installedVersionName = "1.1"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(semverOlder, installedVersionCode = 2, installedVersionName = "1.1"))

        val actionsRun6 = releaseWith(tag = "debug-apk-build-6-1")
        val actionsRun5 = releaseWith(tag = "debug-apk-build-5-1")
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(actionsRun6, installedVersionCode = 2, installedVersionName = "1.1", installedBuildRunNumber = 5L))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(actionsRun5, installedVersionCode = 2, installedVersionName = "1.1", installedBuildRunNumber = 5L))

        val explicitCodeNewer = releaseWith(tag = "release-next", notes = "Bug fixes\nversionCode: 3")
        val explicitCodeSame = releaseWith(tag = "release-same", notes = "versionCode: 2")
        assertTrue(GitHubReleaseUpdater.evaluateReleaseNewer(explicitCodeNewer, installedVersionCode = 2, installedVersionName = "1.1"))
        assertFalse(GitHubReleaseUpdater.evaluateReleaseNewer(explicitCodeSame, installedVersionCode = 2, installedVersionName = "1.1"))
    }

    @Test
    fun releaseDownloadUrlsStrictlyEnforceHttpsGitHubHosts() {
        assertTrue(
            GitHubReleaseUpdater.isTrustedReleaseUrl(
                "https://github.com/jitu62036-design/jitplay/releases/download/v1.2/jitplay-debug-build-5.apk"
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
