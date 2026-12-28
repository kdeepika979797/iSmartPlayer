package com.ismartplayer.data.repository

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Normalizes presentation timestamps across HLS/DASH segments so that even streams with
 * per-segment PTS resets (0..10s, 0..10s, ...) or `#EXT-X-DISCONTINUITY` boundaries produce
 * a single monotonic timeline (`0..totalDuration`) inside the muxed MP4 container.
 */
class SegmentTimestampNormalizer {
    private var initialized = false
    private var currentOffsetUs = 0L
    private var maxOutputPtsUs = -1L

    val totalDurationMs: Long
        get() = if (maxOutputPtsUs > 0L) maxOutputPtsUs / 1_000L else 0L

    fun beginSegment(segMinPtsUs: Long, fallbackStepUs: Long = 33_333L): Long {
        if (!initialized) {
            initialized = true
            currentOffsetUs = -segMinPtsUs
            return currentOffsetUs
        }
        val projectedStartUs = segMinPtsUs + currentOffsetUs
        // Keep exact stream timing when segments continue monotonically (allow small B-frame overlap).
        // Rebase immediately if the next segment resets to 0 or jumps far past the previous end.
        if (projectedStartUs < maxOutputPtsUs - 500_000L || projectedStartUs > maxOutputPtsUs + 3_000_000L) {
            currentOffsetUs = (maxOutputPtsUs + fallbackStepUs.coerceAtLeast(1_000L)) - segMinPtsUs
        }
        return currentOffsetUs
    }

    fun recordWrittenPts(ptsUs: Long) {
        if (ptsUs > maxOutputPtsUs) {
            maxOutputPtsUs = ptsUs
        }
    }
}

/**
 * Remuxes HLS (fMP4 or MPEG-TS) and DASH segments into a standard, fully-indexed MP4 file
 * with accurate `mvhd`/`tkhd`/`mdhd` total duration and `stss`/`stco` seek tables so every
 * Android player shows the true full duration and seeks smoothly past segment #1 (e.g. 10s).
 */
object SegmentToMp4Remuxer {

    private const val MIN_TRUNCATED_FILE_BYTES = 15L * 1024L * 1024L
    private const val MAX_SUSPECT_DURATION_MS = 15_000L
    private const val BUFFER_BYTES = 1024 * 1024

    /**
     * Checks up to the first 3 non-empty segments to detect whether the stream already
     * carries an embedded audio track.
     */
    fun hasAudioTrack(initFile: File?, segmentFiles: List<File>, scratchDir: File): Boolean {
        val tempSeg = if (initFile != null && initFile.exists()) {
            File(scratchDir, "probe_seg_${System.nanoTime()}.mp4")
        } else null
        try {
            var checked = 0
            for (seg in segmentFiles) {
                if (!seg.exists() || seg.length() == 0L) continue
                val sourceFile = if (tempSeg != null && initFile != null) {
                    writeInitPlusSegment(initFile, seg, tempSeg)
                    tempSeg
                } else {
                    seg
                }
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(sourceFile.absolutePath)
                    for (i in 0 until extractor.trackCount) {
                        val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                        if (mime.startsWith("audio/")) return true
                    }
                } catch (_: Exception) {
                    // Continue probing next segment
                } finally {
                    runCatching { extractor.release() }
                }
                checked++
                if (checked >= 3) break
            }
            return false
        } finally {
            runCatching { tempSeg?.delete() }
        }
    }

    /**
     * Remuxes a single interleaved segment sequence (HLS `.ts`, HLS fMP4 `.m4s`, or single-track DASH)
     * into [outputMp4]. Returns the muxed duration in milliseconds.
     * Throws [IOException] if an audio track exists in source segments but cannot be muxed or produces 0 samples,
     * so callers can safely fall back to raw container concatenation without losing audio.
     */
    fun remuxSegmentsToMp4(
        initFile: File?,
        segmentFiles: List<File>,
        outputMp4: File,
        scratchDir: File
    ): Long {
        if (segmentFiles.isEmpty()) throw IOException("No media segments to remux.")
        val tempSeg = if (initFile != null && initFile.exists()) {
            File(scratchDir, "remux_seg_${System.nanoTime()}.mp4")
        } else null

        var muxer: MediaMuxer? = null
        var muxVideoTrack = -1
        var muxAudioTrack = -1
        var sawSourceAudio = false
        var audioSamplesWritten = 0L
        var lastAudioPtsUs = -1L
        var audioFallbackStepUs = 23_220L
        val normalizer = SegmentTimestampNormalizer()
        val buffer = ByteBuffer.allocate(BUFFER_BYTES)
        val info = MediaCodec.BufferInfo()

        try {
            // Pre-scan up to the first 3 non-empty segments so late-starting audio tracks aren't missed.
            var discoveredVideoFmt: MediaFormat? = null
            var discoveredAudioFmt: MediaFormat? = null
            var probed = 0
            for (seg in segmentFiles) {
                if (!seg.exists() || seg.length() == 0L) continue
                val sourceFile = if (tempSeg != null && initFile != null) {
                    writeInitPlusSegment(initFile, seg, tempSeg)
                    tempSeg
                } else {
                    seg
                }
                val probe = MediaExtractor()
                try {
                    probe.setDataSource(sourceFile.absolutePath)
                    for (i in 0 until probe.trackCount) {
                        val fmt = probe.getTrackFormat(i)
                        val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                        if (discoveredVideoFmt == null && mime.startsWith("video/")) discoveredVideoFmt = fmt
                        if (discoveredAudioFmt == null && mime.startsWith("audio/")) {
                            discoveredAudioFmt = fmt
                            sawSourceAudio = true
                        }
                    }
                } finally {
                    runCatching { probe.release() }
                }
                probed++
                if ((discoveredVideoFmt != null && discoveredAudioFmt != null) || probed >= 3) break
            }

            if (discoveredVideoFmt == null && discoveredAudioFmt == null) {
                throw IOException("No supported MP4 video/audio tracks found in segment.")
            }

            muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            if (discoveredVideoFmt != null) {
                if (discoveredVideoFmt.containsKey(MediaFormat.KEY_ROTATION)) {
                    runCatching { muxer.setOrientationHint(discoveredVideoFmt.getInteger(MediaFormat.KEY_ROTATION)) }
                }
                muxVideoTrack = muxer.addTrack(discoveredVideoFmt)
            }
            if (discoveredAudioFmt != null) {
                val aMime = discoveredAudioFmt.getString(MediaFormat.KEY_MIME).orEmpty()
                muxAudioTrack = try {
                    muxer.addTrack(discoveredAudioFmt)
                } catch (e: Exception) {
                    throw IOException("Audio codec ($aMime) is not supported in MP4 muxer.", e)
                }
            }
            muxer.start()

            val isAudioOnly = muxVideoTrack < 0 && muxAudioTrack >= 0
            for (seg in segmentFiles) {
                if (!seg.exists() || seg.length() == 0L) continue
                val sourceFile = if (tempSeg != null && initFile != null) {
                    writeInitPlusSegment(initFile, seg, tempSeg)
                    tempSeg
                } else {
                    seg
                }

                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(sourceFile.absolutePath)
                    var segVideoIdx = -1
                    var segAudioIdx = -1

                    for (i in 0 until extractor.trackCount) {
                        val fmt = extractor.getTrackFormat(i)
                        val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                        if (segVideoIdx < 0 && mime.startsWith("video/")) segVideoIdx = i
                        if (segAudioIdx < 0 && mime.startsWith("audio/")) {
                            segAudioIdx = i
                            sawSourceAudio = true
                        }
                    }

                    val selectedTracks = buildList {
                        if (segVideoIdx >= 0 && muxVideoTrack >= 0) add(segVideoIdx to muxVideoTrack)
                        if (segAudioIdx >= 0 && muxAudioTrack >= 0) add(segAudioIdx to muxAudioTrack)
                    }
                    if (selectedTracks.isEmpty()) continue

                    selectedTracks.forEach { (srcIdx, _) -> extractor.selectTrack(srcIdx) }

                    // Peek first sample PTS to anchor the segment offset while keeping A/V lip-synced.
                    val firstPts = extractor.sampleTime
                    if (firstPts < 0L) continue
                    val fallbackStep = if (isAudioOnly) audioFallbackStepUs else 33_333L
                    val segOffsetUs = normalizer.beginSegment(firstPts, fallbackStep)

                    while (true) {
                        val srcTrack = extractor.sampleTrackIndex
                        if (srcTrack < 0) break
                        val dstTrack = when (srcTrack) {
                            segVideoIdx -> muxVideoTrack
                            segAudioIdx -> muxAudioTrack
                            else -> {
                                extractor.advance()
                                continue
                            }
                        }
                        val sampleSize = extractor.readSampleData(buffer, 0)
                        if (sampleSize < 0) break
                        val rawSampleTime = extractor.sampleTime
                        if (rawSampleTime < 0L) {
                            extractor.advance()
                            continue
                        }
                        val ptsUs = (rawSampleTime + segOffsetUs).coerceAtLeast(0L)
                        info.offset = 0
                        info.size = sampleSize
                        info.presentationTimeUs = ptsUs
                        info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        muxer.writeSampleData(dstTrack, buffer, info)
                        if (dstTrack == muxAudioTrack) {
                            audioSamplesWritten++
                            if (lastAudioPtsUs >= 0L) {
                                val delta = ptsUs - lastAudioPtsUs
                                if (delta in 5_000L..100_000L) audioFallbackStepUs = delta
                            }
                            lastAudioPtsUs = ptsUs
                        }
                        normalizer.recordWrittenPts(ptsUs)
                        extractor.advance()
                    }
                } finally {
                    runCatching { extractor.release() }
                }
            }

            if (sawSourceAudio && audioSamplesWritten == 0L) {
                throw IOException("Source audio track produced zero muxed samples.")
            }
            muxer.stop()
            val durationMs = normalizer.totalDurationMs
            if (!outputMp4.exists() || outputMp4.length() == 0L || durationMs <= 0L) {
                throw IOException("Remuxed MP4 output is empty.")
            }
            return durationMs
        } catch (e: Exception) {
            runCatching { outputMp4.delete() }
            if (e is IOException) throw e
            throw IOException("Remux to MP4 failed (${e.message ?: "unsupported codec"}).", e)
        } finally {
            runCatching { tempSeg?.delete() }
            runCatching { muxer?.release() }
        }
    }

    /**
     * Remuxes separate video and audio HLS/DASH segment lists into one fully-indexed, interleaved MP4
     * with monotonic timestamps even if individual segments reset PTS to 0.
     * Never silently drops [audioSegs]: throws [IOException] if audio cannot be extracted or muxed.
     */
    fun muxSeparateTrackSegments(
        videoInit: File?,
        videoSegs: List<File>,
        audioInit: File?,
        audioSegs: List<File>,
        outputMp4: File,
        scratchDir: File
    ): Long {
        val videoTemp = File(scratchDir, "track_v_${System.nanoTime()}.mp4")
        val audioTemp = File(scratchDir, "track_a_${System.nanoTime()}.mp4")
        val audioRawTemp = File(scratchDir, "track_a_raw_${System.nanoTime()}.bin")
        try {
            remuxSegmentsToMp4(videoInit, videoSegs, videoTemp, scratchDir)

            if (audioSegs.isEmpty()) {
                if (outputMp4.exists()) outputMp4.delete()
                if (!videoTemp.renameTo(outputMp4)) videoTemp.copyTo(outputMp4, overwrite = true)
                return readContainerDurationMs(outputMp4)
            }

            // Prepare audio input: prefer normalized MP4 remux, fall back to raw concatenated segments (e.g. ADTS AAC).
            val audioInput: File = try {
                remuxSegmentsToMp4(audioInit, audioSegs, audioTemp, scratchDir)
                audioTemp
            } catch (remuxErr: Exception) {
                val concatBytes = writeConcatenated(audioInit, audioSegs, audioRawTemp)
                if (concatBytes <= 0L) {
                    throw IOException("Audio track download was empty (${remuxErr.message}).", remuxErr)
                }
                audioRawTemp
            }

            val muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val vExtractor = MediaExtractor()
            val aExtractor = MediaExtractor()
            val buffer = ByteBuffer.allocate(BUFFER_BYTES)
            val info = MediaCodec.BufferInfo()
            var maxPtsUs = 0L
            var audioSamplesWritten = 0L
            try {
                vExtractor.setDataSource(videoTemp.absolutePath)
                aExtractor.setDataSource(audioInput.absolutePath)
                val vIdx = (0 until vExtractor.trackCount).firstOrNull {
                    vExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                } ?: throw IOException("No video track found in video segments.")
                val aIdx = (0 until aExtractor.trackCount).firstOrNull {
                    aExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: throw IOException("No playable audio track found in audio segments.")

                vExtractor.selectTrack(vIdx)
                aExtractor.selectTrack(aIdx)

                val vFmt = vExtractor.getTrackFormat(vIdx)
                if (vFmt.containsKey(MediaFormat.KEY_ROTATION)) {
                    runCatching { muxer.setOrientationHint(vFmt.getInteger(MediaFormat.KEY_ROTATION)) }
                }
                val dstV = muxer.addTrack(vFmt)
                val aFmt = aExtractor.getTrackFormat(aIdx)
                val aMime = aFmt.getString(MediaFormat.KEY_MIME).orEmpty()
                val dstA = try {
                    muxer.addTrack(aFmt)
                } catch (e: Exception) {
                    throw IOException("Audio codec ($aMime) cannot be muxed into MP4 on this device.", e)
                }
                muxer.start()

                fun nextPts(ext: MediaExtractor): Long {
                    if (ext.sampleTrackIndex < 0) return Long.MAX_VALUE
                    val t = ext.sampleTime
                    return if (t < 0L) Long.MAX_VALUE else t
                }

                // Interleave video and audio samples by timestamp for strict MP4 compatibility across devices.
                var vPts = nextPts(vExtractor)
                var aPts = nextPts(aExtractor)
                while (vPts != Long.MAX_VALUE || aPts != Long.MAX_VALUE) {
                    if (vPts <= aPts) {
                        val size = vExtractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            vPts = Long.MAX_VALUE
                        } else {
                            info.offset = 0
                            info.size = size
                            info.presentationTimeUs = vPts
                            info.flags = if ((vExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                                MediaCodec.BUFFER_FLAG_KEY_FRAME
                            } else 0
                            muxer.writeSampleData(dstV, buffer, info)
                            if (vPts > maxPtsUs) maxPtsUs = vPts
                            vExtractor.advance()
                            vPts = nextPts(vExtractor)
                        }
                    } else {
                        val size = aExtractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            aPts = Long.MAX_VALUE
                        } else {
                            info.offset = 0
                            info.size = size
                            info.presentationTimeUs = aPts
                            info.flags = if ((aExtractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                                MediaCodec.BUFFER_FLAG_KEY_FRAME
                            } else 0
                            muxer.writeSampleData(dstA, buffer, info)
                            audioSamplesWritten++
                            if (aPts > maxPtsUs) maxPtsUs = aPts
                            aExtractor.advance()
                            aPts = nextPts(aExtractor)
                        }
                    }
                }

                if (audioSamplesWritten == 0L) {
                    throw IOException("Audio track produced zero playable samples.")
                }
                muxer.stop()
                return maxPtsUs / 1_000L
            } finally {
                runCatching { vExtractor.release() }
                runCatching { aExtractor.release() }
                runCatching { muxer.release() }
            }
        } catch (e: Exception) {
            runCatching { outputMp4.delete() }
            if (e is IOException) throw e
            throw IOException("Could not mux video and audio tracks (${e.message ?: "unsupported codec"}).", e)
        } finally {
            runCatching { videoTemp.delete() }
            runCatching { audioTemp.delete() }
            runCatching { audioRawTemp.delete() }
        }
    }

    private fun writeConcatenated(initFile: File?, segFiles: List<File>, outFile: File): Long {
        var bytes = 0L
        FileOutputStream(outFile, false).use { out ->
            initFile?.takeIf { it.exists() }?.inputStream()?.use { bytes += it.copyTo(out, 64 * 1024) }
            for (seg in segFiles) {
                if (seg.exists() && seg.length() > 0L) {
                    seg.inputStream().use { bytes += it.copyTo(out, 64 * 1024) }
                }
            }
            out.flush()
        }
        return bytes
    }

    /**
     * Repairs progressive fragmented MP4 downloads whose header reports a truncated duration
     * (e.g. `10s` from segment 1 even though the file contains a full-length video).
     */
    fun repairIfTruncatedDuration(file: File, scratchDir: File): Boolean {
        if (!file.exists() || file.length() < MIN_TRUNCATED_FILE_BYTES) return false
        val originalDurationMs = readContainerDurationMs(file)
        if (originalDurationMs !in 1L..MAX_SUSPECT_DURATION_MS) return false
        val repaired = File(scratchDir, "repaired_${System.nanoTime()}.mp4")
        return try {
            val newDurationMs = remuxSegmentsToMp4(
                initFile = null,
                segmentFiles = listOf(file),
                outputMp4 = repaired,
                scratchDir = scratchDir
            )
            if (newDurationMs > (originalDurationMs * 1.5).toLong() && repaired.length() > file.length() / 2) {
                if (!repaired.renameTo(file)) {
                    repaired.copyTo(file, overwrite = true)
                    repaired.delete()
                }
                true
            } else {
                repaired.delete()
                false
            }
        } catch (_: Exception) {
            runCatching { repaired.delete() }
            false
        }
    }

    private fun writeInitPlusSegment(initFile: File, segFile: File, outFile: File) {
        FileOutputStream(outFile, false).use { out ->
            initFile.inputStream().use { it.copyTo(out, 64 * 1024) }
            segFile.inputStream().use { it.copyTo(out, 64 * 1024) }
            out.flush()
        }
    }

    private fun readContainerDurationMs(file: File): Long = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrDefault(0L)
}
