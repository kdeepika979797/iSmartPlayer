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
     * Remuxes a single interleaved segment sequence (HLS `.ts`, HLS fMP4 `.m4s`, or single-track DASH)
     * into [outputMp4]. Returns the muxed duration in milliseconds.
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
        var muxerStarted = false
        var muxVideoTrack = -1
        var muxAudioTrack = -1
        val normalizer = SegmentTimestampNormalizer()
        val buffer = ByteBuffer.allocate(BUFFER_BYTES)
        val info = MediaCodec.BufferInfo()

        try {
            muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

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
                        if (segAudioIdx < 0 && mime.startsWith("audio/")) segAudioIdx = i
                    }

                    if (!muxerStarted) {
                        if (segVideoIdx >= 0) {
                            val vFmt = extractor.getTrackFormat(segVideoIdx)
                            if (vFmt.containsKey(MediaFormat.KEY_ROTATION)) {
                                runCatching { muxer.setOrientationHint(vFmt.getInteger(MediaFormat.KEY_ROTATION)) }
                            }
                            muxVideoTrack = muxer.addTrack(vFmt)
                        }
                        if (segAudioIdx >= 0) {
                            muxAudioTrack = muxer.addTrack(extractor.getTrackFormat(segAudioIdx))
                        }
                        if (muxVideoTrack < 0 && muxAudioTrack < 0) {
                            throw IOException("No supported MP4 video/audio tracks found in segment.")
                        }
                        muxer.start()
                        muxerStarted = true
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
                    val segOffsetUs = normalizer.beginSegment(firstPts)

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
                        val ptsUs = (extractor.sampleTime + segOffsetUs).coerceAtLeast(0L)
                        info.offset = 0
                        info.size = sampleSize
                        info.presentationTimeUs = ptsUs
                        info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        muxer.writeSampleData(dstTrack, buffer, info)
                        normalizer.recordWrittenPts(ptsUs)
                        extractor.advance()
                    }
                } finally {
                    runCatching { extractor.release() }
                }
            }

            if (!muxerStarted) throw IOException("No playable frames found in downloaded segments.")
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
     * Remuxes separate video and audio DASH segment lists into one fully-indexed MP4 with
     * monotonic timestamps even if individual segments reset PTS to 0.
     */
    fun muxSeparateTrackSegments(
        videoInit: File?,
        videoSegs: List<File>,
        audioInit: File?,
        audioSegs: List<File>,
        outputMp4: File,
        scratchDir: File
    ): Long {
        val videoTemp = File(scratchDir, "dash_v_${System.nanoTime()}.mp4")
        val audioTemp = File(scratchDir, "dash_a_${System.nanoTime()}.mp4")
        try {
            remuxSegmentsToMp4(videoInit, videoSegs, videoTemp, scratchDir)
            val hasAudio = audioSegs.isNotEmpty() && runCatching {
                remuxSegmentsToMp4(audioInit, audioSegs, audioTemp, scratchDir)
            }.isSuccess

            if (!hasAudio) {
                if (outputMp4.exists()) outputMp4.delete()
                if (!videoTemp.renameTo(outputMp4)) videoTemp.copyTo(outputMp4, overwrite = true)
                return readContainerDurationMs(outputMp4)
            }

            val muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val vExtractor = MediaExtractor()
            val aExtractor = MediaExtractor()
            val buffer = ByteBuffer.allocate(BUFFER_BYTES)
            val info = MediaCodec.BufferInfo()
            var maxPtsUs = 0L
            try {
                vExtractor.setDataSource(videoTemp.absolutePath)
                aExtractor.setDataSource(audioTemp.absolutePath)
                val vIdx = (0 until vExtractor.trackCount).firstOrNull {
                    vExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
                } ?: throw IOException("No video track in DASH video stream.")
                val aIdx = (0 until aExtractor.trackCount).firstOrNull {
                    aExtractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                }
                vExtractor.selectTrack(vIdx)
                val vFmt = vExtractor.getTrackFormat(vIdx)
                if (vFmt.containsKey(MediaFormat.KEY_ROTATION)) {
                    runCatching { muxer.setOrientationHint(vFmt.getInteger(MediaFormat.KEY_ROTATION)) }
                }
                val dstV = muxer.addTrack(vFmt)
                val dstA = if (aIdx != null) {
                    aExtractor.selectTrack(aIdx)
                    runCatching { muxer.addTrack(aExtractor.getTrackFormat(aIdx)) }.getOrNull()
                } else null
                muxer.start()

                fun pump(ext: MediaExtractor, dst: Int) {
                    while (true) {
                        val size = ext.readSampleData(buffer, 0)
                        if (size < 0) break
                        val pts = ext.sampleTime.coerceAtLeast(0L)
                        info.offset = 0
                        info.size = size
                        info.presentationTimeUs = pts
                        info.flags = if ((ext.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else 0
                        muxer.writeSampleData(dst, buffer, info)
                        if (pts > maxPtsUs) maxPtsUs = pts
                        ext.advance()
                    }
                }
                pump(vExtractor, dstV)
                if (dstA != null) pump(aExtractor, dstA)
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
            throw IOException("Could not mux DASH tracks (${e.message ?: "unsupported codec"}).", e)
        } finally {
            runCatching { videoTemp.delete() }
            runCatching { audioTemp.delete() }
        }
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
