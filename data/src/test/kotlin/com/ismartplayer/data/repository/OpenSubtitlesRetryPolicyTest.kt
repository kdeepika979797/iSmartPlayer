package com.ismartplayer.data.repository

import com.google.common.truth.Truth.assertThat
import com.ismartplayer.core.common.format.Formatters
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Test
import java.io.EOFException
import java.io.IOException
import java.net.SocketException

class OpenSubtitlesRetryPolicyTest {

    @Test
    fun omitsSubFormatForNativelySupportedFormatsAndConvertsOthersToSrt() {
        assertThat(OpenSubtitlesSupport.buildDownloadPayloadJson(1234L, "SRT"))
            .isEqualTo("""{"file_id":1234}""")
        assertThat(OpenSubtitlesSupport.buildDownloadPayloadJson(1234L, "ass"))
            .isEqualTo("""{"file_id":1234}""")
        assertThat(OpenSubtitlesSupport.buildDownloadPayloadJson(1234L, "vtt"))
            .isEqualTo("""{"file_id":1234}""")
        assertThat(OpenSubtitlesSupport.buildDownloadPayloadJson(1234L, "sub"))
            .isEqualTo("""{"file_id":1234,"sub_format":"srt"}""")
    }

    @Test
    fun buildsCanonicalAlphabeticalSearchUrlWithSeasonAndEpisode() {
        val movieUrl = OpenSubtitlesSupport.buildSearchUrl(
            baseUrl = "https://api.opensubtitles.com/api/v1",
            query = "Inception ",
            language = "EN",
            movieHash = "0123456789abcdef"
        )
        assertThat(movieUrl).isEqualTo(
            "https://api.opensubtitles.com/api/v1/subtitles?languages=en&moviehash=0123456789abcdef&query=inception"
        )

        val episodeUrl = OpenSubtitlesSupport.buildSearchUrl(
            baseUrl = "https://api.opensubtitles.com/api/v1",
            query = "Breaking Bad",
            language = "en",
            movieHash = "0123456789abcdef",
            seasonNumber = 2,
            episodeNumber = 5
        )
        // Strict ASCII alphabetical order: episode_number, languages, query, season_number; moviehash omitted.
        val episodeKeys = episodeUrl.substringAfter('?').split('&').map { it.substringBefore('=') }
        assertThat(episodeKeys).containsExactly("episode_number", "languages", "query", "season_number").inOrder()
        val parsedEpisode = episodeUrl.toHttpUrl()
        assertThat(parsedEpisode.queryParameter("episode_number")).isEqualTo("5")
        assertThat(parsedEpisode.queryParameter("languages")).isEqualTo("en")
        assertThat(parsedEpisode.queryParameter("moviehash")).isNull()
        assertThat(parsedEpisode.queryParameter("query")).isEqualTo("breaking bad")
        assertThat(parsedEpisode.queryParameter("season_number")).isEqualTo("2")

        val allLangSeasonUrl = OpenSubtitlesSupport.buildSearchUrl(
            baseUrl = "https://api.opensubtitles.com/api/v1",
            query = "Dark",
            language = "all",
            movieHash = null,
            seasonNumber = 1,
            episodeNumber = 0
        )
        assertThat(allLangSeasonUrl).isEqualTo(
            "https://api.opensubtitles.com/api/v1/subtitles?query=dark&season_number=1"
        )
    }

    @Test
    fun parsesEpisodeHintsFromCommonTitles() {
        val sxe = Formatters.parseEpisodeHint("Breaking.Bad.S02E05.1080p.BluRay.x264.mkv")
        assertThat(sxe.query).isEqualTo("Breaking Bad")
        assertThat(sxe.season).isEqualTo(2)
        assertThat(sxe.episode).isEqualTo(5)

        val xFmt = Formatters.parseEpisodeHint("Dark (2017) - 1x02 - Lies.mp4")
        assertThat(xFmt.query).isEqualTo("Dark (2017)")
        assertThat(xFmt.season).isEqualTo(1)
        assertThat(xFmt.episode).isEqualTo(2)

        val words = Formatters.parseEpisodeHint("Severance Season 1 Episode 9.mkv")
        assertThat(words.query).isEqualTo("Severance")
        assertThat(words.season).isEqualTo(1)
        assertThat(words.episode).isEqualTo(9)

        val movie = Formatters.parseEpisodeHint("Interstellar.2014.1080p.mkv")
        assertThat(movie.query).isEqualTo("Interstellar.2014.1080p.mkv")
        assertThat(movie.season).isNull()
        assertThat(movie.episode).isNull()
    }

    @Test
    fun identifiesRetryableConnectionResetAndHttpCodes() {
        assertThat(OpenSubtitlesSupport.isRetryableIoError(SocketException("Connection reset"))).isTrue()
        assertThat(OpenSubtitlesSupport.isRetryableIoError(EOFException("unexpected end of stream"))).isTrue()
        assertThat(OpenSubtitlesSupport.isRetryableIoError(IOException("stream was reset: CANCEL"))).isTrue()
        assertThat(OpenSubtitlesSupport.isRetryableIoError(IOException("invalid json"))).isFalse()

        assertThat(OpenSubtitlesSupport.isRetryableHttpCode(429)).isTrue()
        assertThat(OpenSubtitlesSupport.isRetryableHttpCode(502)).isTrue()
        assertThat(OpenSubtitlesSupport.isRetryableHttpCode(503)).isTrue()
        assertThat(OpenSubtitlesSupport.isRetryableHttpCode(504)).isTrue()
        assertThat(OpenSubtitlesSupport.isRetryableHttpCode(401)).isFalse()
        assertThat(OpenSubtitlesSupport.isRetryableHttpCode(404)).isFalse()
    }

    @Test
    fun clampsRetryAfterHeaderAndFormatsHelpfulResetMessage() {
        assertThat(OpenSubtitlesSupport.parseRetryAfterMs("2", 500L)).isEqualTo(2_000L)
        assertThat(OpenSubtitlesSupport.parseRetryAfterMs("99", 500L)).isEqualTo(3_000L)
        assertThat(OpenSubtitlesSupport.parseRetryAfterMs(null, 650L)).isEqualTo(650L)

        val msg = OpenSubtitlesSupport.formatTransportError(
            SocketException("Connection reset"),
            listOf("H2", "H1", "H1-IPv4", "H1-TLS1.2")
        )
        assertThat(msg).contains("OpenSubtitles.com REST API v1")
        assertThat(msg).contains("Connection reset")
        assertThat(msg).contains("H2 → H1 → H1-IPv4 → H1-TLS1.2")
    }

    @Test
    fun prioritizesIpv4AndKeepsIpv6OnlyFallback() {
        val v6 = java.net.InetAddress.getByName("2606:4700::1")
        val v4 = java.net.InetAddress.getByName("104.18.0.1")
        assertThat(OpenSubtitlesSupport.prioritizeIpv4(listOf(v6, v4))).containsExactly(v4)
        assertThat(OpenSubtitlesSupport.prioritizeIpv4(listOf(v6))).containsExactly(v6)
    }
}
