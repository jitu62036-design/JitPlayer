package com.example.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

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

    suspend fun fetchLatestRelease(repoSlug: String): Result<GitHubReleaseInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanRepo = repoSlug.trim().removePrefix("https://github.com/").removeSuffix("/")
            if (!isValidRepoFormat(cleanRepo)) {
                error("Invalid GitHub repository format. Use owner/repo.")
            }

            val apiUrl = "https://api.github.com/repos/$cleanRepo/releases/latest"
            val request = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "AuraPlay-Android/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    return@use null
                }
                if (!response.isSuccessful) {
                    error("GitHub Releases API returned HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@use null

                val json = JSONObject(body)
                if (json.optBoolean("draft", false)) return@use null

                val assets = json.optJSONArray("assets")
                var apkName = ""
                var apkUrl = ""
                var apkSize = 0L

                if (assets != null) {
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
                }

                if (apkUrl.isBlank()) return@use null

                GitHubReleaseInfo(
                    tagName = json.optString("tag_name", ""),
                    title = json.optString("name", "").ifBlank { json.optString("tag_name", "New Release") },
                    releaseNotes = json.optString("body", ""),
                    htmlUrl = json.optString("html_url", ""),
                    publishedAt = json.optString("published_at", ""),
                    apkFileName = apkName,
                    apkDownloadUrl = apkUrl,
                    apkSizeBytes = apkSize
                )
            }
        }
    }

    fun isReleaseNewer(release: GitHubReleaseInfo): Boolean {
        val tag = release.tagName.trim()

        // 1. Check explicit versionCode marker in release notes if present
        val noteCodeMatch = Regex("""versionCode\s*[:=]\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(release.releaseNotes)
        if (noteCodeMatch != null) {
            val remoteCode = noteCodeMatch.groupValues[1].toLongOrNull() ?: 0L
            return remoteCode > BuildConfig.VERSION_CODE
        }

        // 2. Semantic version tag (e.g. v1.2, v1.2.3, 2.0.0)
        val semverMatch = Regex("""^v?(\d+)\.(\d+)(?:\.(\d+))?""").find(tag)
        if (semverMatch != null) {
            val remoteParts = listOf(
                semverMatch.groupValues[1].toIntOrNull() ?: 0,
                semverMatch.groupValues[2].toIntOrNull() ?: 0,
                semverMatch.groupValues[3].toIntOrNull() ?: 0
            )
            val currentParts = parseSemver(BuildConfig.VERSION_NAME)
            return compareSemver(remoteParts, currentParts) > 0
        }

        // 3. GitHub Actions debug build tag (e.g. debug-apk-build-12-1)
        val buildTagMatch = Regex("""debug-apk-build-(\d+)-(\d+)""", RegexOption.IGNORE_CASE).find(tag)
        if (buildTagMatch != null) {
            val runNumber = buildTagMatch.groupValues[1].toLongOrNull() ?: 0L
            return runNumber > BuildConfig.VERSION_CODE
        }

        // 4. Fallback: treat tag different from current versionName as potentially newer
        return tag.isNotBlank() && !tag.equals(BuildConfig.VERSION_NAME, ignoreCase = true) &&
            !tag.equals("v${BuildConfig.VERSION_NAME}", ignoreCase = true)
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
            // Clean previous cached update APKs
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
                .ifBlank { "auraplay-update.apk" }

            val targetFile = File(dir, safeName)
            if (!targetFile.canonicalPath.startsWith(dir.canonicalPath + File.separator)) {
                error("Invalid update target path.")
            }

            val request = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("User-Agent", "AuraPlay-Android/${BuildConfig.VERSION_NAME}")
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

    private fun isTrustedHttpsReleaseUrl(url: String): Boolean {
        return runCatching {
            val uri = URI(url)
            val host = uri.host?.lowercase() ?: return false
            uri.scheme.equals("https", ignoreCase = true) &&
                (host in allowedDownloadHosts || host.endsWith(".githubusercontent.com"))
        }.getOrDefault(false)
    }

    private fun parseSemver(version: String): List<Int> {
        val clean = version.trim().removePrefix("v").substringBefore('-')
        val parts = clean.split('.').map { it.toIntOrNull() ?: 0 }
        return listOf(
            parts.getOrElse(0) { 0 },
            parts.getOrElse(1) { 0 },
            parts.getOrElse(2) { 0 }
        )
    }

    private fun compareSemver(a: List<Int>, b: List<Int>): Int {
        for (i in 0..2) {
            val diff = a[i].compareTo(b[i])
            if (diff != 0) return diff
        }
        return 0
    }
}
