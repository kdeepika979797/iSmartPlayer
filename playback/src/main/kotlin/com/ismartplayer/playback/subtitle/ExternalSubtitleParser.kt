package com.ismartplayer.playback.subtitle

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * Pure-Kotlin forgiving parser for downloaded and external SRT, WebVTT, and ASS/SSA subtitles.
 * Handles raw gzip bytes, UTF-8/UTF-16 BOMs, windows-1252 fallback, CRLF/CR endings,
 * 1-digit hours, 1-to-3-digit fractional milliseconds, MM:SS.mmm WebVTT timestamps,
 * inline HTML (`<i>`, `<b>`, `<u>`, `<s>`, `<font color="...">`), `{\an1..9}` alignment tags,
 * HTML entities, and content-sniffing when a file extension does not match its payload.
 */
object ExternalSubtitleParser {

    private val fullTimestampRegex = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})"""
    )
    private val shortVttTimestampRegex = Regex(
        """(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{2}):(\d{2})[,.](\d{1,3})"""
    )
    private val htmlTagRegex = Regex("""<(/?)(i|b|u|s|font|br)\b([^>]*)>""", RegexOption.IGNORE_CASE)
    private val anyTagRegex = Regex("""</?[a-zA-Z][^>]*>""")
    private val assOverrideRegex = Regex("""\{([^}]*)\}""")
    private val fontColorRegex = Regex("""color\s*=\s*["']?([^"'\s>]+)""", RegexOption.IGNORE_CASE)
    private val numericEntityRegex = Regex("""&#(\d+);""")
    private val hexEntityRegex = Regex("""&#x([0-9a-fA-F]+);""")

    private val namedColors = mapOf(
        "white" to 0xFFFFFFFFL,
        "black" to 0xFF000000L,
        "yellow" to 0xFFFFFF00L,
        "red" to 0xFFFF0000L,
        "green" to 0xFF00FF00L,
        "lime" to 0xFF00FF00L,
        "blue" to 0xFF0088FFL,
        "cyan" to 0xFF00FFFFL,
        "aqua" to 0xFF00FFFFL,
        "magenta" to 0xFFFF00FFL,
        "orange" to 0xFFFFA500L,
        "gray" to 0xFFAAAAAAL,
        "grey" to 0xFFAAAAAAL
    )

    fun decodeBytes(rawBytes: ByteArray, preferredEncoding: String = "UTF-8"): String {
        if (rawBytes.isEmpty()) return ""
        val bytes = if (rawBytes.size >= 2 &&
            rawBytes[0] == 0x1F.toByte() &&
            rawBytes[1] == 0x8B.toByte()
        ) {
            runCatching { GZIPInputStream(ByteArrayInputStream(rawBytes)).use { it.readBytes() } }
                .getOrDefault(rawBytes)
        } else {
            rawBytes
        }

        val text = when {
            bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte() ->
                String(bytes, 3, bytes.size - 3, Charsets.UTF_8)

            bytes.size >= 2 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xFE.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)

            bytes.size >= 2 &&
                bytes[0] == 0xFE.toByte() &&
                bytes[1] == 0xFF.toByte() ->
                String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)

            !preferredEncoding.equals("UTF-8", ignoreCase = true) -> {
                val cs = runCatching { Charset.forName(preferredEncoding) }.getOrDefault(Charsets.UTF_8)
                String(bytes, cs)
            }

            else -> {
                runCatching {
                    Charsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(bytes))
                        .toString()
                }.getOrElse {
                    val cp1252 = runCatching { Charset.forName("windows-1252") }.getOrDefault(Charsets.ISO_8859_1)
                    String(bytes, cp1252)
                }
            }
        }
        return text.removePrefix("\uFEFF")
    }

    /**
     * Parses SRT, WebVTT, or ASS/SSA subtitle text.
     * Returns null when the content is an unrecognized format (such as TTML/XML) so callers can
     * fall back to Media3's parser; returns an empty AssScript when the payload clearly looks like
     * a subtitle or HTML error page with zero usable cues.
     */
    fun parse(content: String, extensionHint: String = ""): AssScript? {
        val normalized = content
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val trimmedStart = normalized.trimStart()
        if (trimmedStart.isEmpty()) {
            return AssScript(isRichAss = false, cues = emptyList())
        }
        val startLower = trimmedStart.take(256).lowercase(Locale.ROOT)
        if (startLower.startsWith("<!doctype html") || startLower.startsWith("<html")) {
            return AssScript(isRichAss = false, cues = emptyList())
        }

        val ext = extensionHint.trim().lowercase(Locale.ROOT).removePrefix(".")
        val looksLikeAss = (normalized.contains("[Events]", ignoreCase = true) &&
            normalized.contains("Dialogue:", ignoreCase = true)) ||
            ext == "ass" || ext == "ssa"
        if (looksLikeAss) {
            val ass = AssSubtitleParser.parse(normalized)
            if (ass.cues.isNotEmpty() || normalized.contains("[Events]", ignoreCase = true)) {
                return ass.copy(isRichAss = true)
            }
        }

        if (normalized.contains("-->") || ext == "srt" || ext == "vtt") {
            return parseSrtOrVtt(normalized)
        }

        return null
    }

    fun parseSrtOrVtt(content: String): AssScript {
        val lines = content
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')

        val cues = mutableListOf<StyledAssCue>()
        var i = 0
        while (i < lines.size) {
            val rawLine = lines[i].trim()
            if (rawLine.isEmpty() || rawLine.startsWith("WEBVTT", ignoreCase = true)) {
                i++
                continue
            }
            if (rawLine.startsWith("NOTE", ignoreCase = true) ||
                rawLine.equals("STYLE", ignoreCase = true) ||
                rawLine.equals("REGION", ignoreCase = true)
            ) {
                i++
                while (i < lines.size && lines[i].isNotBlank()) i++
                continue
            }

            val timing = parseTimestampLine(rawLine)
            if (timing == null) {
                i++
                continue
            }

            val (startMs, endMs) = timing
            i++
            val textLines = mutableListOf<String>()
            while (i < lines.size) {
                val cur = lines[i]
                if (cur.isBlank()) {
                    i++
                    break
                }
                // Recover cues missing a blank line separator before the next timestamp or sequence index.
                val trimmedCur = cur.trim()
                if (parseTimestampLine(trimmedCur) != null) break
                if (trimmedCur.all(Char::isDigit) &&
                    trimmedCur.isNotEmpty() &&
                    i + 1 < lines.size &&
                    parseTimestampLine(lines[i + 1].trim()) != null
                ) {
                    i++
                    break
                }
                textLines += cur.trimEnd()
                i++
            }

            if (endMs <= startMs || textLines.isEmpty()) continue
            val cue = buildTextCue(startMs, endMs, textLines.joinToString("\n"))
            if (cue != null) cues += cue
        }

        return AssScript(
            playResX = 1280,
            playResY = 720,
            cues = cues.sortedBy { it.startMs },
            isRichAss = false
        )
    }

    private fun parseTimestampLine(line: String): Pair<Long, Long>? {
        fullTimestampRegex.find(line)?.let { m ->
            val start = hmsMsToLong(m.groupValues[1], m.groupValues[2], m.groupValues[3], m.groupValues[4])
            val end = hmsMsToLong(m.groupValues[5], m.groupValues[6], m.groupValues[7], m.groupValues[8])
            return start to end
        }
        shortVttTimestampRegex.find(line)?.let { m ->
            val start = hmsMsToLong("0", m.groupValues[1], m.groupValues[2], m.groupValues[3])
            val end = hmsMsToLong("0", m.groupValues[4], m.groupValues[5], m.groupValues[6])
            return start to end
        }
        return null
    }

    private fun hmsMsToLong(h: String, m: String, s: String, frac: String): Long {
        val ms = frac.padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return ((h.toLongOrNull() ?: 0L) * 3600L +
            (m.toLongOrNull() ?: 0L) * 60L +
            (s.toLongOrNull() ?: 0L)) * 1000L + ms
    }

    private fun buildTextCue(startMs: Long, endMs: Long, rawText: String): StyledAssCue? {
        var alignment = 2
        var bold = false
        var italic = false
        var underline = false
        var strikeOut = false
        val colorStack = ArrayDeque<Long>()

        val spans = mutableListOf<AssTextSpan>()

        fun emit(segment: String) {
            if (segment.isEmpty()) return
            val cleaned = decodeHtmlEntities(anyTagRegex.replace(segment, ""))
            if (cleaned.isEmpty()) return
            val customColor = colorStack.lastOrNull()
            spans += AssTextSpan(
                text = cleaned,
                colorArgb = customColor ?: 0xFFFFFFFFL,
                bold = bold,
                italic = italic,
                underline = underline,
                strikeOut = strikeOut,
                isCustomColor = customColor != null
            )
        }

        // First process ASS-style override blocks like {\an8} or {\i1} commonly embedded in SRT files.
        val tokenBuffer = StringBuilder()
        var lastAssIdx = 0
        for (assMatch in assOverrideRegex.findAll(rawText)) {
            tokenBuffer.append(rawText.substring(lastAssIdx, assMatch.range.first))
            val block = assMatch.groupValues[1]
            Regex("""\\an([1-9])""").find(block)?.let {
                alignment = it.groupValues[1].toIntOrNull() ?: alignment
            }
            if (block.contains("\\i1")) tokenBuffer.append("<i>")
            if (block.contains("\\i0")) tokenBuffer.append("</i>")
            if (block.contains("\\b1")) tokenBuffer.append("<b>")
            if (block.contains("\\b0")) tokenBuffer.append("</b>")
            if (block.contains("\\u1")) tokenBuffer.append("<u>")
            if (block.contains("\\u0")) tokenBuffer.append("</u>")
            if (block.contains("\\s1")) tokenBuffer.append("<s>")
            if (block.contains("\\s0")) tokenBuffer.append("</s>")
            lastAssIdx = assMatch.range.last + 1
        }
        tokenBuffer.append(rawText.substring(lastAssIdx))
        val text = tokenBuffer.toString()

        var lastIdx = 0
        for (match in htmlTagRegex.findAll(text)) {
            if (match.range.first > lastIdx) {
                emit(text.substring(lastIdx, match.range.first))
            }
            val isClosing = match.groupValues[1] == "/"
            val tagName = match.groupValues[2].lowercase(Locale.ROOT)
            val attrs = match.groupValues[3]
            when (tagName) {
                "i" -> italic = !isClosing
                "b" -> bold = !isClosing
                "u" -> underline = !isClosing
                "s" -> strikeOut = !isClosing
                "br" -> if (!isClosing) emit("\n")
                "font" -> {
                    if (isClosing) {
                        if (colorStack.isNotEmpty()) colorStack.removeLast()
                    } else {
                        val rawColor = fontColorRegex.find(attrs)?.groupValues?.get(1)
                        parseHtmlColor(rawColor)?.let { colorStack.addLast(it) }
                    }
                }
            }
            lastIdx = match.range.last + 1
        }
        if (lastIdx < text.length) {
            emit(text.substring(lastIdx))
        }

        val combinedText = spans.joinToString("") { it.text }.trim()
        if (combinedText.isEmpty()) return null

        // Trim leading/trailing blank whitespace around the first/last spans cleanly.
        val normalizedSpans = spans.toMutableList()
        if (normalizedSpans.isNotEmpty()) {
            val first = normalizedSpans[0]
            normalizedSpans[0] = first.copy(text = first.text.trimStart('\n', ' '))
            val lastIdxSpan = normalizedSpans.lastIndex
            val last = normalizedSpans[lastIdxSpan]
            normalizedSpans[lastIdxSpan] = last.copy(text = last.text.trimEnd('\n', ' '))
        }
        val finalSpans = normalizedSpans.filter { it.text.isNotEmpty() }
        if (finalSpans.isEmpty()) return null

        return StyledAssCue(
            startMs = startMs,
            endMs = endMs,
            alignment = alignment,
            spans = finalSpans,
            outlineWidth = 2f,
            shadowDepth = 1f
        )
    }

    private fun parseHtmlColor(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().lowercase(Locale.ROOT)
        namedColors[cleaned]?.let { return it }
        if (cleaned.startsWith("#")) {
            val hex = cleaned.substring(1)
            return when (hex.length) {
                3 -> {
                    val r = hex[0].toString().repeat(2)
                    val g = hex[1].toString().repeat(2)
                    val b = hex[2].toString().repeat(2)
                    ("FF$r$g$b").toLongOrNull(16)
                }
                6 -> ("FF$hex").toLongOrNull(16)
                8 -> hex.toLongOrNull(16)
                else -> null
            }
        }
        return null
    }

    private fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        var out = input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
        out = numericEntityRegex.replace(out) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 1..0xFFFF) code.toChar().toString() else m.value
        }
        out = hexEntityRegex.replace(out) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && code in 1..0xFFFF) code.toChar().toString() else m.value
        }
        return out
    }
}
