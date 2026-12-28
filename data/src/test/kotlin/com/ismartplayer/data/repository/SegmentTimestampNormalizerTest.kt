package com.ismartplayer.data.repository

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SegmentTimestampNormalizerTest {

    @Test
    fun chainsSegmentsMonotonicallyWhenPtsResetsPerTenSecondSegment() {
        val norm = SegmentTimestampNormalizer()

        // Segment 0: 0..9.96s
        val off0 = norm.beginSegment(segMinPtsUs = 0L)
        assertThat(off0).isEqualTo(0L)
        norm.recordWrittenPts(9_966_666L)

        // Segment 1 resets back to 0..9.96s (common cheap HLS encoder)
        val off1 = norm.beginSegment(segMinPtsUs = 0L, fallbackStepUs = 33_334L)
        assertThat(off1).isEqualTo(10_000_000L)
        norm.recordWrittenPts(off1 + 9_966_666L)

        // Segment 2 resets back to 0..9.96s
        val off2 = norm.beginSegment(segMinPtsUs = 0L, fallbackStepUs = 33_334L)
        assertThat(off2).isEqualTo(20_000_000L)
        norm.recordWrittenPts(off2 + 9_966_666L)

        assertThat(norm.totalDurationMs).isEqualTo(29_966L)
    }

    @Test
    fun preservesContinuousNonZeroStartPtsAcrossSegments() {
        val norm = SegmentTimestampNormalizer()

        // Broadcast stream starting at 3600s
        val off0 = norm.beginSegment(segMinPtsUs = 3_600_000_000L)
        assertThat(off0).isEqualTo(-3_600_000_000L)
        norm.recordWrittenPts(10_000_000L)

        // Continuous next segment at 3610s
        val off1 = norm.beginSegment(segMinPtsUs = 3_610_000_000L)
        assertThat(off1).isEqualTo(-3_600_000_000L)
        norm.recordWrittenPts(20_000_000L)

        assertThat(norm.totalDurationMs).isEqualTo(20_000L)
    }

    @Test
    fun parsesExtinfSegmentDurationsFromHlsPlaylist() {
        val m3u = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:10
            #EXTINF:10.0,
            seg0.ts
            #EXTINF:9.5,
            seg1.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val parsed = HlsPlaylistParser.parse(m3u, "https://example.com/video/index.m3u8")
        assertThat(parsed.segments).hasSize(2)
        assertThat(parsed.segments[0].durationSec).isWithin(0.001).of(10.0)
        assertThat(parsed.segments[1].durationSec).isWithin(0.001).of(9.5)
    }
}
