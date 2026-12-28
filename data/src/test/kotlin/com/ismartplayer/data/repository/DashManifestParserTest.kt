package com.ismartplayer.data.repository

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DashManifestParserTest {

    @Test
    fun `parses static SegmentTemplate MPD with video and audio tracks`() {
        val mpd = """
            <?xml version="1.0" encoding="utf-8"?>
            <MPD type="static" mediaPresentationDuration="PT12S">
              <Period>
                <AdaptationSet contentType="video" mimeType="video/mp4">
                  <SegmentTemplate timescale="1000" duration="4000" startNumber="1"
                    initialization="video_${'$'}RepresentationID${'$'}_init.mp4"
                    media="video_${'$'}RepresentationID${'$'}_${'$'}Number%03d${'$'}.m4s" />
                  <Representation id="720p" bandwidth="2000000" />
                  <Representation id="1080p" bandwidth="5000000" />
                </AdaptationSet>
                <AdaptationSet contentType="audio" mimeType="audio/mp4">
                  <SegmentTemplate timescale="1000" duration="4000" startNumber="1"
                    initialization="audio_init.mp4"
                    media="audio_${'$'}Number${'$'}.m4s" />
                  <Representation id="a1" bandwidth="128000" />
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val plan = DashManifestParser.parse(mpd, "https://example.com/stream/manifest.mpd")
        assertThat(plan.isLive).isFalse()
        assertThat(plan.isDrmProtected).isFalse()
        assertThat(plan.videoTrack?.representationId).isEqualTo("1080p")
        assertThat(plan.videoTrack?.initUrl).isEqualTo("https://example.com/stream/video_1080p_init.mp4")
        assertThat(plan.videoTrack?.mediaUrls).containsExactly(
            "https://example.com/stream/video_1080p_001.m4s",
            "https://example.com/stream/video_1080p_002.m4s",
            "https://example.com/stream/video_1080p_003.m4s"
        ).inOrder()
        assertThat(plan.audioTrack?.mediaUrls).hasSize(3)
    }

    @Test
    fun `rejects dynamic live and DRM manifests`() {
        val liveMpd = """<MPD type="dynamic"></MPD>"""
        assertThat(DashManifestParser.parse(liveMpd, "https://example.com/live.mpd").isLive).isTrue()

        val drmMpd = """
            <MPD type="static" mediaPresentationDuration="PT10S">
              <Period>
                <AdaptationSet contentType="video">
                  <ContentProtection schemeIdUri="urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed" />
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()
        assertThat(DashManifestParser.parse(drmMpd, "https://example.com/drm.mpd").isDrmProtected).isTrue()
    }

    @Test
    fun `detects audio representation from codecs when contentType is absent`() {
        val mpd = """
            <?xml version="1.0" encoding="utf-8"?>
            <MPD type="static" mediaPresentationDuration="PT8S">
              <Period>
                <AdaptationSet mimeType="video/mp4">
                  <SegmentTemplate timescale="1000" duration="4000" startNumber="1" media="v_${'$'}Number${'$'}.m4s" />
                  <Representation id="v1" bandwidth="3000000" codecs="avc1.640028" />
                </AdaptationSet>
                <AdaptationSet>
                  <SegmentTemplate timescale="1000" duration="4000" startNumber="1" media="a_${'$'}Number${'$'}.m4s" />
                  <Representation id="a1" bandwidth="128000" codecs="mp4a.40.2" />
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val plan = DashManifestParser.parse(mpd, "https://example.com/dash/manifest.mpd")
        assertThat(plan.videoTrack?.representationId).isEqualTo("v1")
        assertThat(plan.audioTrack?.representationId).isEqualTo("a1")
        assertThat(plan.audioTrack?.mediaUrls).hasSize(2)
    }
}
