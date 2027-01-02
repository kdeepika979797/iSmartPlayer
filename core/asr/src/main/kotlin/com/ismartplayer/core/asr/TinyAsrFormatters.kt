package com.ismartplayer.core.asr

import java.util.Locale

/**
 * Pure-Kotlin helpers converting TinyASR word-level timestamps into balanced cinema-style
 * 2-line live captions, `.srt` subtitle files, and tightly synced `.lrc` lyrics files.
 */
object TinyAsrFormatters {

    private val tightPunctChars = setOf(',', '.', '!', '?', ';', ':', ')', ']', '}', '।', '。', '，', '！', '？')
    private val sentenceEndChars = setOf('.', '!', '?', '।', '。', '！', '？')
    private val clauseEndChars = setOf(',', ';', ':', '—', '–', '،', '；', '：')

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
                cleaned.first() in tightPunctChars
            if (!attachTight && sb.last() != ' ') {
                sb.append(' ')
            }
            sb.append(cleaned)
        }
        return sb.toString().trim()
    }

    /**
     * Clamps bogus/non-finite/backwards word timestamps (seen occasionally in upstream TinyASR
     * edge cases) so one bad token cannot skew an entire `.srt` or `.lrc` timeline.
     */
    fun sanitizeWords(words: List<AsrWord>, mediaDurationSec: Double = 0.0): List<AsrWord> {
        if (words.isEmpty()) return emptyList()
        val maxAllowedSec = if (mediaDurationSec > 0.0 && mediaDurationSec.isFinite()) {
            mediaDurationSec + 3.0
        } else {
            24.0 * 3600.0
        }
        var lastValidEnd = 0.0
        val out = ArrayList<AsrWord>(words.size)
        for (w in words) {
            val rawStart = if (w.startSec.isFinite() && w.startSec in 0.0..maxAllowedSec) w.startSec else lastValidEnd
            val clampedStart = if (rawStart + 0.05 < lastValidEnd && lastValidEnd - rawStart > 2.0) {
                lastValidEnd
            } else {
                rawStart.coerceIn(0.0, maxAllowedSec)
            }
            val rawEnd = if (w.endSec.isFinite() && w.endSec in 0.0..maxAllowedSec) w.endSec else clampedStart + 0.25
            val clampedEnd = rawEnd.coerceIn(clampedStart, maxAllowedSec)
            out.add(w.copy(startSec = clampedStart, endSec = clampedEnd))
            if (clampedEnd > lastValidEnd) lastValidEnd = clampedEnd
        }
        return out
    }

    /**
     * Groups word timestamps into timed subtitle segments tuned for balanced 2-line movie cues.
     */
    fun wordsToSegments(
        words: List<AsrWord>,
        maxChars: Int = 68,
        maxDurationMs: Long = 4200L,
        pauseSplitMs: Long = 650L,
        minDisplayMs: Long = 850L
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
                val prevTrim = prev.text.trimEnd()
                val prevEndsSentence = prevTrim.lastOrNull() in sentenceEndChars
                val prevEndsClause = prevTrim.lastOrNull() in clauseEndChars
                if (gapMs >= pauseSplitMs ||
                    (prevEndsSentence && currentLen >= 16) ||
                    (prevEndsClause && currentLen >= 34) ||
                    projectedLen > maxChars ||
                    bucketDurationMs >= maxDurationMs
                ) {
                    flush()
                }
            }
            bucket.add(word)
        }
        flush()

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

    /**
     * Tighter phrase segmentation tailored for synced `.lrc` song lyrics (shorter lines, faster
     * phrase breaks, no multi-sentence bundling).
     */
    fun wordsToLyricSegments(words: List<AsrWord>): List<AsrSubtitleSegment> =
        wordsToSegments(
            words = words,
            maxChars = 46,
            maxDurationMs = 3400L,
            pauseSplitMs = 500L,
            minDisplayMs = 350L
        )

    fun segmentsToSrt(segments: List<AsrSubtitleSegment>): String {
        if (segments.isEmpty()) return ""
        val sb = StringBuilder()
        segments.forEachIndexed { idx, seg ->
            sb.append(idx + 1).append('\n')
            sb.append(formatSrtTime(seg.startMs))
                .append(" --> ")
                .append(formatSrtTime(seg.endMs))
                .append('\n')
            sb.append(wrapSubtitleLines(seg.text, maxLineChars = 36)).append("\n\n")
        }
        return sb.toString()
    }

    /**
     * Emits `.lrc` lyrics inserting blank instrumental markers whenever silence/music lasts
     * at least [instrumentalGapMs] so the UI clears the previous lyric during intros/solos.
     */
    fun segmentsToLrc(
        segments: List<AsrSubtitleSegment>,
        title: String = "",
        instrumentalGapMs: Long = 4000L
    ): String {
        if (segments.isEmpty()) return ""
        val sb = StringBuilder()
        if (title.isNotBlank()) {
            sb.append("[ti:").append(title.replace("]", "")).append("]\n")
        }
        sb.append("[by:iSmartPlayer TinyASR (Beta)]\n")
        if (segments.first().startMs >= instrumentalGapMs) {
            sb.append("[00:00.00]\n")
        }
        var prevEndMs: Long? = null
        for (seg in segments) {
            if (prevEndMs != null && seg.startMs - prevEndMs >= instrumentalGapMs) {
                sb.append('[')
                    .append(formatLrcTime(prevEndMs + 400L))
                    .append("]\n")
            }
            sb.append('[')
                .append(formatLrcTime(seg.startMs))
                .append(']')
                .append(seg.text.replace('\n', ' '))
                .append('\n')
            prevEndMs = maxOf(seg.endMs, seg.startMs + 600L)
        }
        return sb.toString()
    }

    /**
     * Trims committed utterance words cleanly onto a fresh subtitle page (preferring sentence or
     * clause boundaries) so live captions paginate like TV/movie subtitles instead of sliding
     * horizontally like a ticker tape.
     */
    fun trimWordsForNewCuePage(words: List<AsrWord>, maxChars: Int = 74): List<AsrWord> {
        if (words.isEmpty()) return emptyList()
        if (joinWords(words).length <= maxChars) return words

        // Prefer dropping everything up to the last sentence boundary.
        val lastSentenceIdx = words.indexOfLast { it.text.trimEnd().lastOrNull() in sentenceEndChars }
        if (lastSentenceIdx in 0 until words.lastIndex) {
            val tail = words.subList(lastSentenceIdx + 1, words.size).toList()
            if (joinWords(tail).length <= maxChars) return tail
        }

        // Otherwise keep the trailing clause/words that fit comfortably on a fresh 2-line cue.
        val result = ArrayList<AsrWord>()
        var idx = words.lastIndex
        while (idx >= 0) {
            val candidate = listOf(words[idx]) + result
            if (result.isNotEmpty() && joinWords(candidate).length > maxChars / 2 + 12) break
            result.add(0, words[idx])
            if (idx > 0 && words[idx - 1].text.trimEnd().lastOrNull() in clauseEndChars && result.size >= 2) {
                break
            }
            idx--
        }
        return result
    }

    /**
     * Produces a crisp, balanced 1-or-2-line subtitle cue (using `\n`) for the live caption overlay.
     * Never slices mid-word from the left like a scrolling ticker.
     */
    fun buildLiveCaptionText(
        committedWords: List<AsrWord>,
        openWords: List<AsrWord>,
        tailWords: List<AsrWord>,
        maxLineChars: Int = 38,
        maxLines: Int = 2
    ): String {
        val merged = ArrayList<AsrWord>(committedWords.size + openWords.size + tailWords.size)
        merged.addAll(committedWords)
        merged.addAll(openWords)
        merged.addAll(tailWords)
        val maxTotal = maxLineChars * maxLines
        val paged = if (joinWords(merged).length > maxTotal) {
            trimWordsForNewCuePage(merged, maxTotal)
        } else {
            merged
        }
        val joined = joinWords(paged)
        if (joined.isEmpty()) return ""
        return wrapSubtitleLines(joined, maxLineChars = maxLineChars, maxLines = maxLines)
    }

    /**
     * Wraps subtitle text into up to [maxLines] balanced lines without breaking words.
     */
    fun wrapSubtitleLines(text: String, maxLineChars: Int = 38, maxLines: Int = 2): String {
        val clean = text.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        if (clean.length <= maxLineChars || maxLines <= 1) return clean

        val target = clean.length / 2
        // Prefer breaking near the middle after punctuation, else nearest space to center.
        val leftSpace = clean.lastIndexOf(' ', target)
        val rightSpace = clean.indexOf(' ', target)
        val splitIdx = when {
            leftSpace > 0 && rightSpace > 0 -> {
                val leftPunct = clean[leftSpace - 1] in clauseEndChars || clean[leftSpace - 1] in sentenceEndChars
                val rightPunct = clean[rightSpace - 1] in clauseEndChars || clean[rightSpace - 1] in sentenceEndChars
                when {
                    leftPunct && (target - leftSpace) <= 12 -> leftSpace
                    rightPunct && (rightSpace - target) <= 12 -> rightSpace
                    (target - leftSpace) <= (rightSpace - target) -> leftSpace
                    else -> rightSpace
                }
            }
            leftSpace > 0 -> leftSpace
            rightSpace > 0 -> rightSpace
            else -> -1
        }
        return if (splitIdx > 0) {
            val line1 = clean.substring(0, splitIdx).trimEnd()
            val line2 = clean.substring(splitIdx + 1).trimStart()
            "$line1\n$line2"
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
