package com.ismartplayer.core.asr

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File

/**
 * Outcome of persisting a generated `.srt` subtitle or `.lrc` lyrics file.
 */
data class SavedSidecarFile(
    val uriString: String,
    val displayName: String,
    val locationLabel: String,
    val savedBesideSource: Boolean
)

/**
 * Saves generated `.srt` and `.lrc` files next to the source media item whenever permitted by
 * Android storage rules:
 * 1. Direct sibling file (`<base>.<lang>.<ext>`) for `file://` paths or writable directories.
 * 2. Scoped-storage `MediaStore.Files` insert/overwrite using the source's `RELATIVE_PATH` (API 29+).
 * 3. Graceful fallback to app-private `filesDir` when the source is remote or read-only.
 */
object AsrSidecarWriter {

    private val illegalFileChars = Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]+")

    fun buildSidecarFileName(
        sourceName: String,
        safeLang: String,
        extension: String,
        fallbackHash: String = "media"
    ): String {
        val raw = sourceName.trim()
        val withoutExt = raw.substringBeforeLast('.', raw)
        val cleanBase = withoutExt
            .replace(illegalFileChars, "_")
            .trim()
            .trim('.')
            .take(120)
            .ifBlank { fallbackHash }
        val cleanLang = safeLang.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "auto" }
        val cleanExt = extension.trimStart('.').lowercase().ifBlank { "srt" }
        return "${cleanBase}.${cleanLang}.${cleanExt}"
    }

    fun writeSidecar(
        context: Context,
        mediaUriString: String,
        mediaTitle: String,
        safeLang: String,
        extension: String,
        fallbackSubDir: String,
        content: String
    ): SavedSidecarFile {
        val hash = mediaUriString.hashCode().toUInt().toString(16)
        val uri = runCatching { Uri.parse(mediaUriString) }.getOrNull()
        val isLocalFile = uri != null && (uri.scheme == "file" || mediaUriString.startsWith("/"))
        val isContent = uri != null && uri.scheme == "content"

        // Resolve source display name, parent folder path, and MediaStore relative path.
        var sourceDisplayName: String? = null
        var sourceDataPath: String? = null
        var sourceRelativePath: String? = null
        var sourceVolumeName: String? = null

        if (isLocalFile && uri != null) {
            val f = File(uri.path ?: mediaUriString)
            sourceDisplayName = f.name
            sourceDataPath = f.absolutePath
        } else if (isContent && uri != null) {
            val projection = buildList {
                add(MediaStore.MediaColumns.DISPLAY_NAME)
                @Suppress("DEPRECATION")
                add(MediaStore.MediaColumns.DATA)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.MediaColumns.RELATIVE_PATH)
                    add(MediaStore.MediaColumns.VOLUME_NAME)
                }
            }.toTypedArray()

            runCatching {
                context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                        @Suppress("DEPRECATION")
                        val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                        if (nameIdx >= 0) sourceDisplayName = cursor.getString(nameIdx)
                        if (dataIdx >= 0) sourceDataPath = cursor.getString(dataIdx)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val relIdx = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                            val volIdx = cursor.getColumnIndex(MediaStore.MediaColumns.VOLUME_NAME)
                            if (relIdx >= 0) sourceRelativePath = cursor.getString(relIdx)
                            if (volIdx >= 0) sourceVolumeName = cursor.getString(volIdx)
                        }
                    }
                }
            }
        }

        val targetName = buildSidecarFileName(
            sourceName = sourceDisplayName?.takeIf { it.isNotBlank() } ?: mediaTitle,
            safeLang = safeLang,
            extension = extension,
            fallbackHash = hash
        )

        // Strategy 1: Direct sibling file write (file:// paths, API 26-28, or writable dirs).
        val parentDir = sourceDataPath?.takeIf { it.isNotBlank() }?.let { File(it).parentFile }
        if (parentDir != null) {
            val directAttempt = runCatching {
                if (parentDir.exists() && parentDir.canWrite()) {
                    val outFile = File(parentDir, targetName)
                    outFile.writeText(content, Charsets.UTF_8)
                    if (outFile.exists() && outFile.length() > 0L) {
                        SavedSidecarFile(
                            uriString = Uri.fromFile(outFile).toString(),
                            displayName = outFile.name,
                            locationLabel = sourceRelativePath?.trimEnd('/')?.takeIf { it.isNotBlank() }
                                ?: parentDir.absolutePath,
                            savedBesideSource = true
                        )
                    } else null
                } else null
            }.getOrNull()
            if (directAttempt != null) return directAttempt
        }

        // Strategy 2: Android 10+ Scoped Storage MediaStore.Files in the exact same RELATIVE_PATH.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isContent && !sourceRelativePath.isNullOrBlank()) {
            val relPath = if (sourceRelativePath!!.endsWith("/")) sourceRelativePath!! else "$sourceRelativePath/"
            val mediaStoreAttempt = writeViaMediaStore(
                context = context,
                volumeName = sourceVolumeName ?: MediaStore.VOLUME_EXTERNAL_PRIMARY,
                relativePath = relPath,
                displayName = targetName,
                extension = extension,
                content = content
            )
            if (mediaStoreAttempt != null) return mediaStoreAttempt
        }

        // Strategy 3: App-private fallback (remote streams or read-only scoped storage / SD card).
        val outDir = File(context.filesDir, fallbackSubDir).apply { mkdirs() }
        val fallbackFile = File(outDir, "${hash}_${safeLang}.${extension.trimStart('.')}")
        fallbackFile.writeText(content, Charsets.UTF_8)
        return SavedSidecarFile(
            uriString = Uri.fromFile(fallbackFile).toString(),
            displayName = fallbackFile.name,
            locationLabel = "app storage ($fallbackSubDir)",
            savedBesideSource = false
        )
    }

    private fun writeViaMediaStore(
        context: Context,
        volumeName: String,
        relativePath: String,
        displayName: String,
        extension: String,
        content: String
    ): SavedSidecarFile? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val resolver = context.contentResolver
        val collection = runCatching {
            MediaStore.Files.getContentUri(volumeName)
        }.getOrElse {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val bytes = content.toByteArray(Charsets.UTF_8)

        // Overwrite existing sidecar with the exact same name if this app owns it.
        runCatching {
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND LOWER(${MediaStore.MediaColumns.DISPLAY_NAME}) = ?",
                arrayOf(relativePath, displayName.lowercase()),
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val existingUri = Uri.withAppendedPath(collection, cursor.getLong(0).toString())
                    resolver.openOutputStream(existingUri, "wt")?.use { out ->
                        out.write(bytes)
                        out.flush()
                    }
                    return SavedSidecarFile(
                        uriString = existingUri.toString(),
                        displayName = displayName,
                        locationLabel = relativePath.trimEnd('/'),
                        savedBesideSource = true
                    )
                }
            }
        }

        // Insert a new MediaStore row; prefer application/x-subrip for .srt and octet-stream for .lrc
        // so Android does not force a ".txt" suffix onto the filename.
        val preferredMime = if (extension.equals("srt", ignoreCase = true)) {
            "application/x-subrip"
        } else {
            "application/octet-stream"
        }
        val mimeCandidates = listOf(preferredMime, "application/octet-stream").distinct()

        for (mime in mimeCandidates) {
            var insertedUri: Uri? = null
            val attempt = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val newUri = resolver.insert(collection, values) ?: return@runCatching null
                insertedUri = newUri
                resolver.openOutputStream(newUri, "w")?.use { out ->
                    out.write(bytes)
                    out.flush()
                } ?: error("Output stream null")
                val doneValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(newUri, doneValues, null, null)
                SavedSidecarFile(
                    uriString = newUri.toString(),
                    displayName = displayName,
                    locationLabel = relativePath.trimEnd('/'),
                    savedBesideSource = true
                )
            }.getOrNull()
            if (attempt != null) return attempt
            insertedUri?.let { runCatching { resolver.delete(it, null, null) } }
        }
        return null
    }
}
