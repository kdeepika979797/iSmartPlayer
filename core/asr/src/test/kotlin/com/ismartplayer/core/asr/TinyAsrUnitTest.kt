package com.ismartplayer.core.asr

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class TinyAsrUnitTest {

    @Test
    fun parseManifest_resolvesVersionRuleAndHelpers() {
        val json = """
            [
              { "languages": ["silero-vad"], "model": "https://example.com/silero_vad.onnx.gz", "version": 10 },
              { "languages": ["en", "ru", "uk"], "model": "https://example.com/en-ru-uk-v10.tzf.gz", "version": 10 },
              { "languages": ["en", "ru", "uk"], "model": "https://example.com/en-ru-uk-v12.tzf.gz", "version": 12 },
              { "languages": ["hi", "mr", "ur"], "model": "https://example.com/hi-mr-ur.tzf.gz", "version": 10 }
            ]
        """.trimIndent()
        val resolved = TinyAsrJsonParser.parseManifest(json, maxLibraryVersion = 10)
        assertThat(resolved).hasSize(3)
        assertThat(resolved.first { "en" in it.languages }.modelUrl).isEqualTo("https://example.com/en-ru-uk-v10.tzf.gz")
        assertThat(resolved.first { it.isHelper }.helperCode).isEqualTo("silero-vad")
    }

    @Test
    fun parseFallbackManifest_includesIndicAndEnglishPacks() {
        val resolved = TinyAsrJsonParser.parseManifest(TinyAsrConstants.FALLBACK_MODELS_JSON, 10)
        assertThat(resolved.any { "en" in it.languages }).isTrue()
        assertThat(resolved.any { "hi" in it.languages && "mr" in it.languages }).isTrue()
        assertThat(resolved.any { "te" in it.languages && "ta" in it.languages }).isTrue()
        assertThat(resolved.any { it.helperCode == "silero-vad" }).isTrue()
        assertThat(resolved.any { it.helperCode == "tinylid" }).isTrue()
    }

    @Test
    fun parseSessionEvents_handlesCommitPartialAndEou() {
        val json = """
            [
              {"type":"commit","words":[{"text":"Hello","start":0.2,"end":0.6},{"text":",","start":0.6,"end":0.65,"join":true}]},
              {"type":"partial","open":[{"text":"world","start":0.8,"end":1.1}],"tail":[{"text":"today","start":1.2,"end":1.5}]},
              {"type":"eou","at":1.6,"p":0.91}
            ]
        """.trimIndent()
        val events = TinyAsrJsonParser.parseSessionEvents(json)
        assertThat(events.committedWords).hasSize(2)
        assertThat(events.committedWords[1].join).isTrue()
        assertThat(events.hasPartial).isTrue()
        assertThat(events.openWords.single().text).isEqualTo("world")
        assertThat(events.tailWords.single().text).isEqualTo("today")
        assertThat(events.endOfUtteranceProbability).isWithin(0.001).of(0.91)
    }

    @Test
    fun formatters_generateValidSrtLrcAndJoinPunctuation() {
        val words = listOf(
            AsrWord("Hello", 0.5, 0.9),
            AsrWord(",", 0.9, 0.95, join = true),
            AsrWord("welcome", 1.0, 1.4),
            AsrWord("to", 1.45, 1.55),
            AsrWord("iSmartPlayer!", 1.6, 2.2),
            AsrWord("Next", 4.0, 4.3),
            AsrWord("line.", 4.35, 4.8)
        )
        assertThat(TinyAsrFormatters.joinWords(words)).isEqualTo("Hello, welcome to iSmartPlayer! Next line.")
        val segments = TinyAsrFormatters.wordsToSegments(words, pauseSplitMs = 800L)
        assertThat(segments).hasSize(2)
        val srt = TinyAsrFormatters.segmentsToSrt(segments)
        assertThat(srt).contains("00:00:00,500 --> 00:00:02,200")
        assertThat(srt).contains("Hello, welcome to iSmartPlayer!")
        assertThat(srt).contains("Next line.")

        val lrc = TinyAsrFormatters.segmentsToLrc(segments, title = "Sample Track")
        assertThat(lrc).contains("[ti:Sample Track]")
        assertThat(lrc).contains("[00:00.50]Hello, welcome to iSmartPlayer!")
        assertThat(lrc).contains("[00:04.00]Next line.")
    }

    @Test
    fun pcmResampler_downmixesStereo48kToMono16k() {
        val resampler = PcmResampler(inputSampleRate = 48_000, inputChannels = 2)
        val frames = 4800 // 100 ms at 48 kHz -> 1600 samples at 16 kHz
        val bytes = ByteArray(frames * 4)
        var pos = 0
        for (i in 0 until frames) {
            val l: Short = 16384 // +0.5
            val r: Short = 0     // 0.0 -> average +0.25
            bytes[pos++] = (l.toInt() and 0xFF).toByte()
            bytes[pos++] = ((l.toInt() shr 8) and 0xFF).toByte()
            bytes[pos++] = (r.toInt() and 0xFF).toByte()
            bytes[pos++] = ((r.toInt() shr 8) and 0xFF).toByte()
        }
        val out = resampler.pcm16BytesToMono16k(bytes)
        assertThat(out.size).isIn(1599..1602)
        assertThat(abs(out[100] - 0.25f)).isLessThan(0.01f)
    }

    @Test
    fun liveCaption_wrapsIntoBalancedTwoLineCueAndPaginatesCleanly() {
        val longUtterance = "I think we should definitely test how real movie subtitles wrap cleanly across two lines."
            .split(" ")
            .mapIndexed { idx, w -> AsrWord(w, idx * 0.3, idx * 0.3 + 0.25) }
        val cue = TinyAsrFormatters.buildLiveCaptionText(longUtterance, emptyList(), emptyList(), maxLineChars = 38, maxLines = 2)
        assertThat(cue).contains("\n")
        val lines = cue.split("\n")
        assertThat(lines.size).isEqualTo(2)
        assertThat(lines[0]).doesNotContain("  ")
        assertThat(lines[1]).endsWith("lines.")
    }

    @Test
    fun sanitizeWords_clampsImpossibleAndNonFiniteTimestamps() {
        val raw = listOf(
            AsrWord("First", 1.0, 1.4),
            AsrWord("Buggy", 171_798_709.0, 171_798_710.0),
            AsrWord("NaN", Double.NaN, Double.POSITIVE_INFINITY),
            AsrWord("Last", 4.0, 4.6)
        )
        val clean = TinyAsrFormatters.sanitizeWords(raw, mediaDurationSec = 10.0)
        assertThat(clean[0].startSec).isWithin(0.001).of(1.0)
        assertThat(clean[1].startSec).isWithin(0.001).of(1.4)
        assertThat(clean[1].endSec).isAtMost(13.0)
        assertThat(clean[2].startSec.isFinite()).isTrue()
        assertThat(clean[2].endSec.isFinite()).isTrue()
        assertThat(clean[3].startSec).isWithin(0.001).of(4.0)
    }

    @Test
    fun segmentsToLrc_insertsIntroAndInstrumentalGapMarkers() {
        val words = listOf(
            AsrWord("Opening", 12.0, 12.4),
            AsrWord("verse", 12.45, 13.0),
            AsrWord("Chorus", 22.0, 22.5),
            AsrWord("line", 22.55, 23.2)
        )
        val segs = TinyAsrFormatters.wordsToLyricSegments(words)
        val lrc = TinyAsrFormatters.segmentsToLrc(segs, title = "My Song", instrumentalGapMs = 4000L)
        assertThat(lrc).contains("[00:00.00]\n[00:12.00]Opening verse")
        assertThat(lrc).contains("[00:13.40]\n[00:22.00]Chorus line")
    }

    @Test
    fun pcmResampler_decodes24BitAnd32BitSignedSamples() {
        val resampler = PcmResampler(inputSampleRate = 16_000, inputChannels = 1)
        // +0.5 in 24-bit LE = 0x400000, -0.5 in 24-bit LE = 0xC00000
        val pcm24 = byteArrayOf(0x00, 0x00, 0x40, 0x00, 0x00, 0xC0.toByte())
        val out24 = resampler.pcm24BytesToMono16k(pcm24)
        assertThat(out24).hasLength(2)
        assertThat(abs(out24[0] - 0.5f)).isLessThan(0.001f)
        assertThat(abs(out24[1] + 0.5f)).isLessThan(0.001f)

        // +0.5 in 32-bit LE = 0x40000000, -0.5 = 0xC0000000
        val pcm32 = byteArrayOf(0x00, 0x00, 0x00, 0x40, 0x00, 0x00, 0x00, 0xC0.toByte())
        val out32 = resampler.pcm32BytesToMono16k(pcm32)
        assertThat(out32).hasLength(2)
        assertThat(abs(out32[0] - 0.5f)).isLessThan(0.001f)
        assertThat(abs(out32[1] + 0.5f)).isLessThan(0.001f)
    }
}
