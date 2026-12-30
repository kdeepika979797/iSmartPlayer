package com.ismartplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.ismartplayer.core.database.entity.AudioEntity
import com.ismartplayer.core.database.entity.BookmarkEntity
import com.ismartplayer.core.database.entity.ExcludedFolderEntity
import com.ismartplayer.core.database.entity.FavoriteEntity
import com.ismartplayer.core.database.entity.FolderEntity
import com.ismartplayer.core.database.entity.NetworkServerEntity
import com.ismartplayer.core.database.entity.PlaybackHistoryEntity
import com.ismartplayer.core.database.entity.PlaybackProgressEntity
import com.ismartplayer.core.database.entity.PlaylistEntity
import com.ismartplayer.core.database.entity.PlaylistItemEntity
import com.ismartplayer.core.database.entity.PrivateMediaEntity
import com.ismartplayer.core.database.entity.StreamEntity
import com.ismartplayer.core.database.entity.SubtitleDownloadEntity
import com.ismartplayer.core.database.entity.VideoEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoDao {
    @Query("SELECT * FROM videos WHERE isHidden = 0 ORDER BY dateAdded DESC")
    fun observeAllVideos(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE isHidden = 0 ORDER BY dateAdded DESC LIMIT :limit")
    fun observeRecentlyAdded(limit: Int = 20): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE isHidden = 0 AND playCount > 0 ORDER BY playCount DESC LIMIT :limit")
    fun observeMostPlayed(limit: Int = 20): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE folderId = :folderId ORDER BY title ASC")
    fun observeVideosByFolder(folderId: String): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): VideoEntity?

    @Query("SELECT * FROM videos WHERE contentUri = :uri LIMIT 1")
    suspend fun getByUri(uri: String): VideoEntity?

    @Query("SELECT * FROM videos")
    suspend fun getAllSnapshot(): List<VideoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(videos: List<VideoEntity>)

    @Query("UPDATE videos SET playCount = playCount + 1 WHERE contentUri = :uri")
    suspend fun incrementPlayCount(uri: String)

    @Query("DELETE FROM videos WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM videos WHERE contentUri = :uri")
    suspend fun deleteByUri(uri: String)
}

@Dao
interface AudioDao {
    @Query("SELECT * FROM audios ORDER BY title ASC")
    fun observeAllAudios(): Flow<List<AudioEntity>>

    @Query("SELECT * FROM audios WHERE folderId = :folderId ORDER BY trackNumber ASC, title ASC")
    fun observeByFolder(folderId: String): Flow<List<AudioEntity>>

    @Query("SELECT * FROM audios WHERE album = :album ORDER BY trackNumber ASC, title ASC")
    fun observeByAlbum(album: String): Flow<List<AudioEntity>>

    @Query("SELECT * FROM audios WHERE artist = :artist ORDER BY album ASC, trackNumber ASC")
    fun observeByArtist(artist: String): Flow<List<AudioEntity>>

    @Query("SELECT * FROM audios WHERE genre = :genre ORDER BY title ASC")
    fun observeByGenre(genre: String): Flow<List<AudioEntity>>

    @Query("SELECT * FROM audios")
    suspend fun getAllSnapshot(): List<AudioEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(audios: List<AudioEntity>)

    @Query("UPDATE audios SET playCount = playCount + 1 WHERE contentUri = :uri")
    suspend fun incrementPlayCount(uri: String)

    @Query("DELETE FROM audios WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM audios WHERE contentUri = :uri")
    suspend fun deleteByUri(uri: String)
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folders WHERE isExcluded = 0 ORDER BY name ASC")
    fun observeVisibleFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders ORDER BY name ASC")
    fun observeAllFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM excluded_folders ORDER BY displayName ASC")
    fun observeExcludedFolders(): Flow<List<ExcludedFolderEntity>>

    @Query("SELECT path FROM excluded_folders")
    suspend fun getExcludedPaths(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFolders(folders: List<FolderEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addExcludedFolder(folder: ExcludedFolderEntity)

    @Query("DELETE FROM excluded_folders WHERE path = :path COLLATE NOCASE")
    suspend fun removeExcludedFolder(path: String)

    @Query("UPDATE folders SET isExcluded = :excluded WHERE path = :path COLLATE NOCASE")
    suspend fun setFolderExcluded(path: String, excluded: Boolean)

    @Query("DELETE FROM folders WHERE isSafTree = 0 AND id NOT IN (:validIds)")
    suspend fun pruneMissingFolders(validIds: List<String>)

    @Query("DELETE FROM folders WHERE isSafTree = 0")
    suspend fun clearScannedFolders()
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY updatedAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists WHERE id = :id LIMIT 1")
    suspend fun getPlaylist(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY sortOrder ASC")
    fun observePlaylistItems(playlistId: Long): Flow<List<PlaylistItemEntity>>

    @Query("SELECT COUNT(*) FROM playlist_items WHERE playlistId = :playlistId")
    fun observeItemCount(playlistId: Long): Flow<Int>

    @Query("SELECT * FROM playlist_items WHERE playlistId = :playlistId ORDER BY sortOrder ASC")
    suspend fun getPlaylistItemsSnapshot(playlistId: Long): List<PlaylistItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItems(items: List<PlaylistItemEntity>)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId AND id = :itemId")
    suspend fun deleteItem(playlistId: Long, itemId: Long)

    @Query("UPDATE playlist_items SET sortOrder = :sortOrder WHERE id = :itemId")
    suspend fun updateItemOrder(itemId: Long, sortOrder: Int)

    @Query("UPDATE playlists SET updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun touchPlaylist(playlistId: Long, updatedAt: Long = System.currentTimeMillis())

    @Transaction
    suspend fun reorderItems(playlistId: Long, orderedItemIds: List<Long>) {
        orderedItemIds.forEachIndexed { index, itemId ->
            updateItemOrder(itemId, index)
        }
        touchPlaylist(playlistId)
    }
}

@Dao
interface HistoryAndFavoritesDao {
    @Query("SELECT * FROM playback_history ORDER BY playedAt DESC LIMIT :limit")
    fun observeHistory(limit: Int = 200): Flow<List<PlaybackHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(item: PlaybackHistoryEntity)

    @Query("SELECT * FROM playback_history WHERE mediaUri = :uri LIMIT 1")
    suspend fun getHistoryByUri(uri: String): PlaybackHistoryEntity?

    @Query("DELETE FROM playback_history WHERE mediaUri = :uri")
    suspend fun deleteHistoryItem(uri: String)

    @Query("DELETE FROM playback_history")
    suspend fun clearHistory()

    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites WHERE mediaType = :mediaType ORDER BY addedAt DESC")
    fun observeFavoritesByType(mediaType: String): Flow<List<FavoriteEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE mediaUri = :uri)")
    fun observeIsFavorite(uri: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE mediaUri = :uri)")
    suspend fun isFavorite(uri: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(item: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE mediaUri = :uri")
    suspend fun removeFavorite(uri: String)
}

@Dao
interface ProgressAndBookmarkDao {
    @Query("SELECT * FROM playback_progress ORDER BY updatedAt DESC")
    fun observeAllProgress(): Flow<List<PlaybackProgressEntity>>

    @Query("SELECT * FROM playback_progress WHERE isCompleted = 0 AND positionMs > 0 AND mediaType = 'VIDEO' ORDER BY updatedAt DESC LIMIT :limit")
    fun observeContinueWatching(limit: Int = 20): Flow<List<PlaybackProgressEntity>>

    @Query("SELECT * FROM playback_progress WHERE mediaUri = :uri LIMIT 1")
    suspend fun getProgress(uri: String): PlaybackProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(progress: PlaybackProgressEntity)

    @Query("DELETE FROM playback_progress WHERE mediaUri = :uri")
    suspend fun deleteProgress(uri: String)

    @Query("DELETE FROM playback_progress")
    suspend fun clearAllProgress()

    @Query("SELECT * FROM bookmarks WHERE mediaUri = :uri ORDER BY positionMs ASC")
    fun observeBookmarks(uri: String): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long)
}

@Dao
interface StreamDao {
    @Query("SELECT * FROM streams ORDER BY isFavorite DESC, lastPlayedAt DESC, createdAt DESC")
    fun observeStreams(): Flow<List<StreamEntity>>

    @Query("SELECT * FROM streams WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeRecentStreams(limit: Int = 30): Flow<List<StreamEntity>>

    @Query("SELECT * FROM streams WHERE isFavorite = 1 ORDER BY title ASC")
    fun observeFavoriteStreams(): Flow<List<StreamEntity>>

    @Query("SELECT * FROM streams WHERE url = :url LIMIT 1")
    suspend fun getByUrl(url: String): StreamEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStream(stream: StreamEntity): Long

    @Query("UPDATE streams SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE streams SET lastPlayedAt = :timestamp WHERE url = :url")
    suspend fun markPlayed(url: String, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM streams WHERE id = :id")
    suspend fun deleteStream(id: Long)

    @Query("SELECT * FROM network_servers ORDER BY name ASC")
    fun observeServers(): Flow<List<NetworkServerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertServer(server: NetworkServerEntity): Long

    @Query("DELETE FROM network_servers WHERE id = :id")
    suspend fun deleteServer(id: Long)
}

@Dao
interface PrivateAndSubtitleDao {
    @Query("SELECT * FROM private_media ORDER BY addedAt DESC")
    fun observePrivateMedia(): Flow<List<PrivateMediaEntity>>

    @Query("SELECT * FROM private_media WHERE id = :id LIMIT 1")
    suspend fun getPrivateMedia(id: String): PrivateMediaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPrivateMedia(item: PrivateMediaEntity)

    @Query("DELETE FROM private_media WHERE id = :id")
    suspend fun deletePrivateMedia(id: String)

    @Query("SELECT * FROM subtitle_downloads ORDER BY downloadedAt DESC")
    fun observeSubtitleDownloads(): Flow<List<SubtitleDownloadEntity>>

    @Query("SELECT * FROM subtitle_downloads WHERE videoUri = :videoUri ORDER BY downloadedAt DESC")
    fun observeSubtitlesForVideo(videoUri: String): Flow<List<SubtitleDownloadEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubtitleDownload(item: SubtitleDownloadEntity): Long

    @Query("SELECT * FROM subtitle_downloads WHERE id = :id LIMIT 1")
    suspend fun getSubtitleDownloadById(id: Long): SubtitleDownloadEntity?

    @Query("DELETE FROM subtitle_downloads WHERE id = :id")
    suspend fun deleteSubtitleDownload(id: Long)
}

@Dao
interface MediaDownloadDao {
    @Query("SELECT * FROM media_downloads ORDER BY createdAt DESC")
    fun observeDownloads(): Flow<List<com.ismartplayer.core.database.entity.MediaDownloadEntity>>

    @Query("SELECT * FROM media_downloads WHERE sourceUrl = :sourceUrl ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLatestBySourceUrl(sourceUrl: String): com.ismartplayer.core.database.entity.MediaDownloadEntity?

    @Query("SELECT * FROM media_downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): com.ismartplayer.core.database.entity.MediaDownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: com.ismartplayer.core.database.entity.MediaDownloadEntity)

    @Query(
        """
        UPDATE media_downloads
        SET status = :status,
            downloadedBytes = :downloadedBytes,
            totalBytes = :totalBytes,
            completedSegments = :completedSegments,
            totalSegments = :totalSegments,
            localUri = COALESCE(:localUri, localUri),
            localFilePath = COALESCE(:localFilePath, localFilePath),
            fileName = COALESCE(:fileName, fileName),
            mimeType = COALESCE(:mimeType, mimeType),
            errorMessage = :errorMessage,
            updatedAt = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateProgress(
        id: String,
        status: String,
        downloadedBytes: Long,
        totalBytes: Long,
        completedSegments: Int = 0,
        totalSegments: Int = 0,
        localUri: String? = null,
        localFilePath: String? = null,
        fileName: String? = null,
        mimeType: String? = null,
        errorMessage: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE media_downloads
        SET status = 'FAILED',
            errorMessage = 'Download interrupted. Tap Retry to download again.',
            updatedAt = :updatedAt
        WHERE status IN ('QUEUED', 'DOWNLOADING')
        """
    )
    suspend fun markInterruptedDownloadsFailed(updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM media_downloads WHERE id = :id")
    suspend fun deleteById(id: String)
}
