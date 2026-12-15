package com.example.updater

import java.io.File

data class GitHubReleaseInfo(
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val publishedAt: String,
    val apkFileName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long
)

sealed class ApkVerificationResult {
    data class Verified(
        val apkFile: File,
        val packageName: String,
        val versionCode: Long,
        val versionName: String,
        val signerSha256: String
    ) : ApkVerificationResult()

    data class Failed(
        val reason: String,
        val isSignatureMismatch: Boolean = false
    ) : ApkVerificationResult()
}

sealed class UpdateUiState {
    data object Idle : UpdateUiState()
    data object Checking : UpdateUiState()
    data class UpToDate(val checkedAtMs: Long) : UpdateUiState()
    data class Available(
        val release: GitHubReleaseInfo,
        val showDialog: Boolean = true
    ) : UpdateUiState()

    data class Downloading(
        val release: GitHubReleaseInfo,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateUiState()

    data class Verifying(val release: GitHubReleaseInfo) : UpdateUiState()

    data class ReadyToInstall(
        val release: GitHubReleaseInfo,
        val verifiedApk: ApkVerificationResult.Verified,
        val needsInstallPermission: Boolean
    ) : UpdateUiState()

    data class Error(
        val message: String,
        val release: GitHubReleaseInfo? = null,
        val showDialog: Boolean = true
    ) : UpdateUiState()
}
