package com.example.data.network

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.example.data.local.SmbServerEntity
import com.example.data.model.SmbFileEntry
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.connection.Connection
import com.hierynomus.smbj.session.Session
import com.hierynomus.smbj.share.DiskShare
import com.hierynomus.smbj.share.File as SmbFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.EnumSet
import java.util.concurrent.TimeUnit

object SmbClientManager {

    private val mediaExtensions = setOf(
        "mp4", "mkv", "avi", "mov", "webm", "flv", "ts", "m4v", "3gp", "mpg", "mpeg",
        "mp3", "aac", "flac", "wav", "ogg", "m4a", "opus", "wma"
    )

    private fun createClient(): SMBClient {
        val config = SmbConfig.builder()
            .withTimeout(10, TimeUnit.SECONDS)
            .withSoTimeout(15, TimeUnit.SECONDS)
            .build()
        return SMBClient(config)
    }

    private fun authFor(server: SmbServerEntity): AuthenticationContext {
        return if (server.username.isBlank()) {
            AuthenticationContext.guest()
        } else {
            AuthenticationContext(
                server.username,
                server.password.toCharArray(),
                server.domain.ifBlank { null }
            )
        }
    }

    suspend fun listDirectory(
        server: SmbServerEntity,
        relativePath: String = ""
    ): Result<List<SmbFileEntry>> = withContext(Dispatchers.IO) {
        runCatching {
            val client = createClient()
            try {
                client.connect(server.host.trim(), server.port).use { connection ->
                    connection.authenticate(authFor(server)).use { session ->
                        (session.connectShare(server.shareName.trim()) as DiskShare).use { share ->
                            val normalizedDir = relativePath.trim('/', '\\')
                            share.list(normalizedDir)
                                .filter { it.fileName != "." && it.fileName != ".." }
                                .mapNotNull { info ->
                                    val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                                    val name = info.fileName
                                    if (!isDir) {
                                        val ext = name.substringAfterLast('.', "").lowercase()
                                        if (ext !in mediaExtensions) return@mapNotNull null
                                    }
                                    val fullPath = if (normalizedDir.isEmpty()) name else "$normalizedDir\\$name"
                                    SmbFileEntry(
                                        name = name,
                                        path = fullPath,
                                        isDirectory = isDir,
                                        sizeBytes = info.endOfFile
                                    )
                                }
                                .sortedWith(compareByDescending<SmbFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
                        }
                    }
                }
            } finally {
                runCatching { client.close() }
            }
        }
    }

    fun buildSmbUri(serverId: Long, relativePath: String): String {
        val encodedPath = Uri.encode(relativePath)
        return "smb://server/$serverId?path=$encodedPath"
    }
}

@OptIn(UnstableApi::class)
class SmbDataSource(
    private val serverResolver: (Long) -> SmbServerEntity?
) : BaseDataSource(/* isNetwork = */ true) {

    private var currentUri: Uri? = null
    private var client: SMBClient? = null
    private var connection: Connection? = null
    private var session: Session? = null
    private var share: DiskShare? = null
    private var smbFile: SmbFile? = null
    private var fileOffset: Long = 0L
    private var bytesRemaining: Long = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        currentUri = dataSpec.uri
        val serverId = dataSpec.uri.lastPathSegment?.toLongOrNull()
            ?: throw IOException("Invalid SMB server identifier in URI: ${dataSpec.uri}")
        val filePath = dataSpec.uri.getQueryParameter("path")
            ?: throw IOException("Missing SMB file path in URI")
        val server = serverResolver(serverId)
            ?: throw IOException("Saved SMB server #$serverId not found")

        try {
            val config = SmbConfig.builder()
                .withTimeout(15, TimeUnit.SECONDS)
                .withSoTimeout(20, TimeUnit.SECONDS)
                .build()
            val c = SMBClient(config).also { client = it }
            val conn = c.connect(server.host.trim(), server.port).also { connection = it }
            val auth = if (server.username.isBlank()) {
                AuthenticationContext.guest()
            } else {
                AuthenticationContext(server.username, server.password.toCharArray(), server.domain.ifBlank { null })
            }
            val sess = conn.authenticate(auth).also { session = it }
            val diskShare = (sess.connectShare(server.shareName.trim()) as DiskShare).also { share = it }
            val file = diskShare.openFile(
                filePath,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            ).also { smbFile = it }

            val totalSize = file.fileInformation.standardInformation.endOfFile
            fileOffset = dataSpec.position.coerceAtLeast(0L)
            bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                dataSpec.length
            } else {
                (totalSize - fileOffset).coerceAtLeast(0L)
            }
            opened = true
            transferStarted(dataSpec)
            return bytesRemaining
        } catch (e: Exception) {
            close()
            throw IOException("SMB playback failed: ${e.message}", e)
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val file = smbFile ?: return C.RESULT_END_OF_INPUT
        val toRead = minOf(length.toLong(), bytesRemaining).toInt()
        val readCount = file.read(buffer, fileOffset, offset, toRead)
        if (readCount <= 0) return C.RESULT_END_OF_INPUT
        fileOffset += readCount
        bytesRemaining -= readCount
        bytesTransferred(readCount)
        return readCount
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        currentUri = null
        runCatching { smbFile?.close() }
        runCatching { share?.close() }
        runCatching { session?.close() }
        runCatching { connection?.close() }
        runCatching { client?.close() }
        smbFile = null
        share = null
        session = null
        connection = null
        client = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    class Factory(
        private val serverResolver: (Long) -> SmbServerEntity?
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = SmbDataSource(serverResolver)
    }
}
