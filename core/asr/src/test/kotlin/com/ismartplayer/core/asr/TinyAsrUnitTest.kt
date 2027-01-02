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
}
