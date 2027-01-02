package com.ismartplayer.core.asr

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import java.io.File

/**
 * Decodes the primary audio track of a local `content://` or `file://` media item into 16 kHz
 * mono float PCM chunks locked to container presentation timestamps (`presentationTimeUs`),
 * handling 16-bit, 24-bit packed, 32-bit int, and 32-bit float PCM outputs.
 */
object AudioTrackFileDecoder {

    private const val SAMPLE_RATE_16K = TinyAsrConstants.SAMPLE_RATE_HZ
    private const val MAX_INITIAL_LEAD_PAD_US = 60_000_000L // 60 s sanity cap against broadcast PTS bases
    private const val MAX_GAP_PAD_SAMPLES = SAMPLE_RATE_16K * 30L // 30 s sanity cap per discontinuity
    private const val SILENCE_THRESHOLD_SAMPLES = 640L // 40 ms gap threshold

    /**
     * Streams decoded mono 16 kHz float PCM arrays into [onChunk].
     *
     * @param startPositionMs optional start seek position for rolling lookahead playback decoding.
     * @param vocalPreprocess when true, applies [VocalPreprocessor] (200–3800 Hz bandpass + gentle RMS AGC)
     *                        before emitting audio chunks (music-mode `.lrc` generation only).
     * @param currentPlaybackPositionMs optional supplier returning live playhead position (ms) so
     *                                  rolling lookahead throttles decoding to at most [maxLeadMs] ahead.
     * @param throttleWait optional wait hook replacing `Thread.sleep` so seek/stop wakes immediately.
     * @param onTimelineBaseMs invoked once with the container timestamp base (ms) corresponding to
     *                         the first emitted sample so callers can offset relative timestamps.
     * @param onChunk receives `(samples, sampleCount, progressFraction)`
     * @return total duration in milliseconds reported by the container (0 if unknown)
     */
    fun decodeTo16kMono(
        context: Context,
        mediaUriString: String,
        isCancelled: () -> Boolean,
        startPositionMs: Long = 0L,
        vocalPreprocess: Boolean = false,
        currentPlaybackPositionMs: (() -> Long)? = null,
        maxLeadMs: Long = 45_000L,
        throttleWait: ((Long) -> Unit)? = null,
        onTimelineBaseMs: ((Long) -> Unit)? = null,
        onChunk: (FloatArray, Int, Float) -> Unit
    ): Long {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            val uri = Uri.parse(mediaUriString)
            when {
                uri.scheme == "file" || mediaUriString.startsWith("/") -> {
                    val file = File(uri.path ?: mediaUriString)
                    require(file.exists()) { "Media file not found on device" }
                    extractor.setDataSource(file.absolutePath)
                }
                uri.scheme == "content" -> {
                    extractor.setDataSource(context, uri, null)
                }
                else -> error("Offline AI generation currently supports local files only. Use Live AI Captions for network streams.")
            }

            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            require(audioTrackIndex >= 0 && trackFormat != null) { "No audio track found in media file" }
            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: error("Audio MIME type missing")
            val durationUs = if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
                trackFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(0L)
            } else 0L

            extractor.selectTrack(audioTrackIndex)
            val seekRequested = startPositionMs > 0L
            if (seekRequested) {
                extractor.seekTo(startPositionMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val resampler = PcmResampler(
                sampleRateOrDefault(trackFormat),
                channelsOrDefault(trackFormat)
            )
            val vocalFilter = if (vocalPreprocess) VocalPreprocessor(SAMPLE_RATE_16K) else null
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            fun applyOutputFormat(outFmt: MediaFormat) {
                val sr = sampleRateOrDefault(outFmt)
                val ch = channelsOrDefault(outFmt)
                pcmEncoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                    outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
                ) {
                    outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else {
                    AudioFormat.ENCODING_PCM_16BIT
                }
                resampler.configure(sr, ch)
            }

            runCatching { applyOutputFormat(codec.outputFormat) }

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var rawCopy = ByteArray(0)
            val silenceBlock = FloatArray(4096)
            var timelineOriginUs: Long? = null
            var pushedSamples16k = 0L

            fun emitSilenceSamples(count: Long, progress: Float) {
                var remaining = count.coerceIn(0L, MAX_GAP_PAD_SAMPLES)
                while (remaining > 0L) {
                    if (isCancelled()) error("Cancelled")
                    val n = minOf(remaining, silenceBlock.size.toLong()).toInt()
                    onChunk(silenceBlock, n, progress)
                    pushedSamples16k += n
                    remaining -= n
                }
            }

            while (!outputDone) {
                if (isCancelled()) error("Cancelled")

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val read = extractor.readSampleData(inBuf, 0)
                            if (read < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime.coerceAtLeast(0L), 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        applyOutputFormat(codec.outputFormat)
                    }
                    outIdx >= 0 -> {
                        val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (!isCodecConfig && outBuf != null && bufferInfo.size > 0) {
                            val ptsUs = bufferInfo.presentationTimeUs.coerceAtLeast(0L)
                            val originUs = timelineOriginUs ?: run {
                                // When seeking for rolling lookahead, rebase directly to the seeked frame's PTS
                                // so TinyASR decodes from 0 without padding minutes of silence.
                                // For full-file jobs, keep 0-based origin unless a broadcast PTS >60 s appears.
                                val base = if (seekRequested || ptsUs > MAX_INITIAL_LEAD_PAD_US) ptsUs else 0L
                                timelineOriginUs = base
                                onTimelineBaseMs?.invoke(base / 1000L)
                                base
                            }
                            val relativePtsUs = (ptsUs - originUs).coerceAtLeast(0L)
                            val absoluteMediaMs = (originUs + relativePtsUs) / 1000L
                            val progress = if (durationUs > 0L) {
                                (absoluteMediaMs.toFloat() / (durationUs / 1000L).coerceAtLeast(1L).toFloat())
                                    .coerceIn(0f, 0.99f)
                            } else 0f

                            // Pace lookahead decoding so we stay ahead of playhead without pegging CPU/battery.
                            if (currentPlaybackPositionMs != null) {
                                while (!isCancelled() &&
                                    (absoluteMediaMs - currentPlaybackPositionMs()) > maxLeadMs
                                ) {
                                    if (throttleWait != null) {
                                        throttleWait(150L)
                                    } else {
                                        Thread.sleep(150L)
                                    }
                                }
                                if (isCancelled()) error("Cancelled")
                            }

                            // Pad silence when container PTS jumps ahead of decoded sample count (encoder skip or gap).
                            val expectedSample = (relativePtsUs * SAMPLE_RATE_16K.toLong()) / 1_000_000L
                            val gapSamples = expectedSample - pushedSamples16k
                            if (gapSamples > SILENCE_THRESHOLD_SAMPLES && gapSamples <= MAX_GAP_PAD_SAMPLES) {
                                emitSilenceSamples(gapSamples, progress)
                            }

                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            if (rawCopy.size < bufferInfo.size) {
                                rawCopy = ByteArray(bufferInfo.size)
                            }
                            outBuf.get(rawCopy, 0, bufferInfo.size)
                            val mono16k = when (pcmEncoding) {
                                AudioFormat.ENCODING_PCM_FLOAT ->
                                    resampler.pcmFloatBytesToMono16k(rawCopy, 0, bufferInfo.size)
                                AudioFormat.ENCODING_PCM_24BIT_PACKED ->
                                    resampler.pcm24BytesToMono16k(rawCopy, 0, bufferInfo.size)
                                AudioFormat.ENCODING_PCM_32BIT ->
                                    resampler.pcm32BytesToMono16k(rawCopy, 0, bufferInfo.size)
                                else ->
                                    resampler.pcm16BytesToMono16k(rawCopy, 0, bufferInfo.size)
                            }
                            if (mono16k.isNotEmpty()) {
                                vocalFilter?.processInPlace(mono16k, mono16k.size)
                                onChunk(mono16k, mono16k.size, progress)
                                pushedSamples16k += mono16k.size
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
            return durationUs / 1000L
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun sampleRateOrDefault(fmt: MediaFormat): Int =
        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
        else 48_000

    private fun channelsOrDefault(fmt: MediaFormat): Int =
        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
        else 2
}
