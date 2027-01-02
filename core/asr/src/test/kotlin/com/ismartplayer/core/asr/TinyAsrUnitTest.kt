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

    private fun sineWave(freqHz: Double, amplitude: Float, sampleCount: Int, sampleRate: Int = 16_000): FloatArray =
        FloatArray(sampleCount) { i ->
            (amplitude * kotlin.math.sin(2.0 * kotlin.math.PI * freqHz * i / sampleRate)).toFloat()
        }

    private fun rms(samples: FloatArray, start: Int = 0): Float {
        var sum = 0.0
        val n = (samples.size - start).coerceAtLeast(1)
        for (i in start until samples.size) {
            sum += (samples[i] * samples[i]).toDouble()
        }
        return kotlin.math.sqrt(sum / n).toFloat()
    }

    @Test
    fun vocalPreprocessor_attenuatesBassAndHissRelativeToVocalBand() {
        val sr = 16_000
        val len = 8_000 // 0.5 s
        val low = sineWave(60.0, 0.25f, len, sr)
        val vocal = sineWave(1_000.0, 0.25f, len, sr)
        val hiss = sineWave(6_500.0, 0.25f, len, sr)

        // Compare steady-state response after biquad settle (second half) with AGC disabled via fixed range.
        val lowFilter = VocalPreprocessor(sr, minGain = 1.0f, maxGain = 1.0f)
        val vocalFilter = VocalPreprocessor(sr, minGain = 1.0f, maxGain = 1.0f)
        val hissFilter = VocalPreprocessor(sr, minGain = 1.0f, maxGain = 1.0f)

        lowFilter.processInPlace(low)
        vocalFilter.processInPlace(vocal)
        hissFilter.processInPlace(hiss)

        val lowRms = rms(low, len / 2)
        val vocalRms = rms(vocal, len / 2)
        val hissRms = rms(hiss, len / 2)

        assertThat(vocalRms).isGreaterThan(0.14f)
        assertThat(lowRms).isLessThan(vocalRms * 0.25f)
        assertThat(hissRms).isLessThan(vocalRms * 0.45f)
    }

    @Test
    fun vocalPreprocessor_boostsQuietVocalsWithoutAmplifyingSilence() {
        val sr = 16_000
        val quietVocal = sineWave(1_000.0, 0.05f, 4_000, sr)
        val silence = FloatArray(4_000) { 0.0005f }

        val vocalPrep = VocalPreprocessor(sr)
        val inputRms = rms(quietVocal)
        // Run two chunks so smoothed gain steps toward target.
        val chunk2 = sineWave(1_000.0, 0.05f, 4_000, sr)
        vocalPrep.processInPlace(quietVocal)
        vocalPrep.processInPlace(chunk2)
        assertThat(rms(chunk2, 1_000)).isGreaterThan(inputRms * 1.8f)

        val silencePrep = VocalPreprocessor(sr)
        silencePrep.processInPlace(silence)
        assertThat(rms(silence, 1_000)).isLessThan(0.002f)
    }

    @Test
    fun pcmChunkCoalescer_emitsExactBlocksAndResetsCleanly() {
        val coalescer = PcmChunkCoalescer(targetChunkSamples = 5_120)
        val emitted = mutableListOf<FloatArray>()

        // Push 10 small 1,000-sample callbacks -> 1 full 5,120 block, 4,880 buffered.
        repeat(10) { idx ->
            coalescer.push(FloatArray(1_000) { idx.toFloat() }) { emitted.add(it) }
        }
        assertThat(emitted).hasSize(1)
        assertThat(emitted[0]).hasLength(5_120)
        assertThat(emitted[0][0]).isEqualTo(0f)
        assertThat(emitted[0][5_119]).isEqualTo(5f)

        // Reset discards partial tail.
        coalescer.reset()
        coalescer.push(FloatArray(1_000) { 9f }) { emitted.add(it) }
        assertThat(emitted).hasSize(1)
    }

    @Test
    fun lookaheadCueLookup_findsActiveCueAndReturnsNullInGaps() {
        val segs = listOf(
            AsrSubtitleSegment(1, 1_000L, 3_000L, "First line"),
            AsrSubtitleSegment(2, 5_000L, 7_500L, "Second line"),
            AsrSubtitleSegment(3, 8_000L, 10_000L, "Third line")
        )
        assertThat(LookaheadCueLookup.findActiveSegment(segs, 500L)).isNull()
        assertThat(LookaheadCueLookup.findActiveSegment(segs, 1_000L)?.text).isEqualTo("First line")
        assertThat(LookaheadCueLookup.findActiveSegment(segs, 4_000L)).isNull()
        assertThat(LookaheadCueLookup.findActiveSegment(segs, 6_200L)?.text).isEqualTo("Second line")
        assertThat(LookaheadCueLookup.findActiveSegment(segs, 12_000L)).isNull()
    }

    @Test
    fun sidecarWriter_buildsCleanSiblingFileNames() {
        assertThat(
            AsrSidecarWriter.buildSidecarFileName("Inception (2010).mkv", "en", "srt")
        ).isEqualTo("Inception (2010).en.srt")

        assertThat(
            AsrSidecarWriter.buildSidecarFileName("Track: 01/Live?.mp3", "hi-Deva", ".LRC")
        ).isEqualTo("Track_ 01_Live_.hi-Deva.lrc")

        assertThat(
            AsrSidecarWriter.buildSidecarFileName("   ", "te", "srt", fallbackHash = "abc123")
        ).isEqualTo("abc123.te.srt")
    }
}


