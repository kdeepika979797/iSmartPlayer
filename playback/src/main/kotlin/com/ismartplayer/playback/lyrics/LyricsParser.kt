package com.ismartplayer.playback.lyrics

import java.nio.charset.Charset

/**
 * Pure-Kotlin LRC and plain-text lyrics parser supporting:
 * - `[mm:ss.xx]`, `[mm:ss.xxx]`, `[mm:ss:xx]`, and `[mm:ss]` timestamps
 * - Multi-timestamp lines (e.g. `[00:12.00][01:05.50]Chorus`)
 * - `[offset:+/-ms]` LRC timing tag
 * - UTF-8 BOM stripping, CRLF normalization, and plain unsynced fallback
 */
object LyricsParser {

    private val timestampRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val offsetTagRegex = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)
    private val metaTagRegex = Regex("""^\[(?:ar|ti|al|au|by|length|re|ve|id|la|tool|#):.*]$""", RegexOption.IGNORE_CASE)

    fun parse(
        rawContent: String,
        source: LyricsSource,
        sourceLabel: String = source.displayLabel
    ): LyricsTrack? {
        val cleaned = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        if (cleaned.isEmpty()) return null

        val rawLines = cleaned.split('\n')
        var lrcOffsetMs = 0L
        val syncedEntries = mutableListOf<LyricLine>()

        for (raw in rawLines) {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) continue

            offsetTagRegex.matchEntire(trimmed)?.let { match ->
                lrcOffsetMs = match.groupValues[1].toLongOrNull() ?: 0L
                continue
            }

            val matches = timestampRegex.findAll(trimmed).toList()
            if (matches.isEmpty()) continue

            // Text after the last leading timestamp group
            var textStart = 0
            val timestamps = mutableListOf<Long>()
            for (m in matches) {
                if (m.range.first == textStart || trimmed.substring(textStart, m.range.first).isBlank()) {
                    val mins = m.groupValues[1].toLongOrNull() ?: continue
                    val secs = m.groupValues[2].toLongOrNull() ?: continue
                    val fracRaw = m.groupValues[3]
                    val millis = when (fracRaw.length) {
                        0 -> 0L
                        1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                        else -> fracRaw.take(3).toLongOrNull() ?: 0L
                    }
                    timestamps.add((mins * 60_000L + secs * 1_000L + millis - lrcOffsetMs).coerceAtLeast(0L))
                    textStart = m.range.last + 1
                } else {
                    break
                }
            }

            if (timestamps.isEmpty()) continue
            val text = trimmed.substring(textStart).trim()
            timestamps.forEach { ts ->
                syncedEntries.add(LyricLine(timeMs = ts, text = text))
            }
        }

        if (syncedEntries.isNotEmpty()) {
            // Sort stably by timestamp and trim trailing empty instrumental markers
            val sorted = syncedEntries.sortedBy { it.timeMs ?: 0L }.toMutableList()
            while (sorted.isNotEmpty() && sorted.last().text.isBlank()) {
                sorted.removeAt(sorted.lastIndex)
            }
            // Collapse consecutive blank markers and drop leading blank markers
            val normalized = mutableListOf<LyricLine>()
            for (entry in sorted) {
                if (entry.text.isBlank()) {
                    if (normalized.isNotEmpty() && normalized.last().text.isNotBlank()) {
                        normalized.add(entry)
                    }
                } else {
                    normalized.add(entry)
                }
            }
            if (normalized.isNotEmpty()) {
                return LyricsTrack(
                    lines = normalized,
                    isSynced = true,
                    source = source,
                    sourceLabel = sourceLabel,
                    rawText = cleaned
                )
            }
        }

        // Plain unsynced lyrics fallback
        val plainLines = rawLines
            .map { it.trim() }
            .filterNot { metaTagRegex.matches(it) || offsetTagRegex.matches(it) }
            .dropWhile { it.isBlank() }
            .dropLastWhile { it.isBlank() }
            .map { LyricLine(timeMs = null, text = it) }

        if (plainLines.none { it.text.isNotBlank() }) return null
        return LyricsTrack(
            lines = plainLines,
            isSynced = false,
            source = source,
            sourceLabel = sourceLabel,
            rawText = cleaned
        )
    }

    /**
     * Decodes raw text bytes using BOM detection first, then valid UTF-8, falling back to ISO-8859-1.
     */
    fun decodeTextBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }
        return if (isValidUtf8(bytes)) {
            String(bytes, Charsets.UTF_8)
        } else {
            String(bytes, Charset.forName("windows-1252"))
        }
    }

    private fun isValidUtf8(bytes: ByteArray): Boolean {
        var i = 0
        while (i < bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            when {
                b <= 0x7F -> i++
                b in 0xC2..0xDF -> {
                    if (i + 1 >= bytes.size || (bytes[i + 1].toInt() and 0xC0) != 0x80) return false
                    i += 2
                }
                b in 0xE0..0xEF -> {
                    if (i + 2 >= bytes.size ||
                        (bytes[i + 1].toInt() and 0xC0) != 0x80 ||
                        (bytes[i + 2].toInt() and 0xC0) != 0x80
                    ) return false
                    i += 3
                }
                b in 0xF0..0xF4 -> {
                    if (i + 3 >= bytes.size ||
                        (bytes[i + 1].toInt() and 0xC0) != 0x80 ||
                        (bytes[i + 2].toInt() and 0xC0) != 0x80 ||
                        (bytes[i + 3].toInt() and 0xC0) != 0x80
                    ) return false
                    i += 4
                }
                else -> return false
            }
        }
        return true
    }
}
