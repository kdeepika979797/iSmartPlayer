package com.ismartplayer.data.repository

import com.ismartplayer.core.common.dispatchers.IoDispatcher
import com.ismartplayer.core.common.media.M3uEntry
import com.ismartplayer.core.common.media.M3uParser
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.common.result.runAppCatching
import com.ismartplayer.core.database.dao.AudioDao
import com.ismartplayer.core.database.dao.FolderDao
import com.ismartplayer.core.database.dao.HistoryAndFavoritesDao
import com.ismartplayer.core.database.dao.PlaylistDao
import com.ismartplayer.core.database.dao.ProgressAndBookmarkDao
import com.ismartplayer.core.database.dao.VideoDao
import com.ismartplayer.core.database.entity.BookmarkEntity
import com.ismartplayer.core.database.entity.ExcludedFolderEntity
import com.ismartplayer.core.database.entity.FavoriteEntity
import com.ismartplayer.core.database.entity.PlaybackHistoryEntity
import com.ismartplayer.core.database.entity.PlaylistEntity
import com.ismartplayer.core.database.entity.PlaylistItemEntity
import com.ismartplayer.core.datastore.PreferencesDataSource
import com.ismartplayer.core.datastore.SmartPlayerPreferences
import com.ismartplayer.data.datasource.MediaStoreScanner
import com.ismartplayer.data.mapper.toDomain
import com.ismartplayer.data.mapper.toEntity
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
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.model.PlaybackHistoryItem
import com.ismartplayer.domain.model.PlaybackProgress
import com.ismartplayer.domain.model.Playlist
import com.ismartplayer.domain.model.PlaylistItem
import com.ismartplayer.domain.model.StorageVolumeInfo
import com.ismartplayer.domain.model.VideoItem
import com.ismartplayer.domain.repository.LibraryStateRepository
import com.ismartplayer.domain.repository.MediaRepository
import com.ismartplayer.domain.repository.MusicRepository
import com.ismartplayer.domain.repository.PlaylistRepository
import com.ismartplayer.domain.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaRepositoryImpl @Inject constructor(
    private val videoDao: VideoDao,
    private val audioDao: AudioDao,
    private val folderDao: FolderDao,
    private val progressDao: ProgressAndBookmarkDao,
    private val favoritesDao: HistoryAndFavoritesDao,
    private val scanner: MediaStoreScanner,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : MediaRepository {

    override fun observeVideos(): Flow<List<VideoItem>> = combine(
        videoDao.observeAllVideos(),
        progressDao.observeAllProgress(),
        favoritesDao.observeFavorites()
    ) { videos, progressList, favorites ->
        val progressMap = progressList.associateBy { it.mediaUri }
        val favSet = favorites.map { it.mediaUri }.toHashSet()
        videos.map { it.toDomain(progressMap[it.contentUri], it.contentUri in favSet) }
    }

    override fun observeRecentlyAddedVideos(limit: Int): Flow<List<VideoItem>> = combine(
        videoDao.observeRecentlyAdded(limit),
        progressDao.observeAllProgress(),
        favoritesDao.observeFavorites()
    ) { videos, progressList, favorites ->
        val progressMap = progressList.associateBy { it.mediaUri }
        val favSet = favorites.map { it.mediaUri }.toHashSet()
        videos.map { it.toDomain(progressMap[it.contentUri], it.contentUri in favSet) }
    }

    override fun observeMostPlayedVideos(limit: Int): Flow<List<VideoItem>> = combine(
        videoDao.observeMostPlayed(limit),
        progressDao.observeAllProgress(),
        favoritesDao.observeFavorites()
    ) { videos, progressList, favorites ->
        val progressMap = progressList.associateBy { it.mediaUri }
        val favSet = favorites.map { it.mediaUri }.toHashSet()
        videos.map { it.toDomain(progressMap[it.contentUri], it.contentUri in favSet) }
    }

    override fun observeVideosByFolder(folderId: String): Flow<List<VideoItem>> = combine(
        videoDao.observeVideosByFolder(folderId),
        progressDao.observeAllProgress(),
        favoritesDao.observeFavorites()
    ) { videos, progressList, favorites ->
        val progressMap = progressList.associateBy { it.mediaUri }
        val favSet = favorites.map { it.mediaUri }.toHashSet()
        videos.map { it.toDomain(progressMap[it.contentUri], it.contentUri in favSet) }
    }

    override fun observeFolders(): Flow<List<MediaFolder>> =
        folderDao.observeVisibleFolders().map { list -> list.map { it.toDomain() } }

    override fun observeAllFolders(): Flow<List<MediaFolder>> =
        folderDao.observeAllFolders().map { list -> list.map { it.toDomain() } }

    override fun observeExcludedFolderPaths(): Flow<List<String>> =
        folderDao.observeExcludedFolders().map { list -> list.map { it.path } }

    override suspend fun getVideoByUri(uri: String): VideoItem? = withContext(ioDispatcher) {
        val entity = videoDao.getByUri(uri) ?: return@withContext null
        val progress = progressDao.getProgress(uri)
        val isFav = favoritesDao.isFavorite(uri)
        entity.toDomain(progress, isFav)
    }

    override suspend fun scanDeviceMedia(includeHidden: Boolean): AppResult<MediaScanSummary> =
        withContext(ioDispatcher) {
            runAppCatching {
                val excludedPaths = folderDao.getExcludedPaths().toSet()
                val existingVideos = videoDao.getAllSnapshot()
                val existingAudios = audioDao.getAllSnapshot()
                val payload = scanner.scan(
                    excludedPaths = excludedPaths,
                    includeHidden = includeHidden,
                    existingVideoPlayCounts = existingVideos.associate { it.contentUri to it.playCount },
                    existingAudioPlayCounts = existingAudios.associate { it.contentUri to it.playCount }
                )

                val existingVideosById = existingVideos.associateBy { it.id }
                val newVideoIds = payload.videos.map { it.id }.toSet()
                val staleVideoIds = existingVideos.map { it.id }.filter { it !in newVideoIds }
                if (staleVideoIds.isNotEmpty()) videoDao.deleteByIds(staleVideoIds)
                val changedVideos = payload.videos.filter { it != existingVideosById[it.id] }
                if (changedVideos.isNotEmpty()) videoDao.upsertAll(changedVideos)

                val existingAudiosById = existingAudios.associateBy { it.id }
                val newAudioIds = payload.audios.map { it.id }.toSet()
                val staleAudioIds = existingAudios.map { it.id }.filter { it !in newAudioIds }
                if (staleAudioIds.isNotEmpty()) audioDao.deleteByIds(staleAudioIds)
                val changedAudios = payload.audios.filter { it != existingAudiosById[it.id] }
                if (changedAudios.isNotEmpty()) audioDao.upsertAll(changedAudios)

                if (payload.folders.isEmpty()) {
                    folderDao.clearScannedFolders()
                } else {
                    folderDao.upsertFolders(payload.folders)
                    folderDao.pruneMissingFolders(payload.folders.map { it.id })
                }

                MediaScanSummary(
                    videoCount = payload.videos.size,
                    audioCount = payload.audios.size,
                    folderCount = payload.folders.size
                )
            }
        }

    override suspend fun excludeFolder(path: String, displayName: String) = withContext(ioDispatcher) {
        val norm = com.ismartplayer.domain.model.FolderHierarchy.normalizePath(path).ifEmpty { path }
        folderDao.addExcludedFolder(ExcludedFolderEntity(path = norm, displayName = displayName))
        folderDao.setFolderExcluded(path, true)
        folderDao.setFolderExcluded(norm, true)
        folderDao.setFolderExcluded("$norm/", true)
    }

    override suspend fun includeFolder(path: String) = withContext(ioDispatcher) {
        val targetNorm = com.ismartplayer.domain.model.FolderHierarchy.normalizePath(path)
        folderDao.removeExcludedFolder(path)
        if (targetNorm.isNotEmpty()) {
            folderDao.removeExcludedFolder(targetNorm)
            folderDao.removeExcludedFolder("$targetNorm/")
            folderDao.getExcludedPaths()
                .filter {
                    com.ismartplayer.domain.model.FolderHierarchy.normalizePath(it)
                        .equals(targetNorm, ignoreCase = true)
                }
                .forEach { folderDao.removeExcludedFolder(it) }
            folderDao.setFolderExcluded(targetNorm, false)
            folderDao.setFolderExcluded("$targetNorm/", false)
        }
        folderDao.setFolderExcluded(path, false)
    }

    override suspend fun listStorageVolumes(): List<StorageVolumeInfo> = withContext(ioDispatcher) {
        scanner.listStorageVolumes()
    }

    override suspend fun browseSafTree(treeUri: String): AppResult<List<BrowsedFileItem>> =
        withContext(ioDispatcher) {
            runAppCatching { scanner.browseSafTree(treeUri) }
        }

    override suspend fun renameMedia(uri: String, newName: String): AppResult<String> =
        withContext(ioDispatcher) {
            runAppCatching { scanner.renameMedia(uri, newName) }
        }

    override suspend fun deleteMediaUris(uris: List<String>): AppResult<Int> =
        withContext(ioDispatcher) {
            runAppCatching {
                val count = scanner.deleteMediaUris(uris)
                removeDeletedMediaRecords(uris)
                count
            }
        }

    override suspend fun removeDeletedMediaRecords(uris: List<String>) = withContext(ioDispatcher) {
        uris.forEach { uri ->
            videoDao.deleteByUri(uri)
            audioDao.deleteByUri(uri)
        }
    }

    override suspend fun incrementPlayCount(uri: String, mediaType: MediaType) = withContext(ioDispatcher) {
        when (mediaType) {
            MediaType.VIDEO -> videoDao.incrementPlayCount(uri)
            MediaType.AUDIO -> audioDao.incrementPlayCount(uri)
            MediaType.STREAM -> Unit
        }
    }
}

@Singleton
class MusicRepositoryImpl @Inject constructor(
    private val audioDao: AudioDao,
    private val favoritesDao: HistoryAndFavoritesDao
) : MusicRepository {

    override fun observeAllSongs(): Flow<List<AudioItem>> = combine(
        audioDao.observeAllAudios(),
        favoritesDao.observeFavorites()
    ) { songs, favs ->
        val favSet = favs.map { it.mediaUri }.toHashSet()
        songs.map { it.toDomain(it.contentUri in favSet) }
    }

    override fun observeSongsByAlbum(album: String): Flow<List<AudioItem>> = combine(
        audioDao.observeByAlbum(album),
        favoritesDao.observeFavorites()
    ) { songs, favs ->
        val favSet = favs.map { it.mediaUri }.toHashSet()
        songs.map { it.toDomain(it.contentUri in favSet) }
    }

    override fun observeSongsByArtist(artist: String): Flow<List<AudioItem>> = combine(
        audioDao.observeByArtist(artist),
        favoritesDao.observeFavorites()
    ) { songs, favs ->
        val favSet = favs.map { it.mediaUri }.toHashSet()
        songs.map { it.toDomain(it.contentUri in favSet) }
    }

    override fun observeSongsByGenre(genre: String): Flow<List<AudioItem>> = combine(
        audioDao.observeByGenre(genre),
        favoritesDao.observeFavorites()
    ) { songs, favs ->
        val favSet = favs.map { it.mediaUri }.toHashSet()
        songs.map { it.toDomain(it.contentUri in favSet) }
    }

    override fun observeSongsByFolder(folderId: String): Flow<List<AudioItem>> = combine(
        audioDao.observeByFolder(folderId),
        favoritesDao.observeFavorites()
    ) { songs, favs ->
        val favSet = favs.map { it.mediaUri }.toHashSet()
        songs.map { it.toDomain(it.contentUri in favSet) }
    }

    override fun observeAlbums(): Flow<List<AlbumGroup>> = audioDao.observeAllAudios().map { list ->
        list.groupBy { it.album to it.albumId }.map { (key, tracks) ->
            AlbumGroup(
                name = key.first,
                artist = tracks.firstOrNull()?.artist ?: "Unknown Artist",
                albumId = key.second,
                trackCount = tracks.size,
                totalDurationMs = tracks.sumOf { it.durationMs },
                year = tracks.maxOfOrNull { it.year } ?: 0
            )
        }.sortedBy { it.name.lowercase() }
    }

    override fun observeArtists(): Flow<List<ArtistGroup>> = audioDao.observeAllAudios().map { list ->
        list.groupBy { it.artist }.map { (artist, tracks) ->
            ArtistGroup(
                name = artist,
                albumCount = tracks.map { it.album }.distinct().size,
                trackCount = tracks.size
            )
        }.sortedBy { it.name.lowercase() }
    }

    override fun observeGenres(): Flow<List<GenreGroup>> = audioDao.observeAllAudios().map { list ->
        list.groupBy { it.genre }.map { (genre, tracks) ->
            GenreGroup(name = genre, trackCount = tracks.size)
        }.sortedBy { it.name.lowercase() }
    }
}

@Singleton
class PlaylistRepositoryImpl @Inject constructor(
    private val playlistDao: PlaylistDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : PlaylistRepository {

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.observePlaylists().flatMapLatest { entities ->
            if (entities.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(entities.map { entity ->
                    playlistDao.observeItemCount(entity.id).map { count -> entity.toDomain(count) }
                }) { it.toList() }
            }
        }

    override fun observePlaylistItems(playlistId: Long): Flow<List<PlaylistItem>> =
        playlistDao.observePlaylistItems(playlistId).map { list -> list.map { it.toDomain() } }

    override suspend fun createPlaylist(name: String, description: String, mediaType: String): Long =
        withContext(ioDispatcher) {
            playlistDao.insertPlaylist(
                PlaylistEntity(name = name.trim(), description = description.trim(), mediaType = mediaType)
            )
        }

    override suspend fun renamePlaylist(playlistId: Long, newName: String) = withContext(ioDispatcher) {
        val current = playlistDao.getPlaylist(playlistId) ?: return@withContext
        playlistDao.updatePlaylist(current.copy(name = newName.trim(), updatedAt = System.currentTimeMillis()))
    }

    override suspend fun deletePlaylist(playlistId: Long) = withContext(ioDispatcher) {
        playlistDao.deletePlaylist(playlistId)
    }

    override suspend fun addItemsToPlaylist(playlistId: Long, items: List<PlayableItem>) =
        withContext(ioDispatcher) {
            val currentCount = playlistDao.getPlaylistItemsSnapshot(playlistId).size
            val entities = items.mapIndexed { idx, item ->
                PlaylistItemEntity(
                    playlistId = playlistId,
                    mediaId = item.id,
                    mediaUri = item.uri,
                    title = item.title,
                    subtitle = item.subtitle,
                    durationMs = item.durationMs,
                    mediaType = item.mediaType.name,
                    sortOrder = currentCount + idx
                )
            }
            playlistDao.insertItems(entities)
            playlistDao.touchPlaylist(playlistId)
        }

    override suspend fun removeItemFromPlaylist(playlistId: Long, itemId: Long) =
        withContext(ioDispatcher) {
            playlistDao.deleteItem(playlistId, itemId)
            playlistDao.touchPlaylist(playlistId)
        }

    override suspend fun reorderPlaylist(playlistId: Long, orderedItemIds: List<Long>) =
        withContext(ioDispatcher) {
            playlistDao.reorderItems(playlistId, orderedItemIds)
        }

    override suspend fun exportPlaylistM3u(playlistId: Long): AppResult<String> =
        withContext(ioDispatcher) {
            runAppCatching {
                val playlist = playlistDao.getPlaylist(playlistId) ?: error("Playlist not found")
                val items = playlistDao.getPlaylistItemsSnapshot(playlistId)
                M3uParser.export(
                    playlistName = playlist.name,
                    entries = items.map {
                        M3uEntry(
                            title = it.title,
                            url = it.mediaUri,
                            durationSeconds = if (it.durationMs > 0) it.durationMs / 1000L else -1L
                        )
                    }
                )
            }
        }

    override suspend fun importM3uToPlaylist(playlistName: String, m3uContent: String): AppResult<Long> =
        withContext(ioDispatcher) {
            runAppCatching {
                val entries = M3uParser.parse(m3uContent)
                require(entries.isNotEmpty()) { "No playable entries found in M3U playlist" }
                val id = createPlaylist(playlistName, "Imported M3U playlist", "MIXED")
                val items = entries.mapIndexed { idx, entry ->
                    val isStream = entry.url.startsWith("http", true) || entry.url.startsWith("rtsp", true)
                    PlaylistItemEntity(
                        playlistId = id,
                        mediaId = "m3u_${entry.url.hashCode()}",
                        mediaUri = entry.url,
                        title = entry.title,
                        subtitle = entry.group ?: "",
                        durationMs = if (entry.durationSeconds > 0) entry.durationSeconds * 1000L else 0L,
                        mediaType = if (isStream) MediaType.STREAM.name else MediaType.VIDEO.name,
                        sortOrder = idx
                    )
                }
                playlistDao.insertItems(items)
                id
            }
        }
}

@Singleton
class LibraryStateRepositoryImpl @Inject constructor(
    private val historyDao: HistoryAndFavoritesDao,
    private val progressDao: ProgressAndBookmarkDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : LibraryStateRepository {

    override fun observeHistory(limit: Int): Flow<List<PlaybackHistoryItem>> =
        historyDao.observeHistory(limit).map { list -> list.map { it.toDomain() } }

    override fun observeContinueWatching(limit: Int): Flow<List<PlaybackProgress>> =
        progressDao.observeContinueWatching(limit).map { list -> list.map { it.toDomain() } }

    override fun observeFavorites(): Flow<List<FavoriteItem>> =
        historyDao.observeFavorites().map { list -> list.map { it.toDomain() } }

    override fun observeFavoritesByType(type: MediaType): Flow<List<FavoriteItem>> =
        historyDao.observeFavoritesByType(type.name).map { list -> list.map { it.toDomain() } }

    override fun observeIsFavorite(uri: String): Flow<Boolean> =
        historyDao.observeIsFavorite(uri)

    override fun observeBookmarks(uri: String): Flow<List<Bookmark>> =
        progressDao.observeBookmarks(uri).map { list -> list.map { it.toDomain() } }

    override suspend fun recordHistory(item: PlayableItem, positionMs: Long) = withContext(ioDispatcher) {
        val existing = historyDao.getHistoryByUri(item.uri)
        historyDao.upsertHistory(
            PlaybackHistoryEntity(
                id = existing?.id ?: 0L,
                mediaId = item.id,
                mediaUri = item.uri,
                title = item.title,
                subtitle = item.subtitle,
                mediaType = item.mediaType.name,
                durationMs = item.durationMs,
                lastPositionMs = positionMs,
                playedAt = System.currentTimeMillis(),
                playCount = (existing?.playCount ?: 0) + 1
            )
        )
    }

    override suspend fun deleteHistoryItem(uri: String) = withContext(ioDispatcher) {
        historyDao.deleteHistoryItem(uri)
    }

    override suspend fun clearHistory() = withContext(ioDispatcher) {
        historyDao.clearHistory()
    }

    override suspend fun toggleFavorite(item: PlayableItem): Boolean = withContext(ioDispatcher) {
        val currentlyFav = historyDao.isFavorite(item.uri)
        if (currentlyFav) {
            historyDao.removeFavorite(item.uri)
            false
        } else {
            historyDao.addFavorite(
                FavoriteEntity(
                    mediaId = item.id,
                    mediaUri = item.uri,
                    title = item.title,
                    subtitle = item.subtitle,
                    mediaType = item.mediaType.name,
                    durationMs = item.durationMs
                )
            )
            true
        }
    }

    override suspend fun saveProgress(progress: PlaybackProgress) = withContext(ioDispatcher) {
        progressDao.upsertProgress(progress.toEntity())
    }

    override suspend fun getProgress(uri: String): PlaybackProgress? = withContext(ioDispatcher) {
        progressDao.getProgress(uri)?.toDomain()
    }

    override suspend fun clearProgress(uri: String) = withContext(ioDispatcher) {
        progressDao.deleteProgress(uri)
    }

    override suspend fun addBookmark(mediaId: String, mediaUri: String, positionMs: Long, label: String): Long =
        withContext(ioDispatcher) {
            progressDao.insertBookmark(
                BookmarkEntity(
                    mediaId = mediaId,
                    mediaUri = mediaUri,
                    positionMs = positionMs,
                    label = label.ifBlank { "Bookmark" }
                )
            )
        }

    override suspend fun deleteBookmark(id: Long) = withContext(ioDispatcher) {
        progressDao.deleteBookmark(id)
    }
}

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val preferencesDataSource: PreferencesDataSource
) : SettingsRepository {
    override val preferences: Flow<SmartPlayerPreferences> = preferencesDataSource.preferences
    override suspend fun update(transform: (SmartPlayerPreferences) -> SmartPlayerPreferences) =
        preferencesDataSource.update(transform)
    override suspend fun resetAll() = preferencesDataSource.resetAll()
}
