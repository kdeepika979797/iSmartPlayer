package com.ismartplayer.playback.lyrics

enum class LyricsSource(val displayLabel: String) {
    EMBEDDED("Embedded"),
    SIDECAR_FILE("Local .lrc"),
    MANUAL_FILE("Loaded file"),
    ONLINE_LRCLIB("LRCLIB")
}

data class LyricLine(
    val timeMs: Long?,
    val text: String
)

data class LyricsTrack(
    val lines: List<LyricLine>,
    val isSynced: Boolean,
    val source: LyricsSource,
    val sourceLabel: String = source.displayLabel,
    val rawText: String = ""
) {
    /**
     * Returns the index of the lyric line active at [positionMs] (with optional user [offsetMs]),
     * or -1 if the lyrics are unsynced, empty, or playback is before the first timestamp.
     */
    fun activeLineIndex(positionMs: Long, offsetMs: Long = 0L): Int {
        if (!isSynced || lines.isEmpty()) return -1
        val target = (positionMs + offsetMs).coerceAtLeast(0L)
        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val t = lines[mid].timeMs ?: Long.MAX_VALUE
            if (t <= target) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }
}
