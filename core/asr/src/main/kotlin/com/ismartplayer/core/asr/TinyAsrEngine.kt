package com.ismartplayer.core.asr

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.concurrent.withLock

/**
 * Coordinates Telegram TinyASR inference using:
 * - **Rolling Lookahead decoding** (`tinyasr_file_*` without `tinypar` holdback) ahead of playhead
 *   on local `content://` / `file://` media for zero perceived subtitle delay and higher accuracy.
 * - **Tuned Live Streaming** (`lowCpu = true`, 320 ms PCM coalescing, deep queue headroom) for
 *   network streams or formats where `MediaExtractor` falls back to ExoPlayer/FFmpeg PCM tapping.
 * - **Offline `.srt` & Music-mode `.lrc` generation** (music mode applies lowered per-instance
 *   Silero VAD thresholds `0.05/0.02` plus a 200–3800 Hz vocal bandpass & gentle RMS AGC).
 */
@Singleton
class TinyAsrEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    val modelManager: TinyAsrModelManager
) {
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "iSmart-TinyASR").apply { isDaemon = true; priority = Thread.NORM_PRIORITY + 1 }
    }
    private val lookaheadExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "iSmart-TinyASR-Lookahead").apply { isDaemon = true; priority = Thread.NORM_PRIORITY }
    }

    // Guards native model handle lifecycle and JNI calls (never held while sleeping in throttle wait).
    private val nativeLock = ReentrantLock()
    private val throttleLock = Object()

    private val _liveState = MutableStateFlow(LiveCaptionUiState())
    val liveState: StateFlow<LiveCaptionUiState> = _liveState.asStateFlow()

    private val _generationState = MutableStateFlow(AsrGenerationUiState())
    val generationState: StateFlow<AsrGenerationUiState> = _generationState.asStateFlow()

    // 320 ms coalesced chunks × 40 = ~12.8 s headroom against transient CPU spikes on streams.
    private val liveCoalescer = PcmChunkCoalescer(targetChunkSamples = LIVE_COALESCE_SAMPLES)
    private val liveQueue = ArrayBlockingQueue<FloatArray>(40)
    private val liveDraining = AtomicBoolean(false)
    private val generationCancelled = AtomicBoolean(false)

    @Volatile private var activeSessionHandle: Long = 0L
    @Volatile private var activeSessionModelsHandle: Long = 0L
    @Volatile private var activeSessionLang: String = ""
    @Volatile private var activeSessionBeam: Int = 1
    @Volatile private var activeContextTitle: String? = null
    @Volatile private var liveActive: Boolean = false
    @Volatile private var usingLookahead: Boolean = false
    @Volatile private var autoDetectPending: Boolean = false

    // Rolling lookahead state
    private val lookaheadGeneration = AtomicLong(0L)
    private val lookaheadSegmentsLock = Any()
    private val lookaheadSegments = ArrayList<AsrSubtitleSegment>(128)
    @Volatile private var lookaheadMediaUri: String? = null
    @Volatile private var lookaheadRequestedLang: String = ""
    @Volatile private var lookaheadBaseMs: Long = 0L
    @Volatile private var lookaheadPrunedBeforeMs: Long = 0L
    @Volatile private var lookaheadDecodedUpToMs: Long = 0L
    @Volatile private var lookaheadPlaybackPosMs: Long = 0L
    @Volatile private var lastLookaheadRenderedText: String = ""

    private val autoDetectBuffer = ArrayList<Float>(16_000 * 6)
    private val committedWords = ArrayList<AsrWord>()
    private var openWords: List<AsrWord> = emptyList()
    private var tailWords: List<AsrWord> = emptyList()
    private var clearCueOnNextWord: Boolean = false
    @Volatile private var lastCaptionUpdateAtMs: Long = 0L

    fun startLiveCaptions(
        requestedLanguage: String,
        beamWidth: Int,
        contextTitle: String?,
        mediaUri: String? = null,
        startPositionMs: Long = 0L
    ) {
        if (!TinyAsrNative.isAvailable) {
            _liveState.value = LiveCaptionUiState(
                active = false,
                errorMessage = "TinyASR requires an arm64-v8a device build."
            )
            return
        }
        val installed = modelManager.installedLanguageCodes()
        if (installed.isEmpty()) {
            _liveState.value = LiveCaptionUiState(
                active = false,
                errorMessage = "No TinyASR language pack installed. Open Subtitle Settings → Offline AI Captions to download one (~30–38 MB)."
            )
            return
        }

        val normReq = TinyAsrJsonParser.normalizeCode(requestedLanguage)
        val wantsAuto = normReq == TinyAsrConstants.AUTO_LANGUAGE &&
            modelManager.isHelperInstalled(TinyAsrConstants.HELPER_LID)
        val targetLang = when {
            wantsAuto -> installed.first()
            modelManager.resolvePackForLanguage(requestedLanguage) != null -> requestedLanguage
            else -> installed.first()
        }

        val canLookahead = isLocalMediaUri(mediaUri)
        activeContextTitle = contextTitle?.takeIf { it.isNotBlank() }
        activeSessionBeam = beamWidth.coerceIn(1, 4)
        liveActive = true
        autoDetectPending = wantsAuto && installed.size > 1
        lookaheadMediaUri = mediaUri
        lookaheadRequestedLang = targetLang

        liveCoalescer.reset()
        liveQueue.clear()
        cancelLookaheadRun()

        if (canLookahead && mediaUri != null) {
            usingLookahead = true
            lookaheadPlaybackPosMs = startPositionMs.coerceAtLeast(0L)
            _liveState.value = LiveCaptionUiState(
                active = true,
                loadingModel = true,
                usingLookahead = true,
                languageCode = if (autoDetectPending) "auto" else targetLang,
                statusMessage = "Starting lookahead AI captions…"
            )
            startLookaheadRun(
                mediaUri = mediaUri,
                startPositionMs = startPositionMs.coerceAtLeast(0L),
                targetLang = targetLang,
                wantsAuto = wantsAuto && installed.size > 1,
                beamWidth = activeSessionBeam,
                contextTitle = activeContextTitle
            )
        } else {
            usingLookahead = false
            startStreamingSession(
                targetLang = targetLang,
                wantsAuto = wantsAuto && installed.size > 1,
                beamWidth = activeSessionBeam,
                contextTitle = activeContextTitle,
                statusOverride = null
            )
        }
    }

    private fun startStreamingSession(
        targetLang: String,
        wantsAuto: Boolean,
        beamWidth: Int,
        contextTitle: String?,
        statusOverride: String?
    ) {
        usingLookahead = false
        liveCoalescer.reset()
        liveQueue.clear()
        autoDetectPending = wantsAuto
        _liveState.value = LiveCaptionUiState(
            active = true,
            loadingModel = true,
            usingLookahead = false,
            languageCode = if (wantsAuto) "auto" else targetLang,
            statusMessage = statusOverride ?: "Loading TinyASR model…"
        )

        worker.execute {
            if (!liveActive || usingLookahead) return@execute
            nativeLock.withLock {
                freeSessionLocked()
                autoDetectBuffer.clear()
                committedWords.clear()
                openWords = emptyList()
                tailWords = emptyList()
                clearCueOnNextWord = false
                lastCaptionUpdateAtMs = 0L

                val loaded = modelManager.ensureModelsLoadedFor(targetLang, loadPara = false)
                loaded.onFailure { err ->
                    liveActive = false
                    _liveState.value = LiveCaptionUiState(
                        active = false,
                        loadingModel = false,
                        usingLookahead = false,
                        errorMessage = err.message ?: "Failed to load TinyASR model"
                    )
                    return@execute
                }

                val (modelsHandle, resolvedLang) = loaded.getOrThrow()
                activeSessionModelsHandle = modelsHandle
                activeSessionLang = resolvedLang

                val session = runCatching {
                    TinyAsrNative.nativeSessionNew(
                        modelsHandle = modelsHandle,
                        lang = resolvedLang,
                        beam = beamWidth,
                        lowCpu = true,
                        contextTitle = contextTitle
                    )
                }.getOrElse { err ->
                    liveActive = false
                    _liveState.value = LiveCaptionUiState(
                        active = false,
                        loadingModel = false,
                        usingLookahead = false,
                        errorMessage = err.message ?: "Failed to start live caption session"
                    )
                    return@execute
                }
                activeSessionHandle = session
                _liveState.update {
                    it.copy(
                        active = true,
                        loadingModel = false,
                        usingLookahead = false,
                        languageCode = if (autoDetectPending) "auto ($resolvedLang)" else resolvedLang,
                        statusMessage = if (autoDetectPending) {
                            "Auto-detecting speech…"
                        } else {
                            "Live AI: ${TinyAsrFormatters.friendlyLanguageName(resolvedLang)} (Low-CPU)"
                        },
                        errorMessage = null
                    )
                }
            }
            drainLiveQueueAsync()
        }
    }

    private fun startLookaheadRun(
        mediaUri: String,
        startPositionMs: Long,
        targetLang: String,
        wantsAuto: Boolean,
        beamWidth: Int,
        contextTitle: String?
    ) {
        val runGen = lookaheadGeneration.incrementAndGet()
        synchronized(lookaheadSegmentsLock) {
            lookaheadSegments.clear()
            lookaheadBaseMs = startPositionMs
            lookaheadPrunedBeforeMs = startPositionMs
            lookaheadDecodedUpToMs = startPositionMs
            lastLookaheadRenderedText = ""
        }
        wakeLookaheadThrottle()

        lookaheadExecutor.execute {
            fun isStale(): Boolean = !liveActive || !usingLookahead || lookaheadGeneration.get() != runGen
            if (isStale()) return@execute

            runCatching { TinyAsrNative.nativePinBigCores() }
            // Ensure any prior streaming session is closed before running lookahead file decoding.
            nativeLock.withLock { freeSessionLocked() }

            var fileHandle = 0L
            var resolvedLang = targetLang
            var timelineBaseMs = (startPositionMs - LOOKAHEAD_LEAD_IN_MS).coerceAtLeast(0L)
            var pushedSamples = 0L
            val hasProducedWord = AtomicBoolean(false)

            fun appendPieceWords(pieceWords: List<AsrWord>) {
                if (pieceWords.isEmpty()) return
                val offsetSec = timelineBaseMs / 1000.0
                val shifted = pieceWords.map { w ->
                    w.copy(startSec = w.startSec + offsetSec, endSec = w.endSec + offsetSec)
                }
                val maxEndHint = (timelineBaseMs / 1000.0) + (pushedSamples.toDouble() / TinyAsrConstants.SAMPLE_RATE_HZ.toDouble()) + 5.0
                val clean = TinyAsrFormatters.sanitizeWords(shifted, mediaDurationSec = maxEndHint)
                val segs = TinyAsrFormatters.wordsToSegments(clean)
                if (segs.isNotEmpty()) {
                    hasProducedWord.set(true)
                    synchronized(lookaheadSegmentsLock) {
                        if (isStale()) return
                        // Keep segments strictly ordered without overlapping the previous piece's tail.
                        val adjusted = if (lookaheadSegments.isNotEmpty()) {
                            val last = lookaheadSegments.last()
                            if (last.endMs > segs.first().startMs) {
                                lookaheadSegments[lookaheadSegments.lastIndex] =
                                    last.copy(endMs = (segs.first().startMs - 20L).coerceAtLeast(last.startMs + 200L))
                            }
                            segs
                        } else {
                            segs
                        }
                        lookaheadSegments.addAll(adjusted)
                    }
                    refreshLookaheadCaption(lookaheadPlaybackPosMs)
                }
            }

            fun drainLookaheadHandle(handle: Long) {
                while (!isStale()) {
                    val json = TinyAsrNative.nativeFileNext(handle) ?: break
                    val parsed = TinyAsrJsonParser.parseFileWords(json)
                    if (parsed.isNotEmpty()) {
                        appendPieceWords(parsed)
                    }
                }
            }

            try {
                val detectSamples = if (wantsAuto) ArrayList<Float>(16_000 * 8) else null
                val pendingPreChunks = if (wantsAuto) ArrayList<FloatArray>() else null

                if (!wantsAuto) {
                    val loaded = nativeLock.withLock {
                        modelManager.ensureModelsLoadedFor(targetLang, loadPara = false)
                    }
                    val (modelsHandle, actualLang) = loaded.getOrThrow()
                    if (isStale()) return@execute
                    resolvedLang = actualLang
                    fileHandle = nativeLock.withLock {
                        TinyAsrNative.nativeFileNew(modelsHandle, resolvedLang, beamWidth, contextTitle)
                    }
                    _liveState.update {
                        if (!isStale()) {
                            it.copy(
                                active = true,
                                loadingModel = false,
                                usingLookahead = true,
                                languageCode = resolvedLang,
                                statusMessage = "Lookahead AI: ${TinyAsrFormatters.friendlyLanguageName(resolvedLang)}",
                                errorMessage = null
                            )
                        } else it
                    }
                }

                val seekFromMs = (startPositionMs - LOOKAHEAD_LEAD_IN_MS).coerceAtLeast(0L)
                AudioTrackFileDecoder.decodeTo16kMono(
                    context = context,
                    mediaUriString = mediaUri,
                    isCancelled = { isStale() },
                    startPositionMs = seekFromMs,
                    vocalPreprocess = false,
                    currentPlaybackPositionMs = { lookaheadPlaybackPosMs },
                    maxLeadMs = LOOKAHEAD_MAX_LEAD_MS,
                    throttleWait = { ms ->
                        synchronized(throttleLock) {
                            if (!isStale()) {
                                runCatching { throttleLock.wait(ms) }
                            }
                        }
                    },
                    onTimelineBaseMs = { baseMs ->
                        timelineBaseMs = baseMs
                        synchronized(lookaheadSegmentsLock) {
                            lookaheadBaseMs = baseMs
                            lookaheadPrunedBeforeMs = baseMs
                            lookaheadDecodedUpToMs = baseMs
                        }
                    }
                ) { chunk, count, _ ->
                    if (isStale()) return@decodeTo16kMono
                    if (fileHandle == 0L && detectSamples != null && pendingPreChunks != null) {
                        pendingPreChunks.add(chunk.copyOf(count))
                        val remaining = (16_000 * 6) - detectSamples.size
                        if (remaining > 0) {
                            val take = minOf(remaining, count)
                            for (i in 0 until take) detectSamples.add(chunk[i])
                        }
                        if (detectSamples.size >= 16_000 * 4) {
                            val detected = nativeLock.withLock {
                                modelManager.detectInstalledLanguage(detectSamples.toFloatArray())
                            }
                            val chosen = if (detected != null && detected.second >= 0.45f) detected.first else targetLang
                            val (modelsHandle, actualLang) = nativeLock.withLock {
                                modelManager.ensureModelsLoadedFor(chosen, loadPara = false)
                            }.getOrThrow()
                            if (isStale()) return@decodeTo16kMono
                            resolvedLang = actualLang
                            nativeLock.withLock {
                                fileHandle = TinyAsrNative.nativeFileNew(modelsHandle, resolvedLang, beamWidth, contextTitle)
                                for (pc in pendingPreChunks) {
                                    TinyAsrNative.nativeFilePush(fileHandle, pc, pc.size)
                                    pushedSamples += pc.size
                                    drainLookaheadHandle(fileHandle)
                                }
                            }
                            pendingPreChunks.clear()
                            _liveState.update {
                                if (!isStale()) {
                                    it.copy(
                                        active = true,
                                        loadingModel = false,
                                        usingLookahead = true,
                                        languageCode = resolvedLang,
                                        statusMessage = "Lookahead AI: ${TinyAsrFormatters.friendlyLanguageName(resolvedLang)}",
                                        errorMessage = null
                                    )
                                } else it
                            }
                        }
                    } else if (fileHandle != 0L) {
                        nativeLock.withLock {
                            if (!isStale() && fileHandle != 0L) {
                                TinyAsrNative.nativeFilePush(fileHandle, chunk, count)
                                pushedSamples += count
                                drainLookaheadHandle(fileHandle)
                            }
                        }
                    }
                    val decodedMs = timelineBaseMs + (pushedSamples * 1000L) / TinyAsrConstants.SAMPLE_RATE_HZ.toLong()
                    lookaheadDecodedUpToMs = maxOf(lookaheadDecodedUpToMs, decodedMs)
                }

                if (isStale()) return@execute

                // Short clips (< 4s) in auto-detect mode still need initialization before EOF.
                if (fileHandle == 0L) {
                    val chosen = detectSamples?.takeIf { it.isNotEmpty() }
                        ?.let { nativeLock.withLock { modelManager.detectInstalledLanguage(it.toFloatArray())?.first } }
                        ?: targetLang
                    val (modelsHandle, actualLang) = nativeLock.withLock {
                        modelManager.ensureModelsLoadedFor(chosen, loadPara = false)
                    }.getOrThrow()
                    resolvedLang = actualLang
                    nativeLock.withLock {
                        fileHandle = TinyAsrNative.nativeFileNew(modelsHandle, resolvedLang, beamWidth, contextTitle)
                        pendingPreChunks?.forEach { pc ->
                            TinyAsrNative.nativeFilePush(fileHandle, pc, pc.size)
                            pushedSamples += pc.size
                            drainLookaheadHandle(fileHandle)
                        }
                    }
                    pendingPreChunks?.clear()
                }

                nativeLock.withLock {
                    if (!isStale() && fileHandle != 0L) {
                        TinyAsrNative.nativeFileFinish(fileHandle)
                        drainLookaheadHandle(fileHandle)
                    }
                }
                lookaheadDecodedUpToMs = Long.MAX_VALUE
                _liveState.update {
                    if (!isStale()) {
                        it.copy(
                            loadingModel = false,
                            statusMessage = if (hasProducedWord.get()) {
                                "Lookahead AI ready (${TinyAsrFormatters.friendlyLanguageName(resolvedLang)})"
                            } else {
                                "Lookahead AI: waiting for speech (${TinyAsrFormatters.friendlyLanguageName(resolvedLang)})"
                            }
                        )
                    } else it
                }
                refreshLookaheadCaption(lookaheadPlaybackPosMs)
            } catch (e: Throwable) {
                if (isStale() || e.message == "Cancelled") return@execute
                // Graceful fallback: if MediaExtractor cannot decode an exotic container/audio codec
                // (e.g. DTS/TrueHD in MKV), transparently switch to real-time ExoPlayer/FFmpeg tap.
                startStreamingSession(
                    targetLang = resolvedLang,
                    wantsAuto = wantsAuto,
                    beamWidth = beamWidth,
                    contextTitle = contextTitle,
                    statusOverride = "Switching to live stream mode…"
                )
            } finally {
                if (fileHandle != 0L) {
                    nativeLock.withLock {
                        runCatching { TinyAsrNative.nativeFileFree(fileHandle) }
                    }
                }
            }
        }
    }

    /**
     * Called from `PlaybackEngineHolder`'s ticker (~120 ms) so rolling lookahead updates the
     * active 2-line subtitle precisely in sync with ExoPlayer's playhead (0 ms perceived delay).
     */
    fun updateLookaheadPosition(positionMs: Long) {
        if (!liveActive || !usingLookahead) return
        val safePos = positionMs.coerceAtLeast(0L)
        lookaheadPlaybackPosMs = safePos
        wakeLookaheadThrottle()
        refreshLookaheadCaption(safePos)
    }

    private fun refreshLookaheadCaption(positionMs: Long) {
        if (!liveActive || !usingLookahead) return
        val formatted: String
        synchronized(lookaheadSegmentsLock) {
            // Prune segments well behind the playhead so memory stays tiny on multi-hour movies.
            val pruneBefore = (positionMs - LOOKAHEAD_HISTORY_KEEP_MS).coerceAtLeast(lookaheadBaseMs)
            if (lookaheadSegments.isNotEmpty() && lookaheadSegments.first().endMs < pruneBefore) {
                val idx = lookaheadSegments.indexOfFirst { it.endMs >= pruneBefore }
                val removeCount = if (idx < 0) lookaheadSegments.size else idx
                if (removeCount > 0) {
                    lookaheadSegments.subList(0, removeCount).clear()
                    lookaheadPrunedBeforeMs = pruneBefore
                }
            }
            val active = LookaheadCueLookup.findActiveSegment(lookaheadSegments, positionMs)
            formatted = active?.let {
                TinyAsrFormatters.wrapSubtitleLines(it.text, maxLineChars = 38, maxLines = 2)
            }.orEmpty()
        }
        if (formatted != lastLookaheadRenderedText) {
            lastLookaheadRenderedText = formatted
            _liveState.update { it.copy(text = formatted) }
        }
    }

    /**
     * Called directly from ExoPlayer's `LiveCaptionAudioTapProcessor` — MUST remain non-blocking.
     */
    fun enqueueLivePcm(mono16k: FloatArray) {
        if (!liveActive || usingLookahead || mono16k.isEmpty()) return
        liveCoalescer.push(mono16k) { coalesced ->
            if (!liveQueue.offer(coalesced)) {
                // Drop oldest coalesced block rather than stalling audio playback if CPU spikes.
                liveQueue.poll()
                liveQueue.offer(coalesced)
            }
            drainLiveQueueAsync()
        }
    }

    /**
     * Clears stale streaming captions after a pause in speech (not needed during lookahead mode).
     */
    fun clearStaleLiveCaptionIfIdle(idleTimeoutMs: Long = 3000L) {
        if (!liveActive || usingLookahead) return
        val lastAt = lastCaptionUpdateAtMs
        val currentText = _liveState.value.text
        if (lastAt > 0L && currentText.isNotEmpty() && System.currentTimeMillis() - lastAt >= idleTimeoutMs) {
            lastCaptionUpdateAtMs = 0L
            _liveState.update { it.copy(text = "") }
            worker.execute {
                if (lastCaptionUpdateAtMs == 0L) {
                    committedWords.clear()
                    openWords = emptyList()
                    tailWords = emptyList()
                    clearCueOnNextWord = false
                }
            }
        }
    }

    fun resetLiveSessionForSeek(targetPositionMs: Long = -1L) {
        if (!liveActive) return
        if (usingLookahead) {
            val uri = lookaheadMediaUri ?: return
            if (targetPositionMs >= 0L) {
                lookaheadPlaybackPosMs = targetPositionMs
                val covered = targetPositionMs >= maxOf(lookaheadBaseMs, lookaheadPrunedBeforeMs) &&
                    targetPositionMs <= lookaheadDecodedUpToMs
                if (covered) {
                    wakeLookaheadThrottle()
                    refreshLookaheadCaption(targetPositionMs)
                    return
                }
                val lang = lookaheadRequestedLang.ifBlank { activeSessionLang }
                if (lang.isNotBlank()) {
                    _liveState.update { it.copy(text = "", loadingModel = true, statusMessage = "Buffering lookahead…") }
                    startLookaheadRun(
                        mediaUri = uri,
                        startPositionMs = targetPositionMs,
                        targetLang = lang,
                        wantsAuto = autoDetectPending,
                        beamWidth = activeSessionBeam,
                        contextTitle = activeContextTitle
                    )
                }
            }
            return
        }

        liveCoalescer.reset()
        liveQueue.clear()
        lastCaptionUpdateAtMs = 0L
        worker.execute {
            if (!liveActive || usingLookahead) return@execute
            nativeLock.withLock {
                val modelsHandle = activeSessionModelsHandle
                val lang = activeSessionLang
                if (modelsHandle == 0L || lang.isBlank()) return@execute
                freeSessionLocked()
                committedWords.clear()
                openWords = emptyList()
                tailWords = emptyList()
                clearCueOnNextWord = false
                _liveState.update { it.copy(text = "") }
                activeSessionHandle = runCatching {
                    TinyAsrNative.nativeSessionNew(
                        modelsHandle = modelsHandle,
                        lang = lang,
                        beam = activeSessionBeam,
                        lowCpu = true,
                        contextTitle = activeContextTitle
                    )
                }.getOrDefault(0L)
            }
        }
    }

    fun stopLiveCaptions() {
        liveActive = false
        usingLookahead = false
        cancelLookaheadRun()
        liveCoalescer.reset()
        liveQueue.clear()
        lastCaptionUpdateAtMs = 0L
        synchronized(lookaheadSegmentsLock) {
            lookaheadSegments.clear()
            lastLookaheadRenderedText = ""
        }
        worker.execute {
            nativeLock.withLock { freeSessionLocked() }
            committedWords.clear()
            openWords = emptyList()
            tailWords = emptyList()
            autoDetectBuffer.clear()
            autoDetectPending = false
            clearCueOnNextWord = false
        }
        _liveState.value = LiveCaptionUiState(active = false)
    }

    fun cancelGeneration() {
        generationCancelled.set(true)
    }

    fun generateSubtitlesToSrt(
        mediaUri: String,
        mediaTitle: String,
        requestedLanguage: String,
        beamWidth: Int,
        onComplete: (Result<SavedSidecarFile>) -> Unit
    ) {
        generateOfflineFile(
            mediaUri = mediaUri,
            mediaTitle = mediaTitle,
            requestedLanguage = requestedLanguage,
            beamWidth = beamWidth.coerceIn(1, 4),
            extension = "srt",
            subDir = "generated_subtitles",
            segmenter = { words -> TinyAsrFormatters.wordsToSegments(words) },
            formatter = { segments, _ -> TinyAsrFormatters.segmentsToSrt(segments) },
            onComplete = onComplete
        )
    }

    fun generateLyricsToLrc(
        mediaUri: String,
        mediaTitle: String,
        requestedLanguage: String,
        beamWidth: Int,
        onComplete: (Result<SavedSidecarFile>) -> Unit
    ) {
        generateOfflineFile(
            mediaUri = mediaUri,
            mediaTitle = mediaTitle,
            requestedLanguage = requestedLanguage,
            beamWidth = beamWidth.coerceIn(1, 4),
            extension = "lrc",
            subDir = "generated_lyrics",
            segmenter = { words -> TinyAsrFormatters.wordsToLyricSegments(words) },
            formatter = { segments, title ->
                TinyAsrFormatters.segmentsToLrc(segments, title, instrumentalGapMs = 4000L)
            },
            onComplete = onComplete
        )
    }

    private fun generateOfflineFile(
        mediaUri: String,
        mediaTitle: String,
        requestedLanguage: String,
        beamWidth: Int,
        extension: String,
        subDir: String,
        segmenter: (List<AsrWord>) -> List<AsrSubtitleSegment>,
        formatter: (List<AsrSubtitleSegment>, String) -> String,
        onComplete: (Result<SavedSidecarFile>) -> Unit
    ) {
        if (!TinyAsrNative.isAvailable) {
            val err = IllegalStateException("TinyASR requires an arm64-v8a device build.")
            _generationState.value = AsrGenerationUiState(generating = false, errorMessage = err.message)
            onComplete(Result.failure(err))
            return
        }
        val installed = modelManager.installedLanguageCodes()
        if (installed.isEmpty()) {
            val err = IllegalStateException("Download a TinyASR language pack first (Subtitle Settings → Offline AI Captions).")
            _generationState.value = AsrGenerationUiState(generating = false, errorMessage = err.message)
            onComplete(Result.failure(err))
            return
        }

        val isMusicMode = extension == "lrc"
        generationCancelled.set(false)
        _generationState.value = AsrGenerationUiState(
            generating = true,
            progress = 0.02f,
            statusMessage = if (isMusicMode) "Preparing audio (vocal filter)…" else "Preparing audio…"
        )

        worker.execute {
            // Stop any active live/lookahead session cleanly to avoid model reload contention.
            if (liveActive) {
                liveActive = false
                usingLookahead = false
                cancelLookaheadRun()
                liveCoalescer.reset()
                liveQueue.clear()
                nativeLock.withLock { freeSessionLocked() }
                _liveState.value = LiveCaptionUiState(active = false)
            }

            nativeLock.withLock {
                var fileHandle = 0L
                try {
                    val wantsAuto = TinyAsrJsonParser.normalizeCode(requestedLanguage) == TinyAsrConstants.AUTO_LANGUAGE &&
                        modelManager.isHelperInstalled(TinyAsrConstants.HELPER_LID)
                    val langCandidate = when {
                        wantsAuto -> installed.first()
                        modelManager.resolvePackForLanguage(requestedLanguage) != null -> requestedLanguage
                        else -> installed.first()
                    }

                    val detectSamples = if (wantsAuto && installed.size > 1) ArrayList<Float>(16_000 * 10) else null
                    val words = ArrayList<AsrWord>(512)
                    var loadedModelsHandle = 0L
                    var resolvedLang = langCandidate
                    val pendingPreChunks = if (detectSamples != null) ArrayList<FloatArray>() else null

                    fun openFileHandle(modelsHandle: Long, lang: String): Long {
                        val h = TinyAsrNative.nativeFileNew(modelsHandle, lang, beamWidth, mediaTitle.ifBlank { null })
                        if (isMusicMode && h != 0L) {
                            TinyAsrNative.nativeFileSetVadThresholds(h, MUSIC_VAD_ON, MUSIC_VAD_OFF)
                        }
                        return h
                    }

                    if (detectSamples == null) {
                        _generationState.update {
                            it.copy(statusMessage = "Loading ${TinyAsrFormatters.friendlyLanguageName(langCandidate)} model…")
                        }
                        val pair = modelManager.ensureModelsLoadedFor(langCandidate, loadPara = !isMusicMode).getOrThrow()
                        loadedModelsHandle = pair.first
                        resolvedLang = pair.second
                        fileHandle = openFileHandle(loadedModelsHandle, resolvedLang)
                    }

                    val durationMs = AudioTrackFileDecoder.decodeTo16kMono(
                        context = context,
                        mediaUriString = mediaUri,
                        isCancelled = { generationCancelled.get() },
                        vocalPreprocess = isMusicMode
                    ) { chunk, count, progress ->
                        if (fileHandle == 0L && detectSamples != null && pendingPreChunks != null) {
                            pendingPreChunks.add(chunk.copyOf(count))
                            val remaining = (16_000 * 8) - detectSamples.size
                            if (remaining > 0) {
                                val take = minOf(remaining, count)
                                for (i in 0 until take) detectSamples.add(chunk[i])
                            }
                            if (detectSamples.size >= 16_000 * 6) {
                                val detected = modelManager.detectInstalledLanguage(detectSamples.toFloatArray())
                                val chosen = if (detected != null && detected.second >= 0.45f) detected.first else langCandidate
                                val pair = modelManager.ensureModelsLoadedFor(chosen, loadPara = !isMusicMode).getOrThrow()
                                loadedModelsHandle = pair.first
                                resolvedLang = pair.second
                                fileHandle = openFileHandle(loadedModelsHandle, resolvedLang)
                                for (pc in pendingPreChunks) {
                                    TinyAsrNative.nativeFilePush(fileHandle, pc, pc.size)
                                    drainFileNext(fileHandle, words)
                                }
                                pendingPreChunks.clear()
                            }
                        } else if (fileHandle != 0L) {
                            TinyAsrNative.nativeFilePush(fileHandle, chunk, count)
                            drainFileNext(fileHandle, words)
                        }
                        _generationState.update {
                            it.copy(
                                progress = (0.04f + progress * 0.88f).coerceIn(0.04f, 0.92f),
                                statusMessage = "Transcribing (${TinyAsrFormatters.friendlyLanguageName(resolvedLang)})… ${(progress * 100).toInt()}%"
                            )
                        }
                    }

                    // Short clips (< 6s) in auto-detect mode still need initialization.
                    if (fileHandle == 0L) {
                        val chosen = detectSamples?.takeIf { it.isNotEmpty() }
                            ?.let { modelManager.detectInstalledLanguage(it.toFloatArray())?.first }
                            ?: langCandidate
                        val pair = modelManager.ensureModelsLoadedFor(chosen, loadPara = !isMusicMode).getOrThrow()
                        loadedModelsHandle = pair.first
                        resolvedLang = pair.second
                        fileHandle = openFileHandle(loadedModelsHandle, resolvedLang)
                        pendingPreChunks?.forEach { pc ->
                            TinyAsrNative.nativeFilePush(fileHandle, pc, pc.size)
                            drainFileNext(fileHandle, words)
                        }
                        pendingPreChunks?.clear()
                    }

                    _generationState.update { it.copy(progress = 0.95f, statusMessage = "Finalizing timestamps…") }
                    TinyAsrNative.nativeFileFinish(fileHandle)
                    drainFileNext(fileHandle, words)

                    if (words.isEmpty()) {
                        val note = if (isMusicMode) {
                            "No vocals/speech detected. Even with music-mode vocal filtering and relaxed VAD (0.05/0.02), dense instrumental mixes can be skipped by TinyASR's speech-trained model."
                        } else {
                            "No speech detected in audio track${if (durationMs > 0) "" else " (empty stream)"}."
                        }
                        error(note)
                    }

                    val safeWords = TinyAsrFormatters.sanitizeWords(words, durationMs / 1000.0)
                    val segments = segmenter(safeWords)
                    val formatted = formatter(segments, mediaTitle)
                    val safeLang = resolvedLang.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                    val saved = AsrSidecarWriter.writeSidecar(
                        context = context,
                        mediaUriString = mediaUri,
                        mediaTitle = mediaTitle,
                        safeLang = safeLang,
                        extension = extension,
                        fallbackSubDir = subDir,
                        content = formatted
                    )
                    val placeNote = if (saved.savedBesideSource) {
                        "Saved beside source: ${saved.displayName}"
                    } else {
                        "Saved in app storage: ${saved.displayName}"
                    }
                    _generationState.value = AsrGenerationUiState(
                        generating = false,
                        progress = 1f,
                        statusMessage = "${segments.size} lines • $placeNote",
                        savedFilePath = "${saved.locationLabel}/${saved.displayName}"
                    )
                    onComplete(Result.success(saved))
                } catch (e: Exception) {
                    _generationState.value = AsrGenerationUiState(
                        generating = false,
                        progress = 0f,
                        errorMessage = e.message ?: "Generation failed"
                    )
                    onComplete(Result.failure(e))
                } finally {
                    if (fileHandle != 0L) {
                        runCatching { TinyAsrNative.nativeFileFree(fileHandle) }
                    }
                }
            }
        }
    }

    private fun drainFileNext(fileHandle: Long, outWords: MutableList<AsrWord>) {
        while (true) {
            val json = TinyAsrNative.nativeFileNext(fileHandle) ?: break
            outWords.addAll(TinyAsrJsonParser.parseFileWords(json))
        }
    }

    private fun drainLiveQueueAsync() {
        if (!liveDraining.compareAndSet(false, true)) return
        worker.execute {
            try {
                while (liveActive && !usingLookahead) {
                    val chunk = liveQueue.poll() ?: break
                    nativeLock.withLock {
                        val session = activeSessionHandle
                        if (session == 0L) return@withLock

                        if (autoDetectPending) {
                            val remaining = (16_000 * 5) - autoDetectBuffer.size
                            if (remaining > 0) {
                                val take = minOf(remaining, chunk.size)
                                for (i in 0 until take) autoDetectBuffer.add(chunk[i])
                            }
                            if (autoDetectBuffer.size >= 16_000 * 4) {
                                autoDetectPending = false
                                val detected = modelManager.detectInstalledLanguage(autoDetectBuffer.toFloatArray())
                                if (detected != null && detected.second >= 0.55f &&
                                    TinyAsrJsonParser.normalizeCode(detected.first) != TinyAsrJsonParser.normalizeCode(activeSessionLang)
                                ) {
                                    val reload = modelManager.ensureModelsLoadedFor(detected.first, loadPara = false)
                                    reload.onSuccess { (newModels, newLang) ->
                                        freeSessionLocked()
                                        committedWords.clear()
                                        openWords = emptyList()
                                        tailWords = emptyList()
                                        clearCueOnNextWord = false
                                        activeSessionModelsHandle = newModels
                                        activeSessionLang = newLang
                                        activeSessionHandle = runCatching {
                                            TinyAsrNative.nativeSessionNew(newModels, newLang, activeSessionBeam, true, activeContextTitle)
                                        }.getOrDefault(0L)
                                        if (activeSessionHandle != 0L) {
                                            val replay = autoDetectBuffer.toFloatArray()
                                            handleLiveEventJson(TinyAsrNative.nativeSessionPush(activeSessionHandle, replay))
                                        }
                                        _liveState.update {
                                            it.copy(
                                                languageCode = newLang,
                                                statusMessage = "Live AI: ${TinyAsrFormatters.friendlyLanguageName(newLang)} (Low-CPU)"
                                            )
                                        }
                                    }
                                }
                                autoDetectBuffer.clear()
                            }
                        }

                        val activeNow = activeSessionHandle
                        if (activeNow != 0L) {
                            val eventsJson = runCatching { TinyAsrNative.nativeSessionPush(activeNow, chunk) }.getOrNull()
                            handleLiveEventJson(eventsJson)
                        }
                    }
                }
            } finally {
                liveDraining.set(false)
                if (liveActive && !usingLookahead && liveQueue.isNotEmpty()) {
                    drainLiveQueueAsync()
                }
            }
        }
    }

    private fun handleLiveEventJson(eventsJson: String?) {
        if (eventsJson.isNullOrBlank()) return
        val events = TinyAsrJsonParser.parseSessionEvents(eventsJson)
        val hasIncomingWords = events.replacedWords?.isNotEmpty() == true ||
            events.committedWords.isNotEmpty() ||
            events.openWords.isNotEmpty() ||
            events.tailWords.isNotEmpty()

        // Start a brand-new subtitle cue when speech resumes after a completed utterance (EOU)
        // instead of gluing new sentences onto the previous cue like a ticker train.
        if (clearCueOnNextWord && hasIncomingWords) {
            committedWords.clear()
            openWords = emptyList()
            tailWords = emptyList()
            clearCueOnNextWord = false
        }

        if (events.replacedWords != null) {
            committedWords.clear()
            committedWords.addAll(TinyAsrFormatters.trimWordsForNewCuePage(events.replacedWords))
        } else if (events.committedWords.isNotEmpty()) {
            committedWords.addAll(events.committedWords)
            // When an utterance fills 2 subtitle lines (~74 chars), turn cleanly to a new page.
            if (TinyAsrFormatters.joinWords(committedWords).length > 74) {
                val nextPage = TinyAsrFormatters.trimWordsForNewCuePage(committedWords, maxChars = 74)
                committedWords.clear()
                committedWords.addAll(nextPage)
            }
        }
        if (events.hasPartial) {
            openWords = events.openWords
            tailWords = events.tailWords
        }
        if (events.endOfUtteranceProbability != null && events.endOfUtteranceProbability > 0.5) {
            openWords = emptyList()
            tailWords = emptyList()
            clearCueOnNextWord = true
        }
        if (hasIncomingWords) {
            lastCaptionUpdateAtMs = System.currentTimeMillis()
        }
        val cue = TinyAsrFormatters.buildLiveCaptionText(committedWords, openWords, tailWords)
        if (cue.isNotEmpty() || !clearCueOnNextWord) {
            _liveState.update { it.copy(text = cue) }
        }
    }

    private fun cancelLookaheadRun() {
        lookaheadGeneration.incrementAndGet()
        wakeLookaheadThrottle()
    }

    private fun wakeLookaheadThrottle() {
        synchronized(throttleLock) {
            throttleLock.notifyAll()
        }
    }

    private fun freeSessionLocked() {
        val h = activeSessionHandle
        if (h != 0L) {
            activeSessionHandle = 0L
            runCatching { TinyAsrNative.nativeSessionFree(h) }
        }
    }

    private fun isLocalMediaUri(uri: String?): Boolean {
        if (uri.isNullOrBlank()) return false
        return uri.startsWith("content://", ignoreCase = true) ||
            uri.startsWith("file://", ignoreCase = true) ||
            uri.startsWith("/")
    }

    companion object {
        private const val LIVE_COALESCE_SAMPLES = 5_120 // 320 ms @ 16 kHz
        private const val LOOKAHEAD_LEAD_IN_MS = 500L
        private const val LOOKAHEAD_MAX_LEAD_MS = 45_000L
        private const val LOOKAHEAD_HISTORY_KEEP_MS = 30_000L
        private const val MUSIC_VAD_ON = 0.05f
        private const val MUSIC_VAD_OFF = 0.02f
    }
}
