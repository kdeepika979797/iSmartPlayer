package com.ismartplayer.core.common.media

import com.ismartplayer.core.common.format.Formatters
import java.net.URI
import java.util.Locale

object MediaFormats {

    val VIDEO_EXTENSIONS: Set<String> = setOf(
        "mp4", "m4v", "mkv", "avi", "mov", "qt", "webm", "flv", "f4v",
        "ts", "m2ts", "mts", "m2t", "3gp", "3g2", "3gpp", "mpeg", "mpg", "mpe",
        "m2v", "m1v", "vob", "ifo", "wmv", "asf", "ogv", "ogg", "divx", "xvid",
        "rm", "rmvb", "mxf", "dv", "nut", "wtv", "drc", "trp", "tp", "y4m", "h264", "hevc"
    )

    val AUDIO_EXTENSIONS: Set<String> = setOf(
        "mp3", "mp2", "mp1", "aac", "adts", "flac", "wav", "wave", "ogg", "oga",
        "opus", "spx", "m4a", "m4b", "m4p", "alac", "ac3", "eac3", "ec3", "dts",
        "dtshd", "truehd", "thd", "mlp", "wma", "amr", "awb", "aiff", "aif", "aifc",
        "mka", "ape", "wv", "mpc", "au", "snd", "voc", "ra", "ram", "tta", "tak",
        "dsf", "dff", "caf", "gsm", "pcm", "mid", "midi"
    )

    val SUBTITLE_EXTENSIONS: Set<String> = setOf(
        "srt", "ass", "ssa", "vtt", "ttml", "xml", "dfxp", "sub", "idx", "sup", "smi", "sami", "lrc"
    )

    val PLAYLIST_EXTENSIONS: Set<String> = setOf("m3u", "m3u8", "pls", "xspf")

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
        "sub" -> "text/x-microdvd"
        else -> "application/x-subrip"
    }

    fun videoMimeType(nameOrUri: String): String = when (Formatters.extensionOf(nameOrUri)) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "avi", "divx", "xvid" -> "video/x-msvideo"
        "mov", "qt" -> "video/quicktime"
        "webm" -> "video/webm"
        "flv", "f4v" -> "video/x-flv"
        "ts", "m2ts", "mts", "m2t", "tp", "trp" -> "video/mp2t"
        "3gp", "3g2", "3gpp" -> "video/3gpp"
        "mpeg", "mpg", "mpe", "m2v", "m1v" -> "video/mpeg"
        "vob" -> "video/x-ms-vob"
        "wmv", "asf" -> "video/x-ms-wmv"
        "ogv" -> "video/ogg"
        "rm", "rmvb" -> "application/vnd.rn-realmedia-vbr"
        "mxf" -> "application/mxf"
        "m3u8" -> "application/x-mpegURL"
        "mpd" -> "application/dash+xml"
        "ism" -> "application/vnd.ms-sstr+xml"
        else -> "video/*"
    }

    fun audioMimeType(nameOrUri: String): String = when (Formatters.extensionOf(nameOrUri)) {
        "mp3", "mp2", "mp1" -> "audio/mpeg"
        "aac", "adts" -> "audio/aac"
        "flac" -> "audio/flac"
        "wav", "wave" -> "audio/wav"
        "ogg", "oga", "spx" -> "audio/ogg"
        "opus" -> "audio/opus"
        "m4a", "m4b", "m4p" -> "audio/mp4"
        "alac" -> "audio/alac"
        "ac3" -> "audio/ac3"
        "eac3", "ec3" -> "audio/eac3"
        "dts", "dtshd" -> "audio/vnd.dts"
        "truehd", "thd", "mlp", "mmlp" -> "audio/true-hd"
        "wma" -> "audio/x-ms-wma"
        "amr" -> "audio/amr"
        "awb" -> "audio/amr-wb"
        "aiff", "aif", "aifc" -> "audio/aiff"
        "mka" -> "audio/x-matroska"
        "ape" -> "audio/x-ape"
        "wv" -> "audio/x-wavpack"
        else -> "audio/*"
    }

    fun isRemoteStreamUri(uri: String?): Boolean {
        if (uri.isNullOrBlank()) return false
        val scheme = uri.substringBefore("://", "").lowercase(Locale.ROOT)
        return scheme in SUPPORTED_NETWORK_SCHEMES
    }

    fun isHlsStreamUri(uri: String, mimeType: String? = null): Boolean {
        val ext = Formatters.extensionOf(uri)
        val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        return ext == "m3u8" || mime.contains("mpegurl") || mime.contains("vnd.apple.mpegurl")
    }

    fun isDashStreamUri(uri: String, mimeType: String? = null): Boolean {
        val ext = Formatters.extensionOf(uri)
        val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        return ext == "mpd" || mime.contains("dash+xml")
    }

    fun isRtspStreamUri(uri: String): Boolean {
        val scheme = uri.substringBefore("://", "").lowercase(Locale.ROOT)
        return scheme == "rtsp" || scheme == "rtsps"
    }

    fun extensionForMimeType(mimeType: String?): String = when (mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)) {
        "video/mp4" -> "mp4"
        "video/x-matroska" -> "mkv"
        "video/webm" -> "webm"
        "video/x-msvideo" -> "avi"
        "video/quicktime" -> "mov"
        "video/x-flv" -> "flv"
        "video/mp2t" -> "ts"
        "video/3gpp" -> "3gp"
        "video/mpeg" -> "mpeg"
        "video/x-ms-wmv" -> "wmv"
        "video/ogg" -> "ogv"
        "application/x-mpegurl", "application/vnd.apple.mpegurl" -> "ts"
        "audio/mpeg" -> "mp3"
        "audio/aac" -> "aac"
        "audio/flac" -> "flac"
        "audio/wav", "audio/x-wav" -> "wav"
        "audio/ogg" -> "ogg"
        "audio/opus" -> "opus"
        "audio/mp4", "audio/x-m4a" -> "m4a"
        "audio/ac3" -> "ac3"
        "audio/eac3" -> "eac3"
        "audio/vnd.dts" -> "dts"
        else -> ""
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
