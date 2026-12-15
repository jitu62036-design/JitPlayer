package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AuraDao {
    // Playback History & Resume Position
    @Query("SELECT * FROM playback_history ORDER BY lastPlayedAt DESC LIMIT 50")
    fun observeRecentHistory(): Flow<List<PlaybackHistoryEntity>>

    @Query("SELECT * FROM playback_history WHERE uri = :uri LIMIT 1")
    suspend fun getHistoryByUri(uri: String): PlaybackHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entity: PlaybackHistoryEntity)

    @Query("DELETE FROM playback_history WHERE uri = :uri")
    suspend fun deleteHistory(uri: String)

    // Favorites
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<FavoriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE uri = :uri")
    suspend fun removeFavorite(uri: String)

    // Playlists
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :newName WHERE id = :id")
    suspend fun renamePlaylist(id: Long, newName: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY addedAt ASC")
    fun observePlaylistItems(playlistId: Long): Flow<List<PlaylistItemEntity>>

    @Query("SELECT * FROM playlist_items ORDER BY addedAt ASC")
    fun observeAllPlaylistItems(): Flow<List<PlaylistItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistItem(item: PlaylistItemEntity)

    @Query("DELETE FROM playlist_items WHERE id = :itemId")
    suspend fun deletePlaylistItem(itemId: Long)

    // Private Vault
    @Query("SELECT * FROM vault_media ORDER BY addedAt DESC")
    fun observeVaultMedia(): Flow<List<VaultMediaEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVaultMedia(item: VaultMediaEntity): Long

    @Query("UPDATE vault_media SET originalName = :newName WHERE id = :id")
    suspend fun renameVaultMedia(id: Long, newName: String)

    @Delete
    suspend fun deleteVaultMedia(item: VaultMediaEntity)

    // Network Stream Bookmarks
    @Query("SELECT * FROM network_bookmarks ORDER BY lastPlayedAt DESC LIMIT 30")
    fun observeNetworkBookmarks(): Flow<List<NetworkBookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNetworkBookmark(item: NetworkBookmarkEntity): Long

    @Query("DELETE FROM network_bookmarks WHERE id = :id")
    suspend fun deleteNetworkBookmark(id: Long)

    // SMB Servers
    @Query("SELECT * FROM smb_servers ORDER BY name ASC")
    fun observeSmbServers(): Flow<List<SmbServerEntity>>

    @Query("SELECT * FROM smb_servers WHERE id = :id LIMIT 1")
    suspend fun getSmbServerById(id: Long): SmbServerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSmbServer(server: SmbServerEntity): Long

    @Query("DELETE FROM smb_servers WHERE id = :id")
    suspend fun deleteSmbServer(id: Long)
}
