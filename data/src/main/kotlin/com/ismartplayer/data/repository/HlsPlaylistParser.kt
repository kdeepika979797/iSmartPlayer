package com.ismartplayer.data.repository

import java.net.URI

data class HlsSegment(
    val url: String,
    val keyUrl: String? = null,
    val keyIvHex: String? = null,
    val sequenceNumber: Long = 0L,
    val durationSec: Double = 0.0
)

data class HlsVariant(
    val url: String,
    val bandwidthBps: Long = 0L,
    val resolution: String = "",
    val codecs: String = "",
    val label: String = ""
)

data class HlsMediaPlaylist(
    val isMaster: Boolean,
    val bestVariantUrl: String? = null,
    val variants: List<HlsVariant> = emptyList(),
    val isLive: Boolean = false,
    val isDrmProtected: Boolean = false,
    val initSegmentUrl: String? = null,
    val segments: List<HlsSegment> = emptyList()
)

object HlsPlaylistParser {

    fun parse(playlistText: String, baseUrl: String): HlsMediaPlaylist {
        val lines = playlistText.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        if (lines.any { it.startsWith("#EXT-X-STREAM-INF:") }) {
            val variants = parseMasterVariants(lines, baseUrl)
            return HlsMediaPlaylist(
                isMaster = true,
                bestVariantUrl = variants.firstOrNull()?.url,
                variants = variants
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

    private fun parseMasterVariants(lines: List<String>, baseUrl: String): List<HlsVariant> {
        val result = mutableListOf<HlsVariant>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                val bw = extractAttr(line, "AVERAGE-BANDWIDTH")?.toLongOrNull()
                    ?: extractAttr(line, "BANDWIDTH")?.toLongOrNull()
                    ?: 0L
                val resolution = extractAttr(line, "RESOLUTION").orEmpty()
                val codecs = extractQuotedAttr(line, "CODECS").orEmpty()
                val nextUrl = lines.subList(i + 1, lines.size).firstOrNull { !it.startsWith("#") }
                if (nextUrl != null) {
                    val resolved = resolveUrl(baseUrl, nextUrl)
                    val heightPart = resolution.substringAfter('x', "").toIntOrNull()
                    val resLabel = when {
                        heightPart != null && heightPart > 0 -> "${heightPart}p"
                        resolution.isNotBlank() -> resolution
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
                        label = label
                    )
                }
            }
            i++
        }
        return result.distinctBy { it.url }.sortedByDescending { it.bandwidthBps }
    }

    fun resolveUrl(baseUrl: String, reference: String): String =
        runCatching { URI(baseUrl).resolve(reference).toString() }.getOrDefault(reference)

    fun extractQuotedAttr(line: String, key: String): String? {
        val regex = Regex("\\b$key=\"([^\"]*)\"")
        return regex.find(line)?.groupValues?.getOrNull(1)
    }

    fun extractAttr(line: String, key: String): String? {
        val quoted = extractQuotedAttr(line, key)
        if (quoted != null) return quoted
        val regex = Regex("""\b$key=([^,\s]+)""")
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
