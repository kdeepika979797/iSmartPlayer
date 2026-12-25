package com.ismartplayer.core.common.media

import com.ismartplayer.core.common.format.Formatters
import java.net.URI
import java.util.Locale

object MediaFormats {

    val VIDEO_EXTENSIONS: Set<String> = setOf(
        "mp4", "mkv", "avi", "mov", "webm", "flv", "ts", "m2ts", "mts",
        "m4v", "3gp", "3g2", "mpeg", "mpg", "vob", "wmv", "ogv", "asf", "divx", "f4v"
    )

    val AUDIO_EXTENSIONS: Set<String> = setOf(
        "mp3", "aac", "flac", "wav", "ogg", "oga", "opus", "m4a",
        "ac3", "eac3", "dts", "wma", "amr", "aiff", "mka", "ape", "wv"
    )

    val SUBTITLE_EXTENSIONS: Set<String> = setOf(
        "srt", "ass", "ssa", "vtt", "ttml", "xml", "dfxp"
    )

    val PLAYLIST_EXTENSIONS: Set<String> = setOf("m3u", "m3u8")

    val SUPPORTED_NETWORK_SCHEMES: Set<String> = setOf(
        "http", "https", "rtsp", "rtsps", "smb", "webdav", "webdavs", "ftp", "ftps"
    )

    fun isVideoFile(nameOrPath: String): Boolean =
        Formatters.extensionOf(nameOrPath) in VIDEO_EXTENSIONS

    fun isAudioFile(nameOrPath: String): Boolean =
        Formatters.extensionOf(nameOrPath) in AUDIO_EXTENSIONS

    fun isSubtitleFile(nameOrPath: String): Boolean =
        Formatters.extensionOf(nameOrPath) in SUBTITLE_EXTENSIONS

    fun isPlaylistFile(nameOrPath: String): Boolean =
        Formatters.extensionOf(nameOrPath) in PLAYLIST_EXTENSIONS

    fun subtitleMimeType(nameOrUri: String): String = when (Formatters.extensionOf(nameOrUri)) {
        "srt" -> "application/x-subrip"
        "ass", "ssa" -> "text/x-ssa"
        "vtt" -> "text/vtt"
        "ttml", "xml", "dfxp" -> "application/ttml+xml"
        else -> "application/x-subrip"
    }

    fun videoMimeType(nameOrUri: String): String = when (Formatters.extensionOf(nameOrUri)) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "webm" -> "video/webm"
        "flv", "f4v" -> "video/x-flv"
        "ts", "m2ts", "mts" -> "video/mp2t"
        "3gp", "3g2" -> "video/3gpp"
        "mpeg", "mpg" -> "video/mpeg"
        "vob" -> "video/x-ms-vob"
        "wmv", "asf" -> "video/x-ms-wmv"
        "m3u8" -> "application/x-mpegURL"
        "mpd" -> "application/dash+xml"
        else -> "video/*"
    }

    fun audioMimeType(nameOrUri: String): String = when (Formatters.extensionOf(nameOrUri)) {
        "mp3" -> "audio/mpeg"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        "ogg", "oga" -> "audio/ogg"
        "opus" -> "audio/opus"
        "m4a" -> "audio/mp4"
        "ac3" -> "audio/ac3"
        "eac3" -> "audio/eac3"
        "dts" -> "audio/vnd.dts"
        else -> "audio/*"
    }

    fun validateStreamUrl(rawUrl: String): UrlValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return UrlValidationResult.Invalid("URL cannot be empty")
        }
        if (trimmed.any { it == '\n' || it == '\r' }) {
            return UrlValidationResult.Invalid("URL contains invalid line breaks")
        }
        val uri = try {
            URI(trimmed)
        } catch (e: Exception) {
            return UrlValidationResult.Invalid("Malformed URL: ${e.message ?: "invalid syntax"}")
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
            ?: return UrlValidationResult.Invalid("URL must include a scheme (e.g. https://, rtsp://, smb://)")
        if (scheme !in SUPPORTED_NETWORK_SCHEMES) {
            return UrlValidationResult.Invalid("Unsupported protocol '$scheme'. Supported: HTTP, HTTPS, HLS, DASH, RTSP, SMB, WebDAV, FTP")
        }
        if (uri.host.isNullOrBlank()) {
            return UrlValidationResult.Invalid("URL is missing a host name")
        }
        val normalized = when (scheme) {
            "webdav" -> "http" + trimmed.removePrefix("webdav")
            "webdavs" -> "https" + trimmed.removePrefix("webdavs")
            else -> trimmed
        }
        return UrlValidationResult.Valid(normalizedUrl = normalized, protocol = scheme.uppercase(Locale.ROOT))
    }

    sealed interface UrlValidationResult {
        data class Valid(val normalizedUrl: String, val protocol: String) : UrlValidationResult
        data class Invalid(val reason: String) : UrlValidationResult
    }
}
