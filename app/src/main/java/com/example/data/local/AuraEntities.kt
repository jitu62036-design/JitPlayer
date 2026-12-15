package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "playback_history")
data class PlaybackHistoryEntity(
    @PrimaryKey val uri: String,
    val title: String,
    val mediaType: String,
    val lastPositionMs: Long,
    val durationMs: Long,
    val lastPlayedAt: Long,
    val artist: String = "",
    val album: String = "",
    val albumArtUri: String? = null,
    val isNetwork: Boolean = false
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val uri: String,
    val mediaType: String,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_items",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("playlistId")]
)
data class PlaylistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val playlistId: Long,
    val uri: String,
    val title: String,
    val artist: String = "",
    val durationMs: Long = 0L,
    val mediaType: String = "AUDIO",
    val albumArtUri: String? = null,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "vault_media")
data class VaultMediaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val originalName: String,
    val vaultFilePath: String,
    val mediaType: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "network_bookmarks")
data class NetworkBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val protocol: String,
    val lastPlayedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "smb_servers")
data class SmbServerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val host: String,
    val port: Int = 445,
    val shareName: String,
    val username: String = "",
    val password: String = "",
    val domain: String = ""
)
