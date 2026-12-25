package com.ismartplayer.core.common.media

import android.media.MediaCodecList
import android.os.Build

data class CodecSupportInfo(
    val label: String,
    val mimeType: String,
    val isVideo: Boolean,
    val hasHardwareDecoder: Boolean,
    val hasSoftwareDecoder: Boolean,
    val preferredDecoderName: String?
)

object DecoderCapabilityInspector {

    private val trackedCodecs = listOf(
        Triple("H.264 / AVC", "video/avc", true),
        Triple("H.265 / HEVC", "video/hevc", true),
        Triple("AV1", "video/av01", true),
        Triple("VP9", "video/x-vnd.on2.vp9", true),
        Triple("VP8", "video/x-vnd.on2.vp8", true),
        Triple("MPEG-4 Part 2 / DivX", "video/mp4v-es", true),
        Triple("MPEG-2", "video/mpeg2", true),
        Triple("H.263 / 3GP", "video/3gpp", true),
        Triple("VC-1 / WMV", "video/wvc1", true),
        Triple("AAC", "audio/mp4a-latm", false),
        Triple("MP3", "audio/mpeg", false),
        Triple("FLAC", "audio/flac", false),
        Triple("ALAC", "audio/alac", false),
        Triple("Opus", "audio/opus", false),
        Triple("Vorbis / OGG", "audio/vorbis", false),
        Triple("AC-3 (Dolby Digital)", "audio/ac3", false),
        Triple("E-AC-3 (Dolby Digital Plus)", "audio/eac3", false),
        Triple("E-AC-3 JOC (Atmos)", "audio/eac3-joc", false),
        Triple("DTS / DTS-HD", "audio/vnd.dts", false),
        Triple("TrueHD", "audio/true-hd", false),
        Triple("MLP", "audio/mlp", false),
        Triple("AMR-NB", "audio/3gpp", false),
        Triple("AMR-WB", "audio/amr-wb", false),
        Triple("WMA", "audio/x-ms-wma", false),
        Triple("RAW / PCM", "audio/raw", false)
    )

    fun inspect(): List<CodecSupportInfo> {
        val codecInfos = try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        } catch (_: Exception) {
            return emptyList()
        }

        return trackedCodecs.map { (label, mime, isVideo) ->
            val matching = codecInfos.filter { info ->
                !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            }
            val hwDecoders = matching.filter { info ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    info.isHardwareAccelerated && !info.isSoftwareOnly
                } else {
                    val lower = info.name.lowercase()
                    !lower.startsWith("omx.google.") && !lower.startsWith("c2.android.") && !lower.contains("sw")
                }
            }
            val swDecoders = matching.filter { info ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    info.isSoftwareOnly
                } else {
                    val lower = info.name.lowercase()
                    lower.startsWith("omx.google.") || lower.startsWith("c2.android.") || lower.contains("sw")
                }
            }
            CodecSupportInfo(
                label = label,
                mimeType = mime,
                isVideo = isVideo,
                hasHardwareDecoder = hwDecoders.isNotEmpty(),
                hasSoftwareDecoder = swDecoders.isNotEmpty(),
                preferredDecoderName = (hwDecoders.firstOrNull() ?: swDecoders.firstOrNull() ?: matching.firstOrNull())?.name
            )
        }
    }
}
