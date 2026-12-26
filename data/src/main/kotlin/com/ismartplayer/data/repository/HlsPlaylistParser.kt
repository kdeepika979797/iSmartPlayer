package com.ismartplayer.data.repository

import java.net.URI

data class HlsSegment(
    val url: String,
    val keyUrl: String? = null,
    val keyIvHex: String? = null,
    val sequenceNumber: Long = 0L
)

data class HlsMediaPlaylist(
    val isMaster: Boolean,
    val bestVariantUrl: String? = null,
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
            val best = parseBestMasterVariant(lines, baseUrl)
            return HlsMediaPlaylist(isMaster = true, bestVariantUrl = best)
        }

        val isLive = lines.none { it == "#EXT-X-ENDLIST" }
        var isDrm = false
        var sequence = 0L
        var currentKeyUrl: String? = null
        var currentKeyIvHex: String? = null
        var initSegmentUrl: String? = null
        val segments = mutableListOf<HlsSegment>()

        for (line in lines) {
            when {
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
                        sequenceNumber = sequence
                    )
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

    private fun parseBestMasterVariant(lines: List<String>, baseUrl: String): String? {
        var bestBandwidth = -1L
        var bestUrl: String? = null
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF:")) {
                val bw = extractAttr(line, "AVERAGE-BANDWIDTH")?.toLongOrNull()
                    ?: extractAttr(line, "BANDWIDTH")?.toLongOrNull()
                    ?: 0L
                val nextUrl = lines.subList(i + 1, lines.size).firstOrNull { !it.startsWith("#") }
                if (nextUrl != null && bw >= bestBandwidth) {
                    bestBandwidth = bw
                    bestUrl = resolveUrl(baseUrl, nextUrl)
                }
            }
            i++
        }
        return bestUrl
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
