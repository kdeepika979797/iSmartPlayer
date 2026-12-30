package com.ismartplayer.playback

import com.google.common.truth.Truth.assertThat
import com.ismartplayer.playback.subtitle.ExternalSubtitleParser
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.GZIPOutputStream

class ExternalSubtitleParserTest {

    @Test
    fun `parses standard and forgiving SRT with BOM, CRLF, HTML tags, entities, and an8`() {
        val srt = "\uFEFF1\r\n" +
            "0:00:01,5 --> 00:00:04,250\r\n" +
            "{\\an8}<i>Hello</i> &amp; <font color=\"#FFFF00\">World</font>!\r\n" +
            "Line 2 &#39;ok&#39;\r\n" +
            "2\r\n" +
            "00:00:03,000 --> 00:00:06,000\r\n" +
            "<b>Second</b> cue\r\n"

        val script = ExternalSubtitleParser.parse(srt, "srt")
        assertThat(script).isNotNull()
        assertThat(script!!.isRichAss).isFalse()
        assertThat(script.cues).hasSize(2)

        val atTwo = script.activeCuesAt(2000L)
        assertThat(atTwo).hasSize(1)
        assertThat(atTwo[0].alignment).isEqualTo(8)
        assertThat(atTwo[0].spans.joinToString("") { it.text }).isEqualTo("Hello & World!\nLine 2 'ok'")
        assertThat(atTwo[0].spans.first().italic).isTrue()
        assertThat(atTwo[0].spans.first().isCustomColor).isFalse()
        val yellowSpan = atTwo[0].spans.first { it.text == "World" }
        assertThat(yellowSpan.isCustomColor).isTrue()
        assertThat(yellowSpan.colorArgb).isEqualTo(0xFFFFFF00L)

        // Overlapping cue active at 3.5s
        assertThat(script.activeCuesAt(3500L)).hasSize(2)
        // Delay shift: +1500ms moves cue 1 start from 1500ms to 3000ms
        assertThat(script.activeCuesAt(2000L, delayMs = 1500L)).isEmpty()
        assertThat(script.activeCuesAt(3100L, delayMs = 1500L)).hasSize(1)
    }

    @Test
    fun `parses WebVTT with headers, NOTE blocks, short timestamps, and cue settings`() {
        val vtt = """
            WEBVTT

            NOTE comment block ignored

            01:02.500 --> 01:05.750 align:start line:90%
            <v Speaker>Short timestamp cue

            00:02:00.000 --> 00:02:03.250
            Full VTT cue
        """.trimIndent()

        val script = ExternalSubtitleParser.parse(vtt, "vtt")
        assertThat(script).isNotNull()
        assertThat(script!!.cues).hasSize(2)
        assertThat(script.activeCuesAt(63_000L).single().spans.joinToString("") { it.text })
            .isEqualTo("Short timestamp cue")
        assertThat(script.activeCuesAt(121_000L).single().spans.joinToString("") { it.text })
            .isEqualTo("Full VTT cue")
    }

    @Test
    fun `decodes raw gzip bytes and windows-1252 fallback cleanly`() {
        val sample = "1\n00:00:01,000 --> 00:00:03,000\nCafé — “hello”\n"
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(sample.toByteArray(Charsets.UTF_8)) }
        val decodedGzip = ExternalSubtitleParser.decodeBytes(baos.toByteArray(), "UTF-8")
        assertThat(decodedGzip).contains("Café")

        val cp1252Bytes = sample.toByteArray(Charset.forName("windows-1252"))
        val decodedCp1252 = ExternalSubtitleParser.decodeBytes(cp1252Bytes, "UTF-8")
        assertThat(decodedCp1252).contains("Café")
    }

    @Test
    fun `sniffs misnamed ASS content and rejects HTML error pages cleanly`() {
        val ass = """
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:03.00,Default,,0,0,0,,Sniffed ASS
        """.trimIndent()
        val parsedAss = ExternalSubtitleParser.parse(ass, "srt")
        assertThat(parsedAss).isNotNull()
        assertThat(parsedAss!!.isRichAss).isTrue()
        assertThat(parsedAss.cues).hasSize(1)

        val html = "<!DOCTYPE html><html><body>Error 429</body></html>"
        val parsedHtml = ExternalSubtitleParser.parse(html, "srt")
        assertThat(parsedHtml).isNotNull()
        assertThat(parsedHtml!!.cues).isEmpty()

        assertThat(ExternalSubtitleParser.parse("<tt><body><p>TTML</p></body></tt>", "ttml")).isNull()
    }
}
