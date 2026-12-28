package com.ismartplayer.data.repository

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URI
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

data class DashTrackPlan(
    val representationId: String,
    val bandwidthBps: Long,
    val mimeType: String,
    val initUrl: String? = null,
    val mediaUrls: List<String> = emptyList(),
    val isSingleFile: Boolean = false
)

data class DashVodPlan(
    val isLive: Boolean = false,
    val isDrmProtected: Boolean = false,
    val videoTrack: DashTrackPlan? = null,
    val audioTrack: DashTrackPlan? = null
)

/**
 * Pure JVM MPEG-DASH (.mpd) VOD manifest parser supporting static BaseURL single-file,
 * SegmentList, and SegmentTemplate (with SegmentTimeline or fixed duration) representations.
 * Live (`type="dynamic"`) and DRM (`ContentProtection`) streams are detected and rejected cleanly.
 */
object DashManifestParser {

    fun parse(xmlText: String, baseUrl: String): DashVodPlan {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xmlText)))
        val mpd = doc.documentElement

        val type = mpd.getAttribute("type").lowercase(Locale.ROOT)
        if (type == "dynamic") return DashVodPlan(isLive = true)

        val totalDurationSec = parseIsoDurationSeconds(mpd.getAttribute("mediaPresentationDuration"))
        val mpdBase = resolveBaseUrl(baseUrl, directChildText(mpd, "BaseURL"))

        // Detect DRM anywhere in the manifest
        if (mpd.getElementsByTagName("ContentProtection").length > 0) {
            return DashVodPlan(isDrmProtected = true)
        }

        val periods = directChildren(mpd, "Period")
        val firstPeriod = periods.firstOrNull() ?: return DashVodPlan()
        val periodBase = resolveBaseUrl(mpdBase, directChildText(firstPeriod, "BaseURL"))

        var bestVideo: DashTrackPlan? = null
        var bestAudio: DashTrackPlan? = null

        val adaptationSets = directChildren(firstPeriod, "AdaptationSet")
        for (aset in adaptationSets) {
            val contentType = aset.getAttribute("contentType").lowercase(Locale.ROOT)
            val asetMime = aset.getAttribute("mimeType").lowercase(Locale.ROOT)
            val asetBase = resolveBaseUrl(periodBase, directChildText(aset, "BaseURL"))
            val asetTemplate = directChildren(aset, "SegmentTemplate").firstOrNull()

            val reps = directChildren(aset, "Representation")
            for (rep in reps) {
                val repId = rep.getAttribute("id").ifBlank { "rep" }
                val bandwidth = rep.getAttribute("bandwidth").toLongOrNull() ?: 0L
                val mime = rep.getAttribute("mimeType").ifBlank { asetMime }.lowercase(Locale.ROOT)
                val repBase = resolveBaseUrl(asetBase, directChildText(rep, "BaseURL"))
                val repTemplate = directChildren(rep, "SegmentTemplate").firstOrNull() ?: asetTemplate
                val repList = directChildren(rep, "SegmentList").firstOrNull()

                val plan = when {
                    repTemplate != null -> parseSegmentTemplate(repTemplate, repId, bandwidth, mime, repBase, totalDurationSec)
                    repList != null -> parseSegmentList(repList, repId, bandwidth, mime, repBase)
                    directChildText(rep, "BaseURL") != null -> DashTrackPlan(
                        representationId = repId,
                        bandwidthBps = bandwidth,
                        mimeType = mime.ifBlank { "video/mp4" },
                        mediaUrls = listOf(repBase),
                        isSingleFile = true
                    )
                    else -> null
                } ?: continue

                val codecs = rep.getAttribute("codecs").ifBlank { aset.getAttribute("codecs") }.lowercase(Locale.ROOT)
                val codecParts = codecs.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                val hasAudioCodec = codecParts.any { p ->
                    listOf("mp4a", "ac-3", "ec-3", "ac-4", "opus", "vorbis", "flac", "mp3", "alac").any { p.startsWith(it) }
                }
                val hasVideoCodec = codecParts.any { p ->
                    listOf("avc", "hvc", "hev", "av01", "vp08", "vp8", "vp09", "vp9", "mp4v", "dvh", "dva").any { p.startsWith(it) }
                }
                val isAudio = contentType == "audio" || mime.startsWith("audio/") ||
                    (contentType.isBlank() && hasAudioCodec && !hasVideoCodec)
                val isVideo = contentType == "video" || mime.startsWith("video/") ||
                    (!isAudio && (hasVideoCodec || mime.isBlank()))
                if (isVideo && (bestVideo == null || plan.bandwidthBps > bestVideo!!.bandwidthBps)) {
                    bestVideo = plan
                } else if (isAudio && (bestAudio == null || plan.bandwidthBps > bestAudio!!.bandwidthBps)) {
                    bestAudio = plan
                }
            }
        }

        return DashVodPlan(
            isLive = false,
            isDrmProtected = false,
            videoTrack = bestVideo,
            audioTrack = bestAudio
        )
    }

    private fun parseSegmentTemplate(
        tpl: Element,
        repId: String,
        bandwidth: Long,
        mime: String,
        baseUrl: String,
        totalDurationSec: Double
    ): DashTrackPlan? {
        val initAttr = tpl.getAttribute("initialization")
        val mediaAttr = tpl.getAttribute("media")
        if (mediaAttr.isBlank()) return null

        val timescale = tpl.getAttribute("timescale").toLongOrNull()?.coerceAtLeast(1L) ?: 1L
        val startNumber = tpl.getAttribute("startNumber").toLongOrNull() ?: 1L
        val initUrl = initAttr.takeIf { it.isNotBlank() }?.let {
            resolveBaseUrl(baseUrl, substituteTemplate(it, repId, bandwidth, startNumber, 0L))
        }

        val timeline = directChildren(tpl, "SegmentTimeline").firstOrNull()
        val mediaUrls = mutableListOf<String>()
        if (timeline != null) {
            var currentTime = 0L
            var number = startNumber
            for (s in directChildren(timeline, "S")) {
                s.getAttribute("t").toLongOrNull()?.let { currentTime = it }
                val dur = s.getAttribute("d").toLongOrNull() ?: continue
                val repeat = s.getAttribute("r").toIntOrNull() ?: 0
                if (repeat < 0) {
                    // Negative r means repeat until end of period (bounded safely)
                    val endTime = if (totalDurationSec > 0) (totalDurationSec * timescale).toLong() else currentTime + dur
                    var guard = 0
                    while (currentTime < endTime && guard < 10_000) {
                        mediaUrls += resolveBaseUrl(baseUrl, substituteTemplate(mediaAttr, repId, bandwidth, number, currentTime))
                        currentTime += dur
                        number++
                        guard++
                    }
                } else {
                    repeat(repeat + 1) {
                        mediaUrls += resolveBaseUrl(baseUrl, substituteTemplate(mediaAttr, repId, bandwidth, number, currentTime))
                        currentTime += dur
                        number++
                    }
                }
            }
        } else {
            val segDur = tpl.getAttribute("duration").toLongOrNull() ?: return null
            if (segDur <= 0L || totalDurationSec <= 0.0) return null
            val segSec = segDur.toDouble() / timescale.toDouble()
            val count = kotlin.math.ceil(totalDurationSec / segSec).toInt().coerceIn(1, 10_000)
            for (i in 0 until count) {
                val num = startNumber + i
                val time = i * segDur
                mediaUrls += resolveBaseUrl(baseUrl, substituteTemplate(mediaAttr, repId, bandwidth, num, time))
            }
        }

        if (mediaUrls.isEmpty()) return null
        return DashTrackPlan(
            representationId = repId,
            bandwidthBps = bandwidth,
            mimeType = mime.ifBlank { "video/mp4" },
            initUrl = initUrl,
            mediaUrls = mediaUrls,
            isSingleFile = false
        )
    }

    private fun parseSegmentList(
        listEl: Element,
        repId: String,
        bandwidth: Long,
        mime: String,
        baseUrl: String
    ): DashTrackPlan? {
        val initUrl = directChildren(listEl, "Initialization").firstOrNull()
            ?.getAttribute("sourceURL")
            ?.takeIf { it.isNotBlank() }
            ?.let { resolveBaseUrl(baseUrl, it) }
        val mediaUrls = directChildren(listEl, "SegmentURL")
            .mapNotNull { it.getAttribute("media").takeIf { m -> m.isNotBlank() } }
            .map { resolveBaseUrl(baseUrl, it) }
        if (mediaUrls.isEmpty()) return null
        return DashTrackPlan(
            representationId = repId,
            bandwidthBps = bandwidth,
            mimeType = mime.ifBlank { "video/mp4" },
            initUrl = initUrl,
            mediaUrls = mediaUrls,
            isSingleFile = false
        )
    }

    private fun substituteTemplate(
        template: String,
        repId: String,
        bandwidth: Long,
        number: Long,
        time: Long
    ): String {
        var out = template
            .replace("\$RepresentationID\$", repId)
            .replace("\$Bandwidth\$", bandwidth.toString())
            .replace("\$Time\$", time.toString())
            .replace("\$Number\$", number.toString())
        val formattedNum = Regex("\\\$Number%0?(\\d+)d\\\$")
        out = formattedNum.replace(out) { m ->
            val width = m.groupValues[1].toIntOrNull()?.coerceIn(1, 16) ?: 1
            String.format(Locale.US, "%0${width}d", number)
        }
        return out
    }

    fun parseIsoDurationSeconds(iso: String?): Double {
        if (iso.isNullOrBlank()) return 0.0
        val regex = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?""", RegexOption.IGNORE_CASE)
        val m = regex.find(iso.trim()) ?: return 0.0
        val h = m.groupValues[1].toDoubleOrNull() ?: 0.0
        val min = m.groupValues[2].toDoubleOrNull() ?: 0.0
        val s = m.groupValues[3].toDoubleOrNull() ?: 0.0
        return h * 3600.0 + min * 60.0 + s
    }

    private fun resolveBaseUrl(current: String, ref: String?): String {
        if (ref.isNullOrBlank()) return current
        return runCatching { URI(current).resolve(ref.trim()).toString() }.getOrDefault(ref.trim())
    }

    private fun directChildren(parent: Element, tagName: String): List<Element> {
        val list = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node is Element && node.tagName == tagName) {
                list += node
            }
        }
        return list
    }

    private fun directChildText(parent: Element, tagName: String): String? =
        directChildren(parent, tagName).firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }
}
