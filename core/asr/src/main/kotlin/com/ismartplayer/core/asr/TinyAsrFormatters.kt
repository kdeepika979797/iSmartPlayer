package com.ismartplayer.core.asr

import java.util.Locale

/**
 * Pure-Kotlin helpers converting TinyASR word-level timestamps into readable live captions,
 * `.srt` subtitle files, and `.lrc` synced lyrics files.
 */
object TinyAsrFormatters {

    fun joinWords(words: List<AsrWord>): String {
        if (words.isEmpty()) return ""
        val sb = StringBuilder()
        for (w in words) {
            val t = w.text
            if (t.isEmpty()) continue
            if (t == "\n" || t == "\n\n") {
                if (sb.isNotEmpty() && sb.last() != '\n') sb.append(' ')
                continue
            }
            val cleaned = t.replace('\n', ' ').trim()
            if (cleaned.isEmpty()) continue
            val attachTight = w.join ||
                sb.isEmpty() ||
                cleaned.first() in setOf(',', '.', '!', '?', ';', ':', ')', ']', '}', '।', '。', '，', '！', '？')
            if (!attachTight && sb.last() != ' ') {
                sb.append(' ')
            }
            sb.append(cleaned)
        }
        return sb.toString().trim()
    }

    /**
     * Groups word timestamps into timed subtitle/lyric segments splitting on paragraph breaks,
     * speech pauses, sentence punctuation, max character length, or max cue duration.
     */
    fun wordsToSegments(
        words: List<AsrWord>,
        maxChars: Int = 78,
        maxDurationMs: Long = 5200L,
        pauseSplitMs: Long = 900L,
        minDisplayMs: Long = 900L
    ): List<AsrSubtitleSegment> {
        if (words.isEmpty()) return emptyList()
        val segments = mutableListOf<AsrSubtitleSegment>()
        val bucket = mutableListOf<AsrWord>()

        fun flush() {
            val text = joinWords(bucket)
            if (text.isNotEmpty()) {
                val startMs = (bucket.first().startSec * 1000.0).toLong().coerceAtLeast(0L)
                val rawEndMs = (bucket.last().endSec * 1000.0).toLong().coerceAtLeast(startMs)
                val endMs = maxOf(rawEndMs, startMs + minDisplayMs)
                segments.add(
                    AsrSubtitleSegment(
                        index = segments.size + 1,
                        startMs = startMs,
                        endMs = endMs,
                        text = text
                    )
                )
            }
            bucket.clear()
        }

        for (word in words) {
            if (word.text == "\n" || word.text == "\n\n") {
                flush()
                continue
            }
            val clean = word.text.trim()
            if (clean.isEmpty()) continue

            if (bucket.isNotEmpty()) {
                val prev = bucket.last()
                val gapMs = ((word.startSec - prev.endSec) * 1000.0).toLong()
                val bucketDurationMs = ((word.endSec - bucket.first().startSec) * 1000.0).toLong()
                val currentLen = joinWords(bucket).length
                val projectedLen = currentLen + clean.length + 1
                val prevEndsSentence = prev.text.trimEnd().lastOrNull() in setOf('.', '!', '?', '।', '。', '！', '？')
                if (gapMs >= pauseSplitMs ||
                    (prevEndsSentence && currentLen >= 24) ||
                    projectedLen > maxChars ||
                    bucketDurationMs >= maxDurationMs
                ) {
                    flush()
                }
            }
            bucket.add(word)
        }
        flush()

        // Ensure sequential cues never overlap on screen.
        if (segments.size <= 1) return segments
        return segments.mapIndexed { idx, seg ->
            val nextStart = segments.getOrNull(idx + 1)?.startMs
            if (nextStart != null && seg.endMs > nextStart) {
                seg.copy(endMs = (nextStart - 20L).coerceAtLeast(seg.startMs + 200L))
            } else {
                seg
            }
        }
    }

    fun segmentsToSrt(segments: List<AsrSubtitleSegment>): String {
        if (segments.isEmpty()) return ""
        val sb = StringBuilder()
        segments.forEachIndexed { idx, seg ->
            sb.append(idx + 1).append('\n')
            sb.append(formatSrtTime(seg.startMs))
                .append(" --> ")
                .append(formatSrtTime(seg.endMs))
                .append('\n')
            sb.append(wrapSubtitleLines(seg.text)).append("\n\n")
        }
        return sb.toString()
    }

    fun segmentsToLrc(segments: List<AsrSubtitleSegment>, title: String = ""): String {
        if (segments.isEmpty()) return ""
        val sb = StringBuilder()
        if (title.isNotBlank()) {
            sb.append("[ti:").append(title.replace("]", "")).append("]\n")
        }
        sb.append("[by:iSmartPlayer TinyASR (Beta)]\n")
        for (seg in segments) {
            sb.append('[')
                .append(formatLrcTime(seg.startMs))
                .append(']')
                .append(seg.text.replace('\n', ' '))
                .append('\n')
        }
        return sb.toString()
    }

    /**
     * Produces a crisp rolling 2-line caption window from live session words.
     */
    fun buildLiveCaptionText(
        committedWords: List<AsrWord>,
        openWords: List<AsrWord>,
        tailWords: List<AsrWord>,
        maxChars: Int = 92
    ): String {
        val merged = ArrayList<AsrWord>(committedWords.size + openWords.size + tailWords.size)
        merged.addAll(committedWords.takeLast(18))
        merged.addAll(openWords)
        merged.addAll(tailWords)
        val joined = joinWords(merged)
        if (joined.length <= maxChars) return joined
        val trimmed = joined.takeLast(maxChars)
        val spaceIdx = trimmed.indexOf(' ')
        return if (spaceIdx in 1..18) trimmed.substring(spaceIdx + 1) else trimmed
    }

    private fun wrapSubtitleLines(text: String, maxLineChars: Int = 42): String {
        val clean = text.trim()
        if (clean.length <= maxLineChars || clean.contains('\n')) return clean
        val mid = clean.length / 2
        val leftSpace = clean.lastIndexOf(' ', mid)
        val rightSpace = clean.indexOf(' ', mid)
        val splitIdx = when {
            leftSpace > 0 && rightSpace > 0 ->
                if (mid - leftSpace <= rightSpace - mid) leftSpace else rightSpace
            leftSpace > 0 -> leftSpace
            rightSpace > 0 -> rightSpace
            else -> -1
        }
        return if (splitIdx > 0) {
            clean.substring(0, splitIdx).trimEnd() + "\n" + clean.substring(splitIdx + 1).trimStart()
        } else {
            clean
        }
    }

    fun formatSrtTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val h = safe / 3_600_000L
        val m = (safe % 3_600_000L) / 60_000L
        val s = (safe % 60_000L) / 1_000L
        val millis = safe % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, millis)
    }

    fun formatLrcTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val m = safe / 60_000L
        val s = (safe % 60_000L) / 1_000L
        val cs = (safe % 1_000L) / 10L
        return String.format(Locale.US, "%02d:%02d.%02d", m, s, cs)
    }

    fun friendlyLanguageName(code: String): String {
        if (code.equals(TinyAsrConstants.AUTO_LANGUAGE, ignoreCase = true)) return "Auto-detect"
        val parts = code.replace('_', '-').split('-')
        val base = parts.firstOrNull().orEmpty()
        val display = Locale.forLanguageTag(base).getDisplayLanguage(Locale.ENGLISH)
            .takeIf { it.isNotBlank() && !it.equals(base, ignoreCase = true) }
            ?: base.uppercase(Locale.ROOT)
        return if (parts.size > 1) {
            "$display (${parts.drop(1).joinToString(" ")})"
        } else {
            display
        }
    }
}
