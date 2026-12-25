package com.ismartplayer.core.common.media

data class M3uEntry(
    val title: String,
    val url: String,
    val durationSeconds: Long = -1L,
    val group: String? = null,
    val logoUrl: String? = null
)

object M3uParser {
    private val durationRegex = Regex("""#EXTINF:(-?\d+)(?:\s+([^,]*))?,?(.*)""")
    private val attrRegex = Regex("([\\w-]+)=\"([^\"]*)\"")

    fun parse(content: String): List<M3uEntry> {
        val entries = mutableListOf<M3uEntry>()
        val lines = content.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        var pendingTitle: String? = null
        var pendingDuration = -1L
        var pendingGroup: String? = null
        var pendingLogo: String? = null

        for (line in lines) {
            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> continue
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val match = durationRegex.find(line)
                    if (match != null) {
                        pendingDuration = match.groupValues[1].toLongOrNull() ?: -1L
                        val attrsRaw = match.groupValues[2]
                        val attrs = attrRegex.findAll(attrsRaw).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                        pendingGroup = attrs["group-title"]?.takeIf { it.isNotBlank() }
                        pendingLogo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() }
                        pendingTitle = match.groupValues[3].trim().takeIf { it.isNotEmpty() }
                    }
                }
                line.startsWith("#") -> continue
                else -> {
                    val fallbackTitle = line.substringAfterLast('/')
                        .substringBefore('?')
                        .ifBlank { line }
                    entries.add(
                        M3uEntry(
                            title = pendingTitle ?: fallbackTitle,
                            url = line,
                            durationSeconds = pendingDuration,
                            group = pendingGroup,
                            logoUrl = pendingLogo
                        )
                    )
                    pendingTitle = null
                    pendingDuration = -1L
                    pendingGroup = null
                    pendingLogo = null
                }
            }
        }
        return entries
    }

    fun export(playlistName: String, entries: List<M3uEntry>): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#PLAYLIST:$playlistName")
        for (entry in entries) {
            val dur = if (entry.durationSeconds >= 0) entry.durationSeconds else -1
            val attrs = buildString {
                entry.group?.takeIf { it.isNotBlank() }?.let { append(" group-title=\"$it\"") }
                entry.logoUrl?.takeIf { it.isNotBlank() }?.let { append(" tvg-logo=\"$it\"") }
            }
            val safeTitle = entry.title.replace("\n", " ").replace("\r", " ")
            appendLine("#EXTINF:$dur$attrs,$safeTitle")
            appendLine(entry.url)
        }
    }
}
