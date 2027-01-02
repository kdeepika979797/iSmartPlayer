package com.ismartplayer.core.asr

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Streaming PCM converter producing mono 16 kHz float samples in [-1, 1] required by TinyASR.
 * Maintains fractional interpolation state across consecutive buffers so audio chunk boundaries
 * never introduce clicks or timing drift.
 */
class PcmResampler(
    private var inputSampleRate: Int = TinyAsrConstants.SAMPLE_RATE_HZ,
    private var inputChannels: Int = 1
) {
    private var fracPos: Double = 0.0
    private var prevSample: Float = 0f
    private var hasPrev: Boolean = false

    fun configure(sampleRate: Int, channelCount: Int) {
        val safeRate = sampleRate.coerceAtLeast(1)
        val safeChannels = channelCount.coerceAtLeast(1)
        if (safeRate != inputSampleRate || safeChannels != inputChannels) {
            inputSampleRate = safeRate
            inputChannels = safeChannels
            reset()
        }
    }

    fun reset() {
        fracPos = 0.0
        prevSample = 0f
        hasPrev = false
    }

    /**
     * Converts little-endian 16-bit interleaved PCM bytes into mono 16 kHz float samples in [-1, 1].
     */
    fun pcm16BytesToMono16k(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): FloatArray {
        val bytesPerFrame = inputChannels * 2
        if (length < bytesPerFrame || bytesPerFrame <= 0) return FloatArray(0)
        val frameCount = length / bytesPerFrame
        val mono = FloatArray(frameCount)
        val invChannels = 1.0f / inputChannels.toFloat()
        val scale = invChannels / 32768.0f

        var pos = offset
        for (f in 0 until frameCount) {
            var sum = 0f
            for (ch in 0 until inputChannels) {
                val lo = data[pos].toInt() and 0xFF
                val hi = data[pos + 1].toInt()
                sum += ((hi shl 8) or lo).toFloat()
                pos += 2
            }
            mono[f] = (sum * scale).coerceIn(-1f, 1f)
        }
        return resampleMonoTo16k(mono)
    }

    /**
     * Converts little-endian 24-bit packed interleaved PCM bytes into mono 16 kHz float samples.
     */
    fun pcm24BytesToMono16k(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): FloatArray {
        val bytesPerFrame = inputChannels * 3
        if (length < bytesPerFrame || bytesPerFrame <= 0) return FloatArray(0)
        val frameCount = length / bytesPerFrame
        val mono = FloatArray(frameCount)
        val scale = (1.0f / inputChannels.toFloat()) / 8388608.0f
        var pos = offset
        for (f in 0 until frameCount) {
            var sum = 0f
            for (ch in 0 until inputChannels) {
                val b0 = data[pos].toInt() and 0xFF
                val b1 = (data[pos + 1].toInt() and 0xFF) shl 8
                val b2 = data[pos + 2].toInt() shl 16
                sum += (b0 or b1 or b2).toFloat()
                pos += 3
            }
            mono[f] = (sum * scale).coerceIn(-1f, 1f)
        }
        return resampleMonoTo16k(mono)
    }

    /**
     * Converts little-endian 32-bit integer interleaved PCM bytes into mono 16 kHz float samples.
     */
    fun pcm32BytesToMono16k(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): FloatArray {
        val bytesPerFrame = inputChannels * 4
        if (length < bytesPerFrame || bytesPerFrame <= 0) return FloatArray(0)
        val frameCount = length / bytesPerFrame
        val buf = ByteBuffer.wrap(data, offset, frameCount * bytesPerFrame).order(ByteOrder.LITTLE_ENDIAN)
        val mono = FloatArray(frameCount)
        val scale = (1.0 / inputChannels.toDouble()) / 2147483648.0
        for (f in 0 until frameCount) {
            var sum = 0.0
            for (ch in 0 until inputChannels) {
                sum += buf.int.toDouble()
            }
            mono[f] = (sum * scale).toFloat().coerceIn(-1f, 1f)
        }
        return resampleMonoTo16k(mono)
    }

    /**
     * Converts little-endian 32-bit float interleaved PCM bytes into mono 16 kHz float samples.
     */
    fun pcmFloatBytesToMono16k(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): FloatArray {
        val bytesPerFrame = inputChannels * 4
        if (length < bytesPerFrame || bytesPerFrame <= 0) return FloatArray(0)
        val frameCount = length / bytesPerFrame
        val buf = ByteBuffer.wrap(data, offset, frameCount * bytesPerFrame).order(ByteOrder.LITTLE_ENDIAN)
        val mono = FloatArray(frameCount)
        val invChannels = 1.0f / inputChannels.toFloat()
        for (f in 0 until frameCount) {
            var sum = 0f
            for (ch in 0 until inputChannels) {
                sum += buf.float
            }
            mono[f] = (sum * invChannels).coerceIn(-1f, 1f)
        }
        return resampleMonoTo16k(mono)
    }

    fun resampleMonoTo16k(mono: FloatArray): FloatArray {
        if (mono.isEmpty()) return FloatArray(0)
        val targetRate = TinyAsrConstants.SAMPLE_RATE_HZ
        if (inputSampleRate == targetRate) {
            prevSample = mono.last()
            hasPrev = true
            fracPos = 0.0
            return mono
        }

        val step = inputSampleRate.toDouble() / targetRate.toDouble()
        val estOut = ((mono.size - fracPos) / step).toInt().coerceAtLeast(0) + 2
        val out = FloatArray(estOut)
        var outCount = 0
        var pos = fracPos

        while (pos < mono.size) {
            val idx0 = kotlin.math.floor(pos).toInt()
            val frac = (pos - idx0).toFloat()
            val s0 = when {
                idx0 < 0 -> if (hasPrev) prevSample else mono[0]
                else -> mono[idx0]
            }
            val s1 = if (idx0 + 1 < mono.size) mono[idx0 + 1] else mono.last()
            if (outCount >= out.size) break
            out[outCount++] = (s0 + (s1 - s0) * frac).coerceIn(-1f, 1f)
            pos += step
        }

        fracPos = pos - mono.size
        prevSample = mono.last()
        hasPrev = true
        return if (outCount == out.size) out else out.copyOf(outCount)
    }
}
