package com.ismartplayer.playback.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.ismartplayer.domain.model.EqualizerPresets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton

data class EqualizerBandUi(
    val index: Short,
    val centerFreqHz: Int,
    val levelMb: Short
)

data class EqualizerSnapshot(
    val isSupported: Boolean = false,
    val isEnabled: Boolean = false,
    val presetName: String = "Normal",
    val minLevelMb: Short = -1500,
    val maxLevelMb: Short = 1500,
    val bands: List<EqualizerBandUi> = emptyList(),
    val bassBoostSupported: Boolean = false,
    val bassBoostStrength: Int = 0,
    val virtualizerSupported: Boolean = false,
    val virtualizerStrength: Int = 0,
    val volumeBoostSupported: Boolean = false,
    val volumeBoostPercent: Int = 100
)

@Singleton
class AudioEffectsManager @Inject constructor() {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var currentSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var currentBoostPercent: Int = 100

    private val _state = MutableStateFlow(EqualizerSnapshot())
    val state: StateFlow<EqualizerSnapshot> = _state.asStateFlow()

    @Synchronized
    fun attachToSession(
        audioSessionId: Int,
        enabled: Boolean,
        presetName: String,
        savedBandLevelsCsv: String,
        bassStrength: Int,
        virtualizerStrength: Int
    ) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return
        if (currentSessionId == audioSessionId && equalizer != null) {
            setEnabled(enabled)
            return
        }
        release()
        currentSessionId = audioSessionId

        val eq = runCatching { Equalizer(0, audioSessionId) }.getOrNull()
        val bass = runCatching { BassBoost(0, audioSessionId) }.getOrNull()
        val virt = runCatching { Virtualizer(0, audioSessionId) }.getOrNull()
        val enhancer = runCatching { LoudnessEnhancer(audioSessionId) }.getOrNull()

        equalizer = eq
        bassBoost = bass
        virtualizer = virt
        loudnessEnhancer = enhancer

        if (eq != null) {
            val range = eq.bandLevelRange
            val minMb = range.getOrElse(0) { (-1500).toShort() }
            val maxMb = range.getOrElse(1) { 1500.toShort() }
            val bandCount = eq.numberOfBands.toInt()
            val savedLevels = savedBandLevelsCsv.split(',')
                .mapNotNull { it.trim().toShortOrNull() }
                .takeIf { it.size == bandCount }

            val targetLevels = savedLevels ?: EqualizerPresets.gainsForPreset(presetName, bandCount, minMb, maxMb)
            for (i in 0 until bandCount) {
                runCatching { eq.setBandLevel(i.toShort(), targetLevels[i]) }
            }
            runCatching { eq.enabled = enabled }
        }

        bass?.let {
            runCatching {
                it.setStrength(bassStrength.coerceIn(0, 1000).toShort())
                it.enabled = enabled && bassStrength > 0
            }
        }
        virt?.let {
            runCatching {
                it.setStrength(virtualizerStrength.coerceIn(0, 1000).toShort())
                it.enabled = enabled && virtualizerStrength > 0
            }
        }
        enhancer?.let {
            val gainMb = ((currentBoostPercent - 100).coerceIn(0, 100)) * 15
            runCatching {
                it.setTargetGain(gainMb)
                it.enabled = currentBoostPercent > 100
            }
        }

        publishState(enabled, presetName, bassStrength, virtualizerStrength)
    }

    @Synchronized
    fun setVolumeBoostPercent(percent: Int): Boolean {
        val clamped = percent.coerceIn(100, 200)
        currentBoostPercent = clamped
        val enhancer = loudnessEnhancer
        if (enhancer != null) {
            val gainMb = (clamped - 100) * 15 // up to +1500 mB (+15 dB)
            runCatching {
                enhancer.setTargetGain(gainMb)
                enhancer.enabled = clamped > 100
            }
        }
        _state.value = _state.value.copy(
            volumeBoostSupported = enhancer != null,
            volumeBoostPercent = clamped
        )
        return enhancer != null
    }

    @Synchronized
    fun setEnabled(enabled: Boolean) {
        runCatching { equalizer?.enabled = enabled }
        val s = _state.value
        runCatching { bassBoost?.enabled = enabled && s.bassBoostStrength > 0 }
        runCatching { virtualizer?.enabled = enabled && s.virtualizerStrength > 0 }
        _state.value = s.copy(isEnabled = enabled)
    }

    @Synchronized
    fun applyPreset(presetName: String) {
        val eq = equalizer ?: return
        val range = eq.bandLevelRange
        val minMb = range.getOrElse(0) { (-1500).toShort() }
        val maxMb = range.getOrElse(1) { 1500.toShort() }
        val gains = EqualizerPresets.gainsForPreset(presetName, eq.numberOfBands.toInt(), minMb, maxMb)
        gains.forEachIndexed { idx, mb ->
            runCatching { eq.setBandLevel(idx.toShort(), mb) }
        }
        val s = _state.value
        publishState(s.isEnabled, presetName, s.bassBoostStrength, s.virtualizerStrength)
    }

    @Synchronized
    fun setBandLevel(bandIndex: Short, levelMb: Short) {
        val eq = equalizer ?: return
        runCatching { eq.setBandLevel(bandIndex, levelMb) }
        val s = _state.value
        publishState(s.isEnabled, "Custom", s.bassBoostStrength, s.virtualizerStrength)
    }

    @Synchronized
    fun setBassBoost(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        bassBoost?.let {
            runCatching {
                it.setStrength(clamped.toShort())
                it.enabled = _state.value.isEnabled && clamped > 0
            }
        }
        _state.value = _state.value.copy(bassBoostStrength = clamped)
    }

    @Synchronized
    fun setVirtualizer(strength: Int) {
        val clamped = strength.coerceIn(0, 1000)
        virtualizer?.let {
            runCatching {
                it.setStrength(clamped.toShort())
                it.enabled = _state.value.isEnabled && clamped > 0
            }
        }
        _state.value = _state.value.copy(virtualizerStrength = clamped)
    }

    fun getBandsCsv(): String = _state.value.bands.joinToString(",") { it.levelMb.toString() }

    private fun publishState(enabled: Boolean, presetName: String, bassStrength: Int, virtStrength: Int) {
        val eq = equalizer
        val bands = if (eq != null) {
            (0 until eq.numberOfBands.toInt()).map { idx ->
                val shortIdx = idx.toShort()
                EqualizerBandUi(
                    index = shortIdx,
                    centerFreqHz = eq.getCenterFreq(shortIdx) / 1000,
                    levelMb = eq.getBandLevel(shortIdx)
                )
            }
        } else {
            emptyList()
        }
        val range = eq?.bandLevelRange
        _state.value = EqualizerSnapshot(
            isSupported = eq != null,
            isEnabled = enabled,
            presetName = presetName,
            minLevelMb = range?.getOrElse(0) { (-1500).toShort() } ?: (-1500).toShort(),
            maxLevelMb = range?.getOrElse(1) { 1500.toShort() } ?: 1500.toShort(),
            bands = bands,
            bassBoostSupported = bassBoost?.strengthSupported == true,
            bassBoostStrength = bassStrength,
            virtualizerSupported = virtualizer?.strengthSupported == true,
            virtualizerStrength = virtStrength,
            volumeBoostSupported = loudnessEnhancer != null,
            volumeBoostPercent = currentBoostPercent
        )
    }

    @Synchronized
    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        loudnessEnhancer = null
        currentSessionId = C.AUDIO_SESSION_ID_UNSET
    }
}

/**
 * Real Media3 AudioProcessor providing live mono downmix and positive PCM delay synchronization.
 */
@UnstableApi
class AudioDelayAndMonoProcessor : BaseAudioProcessor() {

    @Volatile var monoEnabled: Boolean = false
    @Volatile var delayMs: Long = 0L

    private var delayBuffer: ByteArray = ByteArray(0)
    private var writePos: Int = 0
    private var readPos: Int = 0
    private var filledBytes: Int = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        resetDelayBuffer(inputAudioFormat)
        return inputAudioFormat
    }

    override fun onFlush() {
        writePos = 0
        readPos = 0
        filledBytes = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val bytesPerSampleFrame = inputAudioFormat.bytesPerFrame.coerceAtLeast(2)
        val channels = inputAudioFormat.channelCount
        val targetDelayBytes = ((delayMs.coerceIn(0L, MAX_DELAY_MS) *
            inputAudioFormat.sampleRate * bytesPerSampleFrame) / 1000L).toInt()
            .let { (it / bytesPerSampleFrame) * bytesPerSampleFrame }

        val work = ByteArray(remaining)
        inputBuffer.get(work)

        // Real Stereo/Multi-channel -> Mono downmix preserving channel layout
        if (monoEnabled && channels >= 2) {
            var i = 0
            while (i + bytesPerSampleFrame <= work.size) {
                var sum = 0
                for (ch in 0 until channels) {
                    val idx = i + ch * 2
                    val lo = work[idx].toInt() and 0xFF
                    val hi = work[idx + 1].toInt()
                    sum += ((hi shl 8) or lo)
                }
                val avg = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                for (ch in 0 until channels) {
                    val idx = i + ch * 2
                    work[idx] = (avg and 0xFF).toByte()
                    work[idx + 1] = ((avg shr 8) and 0xFF).toByte()
                }
                i += bytesPerSampleFrame
            }
        }

        val outBuf = replaceOutputBuffer(remaining)
        if (targetDelayBytes <= 0 || delayBuffer.isEmpty()) {
            outBuf.put(work)
            outBuf.flip()
            return
        }

        val capacity = minOf(targetDelayBytes, delayBuffer.size)
        for (b in work) {
            if (filledBytes < capacity) {
                delayBuffer[writePos] = b
                writePos = (writePos + 1) % capacity
                filledBytes++
                outBuf.put(0)
            } else {
                val delayed = delayBuffer[readPos]
                delayBuffer[writePos] = b
                readPos = (readPos + 1) % capacity
                writePos = (writePos + 1) % capacity
                outBuf.put(delayed)
            }
        }
        outBuf.flip()
    }

    private fun resetDelayBuffer(format: AudioProcessor.AudioFormat) {
        val maxBytes = ((MAX_DELAY_MS * format.sampleRate * format.bytesPerFrame) / 1000L).toInt()
        delayBuffer = ByteArray(maxBytes.coerceAtMost(2 * 1024 * 1024)) // cap at ~2MB
        writePos = 0
        readPos = 0
        filledBytes = 0
    }

    companion object {
        private const val MAX_DELAY_MS = 2000L
    }
}

/**
 * Non-mutating pass-through Media3 AudioProcessor that taps decoded PCM audio when live captions
 * are active, downmixes/resamples to 16 kHz mono float via [com.ismartplayer.core.asr.PcmResampler],
 * and forwards samples to a non-blocking consumer without altering playback audio.
 */
@UnstableApi
class LiveCaptionAudioTapProcessor : BaseAudioProcessor() {

    @Volatile var isTapEnabled: Boolean = false
    @Volatile var onPcm16kReady: ((FloatArray) -> Unit)? = null

    private val resampler = com.ismartplayer.core.asr.PcmResampler()
    private var scratch: ByteArray = ByteArray(0)
    private var pcmEncoding: Int = C.ENCODING_PCM_16BIT

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_FLOAT -> {
                pcmEncoding = inputAudioFormat.encoding
                resampler.configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
                inputAudioFormat
            }
            else -> AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun onFlush() {
        resampler.reset()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val callback = onPcm16kReady
        if (isTapEnabled && callback != null) {
            val savedPos = inputBuffer.position()
            if (scratch.size < remaining) scratch = ByteArray(remaining)
            inputBuffer.get(scratch, 0, remaining)
            inputBuffer.position(savedPos)

            val mono16k = when (pcmEncoding) {
                C.ENCODING_PCM_FLOAT -> resampler.pcmFloatBytesToMono16k(scratch, 0, remaining)
                C.ENCODING_PCM_24BIT -> resampler.pcm24BytesToMono16k(scratch, 0, remaining)
                C.ENCODING_PCM_32BIT -> resampler.pcm32BytesToMono16k(scratch, 0, remaining)
                else -> resampler.pcm16BytesToMono16k(scratch, 0, remaining)
            }
            if (mono16k.isNotEmpty()) {
                callback(mono16k)
            }
        }

        val outBuf = replaceOutputBuffer(remaining)
        outBuf.put(inputBuffer)
        outBuf.flip()
    }
}

