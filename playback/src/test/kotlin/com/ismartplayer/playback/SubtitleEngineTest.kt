package com.ismartplayer.playback

import com.google.common.truth.Truth.assertThat
import com.ismartplayer.playback.subtitle.SubtitleEngine
import org.junit.Test

class SubtitleEngineTest {

    @Test
    fun shiftSrtTimestamps_shiftsForwardAndClampsZero() {
        val srt = """
            1
            00:00:01,500 --> 00:00:04,000
            Hello iSmartPlayer
        """.trimIndent()
        val forward = SubtitleEngine.shiftSrtTimestamps(srt, 2500L)
        assertThat(forward).contains("00:00:04,000 --> 00:00:06,500")

        val backwardClamped = SubtitleEngine.shiftSrtTimestamps(srt, -3000L)
        assertThat(backwardClamped).contains("00:00:00,000 --> 00:00:01,000")
    }

    @Test
    fun shiftVttTimestamps_shiftsCorrectly() {
        val vtt = """
            WEBVTT

            00:01:00.250 --> 00:01:03.750
            Caption line
        """.trimIndent()
        val shifted = SubtitleEngine.shiftVttTimestamps(vtt, -250L)
        assertThat(shifted).contains("00:01:00.000 --> 00:01:03.500")
    }
}
