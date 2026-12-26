package com.ismartplayer.domain.model

enum class MediaType { VIDEO, AUDIO, STREAM }

enum class AspectRatioMode(val label: String) {
    ORIGINAL("Original"),
    FIT("Fit"),
    FILL("Fill"),
    CROP("Crop"),
    STRETCH("Stretch"),
    RATIO_16_9("16:9"),
    RATIO_4_3("4:3")
}

enum class SortOrder(val label: String) {
    TITLE("Name"),
    DATE_ADDED("Date Added"),
    DATE_MODIFIED("Date Modified"),
    DURATION("Duration"),
    SIZE("Size"),
    RESOLUTION("Resolution"),
    PLAY_COUNT("Most Played")
}

enum class VideoFilter(val label: String) {
    ALL("All"),
    UNWATCHED("Unwatched"),
    IN_PROGRESS("In Progress"),
    WATCHED("Completed"),
    HD_PLUS("HD / 4K")
}

enum class RepeatModeOption(val label: String) {
    OFF("Off"),
    ONE("Repeat One"),
    ALL("Repeat All")
}

data class VideoItem(
    val id: String,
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
    val positionMs: Long = 0L,
    val isCompleted: Boolean = false,
    val isFavorite: Boolean = false
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

data class AudioItem(
    val id: String,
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
    val playCount: Int = 0,
    val isFavorite: Boolean = false
) {
    val albumArtUri: String
        get() = if (albumId > 0L) "content://media/external/audio/albumart/$albumId" else ""
}

data class AlbumGroup(
    val name: String,
    val artist: String,
    val albumId: Long,
    val trackCount: Int,
    val totalDurationMs: Long,
    val year: Int
) {
    val artUri: String
        get() = if (albumId > 0L) "content://media/external/audio/albumart/$albumId" else ""
}

data class ArtistGroup(
    val name: String,
    val albumCount: Int,
    val trackCount: Int
)

data class GenreGroup(
    val name: String,
    val trackCount: Int
)

data class MediaFolder(
    val id: String,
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

data class StorageVolumeInfo(
    val id: String,
    val label: String,
    val isRemovable: Boolean,
    val isPrimary: Boolean,
    val rootPath: String?,
    val freeBytes: Long,
    val totalBytes: Long
)

data class BrowsedFileItem(
    val uri: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long,
    val mimeType: String?,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0
)

data class Playlist(
    val id: Long,
    val name: String,
    val description: String,
    val mediaType: String,
    val itemCount: Int,
    val createdAt: Long,
    val updatedAt: Long
)

data class PlaylistItem(
    val id: Long,
    val playlistId: Long,
    val mediaId: String,
    val mediaUri: String,
    val title: String,
    val subtitle: String,
    val durationMs: Long,
    val mediaType: MediaType,
    val sortOrder: Int
)

data class PlaybackHistoryItem(
    val id: Long,
    val mediaId: String,
    val mediaUri: String,
    val title: String,
    val subtitle: String,
    val mediaType: MediaType,
    val durationMs: Long,
    val lastPositionMs: Long,
    val playedAt: Long,
    val playCount: Int
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (lastPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

data class FavoriteItem(
    val mediaId: String,
    val mediaUri: String,
    val title: String,
    val subtitle: String,
    val mediaType: MediaType,
    val durationMs: Long,
    val addedAt: Long
)

data class Bookmark(
    val id: Long,
    val mediaId: String,
    val mediaUri: String,
    val positionMs: Long,
    val label: String,
    val createdAt: Long
)

data class PlaybackProgress(
    val mediaUri: String,
    val mediaId: String,
    val title: String,
    val mediaType: MediaType,
    val positionMs: Long,
    val durationMs: Long,
    val audioTrackId: String? = null,
    val subtitleTrackUri: String? = null,
    val playbackSpeed: Float = 1.0f,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val subtitleDelayMs: Long = 0L,
    val audioDelayMs: Long = 0L,
    val isCompleted: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

data class NetworkStream(
    val id: Long = 0,
    val title: String,
    val url: String,
    val protocol: String,
    val groupTitle: String = "",
    val logoUrl: String? = null,
    val isFavorite: Boolean = false,
    val requiresAuth: Boolean = false,
    val credentialKey: String? = null,
    val lastPlayedAt: Long = 0L
)

data class NetworkServer(
    val id: Long = 0,
    val name: String,
    val protocol: String, // SMB, WEBDAV, FTP
    val host: String,
    val port: Int,
    val sharePath: String = "",
    val username: String = "",
    val credentialKey: String? = null,
    val useTls: Boolean = true
)

data class PrivateMediaItem(
    val id: String,
    val originalName: String,
    val originalUri: String,
    val encryptedFilePath: String,
    val encryptedThumbPath: String?,
    val mimeType: String,
    val mediaType: MediaType,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val originalSizeBytes: Long,
    val encryptedSizeBytes: Long,
    val addedAt: Long
) {
    val vaultPlaybackUri: String get() = "vault://$id"
}

data class SubtitleSearchResult(
    val fileId: Long,
    val fileName: String,
    val language: String,
    val releaseName: String,
    val downloadCount: Int,
    val rating: Double,
    val format: String,
    val hearingImpaired: Boolean
)

data class SubtitleDownloadItem(
    val id: Long,
    val videoUri: String,
    val videoTitle: String,
    val language: String,
    val fileName: String,
    val localFilePath: String,
    val source: String,
    val downloadedAt: Long
)

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class StreamQualityOption(
    val label: String,
    val url: String,
    val bandwidthBps: Long = 0L,
    val resolution: String = "",
    val isAudioOnly: Boolean = false
)

data class MediaDownloadItem(
    val id: String,
    val sourceUrl: String,
    val title: String,
    val fileName: String,
    val localUri: String? = null,
    val localFilePath: String? = null,
    val mimeType: String = "video/mp4",
    val mediaType: MediaType = MediaType.VIDEO,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val completedSegments: Int = 0,
    val totalSegments: Int = 0,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long? = null,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val progressFraction: Float?
        get() = when {
            status == DownloadStatus.COMPLETED -> 1f
            totalSegments > 0 -> (completedSegments.toFloat() / totalSegments.toFloat()).coerceIn(0f, 1f)
            totalBytes > 0L -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> null
        }

    val progressPercent: Int?
        get() = progressFraction?.let { (it * 100f).toInt().coerceIn(0, 100) }
}

data class PlayableItem(
    val id: String,
    val uri: String,
    val title: String,
    val subtitle: String = "",
    val artworkUri: String? = null,
    val durationMs: Long = 0L,
    val mediaType: MediaType = MediaType.VIDEO,
    val mimeType: String? = null,
    val startPositionMs: Long = 0L
)

data class MediaScanSummary(
    val videoCount: Int,
    val audioCount: Int,
    val folderCount: Int
)

object EqualizerPresets {
    val NAMES = listOf(
        "Normal", "Classical", "Dance", "Flat",
        "Hip-Hop", "Jazz", "Pop", "Rock", "Custom"
    )

    // Normalized millibel curves mapped proportionally across device's band count (5 or 10 bands)
    fun gainsForPreset(preset: String, bandCount: Int, minMb: Short, maxMb: Short): List<Short> {
        val template = when (preset) {
            "Classical" -> listOf(0.35f, 0.25f, -0.1f, 0.2f, 0.4f)
            "Dance" -> listOf(0.55f, 0.1f, 0.25f, 0.35f, 0.2f)
            "Flat" -> listOf(0f, 0f, 0f, 0f, 0f)
            "Hip-Hop" -> listOf(0.65f, 0.3f, -0.05f, 0.2f, 0.45f)
            "Jazz" -> listOf(0.35f, 0.15f, -0.2f, 0.2f, 0.45f)
            "Pop" -> listOf(-0.1f, 0.25f, 0.45f, 0.2f, -0.1f)
            "Rock" -> listOf(0.45f, 0.2f, -0.25f, 0.25f, 0.5f)
            else -> listOf(0f, 0f, 0f, 0f, 0f)
        }
        val count = bandCount.coerceAtLeast(1)
        return (0 until count).map { i ->
            val t = if (count == 1) 0f else (i.toFloat() / (count - 1)) * (template.size - 1)
            val lo = t.toInt().coerceIn(0, template.lastIndex)
            val hi = (lo + 1).coerceIn(0, template.lastIndex)
            val frac = t - lo
            val norm = template[lo] + (template[hi] - template[lo]) * frac
            val raw = if (norm >= 0f) norm * maxMb else -norm * minMb
            raw.toInt().coerceIn(minMb.toInt(), maxMb.toInt()).toShort()
        }
    }
}
