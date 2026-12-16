package com.example.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.security.MessageDigest

object ApkVerifier {

    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        expectedUpdatesDir: File,
        expectedSizeBytes: Long
    ): ApkVerificationResult {
        // 1. File existence & strict path confinement check
        val canonicalDir = runCatching { expectedUpdatesDir.canonicalPath }.getOrNull()
            ?: return ApkVerificationResult.Failed("Unable to resolve update cache directory.")
        val canonicalApk = runCatching { apkFile.canonicalPath }.getOrNull()
            ?: return ApkVerificationResult.Failed("Unable to resolve downloaded APK path.")

        if (!canonicalApk.startsWith(canonicalDir + File.separator)) {
            return ApkVerificationResult.Failed("Downloaded APK path is outside the trusted update directory.")
        }
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            return ApkVerificationResult.Failed("Downloaded APK file is missing or empty.")
        }
        if (!apkFile.name.endsWith(".apk", ignoreCase = true)) {
            return ApkVerificationResult.Failed("Downloaded file does not have a valid .apk extension.")
        }
        if (expectedSizeBytes > 0L && apkFile.length() != expectedSizeBytes) {
            return ApkVerificationResult.Failed(
                "APK size mismatch (expected $expectedSizeBytes bytes, got ${apkFile.length()} bytes). Download may be incomplete."
            )
        }

        // 2. ZIP / APK binary header magic check (PK\x03\x04)
        val header = ByteArray(4)
        val readCount = runCatching { apkFile.inputStream().use { it.read(header) } }.getOrDefault(0)
        if (readCount < 4 ||
            header[0] != 0x50.toByte() ||
            header[1] != 0x4B.toByte() ||
            header[2] != 0x03.toByte() ||
            header[3] != 0x04.toByte()
        ) {
            return ApkVerificationResult.Failed("Downloaded file is not a valid APK archive.")
        }

        // 3. Parse APK package metadata and signing certificates via PackageManager
        val pm = context.packageManager
        val installedInfo = getInstalledPackageInfo(pm, context.packageName)
            ?: return ApkVerificationResult.Failed("Could not inspect currently installed app signature.")
        val archiveInfo = getArchivePackageInfo(pm, apkFile.absolutePath)
            ?: return ApkVerificationResult.Failed("APK integrity check failed: package archive is corrupted or unsigned.")

        // 4. Exact package ID verification
        if (archiveInfo.packageName != context.packageName) {
            return ApkVerificationResult.Failed(
                "Package name mismatch: APK is '${archiveInfo.packageName}', expected '${context.packageName}'."
            )
        }

        // 5. Downgrade protection
        val installedVersionCode = PackageInfoCompat.getLongVersionCode(installedInfo)
        val archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo)
        if (archiveVersionCode < installedVersionCode) {
            return ApkVerificationResult.Failed(
                "Update blocked: APK version code ($archiveVersionCode) is older than the installed version ($installedVersionCode)."
            )
        }

        // 6. Signing certificate compatibility check (SHA-256 comparison)
        val installedCerts = extractSignerSha256Set(installedInfo)
        val archiveCerts = extractSignerSha256Set(archiveInfo)
        if (installedCerts.isEmpty() || archiveCerts.isEmpty()) {
            return ApkVerificationResult.Failed(
                "APK signature verification failed: unable to read signing certificates.",
                isSignatureMismatch = true
            )
        }

        val matchingCert = findMatchingSignerSha256(installedCerts, archiveCerts)
        if (matchingCert == null) {
            val installedShort = installedCerts.first().take(17)
            val archiveShort = archiveCerts.first().take(17)
            return ApkVerificationResult.Failed(
                "Signing certificate mismatch (installed: $installedShort…, downloaded: $archiveShort…). This APK was signed with a different key than the installed app, so Android cannot install it over the current build without losing data.",
                isSignatureMismatch = true
            )
        }

        return ApkVerificationResult.Verified(
            apkFile = apkFile,
            packageName = archiveInfo.packageName,
            versionCode = archiveVersionCode,
            versionName = archiveInfo.versionName ?: archiveVersionCode.toString(),
            signerSha256 = matchingCert
        )
    }

    internal fun findMatchingSignerSha256(
        installedCerts: Set<String>,
        archiveCerts: Set<String>
    ): String? {
        if (installedCerts.isEmpty() || archiveCerts.isEmpty()) return null
        return installedCerts.intersect(archiveCerts).firstOrNull()
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(pm: PackageManager, apkPath: String): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkPath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun extractSignerSha256Set(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            if (signingInfo == null) {
                emptyList()
            } else {
                buildList {
                    signingInfo.apkContentsSigners?.let { addAll(it) }
                    signingInfo.signingCertificateHistory?.let { addAll(it) }
                }
            }
        } else {
            info.signatures?.toList().orEmpty()
        }

        val md = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            md.reset()
            md.digest(sig.toByteArray()).joinToString(":") { "%02X".format(it) }
        }.toSet()
    }
}
