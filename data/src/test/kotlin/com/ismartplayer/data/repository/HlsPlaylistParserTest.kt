package com.ismartplayer.data.repository

import com.google.common.truth.Truth.assertThat
import com.ismartplayer.core.common.media.MediaFormats
import org.junit.Test

class HlsPlaylistParserTest {

    @Test
    fun parsesMasterPlaylistAndPicksHighestBandwidthVariant() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/prog_index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=4500000,RESOLUTION=1920x1080
            high/prog_index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=1800000,RESOLUTION=1280x720
            mid/prog_index.m3u8
        """.trimIndent()

        val parsed = HlsPlaylistParser.parse(master, "https://cdn.example.com/videos/master.m3u8")
        assertThat(parsed.isMaster).isTrue()
        assertThat(parsed.bestVariantUrl).isEqualTo("https://cdn.example.com/videos/high/prog_index.m3u8")
    }

    @Test
    fun parsesVodMediaPlaylistWithAes128AndInitSegment() {
        val vod = """
            #EXTM3U
            #EXT-X-VERSION:7
            #EXT-X-MEDIA-SEQUENCE:10
            #EXT-X-MAP:URI="init.mp4"
            #EXT-X-KEY:METHOD=AES-128,URI="keys/key.bin",IV=0x0000000000000000000000000000000A
            #EXTINF:4.0,
            seg_10.m4s
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:4.0,
            seg_11.m4s
            #EXT-X-ENDLIST
        """.trimIndent()

        val parsed = HlsPlaylistParser.parse(vod, "https://cdn.example.com/hls/playlist.m3u8")
        assertThat(parsed.isMaster).isFalse()
        assertThat(parsed.isLive).isFalse()
        assertThat(parsed.isDrmProtected).isFalse()
        assertThat(parsed.initSegmentUrl).isEqualTo("https://cdn.example.com/hls/init.mp4")
        assertThat(parsed.segments).hasSize(2)
        assertThat(parsed.segments[0].url).isEqualTo("https://cdn.example.com/hls/seg_10.m4s")
        assertThat(parsed.segments[0].keyUrl).isEqualTo("https://cdn.example.com/hls/keys/key.bin")
        assertThat(parsed.segments[0].sequenceNumber).isEqualTo(10L)
        assertThat(parsed.segments[1].keyUrl).isNull()
        assertThat(parsed.segments[1].sequenceNumber).isEqualTo(11L)
    }

    @Test
    fun detectsLiveAndDrmPlaylists() {
        val live = """
            #EXTM3U
            #EXTINF:4.0,
            live_1.ts
        """.trimIndent()
        assertThat(HlsPlaylistParser.parse(live, "https://example.com/live.m3u8").isLive).isTrue()

        val drm = """
            #EXTM3U
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://key",KEYFORMAT="com.apple.fps"
            #EXTINF:4.0,
            drm_1.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        assertThat(HlsPlaylistParser.parse(drm, "https://example.com/drm.m3u8").isDrmProtected).isTrue()
    }

    @Test
    fun buildsIvBytesFromSequenceOrExplicitHex() {
        val seqIv = HlsPlaylistParser.buildIvBytes(null, 258L)
        assertThat(seqIv).hasLength(16)
        assertThat(seqIv[14]).isEqualTo(1.toByte())
        assertThat(seqIv[15]).isEqualTo(2.toByte())

        val hexIv = HlsPlaylistParser.buildIvBytes("0x0102", 0L)
        assertThat(hexIv[14]).isEqualTo(1.toByte())
        assertThat(hexIv[15]).isEqualTo(2.toByte())
    }

    @Test
    fun classifiesRemoteAndLocalUrisCorrectly() {
        assertThat(MediaFormats.isRemoteStreamUri("https://example.com/video.mp4")).isTrue()
        assertThat(MediaFormats.isRemoteStreamUri("smb://nas/movies/film.mkv")).isTrue()
        assertThat(MediaFormats.isRemoteStreamUri("ftp://host/file.avi")).isTrue()
        assertThat(MediaFormats.isRemoteStreamUri("content://media/external/video/1")).isFalse()
        assertThat(MediaFormats.isRemoteStreamUri("file:///sdcard/movie.mp4")).isFalse()
        assertThat(MediaFormats.isRemoteStreamUri("vault://abc123")).isFalse()
        assertThat(MediaFormats.isHlsStreamUri("https://example.com/master.m3u8?token=1")).isTrue()
        assertThat(MediaFormats.isDashStreamUri("https://example.com/manifest.mpd")).isTrue()
        assertThat(MediaFormats.isRtspStreamUri("rtsp://cam.local/live")).isTrue()
    }
}
