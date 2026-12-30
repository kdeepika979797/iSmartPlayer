package com.ismartplayer.domain.repository

import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.datastore.SmartPlayerPreferences
import com.ismartplayer.domain.model.AlbumGroup
import com.ismartplayer.domain.model.ArtistGroup
import com.ismartplayer.domain.model.AudioItem
import com.ismartplayer.domain.model.Bookmark
import com.ismartplayer.domain.model.BrowsedFileItem
import com.ismartplayer.domain.model.FavoriteItem
import com.ismartplayer.domain.model.GenreGroup
import com.ismartplayer.domain.model.MediaFolder
import com.ismartplayer.domain.model.MediaScanSummary
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.NetworkServer
import com.ismartplayer.domain.model.NetworkStream
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.model.PlaybackHistoryItem
import com.ismartplayer.domain.model.PlaybackProgress
import com.ismartplayer.domain.model.Playlist
import com.ismartplayer.domain.model.PlaylistItem
import com.ismartplayer.domain.model.PrivateMediaItem
import com.ismartplayer.domain.model.StorageVolumeInfo
import com.ismartplayer.domain.model.SubtitleDownloadItem
import com.ismartplayer.domain.model.SubtitleSearchResult
import com.ismartplayer.domain.model.VideoItem
import kotlinx.coroutines.flow.Flow

interface MediaRepository {
    fun observeVideos(): Flow<List<VideoItem>>
    fun observeRecentlyAddedVideos(limit: Int = 20): Flow<List<VideoItem>>
    fun observeMostPlayedVideos(limit: Int = 20): Flow<List<VideoItem>>
    fun observeVideosByFolder(folderId: String): Flow<List<VideoItem>>
    fun observeFolders(): Flow<List<MediaFolder>>
    fun observeAllFolders(): Flow<List<MediaFolder>>
    fun observeExcludedFolderPaths(): Flow<List<String>>
    suspend fun getVideoByUri(uri: String): VideoItem?
    suspend fun scanDeviceMedia(includeHidden: Boolean = false): AppResult<MediaScanSummary>
    suspend fun excludeFolder(path: String, displayName: String)
    suspend fun includeFolder(path: String)
    suspend fun listStorageVolumes(): List<StorageVolumeInfo>
    suspend fun browseSafTree(treeUri: String): AppResult<List<BrowsedFileItem>>
    suspend fun renameMedia(uri: String, newName: String): AppResult<String>
    suspend fun deleteMediaUris(uris: List<String>): AppResult<Int>
    suspend fun removeDeletedMediaRecords(uris: List<String>)
    suspend fun incrementPlayCount(uri: String, mediaType: MediaType)
}

interface MusicRepository {
    fun observeAllSongs(): Flow<List<AudioItem>>
    fun observeSongsByAlbum(album: String): Flow<List<AudioItem>>
    fun observeSongsByArtist(artist: String): Flow<List<AudioItem>>
    fun observeSongsByGenre(genre: String): Flow<List<AudioItem>>
    fun observeSongsByFolder(folderId: String): Flow<List<AudioItem>>
    fun observeAlbums(): Flow<List<AlbumGroup>>
    fun observeArtists(): Flow<List<ArtistGroup>>
    fun observeGenres(): Flow<List<GenreGroup>>
}

interface PlaylistRepository {
    fun observePlaylists(): Flow<List<Playlist>>
    fun observePlaylistItems(playlistId: Long): Flow<List<PlaylistItem>>
    suspend fun createPlaylist(name: String, description: String = "", mediaType: String = "MIXED"): Long
    suspend fun renamePlaylist(playlistId: Long, newName: String)
    suspend fun deletePlaylist(playlistId: Long)
    suspend fun addItemsToPlaylist(playlistId: Long, items: List<PlayableItem>)
    suspend fun removeItemFromPlaylist(playlistId: Long, itemId: Long)
    suspend fun reorderPlaylist(playlistId: Long, orderedItemIds: List<Long>)
    suspend fun exportPlaylistM3u(playlistId: Long): AppResult<String>
    suspend fun importM3uToPlaylist(playlistName: String, m3uContent: String): AppResult<Long>
}

interface LibraryStateRepository {
    fun observeHistory(limit: Int = 200): Flow<List<PlaybackHistoryItem>>
    fun observeContinueWatching(limit: Int = 20): Flow<List<PlaybackProgress>>
    fun observeFavorites(): Flow<List<FavoriteItem>>
    fun observeFavoritesByType(type: MediaType): Flow<List<FavoriteItem>>
    fun observeIsFavorite(uri: String): Flow<Boolean>
    fun observeBookmarks(uri: String): Flow<List<Bookmark>>
    suspend fun recordHistory(item: PlayableItem, positionMs: Long)
    suspend fun deleteHistoryItem(uri: String)
    suspend fun clearHistory()
    suspend fun toggleFavorite(item: PlayableItem): Boolean
    suspend fun saveProgress(progress: PlaybackProgress)
    suspend fun getProgress(uri: String): PlaybackProgress?
    suspend fun clearProgress(uri: String)
    suspend fun addBookmark(mediaId: String, mediaUri: String, positionMs: Long, label: String): Long
    suspend fun deleteBookmark(id: Long)
}

interface NetworkRepository {
    fun observeStreams(): Flow<List<NetworkStream>>
    fun observeRecentStreams(): Flow<List<NetworkStream>>
    fun observeFavoriteStreams(): Flow<List<NetworkStream>>
    fun observeServers(): Flow<List<NetworkServer>>
    suspend fun saveStream(
        title: String,
        url: String,
        protocol: String,
        groupTitle: String = "",
        logoUrl: String? = null,
        username: String? = null,
        password: String? = null
    ): AppResult<Long>
    suspend fun toggleStreamFavorite(id: Long, favorite: Boolean)
    suspend fun markStreamPlayed(url: String)
    suspend fun deleteStream(id: Long)
    suspend fun fetchM3uPlaylist(url: String, username: String? = null, password: String? = null): AppResult<Int>
    suspend fun saveServer(server: NetworkServer, password: String?): AppResult<Long>
    suspend fun deleteServer(id: Long)
    suspend fun browseServer(server: NetworkServer, subPath: String = ""): AppResult<List<BrowsedFileItem>>
    fun resolveCredential(credentialKey: String?): Pair<String, String>?
}

interface PrivateFolderRepository {
    fun observePrivateMedia(): Flow<List<PrivateMediaItem>>
    suspend fun getPrivateMedia(id: String): PrivateMediaItem?
    suspend fun importIntoVault(sourceUri: String, displayName: String?, mediaType: MediaType): AppResult<PrivateMediaItem>
    suspend fun restoreFromVault(id: String): AppResult<String>
    suspend fun deleteFromVault(id: String): AppResult<Unit>
    fun isKeyHealthy(): Boolean
    fun resetVaultAfterKeyInvalidation()
    fun isPinConfigured(): Boolean
    fun setPin(pin: String): Boolean
    fun verifyPin(pin: String): Int // 0 = ok, >0 = attempts remaining, <0 = locked/not configured (abs ms or -1)
    fun getLockoutRemainingMs(): Long
    fun changePin(currentPin: String, newPin: String): Boolean
}

interface SubtitleDownloadRepository {
    fun observeDownloadedSubtitles(): Flow<List<SubtitleDownloadItem>>
    fun observeSubtitlesForVideo(videoUri: String): Flow<List<SubtitleDownloadItem>>
    suspend fun searchSubtitles(
        query: String,
        language: String,
        videoUri: String?,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null
    ): AppResult<List<SubtitleSearchResult>>
    suspend fun downloadSubtitle(
        result: SubtitleSearchResult,
        videoUri: String,
        videoTitle: String
    ): AppResult<SubtitleDownloadItem>
    suspend fun deleteSubtitleDownload(id: Long)
    fun hasApiKey(): Boolean
    fun saveApiKey(apiKey: String)
    fun getMaskedApiKey(): String
}

interface SettingsRepository {
    val preferences: Flow<SmartPlayerPreferences>
    suspend fun update(transform: (SmartPlayerPreferences) -> SmartPlayerPreferences)
    suspend fun resetAll()
}

interface MediaDownloadRepository {
    fun observeDownloads(): Flow<List<com.ismartplayer.domain.model.MediaDownloadItem>>
    suspend fun inspectStreamQualities(url: String, mimeType: String? = null): List<com.ismartplayer.domain.model.StreamQualityOption>
    suspend fun enqueueDownload(
        item: PlayableItem,
        selectedVariantUrl: String? = null
    ): AppResult<com.ismartplayer.domain.model.MediaDownloadItem>
    suspend fun pauseDownload(id: String)
    suspend fun resumeDownload(id: String): AppResult<Unit>
    suspend fun retryDownload(id: String): AppResult<Unit>
    suspend fun cancelDownload(id: String)
    suspend fun removeDownload(id: String, deleteFile: Boolean)
}
