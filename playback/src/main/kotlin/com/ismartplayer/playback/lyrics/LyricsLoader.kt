package com.ismartplayer.playback.lyrics

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.ismartplayer.core.common.format.Formatters
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Coordinates offline-first lyrics loading for local audio tracks:
 * 1. Cached user-fetched LRCLIB lyrics (if previously fetched)
 * 2. Sidecar `.lrc` / `.txt` files next to the audio (synced preferred)
 * 3. Embedded `SYLT`/`USLT` (ID3v2), Vorbis comments (FLAC/OGG/Opus), or `©lyr` (M4A/MP4)
 *
 * Online lookup via [LrclibClient] is strictly opt-in / user-triggered.
 */
object LyricsLoader {

    private val lyricExtensions = listOf("lrc", "txt")

    fun loadOffline(context: Context, uriString: String, title: String): LyricsTrack? {
        if (uriString.startsWith("http://", true) ||
            uriString.startsWith("https://", true) ||
            uriString.startsWith("rtsp://", true) ||
            uriString.startsWith("smb://", true) ||
            uriString.startsWith("ftp://", true) ||
            uriString.startsWith("vault://", true)
        ) {
            // Check local cache for any user-fetched LRCLIB lyrics even on streams
            return readCachedLyrics(context, uriString)
        }

        val sidecar = findSidecarLyrics(context, uriString, title)
        if (sidecar?.isSynced == true) return sidecar

        val embedded = extractEmbeddedLyrics(context, uriString)
        if (embedded?.isSynced == true) return embedded

        val cached = readCachedLyrics(context, uriString)
        if (cached?.isSynced == true) return cached

        return sidecar ?: embedded ?: cached
    }

    fun loadFromUri(context: Context, uri: Uri, displayName: String? = null): LyricsTrack? = runCatching {
        val bytes = if (uri.scheme == "file") {
            File(uri.path ?: return null).takeIf { it.exists() && it.length() <= 2 * 1024 * 1024 }?.readBytes()
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val raw = stream.readBytes()
                if (raw.size <= 2 * 1024 * 1024) raw else null
            }
        } ?: return null
        val text = LyricsParser.decodeTextBytes(bytes)
        val label = displayName?.takeIf { it.isNotBlank() } ?: "Loaded file"
        LyricsParser.parse(text, LyricsSource.MANUAL_FILE, label)
    }.getOrNull()

    fun saveToCache(context: Context, mediaUri: String, track: LyricsTrack) {
        if (track.rawText.isBlank()) return
        runCatching {
            cacheFileFor(context, mediaUri).apply {
                parentFile?.mkdirs()
                writeText(track.rawText, Charsets.UTF_8)
            }
        }
    }

    fun readCachedLyrics(context: Context, mediaUri: String): LyricsTrack? = runCatching {
        val f = cacheFileFor(context, mediaUri)
        if (!f.exists() || f.length() == 0L) return null
        LyricsParser.parse(f.readText(Charsets.UTF_8), LyricsSource.ONLINE_LRCLIB, "LRCLIB (Cached)")
    }.getOrNull()

    fun deleteCachedLyrics(context: Context, mediaUri: String) {
        runCatching { cacheFileFor(context, mediaUri).delete() }
    }

    fun parseArtistAndAlbum(subtitle: String?): Pair<String?, String?> {
        if (subtitle.isNullOrBlank()) return null to null
        val parts = subtitle.split("•", "·").map { it.trim() }.filter { it.isNotBlank() }
        val artist = LrclibClient.sanitizeMeta(parts.getOrNull(0))
        val album = LrclibClient.sanitizeMeta(parts.getOrNull(1))
        return artist to album
    }

    private fun extractEmbeddedLyrics(context: Context, uriString: String): LyricsTrack? = runCatching {
        val uri = Uri.parse(uriString)
        if (uri.scheme == "file" || uriString.startsWith("/")) {
            val file = File(uri.path ?: uriString)
            if (!file.exists()) return null
            FileInputStream(file).use { fis ->
                EmbeddedLyricsExtractor.extract(fis.channel)
            }
        } else {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { fis ->
                    EmbeddedLyricsExtractor.extract(fis.channel)
                }
            } ?: context.contentResolver.openInputStream(uri)?.use { stream ->
                EmbeddedLyricsExtractor.extract(stream)
            }
        }
    }.getOrNull()

    private fun findSidecarLyrics(context: Context, uriString: String, title: String): LyricsTrack? {
        val uri = Uri.parse(uriString)
        val baseTitle = Formatters.stripExtension(title).lowercase(Locale.ROOT).trim()

        // 1. Direct sibling files for file:// URIs
        if (uri.scheme == "file" || uriString.startsWith("/")) {
            val audioFile = File(uri.path ?: uriString)
            val parent = audioFile.parentFile ?: return null
            val baseFile = Formatters.stripExtension(audioFile.name).lowercase(Locale.ROOT)
            val match = parent.listFiles()?.firstOrNull { f ->
                f.isFile && isMatchingSidecar(f.name, baseFile, baseTitle)
            } ?: return null
            return runCatching {
                val text = LyricsParser.decodeTextBytes(match.readBytes())
                LyricsParser.parse(text, LyricsSource.SIDECAR_FILE, match.name)
            }.getOrNull()
        }

        // 2. Scoped-storage MediaStore sibling lookup for content:// audio URIs
        if (uri.scheme == "content") {
            queryMediaStoreSidecar(context, uri, baseTitle)?.let { return it }

            // 3. SAF DocumentFile fallback (e.g. external SD tree URI)
            runCatching {
                val doc = DocumentFile.fromSingleUri(context, uri)
                val audioName = doc?.name.orEmpty()
                val baseDoc = Formatters.stripExtension(audioName).lowercase(Locale.ROOT)
                val sibling = doc?.parentFile?.listFiles()?.firstOrNull { f ->
                    val name = f.name ?: return@firstOrNull false
                    isMatchingSidecar(name, baseDoc, baseTitle)
                } ?: return@runCatching null
                context.contentResolver.openInputStream(sibling.uri)?.use { stream ->
                    val text = LyricsParser.decodeTextBytes(stream.readBytes())
                    LyricsParser.parse(text, LyricsSource.SIDECAR_FILE, sibling.name ?: "Local .lrc")
                }
            }.getOrNull()?.let { return it }
        }
        return null
    }

    private fun queryMediaStoreSidecar(context: Context, audioUri: Uri, baseTitle: String): LyricsTrack? = runCatching {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        var relativePath: String? = null
        var displayName: String? = null
        context.contentResolver.query(
            audioUri,
            arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                relativePath = cursor.getString(0)
                displayName = cursor.getString(1)
            }
        }
        val folder = relativePath ?: return null
        val baseFile = displayName?.let { Formatters.stripExtension(it).lowercase(Locale.ROOT) }.orEmpty()
        val filesUri = MediaStore.Files.getContentUri("external")

        for (ext in lyricExtensions) {
            val exactCandidates = listOfNotNull(
                baseFile.takeIf { it.isNotBlank() }?.let { "$it.$ext" },
                baseTitle.takeIf { it.isNotBlank() && it != baseFile }?.let { "$it.$ext" }
            )
            // First try exact match (<base>.lrc), then language-tagged (<base>.<lang>.lrc)
            val prefixTargets = listOfNotNull(
                baseFile.takeIf { it.isNotBlank() },
                baseTitle.takeIf { it.isNotBlank() && it != baseFile }
            )
            val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND LOWER(${MediaStore.MediaColumns.DISPLAY_NAME}) LIKE ?"
            for (prefix in prefixTargets) {
                context.contentResolver.query(
                    filesUri,
                    arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                    selection,
                    arrayOf(folder, "${prefix}.%"),
                    null
                )?.use { cursor ->
                    var fallbackId: Long? = null
                    var fallbackName: String? = null
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(0)
                        val name = cursor.getString(1) ?: continue
                        if (!isMatchingSidecar(name, baseFile, baseTitle)) continue
                        if (Formatters.extensionOf(name).lowercase(Locale.ROOT) != ext) continue
                        if (name.lowercase(Locale.ROOT) in exactCandidates) {
                            val fileUri = ContentUris.withAppendedId(filesUri, id)
                            val track = context.contentResolver.openInputStream(fileUri)?.use { s ->
                                val raw = s.readBytes()
                                if (raw.size <= 2 * 1024 * 1024) {
                                    LyricsParser.parse(LyricsParser.decodeTextBytes(raw), LyricsSource.SIDECAR_FILE, name)
                                } else null
                            }
                            if (track != null) return track
                        } else if (fallbackId == null) {
                            fallbackId = id
                            fallbackName = name
                        }
                    }
                    if (fallbackId != null && fallbackName != null) {
                        val fileUri = ContentUris.withAppendedId(filesUri, fallbackId)
                        val track = context.contentResolver.openInputStream(fileUri)?.use { s ->
                            val raw = s.readBytes()
                            if (raw.size <= 2 * 1024 * 1024) {
                                LyricsParser.parse(LyricsParser.decodeTextBytes(raw), LyricsSource.SIDECAR_FILE, fallbackName)
                            } else null
                        }
                        if (track != null) return track
                    }
                }
            }
        }
        null
    }.getOrNull()

    private fun isMatchingSidecar(fileName: String, baseFile: String, baseTitle: String): Boolean {
        val ext = Formatters.extensionOf(fileName).lowercase(Locale.ROOT)
        if (ext !in lyricExtensions) return false
        val candidateBase = Formatters.stripExtension(fileName).lowercase(Locale.ROOT)
        return (baseFile.isNotBlank() && (candidateBase == baseFile || candidateBase.startsWith("$baseFile."))) ||
            (baseTitle.isNotBlank() && (candidateBase == baseTitle || candidateBase.startsWith("$baseTitle.")))
    }

    private fun cacheFileFor(context: Context, mediaUri: String): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(mediaUri.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(24)
        return File(File(context.cacheDir, "lyrics"), "$digest.lrc")
    }
}
