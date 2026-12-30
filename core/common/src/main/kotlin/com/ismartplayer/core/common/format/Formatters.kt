package com.ismartplayer.core.common.format

import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object Formatters {

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "0:00"
        val totalSeconds = durationMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatSeekDelta(deltaMs: Long): String {
        val sign = if (deltaMs >= 0) "+" else "-"
        val abs = kotlin.math.abs(deltaMs)
        return "$sign${formatDuration(abs)}"
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) {
            "$bytes B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[digitGroups])
        }
    }

    fun formatBitrate(bps: Int): String {
        if (bps <= 0) return "Unknown"
        return when {
            bps >= 1_000_000 -> String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0)
            bps >= 1_000 -> String.format(Locale.US, "%d kbps", bps / 1_000)
            else -> "$bps bps"
        }
    }

    fun formatResolutionLabel(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return ""
        val maxDim = maxOf(width, height)
        val minDim = minOf(width, height)
        return when {
            maxDim >= 7680 || minDim >= 4320 -> "8K"
            maxDim >= 3840 || minDim >= 2160 -> "4K"
            maxDim >= 2560 || minDim >= 1440 -> "1440p"
            maxDim >= 1920 || minDim >= 1080 -> "1080p"
            maxDim >= 1280 || minDim >= 720 -> "720p"
            maxDim >= 854 || minDim >= 480 -> "480p"
            minDim >= 360 -> "360p"
            else -> "${width}×${height}"
        }
    }

    fun formatSpeed(speed: Float): String {
        return if (speed % 1.0f == 0.0f) {
            String.format(Locale.US, "%.1fx", speed)
        } else if ((speed * 10f) % 1.0f == 0.0f) {
            String.format(Locale.US, "%.1fx", speed)
        } else {
            String.format(Locale.US, "%.2fx", speed)
        }
    }

    fun formatDelayMs(delayMs: Long): String {
        val sign = if (delayMs > 0) "+" else ""
        return "${sign}${delayMs} ms"
    }

    fun sanitizeFileName(name: String): String {
        val trimmed = name.trim()
        val replaced = trimmed.replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_")
        return replaced.ifBlank { "media_file" }
    }

    fun stripExtension(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) fileName.substring(0, dot) else fileName
    }

    fun extensionOf(fileNameOrPath: String): String {
        val clean = fileNameOrPath.substringBefore('?').substringBefore('#')
        val slash = clean.lastIndexOf('/')
        val name = if (slash >= 0) clean.substring(slash + 1) else clean
        val dot = name.lastIndexOf('.')
        return if (dot >= 0 && dot < name.lastIndex) name.substring(dot + 1).lowercase(Locale.ROOT) else ""
    }

    data class EpisodeHint(
        val query: String,
        val season: Int? = null,
        val episode: Int? = null
    )

    private val sxeRegex = Regex(
        """(?:^|[\s._\-\[(])S(\d{1,2})[\s._\-]*E(\d{1,3})(?:$|[\s._\-\])])""",
        RegexOption.IGNORE_CASE
    )
    private val seasonEpRegex = Regex(
        """(?:^|[\s._\-\[(])Season[\s._\-]*(\d{1,2})[\s._\-]*(?:Episode|Ep)[\s._\-]*(\d{1,3})(?:$|[\s._\-\])])""",
        RegexOption.IGNORE_CASE
    )
    private val xFormatRegex = Regex(
        """(?:^|[\s._\-\[(])(\d{1,2})[xX](\d{2,3})(?:$|[\s._\-\])])"""
    )

    /**
     * Extracts show title, season, and episode numbers from common media names
     * (e.g. "Breaking.Bad.S02E05.1080p.mkv", "Show 1x02", "Show Season 1 Episode 3").
     */
    fun parseEpisodeHint(rawTitle: String): EpisodeHint {
        val base = stripExtension(rawTitle.trim())
        val match = sxeRegex.find(base)
            ?: seasonEpRegex.find(base)
            ?: xFormatRegex.find(base)
            ?: return EpisodeHint(query = rawTitle.trim())

        val season = match.groupValues[1].toIntOrNull()?.takeIf { it > 0 }
        val episode = match.groupValues[2].toIntOrNull()?.takeIf { it > 0 }
        if (season == null && episode == null) {
            return EpisodeHint(query = rawTitle.trim())
        }

        val prefix = base.substring(0, match.range.first)
            .replace(Regex("""[._]+"""), " ")
            .trim(' ', '-', '[', ']', '(', ')')
        val fallback = base.replace(Regex("""[._]+"""), " ").trim()
        return EpisodeHint(
            query = prefix.ifBlank { fallback },
            season = season,
            episode = episode
        )
    }
}
