package com.ismartplayer.data.datasource

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.ismartplayer.core.common.dispatchers.IoDispatcher
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.media.MediaFormats
import com.ismartplayer.core.database.entity.AudioEntity
import com.ismartplayer.core.database.entity.FolderEntity
import com.ismartplayer.core.database.entity.VideoEntity
import com.ismartplayer.core.permissions.MediaPermissions
import com.ismartplayer.domain.model.BrowsedFileItem
import com.ismartplayer.domain.model.FolderHierarchy
import com.ismartplayer.domain.model.StorageVolumeInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class MediaScanPayload(
    val videos: List<VideoEntity>,
    val audios: List<AudioEntity>,
    val folders: List<FolderEntity>
)

@Singleton
class MediaStoreScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher
) {
    suspend fun scan(
        excludedPaths: Set<String>,
        includeHidden: Boolean,
        existingVideoPlayCounts: Map<String, Int>,
        existingAudioPlayCounts: Map<String, Int>
    ): MediaScanPayload = withContext(ioDispatcher) {
        val permissions = MediaPermissions.currentState(context)
        val videos = if (permissions.hasVideoAccess || permissions.hasPartialVideoAccess) {
            scanVideos(excludedPaths, includeHidden, existingVideoPlayCounts)
        } else {
            emptyList()
        }
        val audios = if (permissions.hasAudioAccess) {
            scanAudios(excludedPaths, includeHidden, existingAudioPlayCounts)
        } else {
            emptyList()
        }
        val folders = buildFolders(videos, audios, excludedPaths, includeHidden)
        MediaScanPayload(videos = videos, audios = audios, folders = folders)
    }

    private fun scanVideos(
        excludedPaths: Set<String>,
        includeHidden: Boolean,
        existingPlayCounts: Map<String, Int>
    ): List<VideoEntity> {
        val results = mutableListOf<VideoEntity>()
        val seenIds = HashSet<Long>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = mutableListOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.TITLE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Video.Media.DATA)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.Video.Media.DATE_ADDED} DESC"
        runCatching {
            context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val widthCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
                val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_ID)
                val bucketNameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndex(MediaStore.Video.Media.DATA)
                }

                while (cursor.moveToNext()) {
                    val mediaStoreId = cursor.getLong(idCol)
                    seenIds.add(mediaStoreId)
                    val contentUri = ContentUris.withAppendedId(collection, mediaStoreId).toString()
                    val fileName = cursor.getString(nameCol) ?: "Video_$mediaStoreId"
                    val rawTitle = cursor.getString(titleCol)
                    val title = rawTitle?.takeIf { it.isNotBlank() } ?: Formatters.stripExtension(fileName)
                    val folderName = cursor.getString(bucketNameCol)?.takeIf { it.isNotBlank() } ?: "Root"
                    val rawPath = if (relPathCol >= 0) cursor.getString(relPathCol) ?: "" else ""
                    val relativePath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        rawPath.ifBlank { "$folderName/" }
                    } else {
                        File(rawPath).parent?.plus("/") ?: "$folderName/"
                    }
                    val folderId = cursor.getString(bucketIdCol) ?: relativePath
                    val isHidden = folderName.startsWith(".") || relativePath.contains("/.") || fileName.startsWith(".")
                    if (isHidden && !includeHidden) continue
                    if (FolderHierarchy.isPathExcluded(relativePath, folderId, excludedPaths)) continue
                    val normalizedMime = MediaFormats.normalizePlaybackMimeType(fileName, cursor.getString(mimeCol))
                        ?: MediaFormats.videoMimeType(fileName)

                    results.add(
                        VideoEntity(
                            id = "video_$mediaStoreId",
                            mediaStoreId = mediaStoreId,
                            contentUri = contentUri,
                            title = title,
                            fileName = fileName,
                            folderId = folderId,
                            folderName = folderName,
                            relativePath = relativePath,
                            mimeType = normalizedMime,
                            durationMs = cursor.getLong(durCol).coerceAtLeast(0L),
                            fileSizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L),
                            width = cursor.getInt(widthCol).coerceAtLeast(0),
                            height = cursor.getInt(heightCol).coerceAtLeast(0),
                            dateAdded = cursor.getLong(addedCol),
                            dateModified = cursor.getLong(modCol),
                            playCount = existingPlayCounts[contentUri] ?: 0,
                            isHidden = isHidden
                        )
                    )
                }
            }
        }

        // Secondary MediaStore.Files pass catches MKV, TS, M2TS, FLV, VOB, WMV, RMVB, DivX, MXF,
        // and other video containers that some OEM media scanners omit from MediaStore.Video.Media.
        val filesCollection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val filesProjection = mutableListOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.TITLE,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.DURATION)
                add(MediaStore.MediaColumns.BUCKET_ID)
                add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                add(MediaStore.MediaColumns.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.MediaColumns.DATA)
            }
        }.toTypedArray()

        val filesSelection = "${MediaStore.MediaColumns.SIZE} > 0 AND (" +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE} IS NULL OR (" +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE} != ${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE} AND " +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE} != ${MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO}))"
        runCatching {
            context.contentResolver.query(
                filesCollection,
                filesProjection,
                filesSelection,
                null,
                "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.TITLE)
                val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                val addedCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED)
                val modCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val mediaTypeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val widthCol = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val durCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
                } else -1
                val bucketIdCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_ID)
                } else -1
                val bucketNameCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                }

                while (cursor.moveToNext()) {
                    val mediaStoreId = cursor.getLong(idCol)
                    if (!seenIds.add(mediaStoreId)) continue
                    val fileName = if (nameCol >= 0) cursor.getString(nameCol)?.takeIf { it.isNotBlank() } else null
                    val rawPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else ""
                    val resolvedName = fileName ?: rawPath.substringAfterLast('/').takeIf { it.isNotBlank() } ?: continue
                    val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val mediaType = if (mediaTypeCol >= 0 && !cursor.isNull(mediaTypeCol)) {
                        cursor.getInt(mediaTypeCol)
                    } else {
                        MediaStore.Files.FileColumns.MEDIA_TYPE_NONE
                    }
                    if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE ||
                        mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO
                    ) continue
                    val normalizedMime = MediaFormats.normalizePlaybackMimeType(resolvedName, rawMime)
                    val ext = Formatters.extensionOf(resolvedName)
                    val isVideo = normalizedMime?.startsWith("video/") == true ||
                        (MediaFormats.isVideoFile(resolvedName) &&
                            (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO || ext != "ogg"))
                    if (!isVideo) continue

                    val parentFile = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && rawPath.isNotBlank()) {
                        File(rawPath).parentFile
                    } else null
                    val folderName = when {
                        bucketNameCol >= 0 -> cursor.getString(bucketNameCol).orEmpty().ifBlank { "Root" }
                        parentFile != null -> parentFile.name.ifBlank { "Root" }
                        else -> "Root"
                    }
                    val relativePath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        rawPath.ifBlank { "$folderName/" }
                    } else {
                        parentFile?.absolutePath?.plus("/") ?: "$folderName/"
                    }
                    val folderId = if (bucketIdCol >= 0) cursor.getString(bucketIdCol) ?: relativePath else relativePath
                    val isHidden = folderName.startsWith(".") || relativePath.contains("/.") || resolvedName.startsWith(".")
                    if (isHidden && !includeHidden) continue
                    if (FolderHierarchy.isPathExcluded(relativePath, folderId, excludedPaths)) continue

                    val contentUri = ContentUris.withAppendedId(filesCollection, mediaStoreId).toString()
                    val rawTitle = if (titleCol >= 0) cursor.getString(titleCol) else null
                    val title = rawTitle?.takeIf { it.isNotBlank() } ?: Formatters.stripExtension(resolvedName)
                    results.add(
                        VideoEntity(
                            id = "video_$mediaStoreId",
                            mediaStoreId = mediaStoreId,
                            contentUri = contentUri,
                            title = title,
                            fileName = resolvedName,
                            folderId = folderId,
                            folderName = folderName,
                            relativePath = relativePath,
                            mimeType = normalizedMime ?: MediaFormats.videoMimeType(resolvedName),
                            durationMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L,
                            fileSizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L,
                            width = if (widthCol >= 0) cursor.getInt(widthCol).coerceAtLeast(0) else 0,
                            height = if (heightCol >= 0) cursor.getInt(heightCol).coerceAtLeast(0) else 0,
                            dateAdded = if (addedCol >= 0) cursor.getLong(addedCol) else 0L,
                            dateModified = if (modCol >= 0) cursor.getLong(modCol) else 0L,
                            playCount = existingPlayCounts[contentUri] ?: 0,
                            isHidden = isHidden
                        )
                    )
                }
            }
        }
        return results
    }

    private fun scanAudios(
        excludedPaths: Set<String>,
        includeHidden: Boolean,
        existingPlayCounts: Map<String, Int>
    ): List<AudioEntity> {
        val results = mutableListOf<AudioEntity>()
        val seenIds = HashSet<Long>()
        val genreLookup = loadAudioGenres()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.BUCKET_ID)
                add(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.Audio.Media.DATA)
            }
        }.toTypedArray()

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.DURATION} >= 15000"
        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                null,
                "${MediaStore.Audio.Media.TITLE} ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val trackCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val yearCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
                val bucketIdCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_ID)
                } else -1
                val bucketNameCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                }

                while (cursor.moveToNext()) {
                    val mediaStoreId = cursor.getLong(idCol)
                    seenIds.add(mediaStoreId)
                    val contentUri = ContentUris.withAppendedId(collection, mediaStoreId).toString()
                    val fileName = cursor.getString(nameCol) ?: "Track_$mediaStoreId"
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() }
                        ?: Formatters.stripExtension(fileName)
                    val rawArtist = cursor.getString(artistCol)
                    val artist = if (rawArtist.isNullOrBlank() || rawArtist == "<unknown>") "Unknown Artist" else rawArtist
                    val rawAlbum = cursor.getString(albumCol)
                    val album = if (rawAlbum.isNullOrBlank() || rawAlbum == "<unknown>") "Unknown Album" else rawAlbum
                    val rawPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else ""
                    val parentFile = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && rawPath.isNotBlank()) File(rawPath).parentFile else null
                    val folderName = when {
                        bucketNameCol >= 0 -> cursor.getString(bucketNameCol).orEmpty().ifBlank { "Music" }
                        parentFile != null -> parentFile.name.ifBlank { "Music" }
                        else -> "Music"
                    }
                    val relativePath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        rawPath.ifBlank { "$folderName/" }
                    } else {
                        parentFile?.absolutePath?.plus("/") ?: "$folderName/"
                    }
                    val folderId = if (bucketIdCol >= 0) cursor.getString(bucketIdCol) ?: relativePath else relativePath
                    val isHidden = folderName.startsWith(".") || relativePath.contains("/.")
                    if (isHidden && !includeHidden) continue
                    if (FolderHierarchy.isPathExcluded(relativePath, folderId, excludedPaths)) continue
                    val normalizedMime = MediaFormats.normalizePlaybackMimeType(fileName, cursor.getString(mimeCol))
                        ?: MediaFormats.audioMimeType(fileName)

                    results.add(
                        AudioEntity(
                            id = "audio_$mediaStoreId",
                            mediaStoreId = mediaStoreId,
                            contentUri = contentUri,
                            title = title,
                            fileName = fileName,
                            artist = artist,
                            album = album,
                            albumId = cursor.getLong(albumIdCol),
                            genre = genreLookup[mediaStoreId] ?: "Unknown Genre",
                            folderId = folderId,
                            folderName = folderName,
                            relativePath = relativePath,
                            mimeType = normalizedMime,
                            durationMs = cursor.getLong(durCol).coerceAtLeast(0L),
                            fileSizeBytes = cursor.getLong(sizeCol).coerceAtLeast(0L),
                            trackNumber = (cursor.getInt(trackCol) % 1000).coerceAtLeast(0),
                            year = cursor.getInt(yearCol).coerceAtLeast(0),
                            dateAdded = cursor.getLong(addedCol),
                            dateModified = cursor.getLong(modCol),
                            playCount = existingPlayCounts[contentUri] ?: 0
                        )
                    )
                }
            }
        }

        // Secondary MediaStore.Files pass discovers MKA, AC3, EAC3, DTS, TrueHD, APE, WV, DSF,
        // DFF, WMA, and other audio formats omitted or misclassified by MediaStore.Audio.Media.
        val exoticAudioExts = setOf(
            "mka", "ac3", "eac3", "ec3", "dts", "dtshd", "truehd", "thd", "mlp",
            "ape", "wv", "mpc", "tta", "tak", "dsf", "dff", "wma", "aiff", "aif", "aifc"
        )
        val filesCollection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val filesProjection = mutableListOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.TITLE,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.MEDIA_TYPE
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.DURATION)
                add(MediaStore.MediaColumns.BUCKET_ID)
                add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                add(MediaStore.MediaColumns.RELATIVE_PATH)
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.MediaColumns.DATA)
            }
        }.toTypedArray()

        val filesSelection = "${MediaStore.MediaColumns.SIZE} > 0 AND (" +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE} IS NULL OR (" +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE} != ${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE} AND " +
            "${MediaStore.Files.FileColumns.MEDIA_TYPE} != ${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}))"
        runCatching {
            context.contentResolver.query(
                filesCollection,
                filesProjection,
                filesSelection,
                null,
                "${MediaStore.Files.FileColumns.TITLE} ASC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val titleCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.TITLE)
                val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                val addedCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED)
                val modCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
                val mediaTypeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val durCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.DURATION)
                } else -1
                val bucketIdCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_ID)
                } else -1
                val bucketNameCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else {
                    @Suppress("DEPRECATION")
                    cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                }

                while (cursor.moveToNext()) {
                    val mediaStoreId = cursor.getLong(idCol)
                    if (!seenIds.add(mediaStoreId)) continue
                    val fileName = if (nameCol >= 0) cursor.getString(nameCol)?.takeIf { it.isNotBlank() } else null
                    val rawPath = if (relPathCol >= 0) cursor.getString(relPathCol).orEmpty() else ""
                    val resolvedName = fileName ?: rawPath.substringAfterLast('/').takeIf { it.isNotBlank() } ?: continue
                    val rawMime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                    val mediaType = if (mediaTypeCol >= 0 && !cursor.isNull(mediaTypeCol)) {
                        cursor.getInt(mediaTypeCol)
                    } else {
                        MediaStore.Files.FileColumns.MEDIA_TYPE_NONE
                    }
                    if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE ||
                        mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                    ) continue
                    val ext = Formatters.extensionOf(resolvedName)
                    val normalizedMime = MediaFormats.normalizePlaybackMimeType(resolvedName, rawMime)
                    val isAudioCandidate = when {
                        mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO -> ext in exoticAudioExts
                        else -> normalizedMime?.startsWith("audio/") == true || MediaFormats.isAudioFile(resolvedName)
                    }
                    if (!isAudioCandidate) continue

                    val parentFile = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && rawPath.isNotBlank()) {
                        File(rawPath).parentFile
                    } else null
                    val folderName = when {
                        bucketNameCol >= 0 -> cursor.getString(bucketNameCol).orEmpty().ifBlank { "Music" }
                        parentFile != null -> parentFile.name.ifBlank { "Music" }
                        else -> "Music"
                    }
                    val relativePath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        rawPath.ifBlank { "$folderName/" }
                    } else {
                        parentFile?.absolutePath?.plus("/") ?: "$folderName/"
                    }
                    val folderId = if (bucketIdCol >= 0) cursor.getString(bucketIdCol) ?: relativePath else relativePath
                    val isHidden = folderName.startsWith(".") || relativePath.contains("/.") || resolvedName.startsWith(".")
                    if (isHidden && !includeHidden) continue
                    if (FolderHierarchy.isPathExcluded(relativePath, folderId, excludedPaths)) continue

                    val contentUri = ContentUris.withAppendedId(filesCollection, mediaStoreId).toString()
                    val rawTitle = if (titleCol >= 0) cursor.getString(titleCol) else null
                    val title = rawTitle?.takeIf { it.isNotBlank() } ?: Formatters.stripExtension(resolvedName)
                    results.add(
                        AudioEntity(
                            id = "audio_$mediaStoreId",
                            mediaStoreId = mediaStoreId,
                            contentUri = contentUri,
                            title = title,
                            fileName = resolvedName,
                            artist = "Unknown Artist",
                            album = "Unknown Album",
                            albumId = 0L,
                            genre = genreLookup[mediaStoreId] ?: "Unknown Genre",
                            folderId = folderId,
                            folderName = folderName,
                            relativePath = relativePath,
                            mimeType = normalizedMime ?: MediaFormats.audioMimeType(resolvedName),
                            durationMs = if (durCol >= 0) cursor.getLong(durCol).coerceAtLeast(0L) else 0L,
                            fileSizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L,
                            trackNumber = 0,
                            year = 0,
                            dateAdded = if (addedCol >= 0) cursor.getLong(addedCol) else 0L,
                            dateModified = if (modCol >= 0) cursor.getLong(modCol) else 0L,
                            playCount = existingPlayCounts[contentUri] ?: 0
                        )
                    )
                }
            }
        }
        return results
    }

    private fun loadAudioGenres(): Map<Long, String> {
        val map = mutableMapOf<Long, String>()
        runCatching {
            val genresUri = MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI
            context.contentResolver.query(
                genresUri,
                arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
                null,
                null,
                null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Genres._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Genres.NAME)
                while (cursor.moveToNext()) {
                    val genreId = cursor.getLong(idCol)
                    val genreName = cursor.getString(nameCol)?.takeIf { it.isNotBlank() } ?: continue
                    val membersUri = MediaStore.Audio.Genres.Members.getContentUri("external", genreId)
                    context.contentResolver.query(
                        membersUri,
                        arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID),
                        null,
                        null,
                        null
                    )?.use { mc ->
                        val audioIdCol = mc.getColumnIndex(MediaStore.Audio.Genres.Members.AUDIO_ID)
                        if (audioIdCol >= 0) {
                            while (mc.moveToNext()) {
                                map[mc.getLong(audioIdCol)] = genreName
                            }
                        }
                    }
                }
            }
        }
        return map
    }

    private fun buildFolders(
        videos: List<VideoEntity>,
        audios: List<AudioEntity>,
        excludedPaths: Set<String>,
        includeHidden: Boolean
    ): List<FolderEntity> {
        data class Accumulator(
            val id: String,
            val name: String,
            val path: String,
            var videoCount: Int = 0,
            var audioCount: Int = 0,
            var totalSize: Long = 0L,
            var lastModified: Long = 0L,
            var isHidden: Boolean = false
        )
        val map = linkedMapOf<String, Accumulator>()
        for (v in videos) {
            val acc = map.getOrPut(v.relativePath) {
                Accumulator(v.folderId, v.folderName, v.relativePath, isHidden = v.isHidden)
            }
            acc.videoCount++
            acc.totalSize += v.fileSizeBytes
            acc.lastModified = maxOf(acc.lastModified, v.dateModified)
        }
        for (a in audios) {
            val acc = map.getOrPut(a.relativePath) {
                Accumulator(a.folderId, a.folderName, a.relativePath, isHidden = a.folderName.startsWith("."))
            }
            acc.audioCount++
            acc.totalSize += a.fileSizeBytes
            acc.lastModified = maxOf(acc.lastModified, a.dateModified)
        }
        return map.values
            .filter { includeHidden || !it.isHidden }
            .map { acc ->
                FolderEntity(
                    id = acc.id,
                    name = acc.name,
                    path = acc.path,
                    videoCount = acc.videoCount,
                    audioCount = acc.audioCount,
                    totalSizeBytes = acc.totalSize,
                    lastModified = acc.lastModified,
                    isExcluded = FolderHierarchy.isPathExcluded(acc.path, acc.id, excludedPaths),
                    isHidden = acc.isHidden
                )
            }
    }

    fun listStorageVolumes(): List<StorageVolumeInfo> {
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        return storageManager.storageVolumes.mapIndexed { idx, vol ->
            val rootDir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                vol.directory
            } else {
                if (vol.isPrimary) Environment.getExternalStorageDirectory() else null
            }
            val (free, total) = try {
                if (rootDir != null && rootDir.exists()) {
                    val stat = StatFs(rootDir.absolutePath)
                    stat.availableBytes to stat.totalBytes
                } else {
                    0L to 0L
                }
            } catch (_: Exception) {
                0L to 0L
            }
            StorageVolumeInfo(
                id = vol.uuid ?: "primary_$idx",
                label = vol.getDescription(context) ?: if (vol.isPrimary) "Internal Storage" else "SD Card",
                isRemovable = vol.isRemovable,
                isPrimary = vol.isPrimary,
                rootPath = rootDir?.absolutePath,
                freeBytes = free,
                totalBytes = total
            )
        }
    }

    fun browseSafTree(treeUriString: String): List<BrowsedFileItem> {
        val treeUri = Uri.parse(treeUriString)
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        return rootDoc.listFiles()
            .sortedWith(compareByDescending<DocumentFile> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name ?: "" })
            .map { doc ->
                BrowsedFileItem(
                    uri = doc.uri.toString(),
                    name = doc.name ?: "Unnamed",
                    isDirectory = doc.isDirectory,
                    sizeBytes = doc.length(),
                    lastModified = doc.lastModified(),
                    mimeType = doc.type
                )
            }
    }

    fun renameMedia(uriString: String, newName: String): String {
        val uri = Uri.parse(uriString)
        val sanitized = Formatters.sanitizeFileName(newName)
        return if (uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, sanitized)
            }
            val updated = context.contentResolver.update(uri, values, null, null)
            check(updated > 0) { "System denied renaming this file. On Android 11+, use system permission prompt or SAF." }
            sanitized
        } else {
            val doc = DocumentFile.fromSingleUri(context, uri)
                ?: error("Unable to open file handle")
            check(doc.renameTo(sanitized)) { "Failed to rename document" }
            sanitized
        }
    }

    fun deleteMediaUris(uris: List<String>): Int {
        var deleted = 0
        for (raw in uris) {
            val uri = Uri.parse(raw)
            val ok = runCatching {
                when {
                    raw.startsWith("content://") && uri.authority == MediaStore.AUTHORITY ->
                        context.contentResolver.delete(uri, null, null) > 0
                    raw.startsWith("content://") ->
                        DocumentFile.fromSingleUri(context, uri)?.delete() == true ||
                            context.contentResolver.delete(uri, null, null) > 0
                    else -> {
                        val f = File(uri.path ?: raw)
                        !f.exists() || f.delete()
                    }
                }
            }.getOrDefault(false)
            if (ok) deleted++
        }
        return deleted
    }
}
