package com.ismartplayer.playback

import com.google.common.truth.Truth.assertThat
import com.ismartplayer.playback.lyrics.LrclibClient
import com.ismartplayer.playback.lyrics.LyricsParser
import com.ismartplayer.playback.lyrics.LyricsSource
import org.junit.Test

class LyricsParserTest {

    @Test
    fun parsesSyncedLrcWithMultiTimestampsAndOffset() {
        val raw = "\uFEFF" + """
            [ar:Test Artist]
            [ti:Neon Sky]
            [offset:500]
            [00:05.50]First line
            [00:10.250][00:30.00]Chorus hook
            [00:15:10]Colon fraction line
            [00:20.00]
            [00:25.00]After break
        """.trimIndent()

        val track = LyricsParser.parse(raw, LyricsSource.SIDECAR_FILE, "neon.lrc")
        assertThat(track).isNotNull()
        assertThat(track!!.isSynced).isTrue()
        assertThat(track.source).isEqualTo(LyricsSource.SIDECAR_FILE)
        assertThat(track.lines.map { it.timeMs }).containsExactly(
            5_000L,   // 5500 - 500
            9_750L,   // 10250 - 500
            14_600L,  // 15100 - 500
            19_500L,  // 20000 - 500 (instrumental marker)
            24_500L,  // 25000 - 500
            29_500L   // 30000 - 500
        ).inOrder()
        assertThat(track.lines[1].text).isEqualTo("Chorus hook")
        assertThat(track.lines[5].text).isEqualTo("Chorus hook")
        assertThat(track.lines[3].text).isEmpty()

        assertThat(track.activeLineIndex(4_999L)).isEqualTo(-1)
        assertThat(track.activeLineIndex(5_000L)).isEqualTo(0)
        assertThat(track.activeLineIndex(14_600L)).isEqualTo(2)
        // User offset nudges lyrics +1s earlier
        assertThat(track.activeLineIndex(8_800L, offsetMs = 1_000L)).isEqualTo(1)
    }

    @Test
    fun fallsBackToPlainUnsyncedLyricsWhenNoTimestampsPresent() {
        val raw = """
            [ti:Acoustic Demo]
            Verse one line A
            Verse one line B

            Chorus line
        """.trimIndent()

        val track = LyricsParser.parse(raw, LyricsSource.EMBEDDED)
        assertThat(track).isNotNull()
        assertThat(track!!.isSynced).isFalse()
        assertThat(track.lines.map { it.text }).containsExactly(
            "Verse one line A",
            "Verse one line B",
            "",
            "Chorus line"
        ).inOrder()
        assertThat(track.activeLineIndex(10_000L)).isEqualTo(-1)
    }

    @Test
    fun parsesLrclibJsonResponseAndPrefersSyncedResultInSearchArray() {
        val arrayJson = """
            [
              {"id":1,"trackName":"Song","duration":200.0,"plainLyrics":"Line 1\nLine 2","syncedLyrics":null},
              {"id":2,"trackName":"Song","duration":205.0,"plainLyrics":"Plain","syncedLyrics":"[00:01.00]Hello\n[00:04.50]World"}
            ]
        """.trimIndent()

        val track = LrclibClient.parseLyricsSearchArrayJson(arrayJson, targetDurationSec = 204L)
        assertThat(track).isNotNull()
        assertThat(track!!.isSynced).isTrue()
        assertThat(track.source).isEqualTo(LyricsSource.ONLINE_LRCLIB)
        assertThat(track.lines.map { it.text }).containsExactly("Hello", "World").inOrder()
        assertThat(track.lines[1].timeMs).isEqualTo(4_500L)
    }

    @Test
    fun returnsNullOnBlankOrMetadataOnlyInput() {
        assertThat(LyricsParser.parse("   \n[ar:Nobody]\n[ti:Empty]", LyricsSource.MANUAL_FILE)).isNull()
    }

    @Test
    fun sanitizesPlaceholderArtistsAndCleansNoisyFilenames() {
        assertThat(LrclibClient.sanitizeMeta("Unknown Artist")).isNull()
        assertThat(LrclibClient.sanitizeMeta("Unknown Album")).isNull()
        assertThat(LrclibClient.sanitizeMeta("<unknown>")).isNull()
        assertThat(LrclibClient.sanitizeMeta("SMB")).isNull()
        assertThat(LrclibClient.sanitizeMeta("A-R Rahman")).isEqualTo("A-R Rahman")
        assertThat(LrclibClient.cleanQuery("01_Kesariya_(From Brahmastra)_[320kbps].mp3"))
            .isEqualTo("Kesariya")
        assertThat(LrclibClient.cleanQuery("Shape_of_You (Official Video) 128kbps.m4a"))
            .isEqualTo("Shape of You")
    }

    @Test
    fun parsesCandidateMetadataAndRanksSyncedClosestDurationFirst() {
        val arrayJson = """
            [
              {"id":1,"trackName":"Song","artistName":"Artist A","albumName":"Alb","duration":200.0,"plainLyrics":"Line 1","syncedLyrics":null},
              {"id":2,"trackName":"Song","artistName":"Artist A","albumName":"Live","duration":260.0,"plainLyrics":"Line","syncedLyrics":"[00:01.00]Far"},
              {"id":3,"trackName":"Song","artistName":"Artist A","albumName":"Studio","duration":202.0,"plainLyrics":"Line","syncedLyrics":"[00:01.00]Close"}
            ]
        """.trimIndent()

        val candidates = LrclibClient.parseCandidatesArrayJson(arrayJson, targetDurationSec = 200L)
        assertThat(candidates).hasSize(3)
        assertThat(candidates[0].albumName).isEqualTo("Studio")
        assertThat(candidates[0].durationSec).isEqualTo(202L)
        assertThat(candidates[0].track.isSynced).isTrue()
        assertThat(candidates[1].albumName).isEqualTo("Live")
        assertThat(candidates[2].track.isSynced).isFalse()
    }
}
