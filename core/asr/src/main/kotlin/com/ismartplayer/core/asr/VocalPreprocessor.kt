package com.ismartplayer.core.asr

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lightweight streaming vocal preprocessor for 16 kHz mono float PCM used only during
 * music-mode offline `.lrc` generation.
 *
 * Applies a 2nd-order Butterworth bandpass (200 Hz – 3800 Hz) to attenuate kick drums/sub-bass
 * and cymbals/hi-hats, followed by a gentle noise-gated RMS AGC targeting ~-16 dBFS so sung
 * vocals clear lowered Silero VAD thresholds cleanly without clipping or amplifying silence.
 */
class VocalPreprocessor(
    sampleRateHz: Int = TinyAsrConstants.SAMPLE_RATE_HZ,
    highPassCutoffHz: Double = 200.0,
    lowPassCutoffHz: Double = 3800.0,
    private val targetRms: Float = 0.16f,
    private val noiseFloorRms: Float = 0.008f,
    private val minGain: Float = 0.5f,
    private val maxGain: Float = 4.0f
) {
    private val hpf: Biquad = Biquad.butterworthHighPass(sampleRateHz.toDouble(), highPassCutoffHz)
    private val lpf: Biquad = Biquad.butterworthLowPass(sampleRateHz.toDouble(), lowPassCutoffHz)
    private var currentGain: Float = 1.0f

    fun reset() {
        hpf.reset()
        lpf.reset()
        currentGain = 1.0f
    }

    /**
     * Filters and gently normalizes the first [count] samples of [samples] in place.
     */
    fun processInPlace(samples: FloatArray, count: Int = samples.size) {
        val n = count.coerceIn(0, samples.size)
        if (n == 0) return

        var sumSq = 0.0
        for (i in 0 until n) {
            val filtered = lpf.process(hpf.process(samples[i].toDouble())).toFloat()
            samples[i] = filtered
            sumSq += (filtered * filtered).toDouble()
        }

        val rms = sqrt(sumSq / n.toDouble()).toFloat()
        val desiredGain = if (rms.isFinite() && rms >= noiseFloorRms) {
            (targetRms / rms).coerceIn(minGain, maxGain)
        } else {
            1.0f
        }
        // Smooth gain changes across chunks so transients never pump.
        currentGain = (currentGain * 0.7f + desiredGain * 0.3f).coerceIn(minGain, maxGain)

        val g = currentGain
        for (i in 0 until n) {
            val v = samples[i] * g
            samples[i] = when {
                !v.isFinite() -> 0f
                v > 0.99f -> 0.99f
                v < -0.99f -> -0.99f
                else -> v
            }
        }
    }

    private class Biquad(
        private val b0: Double,
        private val b1: Double,
        private val b2: Double,
        private val a1: Double,
        private val a2: Double
    ) {
        private var z1: Double = 0.0
        private var z2: Double = 0.0

        fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }

        fun reset() {
            z1 = 0.0
            z2 = 0.0
        }

        companion object {
            private const val BUTTERWORTH_Q = 0.7071067811865476

            fun butterworthHighPass(sampleRate: Double, cutoffHz: Double): Biquad {
                val safeFc = cutoffHz.coerceIn(10.0, sampleRate * 0.45)
                val w0 = 2.0 * PI * safeFc / sampleRate
                val cosW0 = cos(w0)
                val alpha = sin(w0) / (2.0 * BUTTERWORTH_Q)
                val a0 = 1.0 + alpha
                val b0 = (1.0 + cosW0) * 0.5 / a0
                val b1 = -(1.0 + cosW0) / a0
                val b2 = (1.0 + cosW0) * 0.5 / a0
                val a1 = -2.0 * cosW0 / a0
                val a2 = (1.0 - alpha) / a0
                return Biquad(b0, b1, b2, a1, a2)
            }

            fun butterworthLowPass(sampleRate: Double, cutoffHz: Double): Biquad {
                val safeFc = cutoffHz.coerceIn(20.0, sampleRate * 0.48)
                val w0 = 2.0 * PI * safeFc / sampleRate
                val cosW0 = cos(w0)
                val alpha = sin(w0) / (2.0 * BUTTERWORTH_Q)
                val a0 = 1.0 + alpha
                val b0 = (1.0 - cosW0) * 0.5 / a0
                val b1 = (1.0 - cosW0) / a0
                val b2 = (1.0 - cosW0) * 0.5 / a0
                val a1 = -2.0 * cosW0 / a0
                val a2 = (1.0 - alpha) / a0
                return Biquad(b0, b1, b2, a1, a2)
            }
        }
    }
}
