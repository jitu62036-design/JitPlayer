package com.example.updater

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

data class InstalledAppVersion(
    val versionName: String,
    val versionCode: Long
)

data class ResolvedReleaseCheck(
    val repositorySlug: String,
    val release: GitHubReleaseInfo?
)

class GitHubReleaseUpdater(private val context: Context) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val repoPattern = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

    private val allowedDownloadHosts = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com"
    )

    fun updatesCacheDir(): File = File(context.cacheDir, "updates").apply {
        if (!exists()) mkdirs()
    }

    fun isValidRepoFormat(repo: String): Boolean = repoPattern.matches(repo.trim())

    /**
     * Resolves the permanently configured GitHub repository for [BuildConfig.UPDATE_GITHUB_OWNER]
     * and fetches its latest APK release without requiring any manual user input.
     *
     * Priority:
     * 1. Compile-time repository slug injected automatically during GitHub Actions builds
     *    (`BuildConfig.UPDATE_GITHUB_REPO`).
     * 2. Previously auto-discovered repository under `jitu62036-design` cached locally.
     * 3. Automatic discovery of the public repository under `https://github.com/jitu62036-design`
     *    that hosts published APK releases.
     */
    suspend fun fetchLatestReleaseForConfiguredAccount(
        cachedRepoSlug: String = ""
    ): Result<ResolvedReleaseCheck> = withContext(Dispatchers.IO) {
        runCatching {
            val owner = BuildConfig.UPDATE_GITHUB_OWNER.trim()
            val compileTimeRepo = BuildConfig.UPDATE_GITHUB_REPO.trim()
            if (isValidRepoFormat(compileTimeRepo)) {
                val release = fetchLatestReleaseBlocking(compileTimeRepo)
                return@runCatching ResolvedReleaseCheck(compileTimeRepo, release)
            }

            // Try previously discovered repo belonging to this owner first
            val cleanCached = cachedRepoSlug.trim()
            if (isValidRepoFormat(cleanCached) &&
                cleanCached.startsWith("$owner/", ignoreCase = true)
            ) {
                val cachedRelease = runCatching { fetchLatestReleaseBlocking(cleanCached) }.getOrNull()
                if (cachedRelease != null) {
                    return@runCatching ResolvedReleaseCheck(cleanCached, cachedRelease)
                }
            }

            // Auto-discover the connected public repository under jitu62036-design
            val publicRepos = listOwnerPublicReposBlocking(owner)
            if (publicRepos.isEmpty()) {
                return@runCatching ResolvedReleaseCheck("", null)
            }

            // Prioritize repositories whose name matches JitPlay/media player, then most recently updated
            val prioritized = publicRepos.sortedByDescending { slug ->
                val name = slug.substringAfter('/').lowercase()
                when {
                    name.contains("jitplay") -> 3
                    name.contains("auraplay") || name.contains("player") || name.contains("media") -> 2
                    else -> 1
                }
            }

            for (slug in prioritized) {
                val release = runCatching { fetchLatestReleaseBlocking(slug) }.getOrNull()
                if (release != null) {
                    return@runCatching ResolvedReleaseCheck(slug, release)
                }
            }

            ResolvedReleaseCheck(prioritized.first(), null)
        }
    }

    suspend fun fetchLatestRelease(repoSlug: String): Result<GitHubReleaseInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            fetchLatestReleaseBlocking(repoSlug)
        }
    }

    private fun listOwnerPublicReposBlocking(owner: String): List<String> {
        val url = "https://api.github.com/users/$owner/repos?per_page=30&sort=updated"
        val request = buildGitHubApiRequest(url)
        httpClient.newCall(request).execute().use { response ->
            if (response.code == 404) return emptyList()
            if (!response.isSuccessful) {
                error("GitHub API returned HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return emptyList()
            val arr = JSONArray(body)
            val result = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optBoolean("archived", false)) continue
                val fullName = obj.optString("full_name", "").trim()
                if (isValidRepoFormat(fullName)) {
                    result.add(fullName)
                }
            }
            return result
        }
    }

    private fun fetchLatestReleaseBlocking(repoSlug: String): GitHubReleaseInfo? {
        val cleanRepo = repoSlug.trim().removePrefix("https://github.com/").removeSuffix("/")
        if (!isValidRepoFormat(cleanRepo)) {
            error("Invalid GitHub repository format: $cleanRepo")
        }

        // 1. Check /releases/latest first
        val latestUrl = "https://api.github.com/repos/$cleanRepo/releases/latest"
        httpClient.newCall(buildGitHubApiRequest(latestUrl)).execute().use { response ->
            when {
                response.isSuccessful -> {
                    val body = response.body?.string().orEmpty()
                    if (body.isNotBlank()) {
                        parseReleaseJson(JSONObject(body))?.let { return it }
                    }
                }
                response.code != 404 -> {
                    error("GitHub Releases API returned HTTP ${response.code}")
                }
            }
        }

        // 2. Fallback to /releases list in case a release was published without the latest flag
        val listUrl = "https://api.github.com/repos/$cleanRepo/releases?per_page=5"
        httpClient.newCall(buildGitHubApiRequest(listUrl)).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) {
                error("GitHub Releases API returned HTTP ${response.code}")
            }
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return null
            val array = JSONArray(body)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                parseReleaseJson(obj)?.let { return it }
            }
            return null
        }
    }

    internal fun parseReleaseJson(json: JSONObject): GitHubReleaseInfo? {
        if (json.optBoolean("draft", false)) return null

        val assets = json.optJSONArray("assets") ?: return null
        var apkName = ""
        var apkUrl = ""
        var apkSize = 0L

        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            val url = asset.optString("browser_download_url", "")
            if (name.endsWith(".apk", ignoreCase = true) && isTrustedHttpsReleaseUrl(url)) {
                apkName = name
                apkUrl = url
                apkSize = asset.optLong("size", 0L)
                break
            }
        }

        if (apkUrl.isBlank()) return null

        val tagName = json.optString("tag_name", "")
        return GitHubReleaseInfo(
            tagName = tagName,
            title = json.optString("name", "").ifBlank { tagName.ifBlank { "New Release" } },
            releaseNotes = json.optString("body", ""),
            htmlUrl = json.optString("html_url", ""),
            publishedAt = json.optString("published_at", ""),
            apkFileName = apkName,
            apkDownloadUrl = apkUrl,
            apkSizeBytes = apkSize
        )
    }

    fun installedAppVersion(): InstalledAppVersion = getInstalledAppVersion(context)

    fun isReleaseNewer(
        release: GitHubReleaseInfo,
        installedVersionCode: Int? = null,
        installedVersionName: String? = null,
        installedBuildRunNumber: Long = BuildConfig.GITHUB_BUILD_RUN_NUMBER
    ): Boolean {
        val installed = installedAppVersion()
        return evaluateReleaseNewer(
            release = release,
            installedVersionCode = installedVersionCode ?: installed.versionCode.toInt(),
            installedVersionName = installedVersionName ?: installed.versionName,
            installedBuildRunNumber = installedBuildRunNumber
        )
    }

    suspend fun downloadApk(
        release: GitHubReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isTrustedHttpsReleaseUrl(release.apkDownloadUrl)) {
                error("Blocked untrusted download URL. Only HTTPS GitHub Release assets are allowed.")
            }

            val dir = updatesCacheDir()
            dir.listFiles()?.forEach { old ->
                if (old.isFile && old.name.endsWith(".apk", ignoreCase = true)) {
                    runCatching { old.delete() }
                }
            }

            val safeName = release.apkFileName
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }
                .ifBlank { "jitplay-update.apk" }

            val targetFile = File(dir, safeName)
            if (!targetFile.canonicalPath.startsWith(dir.canonicalPath + File.separator)) {
                error("Invalid update target path.")
            }

            val request = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("User-Agent", "JitPlay-Android/${installedAppVersion().versionName}")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("APK download failed with HTTP ${response.code}")
                }
                val finalUrl = response.request.url.toString()
                if (!isTrustedHttpsReleaseUrl(finalUrl)) {
                    error("Blocked redirect to untrusted download host.")
                }

                val body = response.body ?: throw IOException("Empty download response")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes

                body.byteStream().use { input ->
                    targetFile.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var lastEmit = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                lastEmit = now
                                onProgress(downloaded, totalBytes)
                            }
                        }
                        output.flush()
                        onProgress(downloaded, totalBytes)
                    }
                }
            }

            targetFile
        }
    }

    fun verifyApk(apkFile: File, expectedSizeBytes: Long): ApkVerificationResult {
        val result = ApkVerifier.verifyDownloadedApk(
            context = context,
            apkFile = apkFile,
            expectedUpdatesDir = updatesCacheDir(),
            expectedSizeBytes = expectedSizeBytes
        )
        if (result is ApkVerificationResult.Failed) {
            runCatching { apkFile.delete() }
        }
        return result
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildInstallPermissionIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildInstallApkIntent(verifiedApk: File): Intent {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            verifiedApk
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    internal fun isTrustedHttpsReleaseUrl(url: String): Boolean = isTrustedReleaseUrl(url)

    private fun buildGitHubApiRequest(url: String): Request {
        return Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "JitPlay-Android/${installedAppVersion().versionName}")
            .get()
            .build()
    }

    companion object {
        fun getInstalledAppVersion(context: Context): InstalledAppVersion {
            return runCatching {
                val pm = context.packageManager
                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(
                        context.packageName,
                        PackageManager.PackageInfoFlags.of(0L)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, 0)
                }
                val vName = pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
                val vCode = PackageInfoCompat.getLongVersionCode(pkgInfo)
                    .takeIf { it > 0L } ?: BuildConfig.VERSION_CODE.toLong()
                InstalledAppVersion(versionName = vName, versionCode = vCode)
            }.getOrElse {
                InstalledAppVersion(
                    versionName = BuildConfig.VERSION_NAME,
                    versionCode = BuildConfig.VERSION_CODE.toLong()
                )
            }
        }
        private val REPO_PATTERN = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
        private val ALLOWED_DOWNLOAD_HOSTS = setOf(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "github-releases.githubusercontent.com"
        )

        fun isValidRepoSlug(repo: String): Boolean = REPO_PATTERN.matches(repo.trim())

        fun isTrustedReleaseUrl(url: String): Boolean {
            return runCatching {
                val uri = URI(url)
                val host = uri.host?.lowercase() ?: return false
                uri.scheme.equals("https", ignoreCase = true) &&
                    (host in ALLOWED_DOWNLOAD_HOSTS || host.endsWith(".githubusercontent.com"))
            }.getOrDefault(false)
        }

        fun evaluateReleaseNewer(
            release: GitHubReleaseInfo,
            installedVersionCode: Int = BuildConfig.VERSION_CODE,
            installedVersionName: String = BuildConfig.VERSION_NAME,
            installedBuildRunNumber: Long = BuildConfig.GITHUB_BUILD_RUN_NUMBER
        ): Boolean {
            val tag = release.tagName.trim()

            val noteCodeMatch = Regex("""versionCode\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE)
                .find(release.releaseNotes)
            if (noteCodeMatch != null) {
                val remoteCode = noteCodeMatch.groupValues[1].toLongOrNull() ?: 0L
                return remoteCode > installedVersionCode
            }

            val semverMatch = Regex("""^v?(\d+)\.(\d+)(?:\.(\d+))?""").find(tag)
            if (semverMatch != null) {
                val remoteParts = listOf(
                    semverMatch.groupValues[1].toIntOrNull() ?: 0,
                    semverMatch.groupValues[2].toIntOrNull() ?: 0,
                    semverMatch.groupValues[3].toIntOrNull() ?: 0
                )
                val currentParts = parseSemverParts(installedVersionName)
                return compareSemverParts(remoteParts, currentParts) > 0
            }

            val buildTagMatch = Regex("""debug-apk-build-(\d+)-(\d+)""", RegexOption.IGNORE_CASE).find(tag)
            if (buildTagMatch != null) {
                val runNumber = buildTagMatch.groupValues[1].toLongOrNull() ?: 0L
                val baseline = if (installedBuildRunNumber > 0L) installedBuildRunNumber else installedVersionCode.toLong()
                return runNumber > baseline
            }

            return tag.isNotBlank() &&
                !tag.equals(installedVersionName, ignoreCase = true) &&
                !tag.equals("v$installedVersionName", ignoreCase = true)
        }

        private fun parseSemverParts(version: String): List<Int> {
            val clean = version.trim().removePrefix("v").substringBefore('-')
            val parts = clean.split('.').map { it.toIntOrNull() ?: 0 }
            return listOf(
                parts.getOrElse(0) { 0 },
                parts.getOrElse(1) { 0 },
                parts.getOrElse(2) { 0 }
            )
        }

        private fun compareSemverParts(a: List<Int>, b: List<Int>): Int {
            for (i in 0..2) {
                val diff = a[i].compareTo(b[i])
                if (diff != 0) return diff
            }
            return 0
        }
    }
}
