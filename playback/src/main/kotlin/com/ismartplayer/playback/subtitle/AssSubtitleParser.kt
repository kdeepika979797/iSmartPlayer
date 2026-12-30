package com.ismartplayer.playback.subtitle

import java.util.Locale

data class AssStyle(
    val name: String = "Default",
    val fontSize: Float = 20f,
    val primaryColorArgb: Long = 0xFFFFFFFFL,
    val outlineColorArgb: Long = 0xFF000000L,
    val backColorArgb: Long = 0x80000000L,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikeOut: Boolean = false,
    val outlineWidth: Float = 2f,
    val shadowDepth: Float = 1f,
    val alignment: Int = 2, // numpad 1..9 (2 = bottom-center)
    val marginV: Float = 24f
)

data class AssTextSpan(
    val text: String,
    val colorArgb: Long = 0xFFFFFFFFL,
    val outlineColorArgb: Long = 0xFF000000L,
    val fontSize: Float = 20f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikeOut: Boolean = false,
    val isCustomColor: Boolean = false
)

data class StyledAssCue(
    val startMs: Long,
    val endMs: Long,
    val alignment: Int = 2,
    val posXFraction: Float? = null,
    val posYFraction: Float? = null,
    val marginVFraction: Float = 0.08f,
    val fontScaleRatio: Float = 1f,
    val spans: List<AssTextSpan> = emptyList(),
    val outlineWidth: Float = 2f,
    val shadowDepth: Float = 1f
)

data class AssScript(
    val playResX: Int = 1280,
    val playResY: Int = 720,
    val styles: Map<String, AssStyle> = emptyMap(),
    val cues: List<StyledAssCue> = emptyList(),
    val isRichAss: Boolean = true
) {
    fun activeCuesAt(positionMs: Long, delayMs: Long = 0L): List<StyledAssCue> {
        val shifted = positionMs - delayMs
        return cues.filter { shifted in it.startMs..it.endMs }
    }
}

/**
 * Pure Kotlin parser for rich ASS/SSA subtitles supporting styles, inline formatting
 * (bold, italic, underline, strikeout, primary/outline colors, alpha, font size),
 * 9-grid numpad alignment (`\an1`..`\an9`), and normalized positioning (`\pos(x,y)`).
 * Vector drawing blocks (`\p1...\p0`) are skipped cleanly (full `libass` vector
 * rendering is not bundled).
 */
object AssSubtitleParser {

    private val tagBlockRegex = Regex("\\{([^}]*)\\}")
    private val singleTagRegex = Regex("\\\\(an|pos|fn|fs|b|i|u|s|1c|3c|c|1a|alpha|p|r)([^\\\\}]*)")

    fun parse(content: String): AssScript {
        var playResX = 1280
        var playResY = 720
        val styles = mutableMapOf<String, AssStyle>()
        val cues = mutableListOf<StyledAssCue>()

        var section = ""
        var styleFormat = emptyList<String>()
        var eventFormat = emptyList<String>()

        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (line.isEmpty() || line.startsWith(";")) continue

            if (line.startsWith("[") && line.endsWith("]")) {
                section = line.substring(1, line.length - 1).trim().lowercase(Locale.ROOT)
                continue
            }

            when (section) {
                "script info" -> {
                    val key = line.substringBefore(':').trim().lowercase(Locale.ROOT)
                    val value = line.substringAfter(':', "").trim()
                    if (key == "playresx") value.toIntOrNull()?.takeIf { it > 0 }?.let { playResX = it }
                    if (key == "playresy") value.toIntOrNull()?.takeIf { it > 0 }?.let { playResY = it }
                }
                "v4+ styles", "v4 styles" -> {
                    if (line.startsWith("Format:", ignoreCase = true)) {
                        styleFormat = line.substringAfter(':').split(',').map { it.trim().lowercase(Locale.ROOT) }
                    } else if (line.startsWith("Style:", ignoreCase = true) && styleFormat.isNotEmpty()) {
                        val parts = line.substringAfter(':').split(',').map { it.trim() }
                        val style = parseStyle(styleFormat, parts, section == "v4 styles")
                        styles[style.name.lowercase(Locale.ROOT)] = style
                    }
                }
                "events" -> {
                    if (line.startsWith("Format:", ignoreCase = true)) {
                        eventFormat = line.substringAfter(':').split(',').map { it.trim().lowercase(Locale.ROOT) }
                    } else if (line.startsWith("Dialogue:", ignoreCase = true) && eventFormat.isNotEmpty()) {
                        val rawFields = line.substringAfter(':')
                        val parts = splitLimited(rawFields, eventFormat.size)
                        parseDialogue(eventFormat, parts, styles, playResX, playResY)?.let { cues += it }
                    }
                }
            }
        }

        return AssScript(
            playResX = playResX,
            playResY = playResY,
            styles = styles,
            cues = cues.sortedBy { it.startMs }
        )
    }

    private fun parseStyle(format: List<String>, parts: List<String>, isLegacySsa: Boolean): AssStyle {
        fun field(name: String): String =
            format.indexOf(name).takeIf { it >= 0 }?.let { parts.getOrNull(it) }.orEmpty()

        val name = field("name").ifBlank { "Default" }
        val fontSize = field("fontsize").toFloatOrNull()?.coerceIn(8f, 180f) ?: 28f
        val primary = parseAssColor(field("primarycolour"), defaultArgb = 0xFFFFFFFFL)
        val outline = parseAssColor(field("outlinecolour"), defaultArgb = 0xFF000000L)
        val back = parseAssColor(field("backcolour"), defaultArgb = 0x80000000L)
        val bold = (field("bold").toIntOrNull() ?: 0) != 0
        val italic = (field("italic").toIntOrNull() ?: 0) != 0
        val underline = (field("underline").toIntOrNull() ?: 0) != 0
        val strikeOut = (field("strikeout").toIntOrNull() ?: 0) != 0
        val outlineW = field("outline").toFloatOrNull()?.coerceIn(0f, 12f) ?: 2f
        val shadowD = field("shadow").toFloatOrNull()?.coerceIn(0f, 12f) ?: 1f
        val rawAlign = field("alignment").toIntOrNull() ?: 2
        val alignment = if (isLegacySsa) ssaLegacyAlignToNumpad(rawAlign) else rawAlign.coerceIn(1, 9)
        val marginV = field("marginv").toFloatOrNull()?.coerceAtLeast(0f) ?: 24f

        return AssStyle(
            name = name,
            fontSize = fontSize,
            primaryColorArgb = primary,
            outlineColorArgb = outline,
            backColorArgb = back,
            bold = bold,
            italic = italic,
            underline = underline,
            strikeOut = strikeOut,
            outlineWidth = outlineW,
            shadowDepth = shadowD,
            alignment = alignment,
            marginV = marginV
        )
    }

    private fun parseDialogue(
        format: List<String>,
        parts: List<String>,
        styles: Map<String, AssStyle>,
        playResX: Int,
        playResY: Int
    ): StyledAssCue? {
        fun field(name: String): String =
            format.indexOf(name).takeIf { it >= 0 }?.let { parts.getOrNull(it) }.orEmpty()

        val startMs = parseAssTimestamp(field("start")) ?: return null
        val endMs = parseAssTimestamp(field("end")) ?: return null
        if (endMs <= startMs) return null

        val styleName = field("style").trim().lowercase(Locale.ROOT)
        val baseStyle = styles[styleName] ?: styles["default"] ?: AssStyle()
        val rawText = field("text")
        if (rawText.isBlank()) return null

        var curColor = baseStyle.primaryColorArgb
        var curOutline = baseStyle.outlineColorArgb
        var curFontSize = baseStyle.fontSize
        var curBold = baseStyle.bold
        var curItalic = baseStyle.italic
        var curUnderline = baseStyle.underline
        var curStrike = baseStyle.strikeOut
        var curAlign = baseStyle.alignment
        var posXFrac: Float? = null
        var posYFrac: Float? = null
        var inDrawingMode = false

        val spans = mutableListOf<AssTextSpan>()
        var lastIdx = 0

        fun emitText(segment: String) {
            if (inDrawingMode || segment.isEmpty()) return
            val normalized = segment
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .replace("\\h", "\u00A0")
            if (normalized.isNotEmpty()) {
                spans += AssTextSpan(
                    text = normalized,
                    colorArgb = curColor,
                    outlineColorArgb = curOutline,
                    fontSize = curFontSize,
                    bold = curBold,
                    italic = curItalic,
                    underline = curUnderline,
                    strikeOut = curStrike
                )
            }
        }

        for (match in tagBlockRegex.findAll(rawText)) {
            if (match.range.first > lastIdx) {
                emitText(rawText.substring(lastIdx, match.range.first))
            }
            val block = match.groupValues[1]
            for (tag in singleTagRegex.findAll(block)) {
                val cmd = tag.groupValues[1]
                val arg = tag.groupValues[2].trim()
                when (cmd) {
                    "an" -> arg.toIntOrNull()?.takeIf { it in 1..9 }?.let { curAlign = it }
                    "pos" -> {
                        val inner = arg.removePrefix("(").substringBefore(")")
                        val coords = inner.split(',')
                        if (coords.size == 2) {
                            val px = coords[0].trim().toFloatOrNull()
                            val py = coords[1].trim().toFloatOrNull()
                            if (px != null && py != null) {
                                posXFrac = (px / playResX.coerceAtLeast(1)).coerceIn(0.02f, 0.98f)
                                posYFrac = (py / playResY.coerceAtLeast(1)).coerceIn(0.02f, 0.98f)
                            }
                        }
                    }
                    "b" -> curBold = (arg.toIntOrNull() ?: 0) != 0
                    "i" -> curItalic = (arg.toIntOrNull() ?: 0) != 0
                    "u" -> curUnderline = (arg.toIntOrNull() ?: 0) != 0
                    "s" -> curStrike = (arg.toIntOrNull() ?: 0) != 0
                    "fs" -> arg.toFloatOrNull()?.coerceIn(8f, 180f)?.let { curFontSize = it }
                    "c", "1c" -> curColor = parseAssColor(arg, defaultArgb = curColor, preserveAlpha = true)
                    "3c" -> curOutline = parseAssColor(arg, defaultArgb = curOutline, preserveAlpha = true)
                    "alpha", "1a" -> {
                        val alphaByte = parseAssAlpha(arg)
                        if (alphaByte != null) {
                            curColor = (alphaByte.toLong() shl 24) or (curColor and 0x00FFFFFFL)
                        }
                    }
                    "p" -> inDrawingMode = (arg.toIntOrNull() ?: 0) > 0
                    "r" -> {
                        val resetStyle = styles[arg.lowercase(Locale.ROOT)] ?: baseStyle
                        curColor = resetStyle.primaryColorArgb
                        curOutline = resetStyle.outlineColorArgb
                        curFontSize = resetStyle.fontSize
                        curBold = resetStyle.bold
                        curItalic = resetStyle.italic
                        curUnderline = resetStyle.underline
                        curStrike = resetStyle.strikeOut
                    }
                }
            }
            lastIdx = match.range.last + 1
        }
        if (lastIdx < rawText.length) {
            emitText(rawText.substring(lastIdx))
        }

        if (spans.isEmpty()) return null
        val marginV = field("marginv").toFloatOrNull()?.takeIf { it > 0f } ?: baseStyle.marginV
        val marginVFrac = (marginV / playResY.coerceAtLeast(1)).coerceIn(0.02f, 0.45f)
        val scaleRatio = (playResY.takeIf { it > 0 }?.let { 720f / it.toFloat() } ?: 1f).coerceIn(0.35f, 2.2f)

        return StyledAssCue(
            startMs = startMs,
            endMs = endMs,
            alignment = curAlign,
            posXFraction = posXFrac,
            posYFraction = posYFrac,
            marginVFraction = marginVFrac,
            fontScaleRatio = scaleRatio,
            spans = spans,
            outlineWidth = baseStyle.outlineWidth,
            shadowDepth = baseStyle.shadowDepth
        )
    }

    /**
     * Converts ASS BGR/ABGR (`&HAABBGGRR` or `&HBBGGRR&`) or decimal colors into ARGB Long.
     * In ASS, alpha `0x00` is fully opaque and `0xFF` is fully transparent.
     */
    fun parseAssColor(raw: String, defaultArgb: Long = 0xFFFFFFFFL, preserveAlpha: Boolean = false): Long {
        val cleaned = raw.trim().removeSuffix("&")
        if (cleaned.isEmpty()) return defaultArgb

        val value: Long = if (cleaned.startsWith("&H", ignoreCase = true)) {
            cleaned.substring(2).toLongOrNull(16) ?: return defaultArgb
        } else if (cleaned.startsWith("0x", ignoreCase = true)) {
            cleaned.substring(2).toLongOrNull(16) ?: return defaultArgb
        } else {
            cleaned.toLongOrNull() ?: return defaultArgb
        }

        val r = (value and 0xFFL)
        val g = ((value ushr 8) and 0xFFL)
        val b = ((value ushr 16) and 0xFFL)
        val alpha = if (preserveAlpha) {
            (defaultArgb ushr 24) and 0xFFL
        } else if (cleaned.startsWith("&H", ignoreCase = true) && cleaned.length >= 10) {
            0xFFL - ((value ushr 24) and 0xFFL)
        } else {
            0xFFL
        }
        return (alpha shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun parseAssAlpha(raw: String): Int? {
        val cleaned = raw.trim().removePrefix("&H").removePrefix("&h").removeSuffix("&")
        val assAlpha = cleaned.toIntOrNull(16)?.coerceIn(0, 255) ?: return null
        return 255 - assAlpha
    }

    fun parseAssTimestamp(raw: String): Long? {
        val parts = raw.trim().split(':')
        if (parts.size != 3) return null
        val h = parts[0].toLongOrNull() ?: return null
        val m = parts[1].toLongOrNull() ?: return null
        val secParts = parts[2].split('.')
        val s = secParts[0].toLongOrNull() ?: return null
        val cs = secParts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLongOrNull() ?: 0L
        return ((h * 3600L + m * 60L + s) * 1000L) + (cs * 10L)
    }

    private fun ssaLegacyAlignToNumpad(align: Int): Int = when (align) {
        1 -> 1; 2 -> 2; 3 -> 3
        5 -> 7; 6 -> 8; 7 -> 9
        9 -> 4; 10 -> 5; 11 -> 6
        else -> 2
    }

    private fun splitLimited(input: String, maxFields: Int): List<String> {
        val result = mutableListOf<String>()
        var start = 0
        for (i in 0 until maxFields - 1) {
            val comma = input.indexOf(',', start)
            if (comma < 0) break
            result += input.substring(start, comma).trim()
            start = comma + 1
        }
        result += input.substring(start).trim()
        return result
    }
}
