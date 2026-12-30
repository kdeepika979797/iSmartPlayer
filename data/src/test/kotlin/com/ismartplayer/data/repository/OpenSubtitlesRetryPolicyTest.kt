package com.ismartplayer.data.repository

import com.google.common.truth.Truth.assertThat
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

        val msg = OpenSubtitlesSupport.formatTransportError(SocketException("Connection reset"))
        assertThat(msg).contains("OpenSubtitles.com REST API v1")
        assertThat(msg).contains("Connection reset")
    }
}
