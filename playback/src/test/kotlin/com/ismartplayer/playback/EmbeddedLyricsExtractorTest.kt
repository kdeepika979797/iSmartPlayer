package com.ismartplayer.playback

import com.google.common.truth.Truth.assertThat
import com.ismartplayer.playback.lyrics.EmbeddedLyricsExtractor
import com.ismartplayer.playback.lyrics.LyricsSource
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class EmbeddedLyricsExtractorTest {

    @Test
    fun extractsId3v23UsltUtf8WithLrcTimestamps() {
        val framePayload = ByteArrayOutputStream().apply {
            write(3) // UTF-8
            write("eng".toByteArray(Charsets.ISO_8859_1))
            write(0) // empty description null terminator
            write("[00:02.00]Line one\n[00:06.50]Line two".toByteArray(Charsets.UTF_8))
        }.toByteArray()

        val id3 = wrapId3v23Frame("USLT", framePayload)
        val track = EmbeddedLyricsExtractor.extract(ByteArrayInputStream(id3))

        assertThat(track).isNotNull()
        assertThat(track!!.isSynced).isTrue()
        assertThat(track.source).isEqualTo(LyricsSource.EMBEDDED)
        assertThat(track.lines.map { it.text }).containsExactly("Line one", "Line two").inOrder()
        assertThat(track.lines[1].timeMs).isEqualTo(6_500L)
    }

    @Test
    fun extractsId3v23SyltMillisFrame() {
        val framePayload = ByteArrayOutputStream().apply {
            write(3) // UTF-8
            write("eng".toByteArray(Charsets.ISO_8859_1))
            write(2) // timestamp format = milliseconds
            write(1) // content type = lyrics
            write(0) // descriptor terminator
            write("First".toByteArray(Charsets.UTF_8)); write(0); write(beInt(1_200))
            write("Second".toByteArray(Charsets.UTF_8)); write(0); write(beInt(4_800))
        }.toByteArray()

        val id3 = wrapId3v23Frame("SYLT", framePayload)
        val track = EmbeddedLyricsExtractor.extract(ByteArrayInputStream(id3))

        assertThat(track).isNotNull()
        assertThat(track!!.isSynced).isTrue()
        assertThat(track.sourceLabel).contains("SYLT")
        assertThat(track.lines.map { it.timeMs }).containsExactly(1_200L, 4_800L).inOrder()
        assertThat(track.lines.map { it.text }).containsExactly("First", "Second").inOrder()
    }

    @Test
    fun extractsId3v23UsltUtf16WithBom() {
        val textBytes = "\uFEFFPlain UTF16 line".toByteArray(Charsets.UTF_16LE)
        val framePayload = ByteArrayOutputStream().apply {
            write(1) // UTF-16 with BOM
            write("eng".toByteArray(Charsets.ISO_8859_1))
            write(byteArrayOf(0, 0)) // empty UTF-16 descriptor null terminator
            write(textBytes)
        }.toByteArray()

        val id3 = wrapId3v23Frame("USLT", framePayload)
        val track = EmbeddedLyricsExtractor.extract(ByteArrayInputStream(id3))

        assertThat(track).isNotNull()
        assertThat(track!!.isSynced).isFalse()
        assertThat(track.lines.first().text).isEqualTo("Plain UTF16 line")
    }

    @Test
    fun extractsFlacVorbisCommentLyrics() {
        val vendor = "iSmartPlayerTest".toByteArray(Charsets.UTF_8)
        val comment = "LYRICS=[00:03.00]FLAC intro\n[00:08.00]FLAC verse".toByteArray(Charsets.UTF_8)
        val vorbis = ByteArrayOutputStream().apply {
            write(leInt(vendor.size))
            write(vendor)
            write(leInt(1)) // 1 comment
            write(leInt(comment.size))
            write(comment)
        }.toByteArray()

        val flac = ByteArrayOutputStream().apply {
            write("fLaC".toByteArray(Charsets.ISO_8859_1))
            // Metadata block header: isLast=1 (0x80) | type=4 (VORBIS_COMMENT)
            write(0x84)
            write((vorbis.size ushr 16) and 0xFF)
            write((vorbis.size ushr 8) and 0xFF)
            write(vorbis.size and 0xFF)
            write(vorbis)
        }.toByteArray()

        val track = EmbeddedLyricsExtractor.extract(ByteArrayInputStream(flac))
        assertThat(track).isNotNull()
        assertThat(track!!.isSynced).isTrue()
        assertThat(track.sourceLabel).contains("FLAC")
        assertThat(track.lines.map { it.text }).containsExactly("FLAC intro", "FLAC verse").inOrder()
    }

    @Test
    fun extractsMp4ItunesLyricsAtomSkippingMdat() {
        val lyrText = "[00:01.00]M4A synced line".toByteArray(Charsets.UTF_8)
        val dataBox = mp4Box("data", ByteArray(8) + lyrText)
        val lyrAtom = mp4Box(byteArrayOf(0xA9.toByte(), 'l'.code.toByte(), 'y'.code.toByte(), 'r'.code.toByte()), dataBox)
        val ilst = mp4Box("ilst", lyrAtom)
        val meta = mp4Box("meta", ByteArray(4) + ilst) // 4-byte FullBox version/flags
        val udta = mp4Box("udta", meta)
        val moov = mp4Box("moov", udta)
        val ftyp = mp4Box("ftyp", "M4A ".toByteArray(Charsets.ISO_8859_1) + ByteArray(8))
        val mdat = mp4Box("mdat", ByteArray(128) { 0x55 })

        val mp4 = ftyp + mdat + moov
        val track = EmbeddedLyricsExtractor.extract(ByteArrayInputStream(mp4))

        assertThat(track).isNotNull()
        assertThat(track!!.isSynced).isTrue()
        assertThat(track.sourceLabel).contains("M4A")
        assertThat(track.lines.single().text).isEqualTo("M4A synced line")
    }

    @Test
    fun extractsOpusOggCommentPacket() {
        val vendor = "opus".toByteArray(Charsets.UTF_8)
        val comment = "UNSYNCEDLYRICS=Opus lyric line".toByteArray(Charsets.UTF_8)
        val packet = ByteArrayOutputStream().apply {
            write("OpusTags".toByteArray(Charsets.ISO_8859_1))
            write(leInt(vendor.size)); write(vendor)
            write(leInt(1))
            write(leInt(comment.size)); write(comment)
        }.toByteArray()

        val oggPage = ByteArrayOutputStream().apply {
            write("OggS".toByteArray(Charsets.ISO_8859_1))
            write(ByteArray(22)) // version + flags + granule + serial + seq + crc
            write(1) // 1 segment
            write(packet.size)
            write(packet)
        }.toByteArray()

        val track = EmbeddedLyricsExtractor.extract(ByteArrayInputStream(oggPage))
        assertThat(track).isNotNull()
        assertThat(track!!.isSynced).isFalse()
        assertThat(track.sourceLabel).contains("Opus")
        assertThat(track.lines.single().text).isEqualTo("Opus lyric line")
    }

    @Test
    fun safelyHandlesTruncatedAndUnknownBytes() {
        assertThat(EmbeddedLyricsExtractor.extract(ByteArrayInputStream(byteArrayOf()))).isNull()
        assertThat(EmbeddedLyricsExtractor.extract(ByteArrayInputStream("ID3\u0003\u0000\u0000\u0000".toByteArray()))).isNull()
        assertThat(EmbeddedLyricsExtractor.extract(ByteArrayInputStream("NOT_AUDIO_FILE_123456".toByteArray()))).isNull()
    }

    private fun wrapId3v23Frame(frameId: String, payload: ByteArray): ByteArray {
        val frame = ByteArrayOutputStream().apply {
            write(frameId.toByteArray(Charsets.ISO_8859_1))
            write(beInt(payload.size))
            write(byteArrayOf(0, 0))
            write(payload)
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write("ID3".toByteArray(Charsets.ISO_8859_1))
            write(3) // v2.3
            write(0)
            write(0) // flags
            write(syncsafe(frame.size))
            write(frame)
        }.toByteArray()
    }

    private fun mp4Box(type: String, payload: ByteArray): ByteArray =
        mp4Box(type.toByteArray(Charsets.ISO_8859_1), payload)

    private fun mp4Box(typeBytes: ByteArray, payload: ByteArray): ByteArray =
        ByteArrayOutputStream().apply {
            write(beInt(8 + payload.size))
            write(typeBytes)
            write(payload)
        }.toByteArray()

    private fun beInt(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(v).array()

    private fun leInt(v: Int): ByteArray =
        ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()

    private fun syncsafe(v: Int): ByteArray = byteArrayOf(
        ((v ushr 21) and 0x7F).toByte(),
        ((v ushr 14) and 0x7F).toByte(),
        ((v ushr 7) and 0x7F).toByte(),
        (v and 0x7F).toByte()
    )
}
