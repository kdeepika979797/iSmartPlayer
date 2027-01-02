package com.ismartplayer.playback.subtitle

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.media.MediaFormats
import java.io.File
import java.nio.charset.Charset
import java.util.Locale

data class ExternalSubtitleFile(
    val uri: String,
    val displayName: String,
    val formatLabel: String,
    val mimeType: String
)

object SubtitleEngine {

    val SUPPORTED_ENCODINGS = listOf(
        "UTF-8", "UTF-16", "ISO-8859-1", "windows-1252",
        "windows-1256", "Shift_JIS", "GB18030", "Big5", "EUC-KR", "KOI8-R"
    )

    private val srtTimestampRegex = Regex("""(\d{2}):(\d{2}):(\d{2}),(\d{3})\s*-->\s*(\d{2}):(\d{2}):(\d{2}),(\d{3})""")
    private val vttTimestampRegex = Regex("""(\d{2}):(\d{2}):(\d{2})\.(\d{3})\s*-->\s*(\d{2}):(\d{2}):(\d{2})\.(\d{3})""")

    fun normalizeSubtitleKey(uriOrPath: String): String {
        val trimmed = uriOrPath.trim()
        return if (trimmed.startsWith("file://")) {
            runCatching { Uri.parse(trimmed).path }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: trimmed.removePrefix("file://")
        } else {
            trimmed
        }
    }

    /**
     * Converts an external subtitle stream into a UTF-8 cached copy and applies an optional
     * timestamp shift (ms) for real-time SRT/VTT synchronization.
     */
    fun prepareSubtitleFile(
        context: Context,
        sourceUriString: String,
        encodingName: String = "UTF-8",
        delayMs: Long = 0L,
        formatHint: String? = null
    ): File {
        val cacheDir = File(context.cacheDir, "subtitles").apply { mkdirs() }
        val ext = Formatters.extensionOf(sourceUriString)
            .ifBlank { formatHint?.let { Formatters.extensionOf(it) }.orEmpty() }
            .ifBlank { "srt" }
        val charset = runCatching { Charset.forName(encodingName) }.getOrDefault(Charsets.UTF_8)
        val uri = Uri.parse(sourceUriString)
        val rawBytes = if (uri.scheme == "file" || sourceUriString.startsWith("/")) {
            File(uri.path ?: sourceUriString).readBytes()
        } else {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read subtitle file")
        }
        val text = String(rawBytes, charset)
        val shifted = if (delayMs == 0L) {
            text
        } else {
            when (ext) {
                "srt" -> shiftSrtTimestamps(text, delayMs)
                "vtt" -> shiftVttTimestamps(text, delayMs)
                else -> text
            }
        }
        val cacheKey = "${normalizeSubtitleKey(sourceUriString)}|$encodingName|$delayMs".hashCode().toUInt().toString(16)
        val outFile = File(cacheDir, "sub_${cacheKey}.$ext")
        outFile.writeText(shifted, Charsets.UTF_8)
        return outFile
    }

    fun shiftSrtTimestamps(content: String, delayMs: Long): String =
        srtTimestampRegex.replace(content) { m ->
            val start = toMs(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4]) + delayMs
            val end = toMs(m.groupValues[5], m.groupValues[6], m.groupValues[7], m.groupValues[8]) + delayMs
            "${formatSrtMs(start.coerceAtLeast(0L))} --> ${formatSrtMs(end.coerceAtLeast(0L))}"
        }

    fun shiftVttTimestamps(content: String, delayMs: Long): String =
        vttTimestampRegex.replace(content) { m ->
            val start = toMs(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4]) + delayMs
            val end = toMs(m.groupValues[5], m.groupValues[6], m.groupValues[7], m.groupValues[8]) + delayMs
            "${formatVttMs(start.coerceAtLeast(0L))} --> ${formatVttMs(end.coerceAtLeast(0L))}"
        }

    fun detectExternalSubtitlesNear(context: Context, videoUriString: String, videoFileName: String): List<ExternalSubtitleFile> {
        val baseName = Formatters.stripExtension(videoFileName).lowercase(Locale.ROOT)
        val results = mutableListOf<ExternalSubtitleFile>()

        // Check local app downloaded subtitles first
        val dlDir = File(context.filesDir, "downloaded_subtitles")
        if (dlDir.exists()) {
            dlDir.listFiles()?.forEach { f ->
                if (MediaFormats.isSubtitleFile(f.name) && f.name.lowercase(Locale.ROOT).contains(baseName)) {
                    results.add(
                        ExternalSubtitleFile(
                            uri = Uri.fromFile(f).toString(),
                            displayName = f.name,
                            formatLabel = Formatters.extensionOf(f.name).uppercase(Locale.ROOT),
                            mimeType = MediaFormats.subtitleMimeType(f.name)
                        )
                    )
                }
            }
        }

        // Check sibling files if video is a file:// path
        val uri = Uri.parse(videoUriString)
        if (uri.scheme == "file") {
            val parent = File(uri.path ?: "").parentFile
            parent?.listFiles()?.forEach { f ->
                val nameLower = f.name.lowercase(Locale.ROOT)
                if (MediaFormats.isSubtitleFile(f.name) && Formatters.stripExtension(nameLower).startsWith(baseName)) {
                    results.add(
                        ExternalSubtitleFile(
                            uri = Uri.fromFile(f).toString(),
                            displayName = f.name,
                            formatLabel = Formatters.extensionOf(f.name).uppercase(Locale.ROOT),
                            mimeType = MediaFormats.subtitleMimeType(f.name)
                        )
                    )
                }
            }
        } else if (uri.scheme == "content") {
            // Scoped-storage MediaStore sibling lookup (finds Movie.srt, Movie.en.srt, etc.)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                runCatching {
                    var relativePath: String? = null
                    var displayName: String? = null
                    context.contentResolver.query(
                        uri,
                        arrayOf(
                            android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                            android.provider.MediaStore.MediaColumns.DISPLAY_NAME
                        ),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            relativePath = cursor.getString(0)
                            displayName = cursor.getString(1)
                        }
                    }
                    val folder = relativePath
                    val fileBase = displayName?.let { Formatters.stripExtension(it).lowercase(Locale.ROOT) }.orEmpty()
                    val matchBase = fileBase.ifBlank { baseName }
                    if (!folder.isNullOrBlank() && matchBase.isNotBlank()) {
                        val filesUri = android.provider.MediaStore.Files.getContentUri("external")
                        context.contentResolver.query(
                            filesUri,
                            arrayOf(
                                android.provider.MediaStore.MediaColumns._ID,
                                android.provider.MediaStore.MediaColumns.DISPLAY_NAME
                            ),
                            "${android.provider.MediaStore.MediaColumns.RELATIVE_PATH} = ? AND LOWER(${android.provider.MediaColumns.DISPLAY_NAME}) LIKE ?",
                            arrayOf(folder, "${matchBase}%"),
                            null
                        )?.use { cursor ->
                            while (cursor.moveToNext()) {
                                val id = cursor.getLong(0)
                                val name = cursor.getString(1) ?: continue
                                if (MediaFormats.isSubtitleFile(name) &&
                                    Formatters.stripExtension(name.lowercase(Locale.ROOT)).startsWith(matchBase)
                                ) {
                                    results.add(
                                        ExternalSubtitleFile(
                                            uri = android.content.ContentUris.withAppendedId(filesUri, id).toString(),
                                            displayName = name,
                                            formatLabel = Formatters.extensionOf(name).uppercase(Locale.ROOT),
                                            mimeType = MediaFormats.subtitleMimeType(name)
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
            runCatching {
                val doc = DocumentFile.fromSingleUri(context, uri)
                val parent = doc?.parentFile
                parent?.listFiles()?.forEach { sibling ->
                    val name = sibling.name ?: return@forEach
                    if (MediaFormats.isSubtitleFile(name) && Formatters.stripExtension(name.lowercase(Locale.ROOT)).startsWith(baseName)) {
                        results.add(
                            ExternalSubtitleFile(
                                uri = sibling.uri.toString(),
                                displayName = name,
                                formatLabel = Formatters.extensionOf(name).uppercase(Locale.ROOT),
                                mimeType = MediaFormats.subtitleMimeType(name)
                            )
                        )
                    }
                }
            }
        }

        return results.distinctBy { it.uri }
    }

    private fun toMs(h: String, m: String, s: String, ms: String): Long =
        (h.toLong() * 3600L + m.toLong() * 60L + s.toLong()) * 1000L + ms.toLong()

    private fun formatSrtMs(totalMs: Long): String {
        val h = totalMs / 3_600_000L
        val m = (totalMs % 3_600_000L) / 60_000L
        val s = (totalMs % 60_000L) / 1_000L
        val ms = totalMs % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, ms)
    }

    private fun formatVttMs(totalMs: Long): String {
        val h = totalMs / 3_600_000L
        val m = (totalMs % 3_600_000L) / 60_000L
        val s = (totalMs % 60_000L) / 1_000L
        val ms = totalMs % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d.%03d", h, m, s, ms)
    }
}
