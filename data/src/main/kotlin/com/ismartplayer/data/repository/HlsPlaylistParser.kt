package com.ismartplayer.data.repository

import java.net.URI

data class HlsSegment(
    val url: String,
    val keyUrl: String? = null,
    val keyIvHex: String? = null,
    val sequenceNumber: Long = 0L,
    val durationSec: Double = 0.0
)

data class HlsAudioRendition(
    val groupId: String,
    val name: String,
    val language: String = "",
    val url: String? = null,
    val isDefault: Boolean = false,
    val isAutoSelect: Boolean = false
)

data class HlsVariant(
    val url: String,
    val bandwidthBps: Long = 0L,
    val resolution: String = "",
    val codecs: String = "",
    val label: String = "",
    val audioGroupId: String = "",
    val audioUrl: String? = null
) {
    val isAudioOnly: Boolean
        get() = resolution.isBlank() && isAudioOnlyCodecs(codecs)
}

data class HlsMediaPlaylist(
    val isMaster: Boolean,
    val bestVariantUrl: String? = null,
    val variants: List<HlsVariant> = emptyList(),
    val audioRenditions: List<HlsAudioRendition> = emptyList(),
    val defaultAudioUrl: String? = null,
    val isLive: Boolean = false,
    val isDrmProtected: Boolean = false,
    val initSegmentUrl: String? = null,
    val segments: List<HlsSegment> = emptyList()
) {
    fun bestVideoVariant(): HlsVariant? =
        variants.firstOrNull { !it.isAudioOnly } ?: variants.firstOrNull()
}

private val AUDIO_CODEC_PREFIXES = listOf("mp4a", "ac-3", "ec-3", "ac-4", "opus", "vorbis", "flac", "mp3", "alac", "dts")
private val VIDEO_CODEC_PREFIXES = listOf("avc", "hvc", "hev", "av01", "vp08", "vp8", "vp09", "vp9", "mp4v", "dvh", "dva")

private fun isAudioOnlyCodecs(codecs: String): Boolean {
    if (codecs.isBlank()) return false
    val parts = codecs.lowercase(java.util.Locale.ROOT)
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    if (parts.isEmpty()) return false
    val hasAudio = parts.any { p -> AUDIO_CODEC_PREFIXES.any { p.startsWith(it) } }
    val hasVideo = parts.any { p -> VIDEO_CODEC_PREFIXES.any { p.startsWith(it) } }
    return hasAudio && !hasVideo
}

object HlsPlaylistParser {

    fun parse(playlistText: String, baseUrl: String): HlsMediaPlaylist {
        val lines = playlistText.removePrefix("\uFEFF").lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (lines.any { it.startsWith("#EXT-X-STREAM-INF:") }) {
            val audioRenditions = parseAudioRenditions(lines, baseUrl)
            val variants = parseMasterVariants(lines, baseUrl, audioRenditions)
            val defaultAudioUrl = pickBestAudioUrl(audioRenditions.filter { !it.url.isNullOrBlank() })
            val bestVideo = variants.firstOrNull { !it.isAudioOnly } ?: variants.firstOrNull()
            return HlsMediaPlaylist(
                isMaster = true,
                bestVariantUrl = bestVideo?.url,
                variants = variants,
                audioRenditions = audioRenditions,
                defaultAudioUrl = defaultAudioUrl
            )
        }

        val isLive = lines.none { it == "#EXT-X-ENDLIST" }
        var isDrm = false
        var sequence = 0L
        var pendingDurationSec = 0.0
        var currentKeyUrl: String? = null
        var currentKeyIvHex: String? = null
        var initSegmentUrl: String? = null
        val segments = mutableListOf<HlsSegment>()

        for (line in lines) {
            when {
                line.startsWith("#EXTINF:") -> {
                    pendingDurationSec = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                }
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    sequence = line.substringAfter(':').trim().toLongOrNull() ?: sequence
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val uriAttr = extractQuotedAttr(line, "URI")
                    if (!uriAttr.isNullOrBlank()) {
                        initSegmentUrl = resolveUrl(baseUrl, uriAttr)
                    }
                }
                line.startsWith("#EXT-X-KEY:") -> {
                    val method = extractAttr(line, "METHOD")?.uppercase().orEmpty()
                    val keyFormat = extractQuotedAttr(line, "KEYFORMAT")?.lowercase().orEmpty()
                    when {
                        method == "NONE" -> {
                            currentKeyUrl = null
                            currentKeyIvHex = null
                        }
                        method == "AES-128" -> {
                            val keyUri = extractQuotedAttr(line, "URI")
                            currentKeyUrl = keyUri?.let { resolveUrl(baseUrl, it) }
                            currentKeyIvHex = extractAttr(line, "IV")
                        }
                        method.startsWith("SAMPLE-AES") ||
                            keyFormat.contains("widevine") ||
                            keyFormat.contains("playready") ||
                            keyFormat.contains("fps") ||
                            keyFormat.contains("fairplay") -> {
                            isDrm = true
                        }
                    }
                }
                line.startsWith("#") -> Unit
                else -> {
                    segments += HlsSegment(
                        url = resolveUrl(baseUrl, line),
                        keyUrl = currentKeyUrl,
                        keyIvHex = currentKeyIvHex,
                        sequenceNumber = sequence,
                        durationSec = pendingDurationSec
                    )
                    pendingDurationSec = 0.0
                    sequence++
                }
            }
        }

        return HlsMediaPlaylist(
            isMaster = false,
            isLive = isLive,
            isDrmProtected = isDrm,
            initSegmentUrl = initSegmentUrl,
            segments = segments
        )
    }

    private fun parseAudioRenditions(lines: List<String>, baseUrl: String): List<HlsAudioRendition> {
        val result = mutableListOf<HlsAudioRendition>()
        for (line in lines) {
            if (!line.startsWith("#EXT-X-MEDIA:")) continue
            val type = extractAttr(line, "TYPE")?.uppercase().orEmpty()
            if (type != "AUDIO") continue
            val groupId = extractQuotedAttr(line, "GROUP-ID").orEmpty()
            if (groupId.isBlank()) continue
            val name = extractQuotedAttr(line, "NAME").orEmpty()
            val language = extractQuotedAttr(line, "LANGUAGE").orEmpty()
            val uriAttr = extractQuotedAttr(line, "URI")?.takeIf { it.isNotBlank() }
            val isDefault = extractAttr(line, "DEFAULT").equals("YES", ignoreCase = true)
            val isAutoSelect = extractAttr(line, "AUTOSELECT").equals("YES", ignoreCase = true)
            result += HlsAudioRendition(
                groupId = groupId,
                name = name,
                language = language,
                url = uriAttr?.let { resolveUrl(baseUrl, it) },
                isDefault = isDefault,
                isAutoSelect = isAutoSelect
            )
        }
        return result
    }

    private fun pickBestAudioUrl(candidates: List<HlsAudioRendition>): String? {
        if (candidates.isEmpty()) return null
        return candidates.firstOrNull { it.isDefault && !it.url.isNullOrBlank() }?.url
            ?: candidates.firstOrNull { it.isAutoSelect && !it.url.isNullOrBlank() }?.url
            ?: candidates.firstOrNull { !it.url.isNullOrBlank() }?.url
    }

    private fun parseMasterVariants(
        lines: List<String>,
        baseUrl: String,
        audioRenditions: List<HlsAudioRendition>
    ): List<HlsVariant> {
        val result = mutableListOf<HlsVariant>()
        val allExternalAudio = audioRenditions.filter { !it.url.isNullOrBlank() }
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                val bw = extractAttr(line, "AVERAGE-BANDWIDTH")?.toLongOrNull()
                    ?: extractAttr(line, "BANDWIDTH")?.toLongOrNull()
                    ?: 0L
                val resolution = extractAttr(line, "RESOLUTION").orEmpty()
                val codecs = extractQuotedAttr(line, "CODECS").orEmpty()
                val audioGroupId = extractQuotedAttr(line, "AUDIO").orEmpty()
                val nextUrl = lines.subList(i + 1, lines.size).firstOrNull { !it.startsWith("#") }
                if (nextUrl != null) {
                    val resolved = resolveUrl(baseUrl, nextUrl)
                    val matchedAudioUrl = when {
                        audioGroupId.isNotBlank() -> {
                            val groupItems = audioRenditions.filter { it.groupId == audioGroupId }
                            pickBestAudioUrl(groupItems)
                        }
                        codecs.isNotBlank() &&
                            !isAudioOnlyCodecs(codecs) &&
                            codecs.lowercase(java.util.Locale.ROOT).split(',').none { p ->
                                val trimmed = p.trim()
                                AUDIO_CODEC_PREFIXES.any { trimmed.startsWith(it) }
                            } -> {
                            pickBestAudioUrl(allExternalAudio)
                        }
                        else -> null
                    }
                    val heightPart = resolution.substringAfter('x', "").toIntOrNull()
                    val resLabel = when {
                        heightPart != null && heightPart > 0 -> "${heightPart}p"
                        resolution.isNotBlank() -> resolution
                        isAudioOnlyCodecs(codecs) -> "Audio"
                        else -> "Stream"
                    }
                    val bwLabel = when {
                        bw >= 1_000_000L -> String.format(java.util.Locale.US, "%.1f Mbps", bw / 1_000_000.0)
                        bw >= 1_000L -> "${bw / 1_000L} kbps"
                        else -> ""
                    }
                    val label = if (bwLabel.isNotBlank()) "$resLabel • $bwLabel" else resLabel
                    result += HlsVariant(
                        url = resolved,
                        bandwidthBps = bw,
                        resolution = resolution,
                        codecs = codecs,
                        label = label,
                        audioGroupId = audioGroupId,
                        audioUrl = matchedAudioUrl
                    )
                }
            }
            i++
        }
        return result.distinctBy { it.url }
            .sortedWith(compareBy<HlsVariant> { it.isAudioOnly }.thenByDescending { it.bandwidthBps })
    }

    fun resolveUrl(baseUrl: String, reference: String): String =
        runCatching { URI(baseUrl).resolve(reference).toString() }.getOrDefault(reference)

    fun extractQuotedAttr(line: String, key: String): String? {
        val regex = Regex("(?<![A-Za-z0-9_-])${Regex.escape(key)}=\"([^\"]*)\"")
        return regex.find(line)?.groupValues?.getOrNull(1)
    }

    fun extractAttr(line: String, key: String): String? {
        val quoted = extractQuotedAttr(line, key)
        if (quoted != null) return quoted
        val regex = Regex("""(?<![A-Za-z0-9_-])${Regex.escape(key)}=([^,\s]+)""")
        return regex.find(line)?.groupValues?.getOrNull(1)
    }

    fun buildIvBytes(ivHex: String?, sequenceNumber: Long): ByteArray {
        if (!ivHex.isNullOrBlank()) {
            val clean = ivHex.removePrefix("0x").removePrefix("0X").padStart(32, '0').takeLast(32)
            val bytes = ByteArray(16)
            for (i in 0 until 16) {
                bytes[i] = clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            return bytes
        }
        val iv = ByteArray(16)
        var seq = sequenceNumber
        for (i in 15 downTo 8) {
            iv[i] = (seq and 0xFF).toByte()
            seq = seq ushr 8
        }
        return iv
    }
}
