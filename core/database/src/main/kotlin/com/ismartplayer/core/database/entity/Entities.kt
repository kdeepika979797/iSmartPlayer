package com.ismartplayer.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "videos",
    indices = [
        Index(value = ["contentUri"], unique = true),
        Index(value = ["folderId"]),
        Index(value = ["dateAdded"]),
        Index(value = ["title"])
    ]
)
data class VideoEntity(
    @PrimaryKey val id: String,
    val mediaStoreId: Long,
    val contentUri: String,
    val title: String,
    val fileName: String,
    val folderId: String,
    val folderName: String,
    val relativePath: String,
    val mimeType: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val width: Int,
    val height: Int,
    val dateAdded: Long,
    val dateModified: Long,
    val playCount: Int = 0,
    val isHidden: Boolean = false
)

@Entity(
    tableName = "audios",
    indices = [
        Index(value = ["contentUri"], unique = true),
        Index(value = ["album"]),
        Index(value = ["artist"]),
        Index(value = ["genre"]),
        Index(value = ["folderId"])
    ]
)
data class AudioEntity(
    @PrimaryKey val id: String,
    val mediaStoreId: Long,
    val contentUri: String,
    val title: String,
    val fileName: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val genre: String,
    val folderId: String,
    val folderName: String,
    val relativePath: String,
    val mimeType: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val trackNumber: Int,
    val year: Int,
    val dateAdded: Long,
    val dateModified: Long,
    val playCount: Int = 0
)

@Entity(
    tableName = "folders",
    indices = [Index(value = ["path"], unique = true)]
)
data class FolderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val path: String,
    val videoCount: Int,
    val audioCount: Int,
    val totalSizeBytes: Long,
    val lastModified: Long,
    val isExcluded: Boolean = false,
    val isHidden: Boolean = false,
    val isSafTree: Boolean = false,
    val safTreeUri: String? = null
)

@Entity(
    tableName = "playlists",
    indices = [Index(value = ["name"])]
)
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val mediaType: String = "MIXED", // VIDEO, AUDIO, MIXED
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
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
    indices = [
        Index(value = ["playlistId", "sortOrder"]),
        Index(value = ["playlistId", "mediaUri"], unique = true)
    ]
)
data class PlaylistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val mediaId: String,
    val mediaUri: String,
    val title: String,
    val subtitle: String,
    val durationMs: Long,
    val mediaType: String, // VIDEO, AUDIO, STREAM
    val sortOrder: Int,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playback_history",
    indices = [
        Index(value = ["mediaUri"], unique = true),
        Index(value = ["playedAt"])
    ]
)
data class PlaybackHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: String,
    val mediaUri: String,
    val title: String,
    val subtitle: String,
    val mediaType: String, // VIDEO, AUDIO, STREAM
    val durationMs: Long,
    val lastPositionMs: Long,
    val playedAt: Long = System.currentTimeMillis(),
    val playCount: Int = 1
)

@Entity(
    tableName = "favorites",
    indices = [Index(value = ["mediaUri"], unique = true)]
)
data class FavoriteEntity(
    @PrimaryKey val mediaId: String,
    val mediaUri: String,
    val title: String,
    val subtitle: String,
    val mediaType: String, // VIDEO, AUDIO, STREAM
    val durationMs: Long,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "bookmarks",
    indices = [Index(value = ["mediaUri", "positionMs"], unique = true)]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaId: String,
    val mediaUri: String,
    val positionMs: Long,
    val label: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "streams",
    indices = [Index(value = ["url"], unique = true)]
)
data class StreamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val protocol: String,
    val groupTitle: String = "",
    val logoUrl: String? = null,
    val isFavorite: Boolean = false,
    val requiresAuth: Boolean = false,
    val credentialKey: String? = null,
    val lastPlayedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playback_progress",
    indices = [Index(value = ["updatedAt"])]
)
data class PlaybackProgressEntity(
    @PrimaryKey val mediaUri: String,
    val mediaId: String,
    val title: String,
    val mediaType: String,
    val positionMs: Long,
    val durationMs: Long,
    val audioTrackId: String? = null,
    val subtitleTrackUri: String? = null,
    val playbackSpeed: Float = 1.0f,
    val aspectRatioMode: String = "FIT",
    val subtitleDelayMs: Long = 0L,
    val audioDelayMs: Long = 0L,
    val isCompleted: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "excluded_folders")
data class ExcludedFolderEntity(
    @PrimaryKey val path: String,
    val displayName: String,
    val excludedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "private_media",
    indices = [Index(value = ["addedAt"])]
)
data class PrivateMediaEntity(
    @PrimaryKey val id: String,
    val originalName: String,
    val originalUri: String,
    val encryptedFilePath: String,
    val encryptedThumbPath: String?,
    val mimeType: String,
    val mediaType: String, // VIDEO, AUDIO
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val originalSizeBytes: Long,
    val encryptedSizeBytes: Long,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "network_servers",
    indices = [Index(value = ["host", "protocol", "sharePath"], unique = true)]
)
data class NetworkServerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val protocol: String, // SMB, WEBDAV, FTP
    val host: String,
    val port: Int,
    val sharePath: String = "",
    val username: String = "",
    val credentialKey: String? = null,
    val useTls: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "subtitle_downloads")
data class SubtitleDownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val videoUri: String,
    val videoTitle: String,
    val language: String,
    val fileName: String,
    val localFilePath: String,
    val source: String = "OpenSubtitles",
    val downloadedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "media_downloads",
    indices = [Index(value = ["sourceUrl"]), Index(value = ["createdAt"])]
)
data class MediaDownloadEntity(
    @PrimaryKey val id: String,
    val sourceUrl: String,
    val title: String,
    val fileName: String,
    val localUri: String? = null,
    val localFilePath: String? = null,
    val mimeType: String = "video/mp4",
    val mediaType: String = "VIDEO", // VIDEO, AUDIO
    val status: String = "QUEUED", // QUEUED, DOWNLOADING, COMPLETED, FAILED, CANCELLED
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val completedSegments: Int = 0,
    val totalSegments: Int = 0,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
