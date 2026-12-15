package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.data.local.AuraDao
import com.example.data.local.VaultMediaEntity
import com.example.data.model.MediaItemModel
import com.example.data.model.MediaType
import com.example.data.prefs.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

class VaultRepository(
    private val context: Context,
    private val dao: AuraDao,
    private val prefs: UserPreferencesRepository,
    private val scanner: MediaScannerRepository
) {
    private val vaultDir: File
        get() = File(context.filesDir, "private_vault").apply {
            if (!exists()) mkdirs()
            val noMedia = File(this, ".nomedia")
            if (!noMedia.exists()) runCatching { noMedia.createNewFile() }
        }

    val vaultItems: Flow<List<MediaItemModel>> = dao.observeVaultMedia().map { rows ->
        rows.map { row ->
            val file = File(row.vaultFilePath)
            MediaItemModel(
                id = "vault_${row.id}",
                uri = Uri.fromFile(file).toString(),
                title = row.originalName.substringBeforeLast('.'),
                displayName = row.originalName,
                mediaType = runCatching { MediaType.valueOf(row.mediaType) }.getOrDefault(MediaType.VIDEO),
                folderName = "Private Vault",
                durationMs = row.durationMs,
                sizeBytes = row.sizeBytes,
                dateAddedSec = row.addedAt / 1000L,
                mimeType = row.mimeType,
                isPrivate = true
            )
        }
    }

    suspend fun setPasscode(pin: String) = withContext(Dispatchers.Default) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hashPin(pin, salt)
        prefs.saveVaultPinHash(
            Base64.encodeToString(hash, Base64.NO_WRAP),
            Base64.encodeToString(salt, Base64.NO_WRAP)
        )
    }

    suspend fun verifyPasscode(pin: String): Boolean = withContext(Dispatchers.Default) {
        val creds = prefs.getVaultPinCredentials() ?: return@withContext false
        val expectedHash = Base64.decode(creds.first, Base64.NO_WRAP)
        val salt = Base64.decode(creds.second, Base64.NO_WRAP)
        val actualHash = hashPin(pin, salt)
        MessageDigest.isEqual(expectedHash, actualHash)
    }

    suspend fun importFromUri(uri: Uri): Result<VaultMediaEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val meta = scanner.inspectSingleUri(uri)
            val ext = meta.displayName.substringAfterLast('.', "dat")
            val destFile = File(vaultDir, "${UUID.randomUUID()}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: error("Unable to read selected file")

            val entity = VaultMediaEntity(
                originalName = meta.displayName,
                vaultFilePath = destFile.absolutePath,
                mediaType = meta.mediaType.name,
                mimeType = meta.mimeType,
                sizeBytes = destFile.length(),
                durationMs = meta.durationMs
            )
            val rowId = dao.insertVaultMedia(entity)
            entity.copy(id = rowId)
        }
    }

    suspend fun deleteVaultItem(item: MediaItemModel) = withContext(Dispatchers.IO) {
        val rowId = item.id.removePrefix("vault_").toLongOrNull() ?: return@withContext
        val file = Uri.parse(item.uri).path?.let { File(it) }
        runCatching { file?.delete() }
        dao.deleteVaultMedia(
            VaultMediaEntity(
                id = rowId,
                originalName = item.displayName,
                vaultFilePath = file?.absolutePath.orEmpty(),
                mediaType = item.mediaType.name,
                mimeType = item.mimeType,
                sizeBytes = item.sizeBytes,
                durationMs = item.durationMs
            )
        )
    }

    suspend fun renameVaultItem(item: MediaItemModel, newName: String) = withContext(Dispatchers.IO) {
        val rowId = item.id.removePrefix("vault_").toLongOrNull() ?: return@withContext
        val ext = item.displayName.substringAfterLast('.', "")
        val finalName = if (ext.isNotEmpty() && !newName.endsWith(".$ext", ignoreCase = true)) {
            "$newName.$ext"
        } else newName
        dao.renameVaultMedia(rowId, finalName)
    }

    private fun hashPin(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 12_000, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }
}
