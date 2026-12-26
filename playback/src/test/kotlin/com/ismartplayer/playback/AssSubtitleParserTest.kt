package com.ismartplayer.playback

import com.google.common.truth.Truth.assertThat
import com.ismartplayer.playback.subtitle.AssSubtitleParser
import org.junit.Test

class AssSubtitleParserTest {

    @Test
    fun `parses styles, inline tags, alignment, and positioning`() {
        val ass = """
            [Script Info]
            PlayResX: 1920
            PlayResY: 1080

            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
            Style: Default,Arial,48,&H00FFFFFF,&H000000FF,&H00000000,&H80000000,-1,0,0,0,100,100,0,0,1,3,1,2,10,10,40,1

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.50,0:00:04.25,Default,,0,0,0,,{\an8\pos(960,270)\c&H0000FF&}Hello {\b0\i1}World\NNext Line
        """.trimIndent()

        val script = AssSubtitleParser.parse(ass)
        assertThat(script.playResX).isEqualTo(1920)
        assertThat(script.playResY).isEqualTo(1080)
        assertThat(script.styles).containsKey("default")

        val cues = script.activeCuesAt(2000L)
        assertThat(cues).hasSize(1)
        val cue = cues.first()
        assertThat(cue.startMs).isEqualTo(1500L)
        assertThat(cue.endMs).isEqualTo(4250L)
        assertThat(cue.alignment).isEqualTo(8)
        assertThat(cue.posXFraction).isWithin(0.01f).of(0.5f)
        assertThat(cue.posYFraction).isWithin(0.01f).of(0.25f)
        assertThat(cue.spans).hasSize(2)
        // ASS BGR 0x0000FF -> ARGB Red 0xFFFF0000
        assertThat(cue.spans[0].colorArgb).isEqualTo(0xFFFF0000L)
        assertThat(cue.spans[0].bold).isTrue()
        assertThat(cue.spans[1].text).isEqualTo("World\nNext Line")
        assertThat(cue.spans[1].bold).isFalse()
        assertThat(cue.spans[1].italic).isTrue()
    }

    @Test
    fun `skips vector drawing blocks cleanly`() {
        val ass = """
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:00.00,0:00:02.00,Default,,0,0,0,,{\p1}m 0 0 l 100 0 100 100{\p0}Caption
        """.trimIndent()

        val script = AssSubtitleParser.parse(ass)
        assertThat(script.cues).hasSize(1)
        assertThat(script.cues[0].spans.joinToString("") { it.text }).isEqualTo("Caption")
    }
}
