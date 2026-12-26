package com.ismartplayer.data.mapper

import com.ismartplayer.core.database.entity.AudioEntity
import com.ismartplayer.core.database.entity.BookmarkEntity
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
import com.ismartplayer.domain.model.AspectRatioMode
import com.ismartplayer.domain.model.AudioItem
import com.ismartplayer.domain.model.Bookmark
import com.ismartplayer.domain.model.FavoriteItem
import com.ismartplayer.domain.model.MediaFolder
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.NetworkServer
import com.ismartplayer.domain.model.NetworkStream
import com.ismartplayer.domain.model.PlaybackHistoryItem
import com.ismartplayer.domain.model.PlaybackProgress
import com.ismartplayer.domain.model.Playlist
import com.ismartplayer.domain.model.PlaylistItem
import com.ismartplayer.domain.model.PrivateMediaItem
import com.ismartplayer.domain.model.SubtitleDownloadItem
import com.ismartplayer.domain.model.VideoItem
import com.ismartplayer.domain.usecase.MediaTypeParser

fun VideoEntity.toDomain(
    progress: PlaybackProgressEntity? = null,
    isFavorite: Boolean = false
): VideoItem = VideoItem(
    id = id,
    mediaStoreId = mediaStoreId,
    contentUri = contentUri,
    title = title,
    fileName = fileName,
    folderId = folderId,
    folderName = folderName,
    relativePath = relativePath,
    mimeType = mimeType,
    durationMs = durationMs,
    fileSizeBytes = fileSizeBytes,
    width = width,
    height = height,
    dateAdded = dateAdded,
    dateModified = dateModified,
    playCount = playCount,
    positionMs = progress?.positionMs ?: 0L,
    isCompleted = progress?.isCompleted ?: false,
    isFavorite = isFavorite
)

fun AudioEntity.toDomain(isFavorite: Boolean = false): AudioItem = AudioItem(
    id = id,
    mediaStoreId = mediaStoreId,
    contentUri = contentUri,
    title = title,
    fileName = fileName,
    artist = artist,
    album = album,
    albumId = albumId,
    genre = genre,
    folderId = folderId,
    folderName = folderName,
    relativePath = relativePath,
    mimeType = mimeType,
    durationMs = durationMs,
    fileSizeBytes = fileSizeBytes,
    trackNumber = trackNumber,
    year = year,
    dateAdded = dateAdded,
    playCount = playCount,
    isFavorite = isFavorite
)

fun FolderEntity.toDomain(): MediaFolder = MediaFolder(
    id = id,
    name = name,
    path = path,
    videoCount = videoCount,
    audioCount = audioCount,
    totalSizeBytes = totalSizeBytes,
    lastModified = lastModified,
    isExcluded = isExcluded,
    isHidden = isHidden,
    isSafTree = isSafTree,
    safTreeUri = safTreeUri
)

fun PlaylistEntity.toDomain(itemCount: Int): Playlist = Playlist(
    id = id,
    name = name,
    description = description,
    mediaType = mediaType,
    itemCount = itemCount,
    createdAt = createdAt,
    updatedAt = updatedAt
)

fun PlaylistItemEntity.toDomain(): PlaylistItem = PlaylistItem(
    id = id,
    playlistId = playlistId,
    mediaId = mediaId,
    mediaUri = mediaUri,
    title = title,
    subtitle = subtitle,
    durationMs = durationMs,
    mediaType = MediaTypeParser.parse(mediaType),
    sortOrder = sortOrder
)

fun PlaybackHistoryEntity.toDomain(): PlaybackHistoryItem = PlaybackHistoryItem(
    id = id,
    mediaId = mediaId,
    mediaUri = mediaUri,
    title = title,
    subtitle = subtitle,
    mediaType = MediaTypeParser.parse(mediaType),
    durationMs = durationMs,
    lastPositionMs = lastPositionMs,
    playedAt = playedAt,
    playCount = playCount
)

fun FavoriteEntity.toDomain(): FavoriteItem = FavoriteItem(
    mediaId = mediaId,
    mediaUri = mediaUri,
    title = title,
    subtitle = subtitle,
    mediaType = MediaTypeParser.parse(mediaType),
    durationMs = durationMs,
    addedAt = addedAt
)

fun BookmarkEntity.toDomain(): Bookmark = Bookmark(
    id = id,
    mediaId = mediaId,
    mediaUri = mediaUri,
    positionMs = positionMs,
    label = label,
    createdAt = createdAt
)

fun PlaybackProgressEntity.toDomain(): PlaybackProgress = PlaybackProgress(
    mediaUri = mediaUri,
    mediaId = mediaId,
    title = title,
    mediaType = MediaTypeParser.parse(mediaType),
    positionMs = positionMs,
    durationMs = durationMs,
    audioTrackId = audioTrackId,
    subtitleTrackUri = subtitleTrackUri,
    playbackSpeed = playbackSpeed,
    aspectRatioMode = runCatching { AspectRatioMode.valueOf(aspectRatioMode) }.getOrDefault(AspectRatioMode.FIT),
    subtitleDelayMs = subtitleDelayMs,
    audioDelayMs = audioDelayMs,
    isCompleted = isCompleted,
    updatedAt = updatedAt
)

fun PlaybackProgress.toEntity(): PlaybackProgressEntity = PlaybackProgressEntity(
    mediaUri = mediaUri,
    mediaId = mediaId,
    title = title,
    mediaType = mediaType.name,
    positionMs = positionMs,
    durationMs = durationMs,
    audioTrackId = audioTrackId,
    subtitleTrackUri = subtitleTrackUri,
    playbackSpeed = playbackSpeed,
    aspectRatioMode = aspectRatioMode.name,
    subtitleDelayMs = subtitleDelayMs,
    audioDelayMs = audioDelayMs,
    isCompleted = isCompleted,
    updatedAt = updatedAt
)

fun StreamEntity.toDomain(): NetworkStream = NetworkStream(
    id = id,
    title = title,
    url = url,
    protocol = protocol,
    groupTitle = groupTitle,
    logoUrl = logoUrl,
    isFavorite = isFavorite,
    requiresAuth = requiresAuth,
    credentialKey = credentialKey,
    lastPlayedAt = lastPlayedAt
)

fun NetworkServerEntity.toDomain(): NetworkServer = NetworkServer(
    id = id,
    name = name,
    protocol = protocol,
    host = host,
    port = port,
    sharePath = sharePath,
    username = username,
    credentialKey = credentialKey,
    useTls = useTls
)

fun PrivateMediaEntity.toDomain(): PrivateMediaItem = PrivateMediaItem(
    id = id,
    originalName = originalName,
    originalUri = originalUri,
    encryptedFilePath = encryptedFilePath,
    encryptedThumbPath = encryptedThumbPath,
    mimeType = mimeType,
    mediaType = if (mediaType == MediaType.AUDIO.name) MediaType.AUDIO else MediaType.VIDEO,
    durationMs = durationMs,
    width = width,
    height = height,
    originalSizeBytes = originalSizeBytes,
    encryptedSizeBytes = encryptedSizeBytes,
    addedAt = addedAt
)

fun SubtitleDownloadEntity.toDomain(): SubtitleDownloadItem = SubtitleDownloadItem(
    id = id,
    videoUri = videoUri,
    videoTitle = videoTitle,
    language = language,
    fileName = fileName,
    localFilePath = localFilePath,
    source = source,
    downloadedAt = downloadedAt
)

fun com.ismartplayer.core.database.entity.MediaDownloadEntity.toDomain(): com.ismartplayer.domain.model.MediaDownloadItem =
    com.ismartplayer.domain.model.MediaDownloadItem(
        id = id,
        sourceUrl = sourceUrl,
        title = title,
        fileName = fileName,
        localUri = localUri,
        localFilePath = localFilePath,
        mimeType = mimeType,
        mediaType = if (mediaType == MediaType.AUDIO.name) MediaType.AUDIO else MediaType.VIDEO,
        status = runCatching { com.ismartplayer.domain.model.DownloadStatus.valueOf(status) }
            .getOrDefault(com.ismartplayer.domain.model.DownloadStatus.FAILED),
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        completedSegments = completedSegments,
        totalSegments = totalSegments,
        errorMessage = errorMessage,
        createdAt = createdAt,
        updatedAt = updatedAt
    )
