package com.ismartplayer.playback.lyrics

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.Charset
import java.util.Locale

/**
 * Pure-Kotlin, bounded-memory extractor for embedded lyrics across common audio containers:
 * - **MP3 / ID3v2.2, v2.3, v2.4**: `SYLT`/`SLT` (synced) and `USLT`/`ULT` (unsynced or LRC text)
 * - **FLAC (`fLaC`)**: `VORBIS_COMMENT` metadata block (`SYNCEDLYRICS`, `LYRICS`, `UNSYNCEDLYRICS`, `LYRIC`)
 * - **OGG / Opus (`OggS`)**: `\x03vorbis` and `OpusTags` comment packets
 * - **M4A / MP4 / M4B (`ftyp`)**: `moov.udta.meta.ilst.©lyr` (skips `mdat` without loading media bytes)
 */
object EmbeddedLyricsExtractor {

    private const val MAX_ID3_TAG_BYTES = 4 * 1024 * 1024
    private const val MAX_VORBIS_BYTES = 2 * 1024 * 1024
    private const val MAX_OGG_SCAN_BYTES = 512 * 1024
    private const val MAX_MOOV_BYTES = 8 * 1024 * 1024
    private const val MAX_MP4_BOX_READ_BYTES = 2 * 1024 * 1024

    private val LYRIC_COMMENT_KEYS = setOf("SYNCEDLYRICS", "LYRICS", "UNSYNCEDLYRICS", "LYRIC")

    /**
     * Extracts lyrics from a seekable [FileChannel] (fast O(header) even for multi-GB M4A/FLAC files).
     */
    fun extract(channel: FileChannel): LyricsTrack? = runCatching {
        val fileSize = channel.size()
        if (fileSize < 12L) return null
        val header = readChannelBytes(channel, 0L, 12) ?: return null
        when {
            isId3v2(header) -> {
                channel.position(0L)
                extractFromId3v2Stream(BufferedInputStream(channelToStream(channel)))
            }
            isFlac(header) -> {
                channel.position(0L)
                extractFromFlacStream(BufferedInputStream(channelToStream(channel)))
            }
            isOgg(header) -> {
                channel.position(0L)
                extractFromOggStream(BufferedInputStream(channelToStream(channel)))
            }
            isMp4(header) -> extractFromMp4Channel(channel, fileSize)
            else -> null
        }
    }.getOrNull()

    /**
     * Extracts lyrics from any [InputStream] (bounded reads, never reads entire media payload).
     */
    fun extract(inputStream: InputStream): LyricsTrack? = runCatching {
        val buffered = BufferedInputStream(inputStream, 16 * 1024)
        buffered.mark(16)
        val header = readExact(buffered, 12) ?: return null
        buffered.reset()
        when {
            isId3v2(header) -> extractFromId3v2Stream(buffered)
            isFlac(header) -> extractFromFlacStream(buffered)
            isOgg(header) -> extractFromOggStream(buffered)
            isMp4(header) -> extractFromMp4Stream(buffered)
            else -> null
        }
    }.getOrNull()

    private fun isId3v2(h: ByteArray): Boolean =
        h.size >= 10 && h[0] == 'I'.code.toByte() && h[1] == 'D'.code.toByte() && h[2] == '3'.code.toByte()

    private fun isFlac(h: ByteArray): Boolean =
        h.size >= 4 && h[0] == 'f'.code.toByte() && h[1] == 'L'.code.toByte() &&
            h[2] == 'a'.code.toByte() && h[3] == 'C'.code.toByte()

    private fun isOgg(h: ByteArray): Boolean =
        h.size >= 4 && h[0] == 'O'.code.toByte() && h[1] == 'g'.code.toByte() &&
            h[2] == 'g'.code.toByte() && h[3] == 'S'.code.toByte()

    private fun isMp4(h: ByteArray): Boolean =
        h.size >= 8 && h[4] == 'f'.code.toByte() && h[5] == 't'.code.toByte() &&
            h[6] == 'y'.code.toByte() && h[7] == 'p'.code.toByte()

    // ==================== ID3v2 (MP3) ====================

    private fun extractFromId3v2Stream(stream: InputStream): LyricsTrack? {
        val header = readExact(stream, 10) ?: return null
        val majorVersion = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        if (majorVersion !in 2..4) return null

        val rawTagSize = readSyncsafeInt(header, 6)
        if (rawTagSize <= 0 || rawTagSize > MAX_ID3_TAG_BYTES) return null

        var data = readExact(stream, rawTagSize) ?: return null
        val tagUnsync = (flags and 0x80) != 0
        if (tagUnsync && majorVersion < 4) {
            data = deUnsync(data)
        }

        var pos = 0
        // Skip extended header if present
        if ((flags and 0x40) != 0 && majorVersion >= 3 && pos + 4 <= data.size) {
            val extSize = if (majorVersion == 4) readSyncsafeInt(data, pos) else readBigEndianInt(data, pos) + 4
            if (extSize > 0) pos += extSize
        }

        var bestUnsynced: LyricsTrack? = null

        while (pos < data.size) {
            if (data[pos] == 0.toByte()) break // padding

            val frameId: String
            val frameSize: Int
            val frameFlags2: Int
            if (majorVersion == 2) {
                if (pos + 6 > data.size) break
                frameId = String(data, pos, 3, Charsets.ISO_8859_1)
                frameSize = ((data[pos + 3].toInt() and 0xFF) shl 16) or
                    ((data[pos + 4].toInt() and 0xFF) shl 8) or
                    (data[pos + 5].toInt() and 0xFF)
                frameFlags2 = 0
                pos += 6
            } else {
                if (pos + 10 > data.size) break
                frameId = String(data, pos, 4, Charsets.ISO_8859_1)
                frameSize = if (majorVersion == 4) readSyncsafeInt(data, pos + 4) else readBigEndianInt(data, pos + 4)
                frameFlags2 = data[pos + 9].toInt() and 0xFF
                pos += 10
            }

            if (frameSize <= 0 || pos + frameSize > data.size) break
            var payload = data.copyOfRange(pos, pos + frameSize)
            pos += frameSize

            if (majorVersion == 4) {
                val hasDataLength = (frameFlags2 and 0x01) != 0
                val frameUnsync = (frameFlags2 and 0x02) != 0 || tagUnsync
                if (hasDataLength && payload.size >= 4) {
                    payload = payload.copyOfRange(4, payload.size)
                }
                if (frameUnsync) {
                    payload = deUnsync(payload)
                }
            }

            when (frameId) {
                "SYLT", "SLT" -> {
                    parseSyltFrame(payload)?.let { return it } // synced always wins
                }
                "USLT", "ULT" -> {
                    val parsed = parseUsltFrame(payload)
                    if (parsed != null) {
                        if (parsed.isSynced) return parsed
                        if (bestUnsynced == null) bestUnsynced = parsed
                    }
                }
            }
        }
        return bestUnsynced
    }

    private fun parseUsltFrame(payload: ByteArray): LyricsTrack? {
        if (payload.size < 5) return null
        val encoding = payload[0].toInt() and 0xFF
        val charset = id3Charset(encoding)
        val isTwoByteNull = encoding == 1 || encoding == 2
        val descStart = 4 // skip encoding (1) + language (3)
        val descEnd = findNullTerminator(payload, descStart, isTwoByteNull)
        if (descEnd < 0) return null
        val textStart = descEnd + if (isTwoByteNull) 2 else 1
        if (textStart >= payload.size) return null
        val rawText = decodeId3Text(payload, textStart, payload.size - textStart, encoding, charset)
        return LyricsParser.parse(rawText, LyricsSource.EMBEDDED, "Embedded (ID3)")
    }

    private fun parseSyltFrame(payload: ByteArray): LyricsTrack? {
        if (payload.size < 7) return null
        val encoding = payload[0].toInt() and 0xFF
        val timeFormat = payload[4].toInt() and 0xFF
        if (timeFormat != 2) return null // 2 = milliseconds; ignore MPEG frame counts
        val charset = id3Charset(encoding)
        val isTwoByteNull = encoding == 1 || encoding == 2
        val descStart = 6 // encoding(1) + lang(3) + timestampFormat(1) + contentType(1)
        val descEnd = findNullTerminator(payload, descStart, isTwoByteNull)
        if (descEnd < 0) return null
        var cursor = descEnd + if (isTwoByteNull) 2 else 1

        val lines = mutableListOf<LyricLine>()
        val rawBuilder = StringBuilder()
        while (cursor < payload.size) {
            val textEnd = findNullTerminator(payload, cursor, isTwoByteNull)
            if (textEnd < 0) break
            val lineText = decodeId3Text(payload, cursor, textEnd - cursor, encoding, charset)
                .replace("\r\n", " ")
                .replace('\n', ' ')
                .trim()
            val tsOffset = textEnd + if (isTwoByteNull) 2 else 1
            if (tsOffset + 4 > payload.size) break
            val tsMs = readBigEndianUInt32(payload, tsOffset)
            cursor = tsOffset + 4
            if (lineText.isNotEmpty() || lines.isNotEmpty()) {
                lines.add(LyricLine(timeMs = tsMs, text = lineText))
                rawBuilder.append(lineText).append('\n')
            }
        }
        val cleaned = lines.sortedBy { it.timeMs ?: 0L }.dropLastWhile { it.text.isBlank() }
        if (cleaned.none { it.text.isNotBlank() }) return null
        return LyricsTrack(
            lines = cleaned,
            isSynced = true,
            source = LyricsSource.EMBEDDED,
            sourceLabel = "Embedded (SYLT)",
            rawText = rawBuilder.toString().trim()
        )
    }

    private fun id3Charset(encoding: Int): Charset = when (encoding) {
        0 -> Charsets.ISO_8859_1
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        else -> Charsets.UTF_8
    }

    private fun decodeId3Text(bytes: ByteArray, offset: Int, length: Int, encoding: Int, fallback: Charset): String {
        if (length <= 0) return ""
        val decoded = if (encoding == 1 && length >= 2) {
            when {
                bytes[offset] == 0xFF.toByte() && bytes[offset + 1] == 0xFE.toByte() ->
                    String(bytes, offset + 2, length - 2, Charsets.UTF_16LE)
                bytes[offset] == 0xFE.toByte() && bytes[offset + 1] == 0xFF.toByte() ->
                    String(bytes, offset + 2, length - 2, Charsets.UTF_16BE)
                else -> String(bytes, offset, length, Charsets.UTF_16LE)
            }
        } else {
            String(bytes, offset, length, fallback)
        }
        return decoded.trimEnd('\u0000')
    }

    private fun findNullTerminator(data: ByteArray, start: Int, twoByte: Boolean): Int {
        var i = start
        if (twoByte) {
            while (i + 1 < data.size) {
                if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) return i
                i += 2
            }
        } else {
            while (i < data.size) {
                if (data[i] == 0.toByte()) return i
                i++
            }
        }
        return -1
    }

    private fun deUnsync(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size)
        var i = 0
        while (i < input.size) {
            val b = input[i]
            out.write(b.toInt() and 0xFF)
            if (b == 0xFF.toByte() && i + 1 < input.size && input[i + 1] == 0x00.toByte()) {
                i += 2
            } else {
                i++
            }
        }
        return out.toByteArray()
    }

    // ==================== FLAC (VORBIS_COMMENT) ====================

    private fun extractFromFlacStream(stream: InputStream): LyricsTrack? {
        val magic = readExact(stream, 4) ?: return null
        if (!isFlac(magic)) return null
        while (true) {
            val blockHeader = readExact(stream, 4) ?: return null
            val isLast = (blockHeader[0].toInt() and 0x80) != 0
            val blockType = blockHeader[0].toInt() and 0x7F
            val length = ((blockHeader[1].toInt() and 0xFF) shl 16) or
                ((blockHeader[2].toInt() and 0xFF) shl 8) or
                (blockHeader[3].toInt() and 0xFF)
            if (blockType == 4 && length in 8..MAX_VORBIS_BYTES) {
                val payload = readExact(stream, length) ?: return null
                parseVorbisComments(payload, 0, "Embedded (FLAC)")?.let { return it }
            } else {
                if (!skipFully(stream, length.toLong())) return null
            }
            if (isLast) break
        }
        return null
    }

    // ==================== OGG / OPUS ====================

    private fun extractFromOggStream(stream: InputStream): LyricsTrack? {
        var totalRead = 0
        val packet = ByteArrayOutputStream()
        var pagesRead = 0
        while (pagesRead < 8 && totalRead < MAX_OGG_SCAN_BYTES) {
            val header = readExact(stream, 27) ?: break
            totalRead += 27
            if (!isOgg(header)) break
            val segCount = header[26].toInt() and 0xFF
            val segTable = readExact(stream, segCount) ?: break
            totalRead += segCount
            var bodyLen = 0
            for (b in segTable) bodyLen += (b.toInt() and 0xFF)
            if (bodyLen <= 0 || totalRead + bodyLen > MAX_OGG_SCAN_BYTES) break
            val body = readExact(stream, bodyLen) ?: break
            totalRead += bodyLen
            pagesRead++

            var bodyOffset = 0
            for (segLenByte in segTable) {
                val segLen = segLenByte.toInt() and 0xFF
                if (segLen > 0) {
                    packet.write(body, bodyOffset, segLen)
                    bodyOffset += segLen
                }
                if (segLen < 255) {
                    val assembled = packet.toByteArray()
                    packet.reset()
                    checkVorbisOrOpusPacket(assembled)?.let { return it }
                }
            }
        }
        return null
    }

    private fun checkVorbisOrOpusPacket(packet: ByteArray): LyricsTrack? {
        if (packet.size > 15 &&
            packet[0] == 0x03.toByte() &&
            String(packet, 1, 6, Charsets.ISO_8859_1) == "vorbis"
        ) {
            return parseVorbisComments(packet, 7, "Embedded (OGG)")
        }
        if (packet.size > 16 &&
            String(packet, 0, 8, Charsets.ISO_8859_1) == "OpusTags"
        ) {
            return parseVorbisComments(packet, 8, "Embedded (Opus)")
        }
        return null
    }

    private fun parseVorbisComments(data: ByteArray, startOffset: Int, sourceLabel: String): LyricsTrack? {
        var pos = startOffset
        if (pos + 4 > data.size) return null
        val vendorLen = readLittleEndianUInt32(data, pos)
        if (vendorLen < 0 || pos + 4 + vendorLen + 4 > data.size) return null
        pos += 4 + vendorLen.toInt()
        val commentCount = readLittleEndianUInt32(data, pos)
        if (commentCount <= 0 || commentCount > 20_000) return null
        pos += 4

        var bestSynced: LyricsTrack? = null
        var bestUnsynced: LyricsTrack? = null

        for (i in 0 until commentCount.toInt()) {
            if (pos + 4 > data.size) break
            val len = readLittleEndianUInt32(data, pos)
            if (len < 0 || pos + 4 + len > data.size) break
            pos += 4
            val entry = String(data, pos, len.toInt(), Charsets.UTF_8)
            pos += len.toInt()
            val eqIdx = entry.indexOf('=')
            if (eqIdx <= 0) continue
            val key = entry.substring(0, eqIdx).trim().uppercase(Locale.ROOT)
            if (key !in LYRIC_COMMENT_KEYS) continue
            val value = entry.substring(eqIdx + 1)
            val parsed = LyricsParser.parse(value, LyricsSource.EMBEDDED, sourceLabel) ?: continue
            if (parsed.isSynced) {
                bestSynced = parsed
                break
            } else if (bestUnsynced == null) {
                bestUnsynced = parsed
            }
        }
        return bestSynced ?: bestUnsynced
    }

    // ==================== MP4 / M4A (iTunes ©lyr atom) ====================

    private fun extractFromMp4Channel(channel: FileChannel, fileSize: Long): LyricsTrack? {
        var pos = 0L
        while (pos + 8L <= fileSize) {
            val boxHdr = readChannelBytes(channel, pos, 8) ?: break
            var boxSize = readBigEndianUInt32(boxHdr, 0)
            val boxType = String(boxHdr, 4, 4, Charsets.ISO_8859_1)
            var headerLen = 8L
            if (boxSize == 1L) {
                val ext = readChannelBytes(channel, pos + 8L, 8) ?: break
                boxSize = readBigEndianLong(ext, 0)
                headerLen = 16L
            } else if (boxSize == 0L) {
                boxSize = fileSize - pos
            }
            if (boxSize < headerLen || pos + boxSize > fileSize) break
            if (boxType == "moov") {
                val payloadLong = boxSize - headerLen
                if (payloadLong in 8..MAX_MOOV_BYTES.toLong()) {
                    val moovBytes = readChannelBytes(channel, pos + headerLen, payloadLong.toInt()) ?: return null
                    return parseMp4ContainerForLyrics(moovBytes, 0, moovBytes.size, 0)
                }
                return null
            }
            pos += boxSize
        }
        return null
    }

    private fun extractFromMp4Stream(stream: InputStream): LyricsTrack? {
        while (true) {
            val hdr = readExact(stream, 8) ?: break
            var boxSize = readBigEndianUInt32(hdr, 0)
            val boxType = String(hdr, 4, 4, Charsets.ISO_8859_1)
            var headerLen = 8L
            if (boxSize == 1L) {
                val ext = readExact(stream, 8) ?: break
                boxSize = readBigEndianLong(ext, 0)
                headerLen = 16L
            } else if (boxSize == 0L) {
                break
            }
            val payloadSize = boxSize - headerLen
            if (payloadSize < 0) break
            if (boxType == "moov") {
                if (payloadSize in 8..MAX_MOOV_BYTES.toLong()) {
                    val moovBytes = readExact(stream, payloadSize.toInt()) ?: return null
                    return parseMp4ContainerForLyrics(moovBytes, 0, moovBytes.size, 0)
                }
                return null
            }
            if (!skipFully(stream, payloadSize)) break
        }
        return null
    }

    private fun parseMp4ContainerForLyrics(data: ByteArray, start: Int, end: Int, depth: Int): LyricsTrack? {
        if (depth > 6) return null
        var pos = start
        while (pos + 8 <= end) {
            var boxSize = readBigEndianUInt32(data, pos)
            val rawType = byteArrayOf(data[pos + 4], data[pos + 5], data[pos + 6], data[pos + 7])
            var headerLen = 8
            if (boxSize == 1L) {
                if (pos + 16 > end) break
                boxSize = readBigEndianLong(data, pos + 8)
                headerLen = 16
            } else if (boxSize == 0L) {
                boxSize = (end - pos).toLong()
            }
            if (boxSize < headerLen || pos + boxSize > end) break
            val contentStart = pos + headerLen
            val contentEnd = (pos + boxSize).toInt()
            val typeStr = String(rawType, Charsets.ISO_8859_1)

            when {
                typeStr == "udta" || typeStr == "ilst" -> {
                    parseMp4ContainerForLyrics(data, contentStart, contentEnd, depth + 1)?.let { return it }
                }
                typeStr == "meta" -> {
                    // `meta` is a FullBox with 4-byte version/flags header before child boxes
                    if (contentStart + 4 <= contentEnd) {
                        parseMp4ContainerForLyrics(data, contentStart + 4, contentEnd, depth + 1)?.let { return it }
                    }
                }
                rawType[0] == 0xA9.toByte() &&
                    rawType[1] == 'l'.code.toByte() &&
                    rawType[2] == 'y'.code.toByte() &&
                    rawType[3] == 'r'.code.toByte() -> {
                    parseMp4LyricsDataAtom(data, contentStart, contentEnd)?.let { return it }
                }
            }
            pos = contentEnd
        }
        return null
    }

    private fun parseMp4LyricsDataAtom(data: ByteArray, start: Int, end: Int): LyricsTrack? {
        var pos = start
        while (pos + 8 <= end) {
            val boxSize = readBigEndianUInt32(data, pos)
            val typeStr = String(data, pos + 4, 4, Charsets.ISO_8859_1)
            if (boxSize < 8 || pos + boxSize > end) break
            if (typeStr == "data") {
                val textStart = pos + 16 // box header (8) + type/flags (4) + locale (4)
                val textLen = (pos + boxSize).toInt() - textStart
                if (textLen in 1..MAX_MP4_BOX_READ_BYTES) {
                    val text = String(data, textStart, textLen, Charsets.UTF_8)
                    return LyricsParser.parse(text, LyricsSource.EMBEDDED, "Embedded (M4A)")
                }
            }
            pos += boxSize.toInt()
        }
        return null
    }

    // ==================== Byte / Channel Helpers ====================

    private fun readChannelBytes(channel: FileChannel, offset: Long, length: Int): ByteArray? {
        val buf = ByteBuffer.allocate(length)
        var pos = offset
        while (buf.hasRemaining()) {
            val read = channel.read(buf, pos)
            if (read <= 0) return null
            pos += read
        }
        return buf.array()
    }

    private fun channelToStream(channel: FileChannel): InputStream = object : InputStream() {
        override fun read(): Int {
            val b = ByteBuffer.allocate(1)
            return if (channel.read(b) <= 0) -1 else b.get(0).toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val buf = ByteBuffer.wrap(b, off, len)
            return channel.read(buf)
        }
    }

    private fun readExact(stream: InputStream, count: Int): ByteArray? {
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val r = stream.read(out, offset, count - offset)
            if (r <= 0) return null
            offset += r
        }
        return out
    }

    private fun skipFully(stream: InputStream, count: Long): Boolean {
        var remaining = count
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                if (stream.read() < 0) return false
                remaining--
            }
        }
        return true
    }

    private fun readSyncsafeInt(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0x7F) shl 21) or
            ((b[offset + 1].toInt() and 0x7F) shl 14) or
            ((b[offset + 2].toInt() and 0x7F) shl 7) or
            (b[offset + 3].toInt() and 0x7F)

    private fun readBigEndianInt(b: ByteArray, offset: Int): Int =
        ((b[offset].toInt() and 0xFF) shl 24) or
            ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or
            (b[offset + 3].toInt() and 0xFF)

    private fun readBigEndianUInt32(b: ByteArray, offset: Int): Long =
        readBigEndianInt(b, offset).toLong() and 0xFFFFFFFFL

    private fun readBigEndianLong(b: ByteArray, offset: Int): Long =
        (readBigEndianUInt32(b, offset) shl 32) or readBigEndianUInt32(b, offset + 4)

    private fun readLittleEndianUInt32(b: ByteArray, offset: Int): Long =
        ((b[offset].toLong() and 0xFFL)) or
            ((b[offset + 1].toLong() and 0xFFL) shl 8) or
            ((b[offset + 2].toLong() and 0xFFL) shl 16) or
            ((b[offset + 3].toLong() and 0xFFL) shl 24)
}
