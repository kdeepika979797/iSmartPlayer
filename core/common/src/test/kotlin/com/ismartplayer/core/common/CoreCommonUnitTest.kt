package com.ismartplayer.core.common

import com.google.common.truth.Truth.assertThat
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.media.M3uEntry
import com.ismartplayer.core.common.media.M3uParser
import com.ismartplayer.core.common.media.MediaFormats
import org.junit.Test

class CoreCommonUnitTest {

    @Test
    fun formatDuration_handlesMinutesHoursAndZero() {
        assertThat(Formatters.formatDuration(0L)).isEqualTo("0:00")
        assertThat(Formatters.formatDuration(65_000L)).isEqualTo("1:05")
        assertThat(Formatters.formatDuration(3_723_000L)).isEqualTo("1:02:03")
    }

    @Test
    fun formatFileSize_formatsExpectedUnits() {
        assertThat(Formatters.formatFileSize(512L)).isEqualTo("512 B")
        assertThat(Formatters.formatFileSize(1024L)).isEqualTo("1.0 KB")
        assertThat(Formatters.formatFileSize(1024L * 1024L * 5)).isEqualTo("5.0 MB")
    }

    @Test
    fun formatResolutionLabel_detectsStandardTiers() {
        assertThat(Formatters.formatResolutionLabel(3840, 2160)).isEqualTo("4K")
        assertThat(Formatters.formatResolutionLabel(1920, 1080)).isEqualTo("1080p")
        assertThat(Formatters.formatResolutionLabel(1280, 720)).isEqualTo("720p")
    }

    @Test
    fun validateStreamUrl_acceptsSupportedSchemesAndRejectsInvalid() {
        assertThat(MediaFormats.validateStreamUrl("https://example.com/live.m3u8"))
            .isInstanceOf(MediaFormats.UrlValidationResult.Valid::class.java)
        assertThat(MediaFormats.validateStreamUrl("smb://192.168.1.10/Movies/film.mkv"))
            .isInstanceOf(MediaFormats.UrlValidationResult.Valid::class.java)
        assertThat(MediaFormats.validateStreamUrl("webdavs://nas.local/media/"))
            .isEqualTo(MediaFormats.UrlValidationResult.Valid("https://nas.local/media/", "WEBDAVS"))
        assertThat(MediaFormats.validateStreamUrl("ftp://nas.local/video.mp4"))
            .isInstanceOf(MediaFormats.UrlValidationResult.Valid::class.java)
        assertThat(MediaFormats.validateStreamUrl("javascript:alert(1)"))
            .isInstanceOf(MediaFormats.UrlValidationResult.Invalid::class.java)
        assertThat(MediaFormats.validateStreamUrl(""))
            .isInstanceOf(MediaFormats.UrlValidationResult.Invalid::class.java)
    }

    @Test
    fun m3uParser_roundTripsEntries() {
        val sample = listOf(
            M3uEntry("Big Buck Bunny", "https://example.com/bbb.m3u8", 596, "Movies", null),
            M3uEntry("Sample Audio", "https://example.com/song.mp3", 180, "Music", null)
        )
        val exported = M3uParser.export("Favorites", sample)
        val parsed = M3uParser.parse(exported)
        assertThat(parsed).hasSize(2)
        assertThat(parsed[0].title).isEqualTo("Big Buck Bunny")
        assertThat(parsed[0].url).isEqualTo("https://example.com/bbb.m3u8")
        assertThat(parsed[0].durationSeconds).isEqualTo(596)
        assertThat(parsed[0].group).isEqualTo("Movies")
        assertThat(parsed[1].title).isEqualTo("Sample Audio")
    }

    @Test
    fun mediaFormats_identifiesExtensionsAndMimeTypes() {
        assertThat(MediaFormats.isVideoFile("movie.MKV")).isTrue()
        assertThat(MediaFormats.isVideoFile("clip.rmvb")).isTrue()
        assertThat(MediaFormats.isVideoFile("capture.m2ts")).isTrue()
        assertThat(MediaFormats.isVideoFile("film.ogm")).isTrue()
        assertThat(MediaFormats.isAudioFile("track.flac")).isTrue()
        assertThat(MediaFormats.isAudioFile("audio.mka")).isTrue()
        assertThat(MediaFormats.isAudioFile("track.dts")).isTrue()
        assertThat(MediaFormats.isSubtitleFile("movie.ass")).isTrue()
        assertThat(MediaFormats.subtitleMimeType("movie.vtt")).isEqualTo("text/vtt")
        assertThat(MediaFormats.subtitleMimeType("movie.srt")).isEqualTo("application/x-subrip")

        assertThat(MediaFormats.normalizePlaybackMimeType("movie.mkv", "application/x-matroska"))
            .isEqualTo("video/x-matroska")
        assertThat(MediaFormats.normalizePlaybackMimeType("movie.mkv", "video/mkv"))
            .isEqualTo("video/x-matroska")
        assertThat(MediaFormats.normalizePlaybackMimeType("movie.mkv", "application/octet-stream"))
            .isNull()
        assertThat(MediaFormats.normalizePlaybackMimeType("audio.mka", "audio/mka"))
            .isEqualTo("audio/x-matroska")
        assertThat(MediaFormats.normalizePlaybackMimeType("https://example.com/live.m3u8", "application/octet-stream"))
            .isEqualTo("application/x-mpegURL")
        assertThat(MediaFormats.extensionForMimeType("application/x-matroska")).isEqualTo("mkv")
        assertThat(MediaFormats.extensionForMimeType("audio/x-matroska")).isEqualTo("mka")
    }
}
