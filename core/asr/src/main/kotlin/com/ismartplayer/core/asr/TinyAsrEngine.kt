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
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates Telegram TinyASR inference on a single dedicated worker thread (pinned to big cores
 * in native code), exposing:
 * - Real-time **Live AI Captions** fed by ExoPlayer's non-mutating PCM tap (works on local & streams)
 * - Fast offline **Generate `.srt` / `.lrc`** using `tinyasr_file_*` full-context second pass.
 */
@Singleton
class TinyAsrEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    val modelManager: TinyAsrModelManager
) {
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "iSmart-TinyASR").apply { isDaemon = true; priority = Thread.NORM_PRIORITY + 1 }
    }

    private val _liveState = MutableStateFlow(LiveCaptionUiState())
    val liveState: StateFlow<LiveCaptionUiState> = _liveState.asStateFlow()

    private val _generationState = MutableStateFlow(AsrGenerationUiState())
    val generationState: StateFlow<AsrGenerationUiState> = _generationState.asStateFlow()

    // Bounded non-blocking audio queue between ExoPlayer's audio thread and the ASR worker thread.
    private val liveQueue = ArrayBlockingQueue<FloatArray>(64)
    private val liveDraining = AtomicBoolean(false)
    private val generationCancelled = AtomicBoolean(false)

    @Volatile private var activeSessionHandle: Long = 0L
    @Volatile private var activeSessionModelsHandle: Long = 0L
    @Volatile private var activeSessionLang: String = ""
    @Volatile private var activeSessionBeam: Int = 1
    @Volatile private var activeContextTitle: String? = null
    @Volatile private var liveActive: Boolean = false
    @Volatile private var autoDetectPending: Boolean = false

    private val autoDetectBuffer = ArrayList<Float>(16_000 * 6)
    private val committedWords = ArrayList<AsrWord>()
    private var openWords: List<AsrWord> = emptyList()
    private var tailWords: List<AsrWord> = emptyList()
    private var clearCueOnNextWord: Boolean = false
    @Volatile private var lastCaptionUpdateAtMs: Long = 0L

    fun startLiveCaptions(
        requestedLanguage: String,
        beamWidth: Int,
        contextTitle: String?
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
        val wantsAuto = normReq == TinyAsrConstants.AUTO_LANGUAGE && modelManager.isHelperInstalled(TinyAsrConstants.HELPER_LID)
        val targetLang = when {
            wantsAuto -> installed.first()
            modelManager.resolvePackForLanguage(requestedLanguage) != null -> requestedLanguage
            else -> installed.first()
        }

        liveActive = true
        liveQueue.clear()
        autoDetectPending = wantsAuto && installed.size > 1
        activeContextTitle = contextTitle?.takeIf { it.isNotBlank() }
        activeSessionBeam = beamWidth.coerceIn(1, 4)

        _liveState.value = LiveCaptionUiState(
            active = true,
            loadingModel = true,
            languageCode = if (autoDetectPending) "auto" else targetLang,
            statusMessage = "Loading TinyASR model…"
        )

        worker.execute {
            if (!liveActive) return@execute
            freeSessionLocked()
            autoDetectBuffer.clear()
            committedWords.clear()
            openWords = emptyList()
            tailWords = emptyList()
            clearCueOnNextWord = false
            lastCaptionUpdateAtMs = 0L

            val loaded = modelManager.ensureModelsLoadedFor(targetLang)
            loaded.onFailure { err ->
                liveActive = false
                _liveState.value = LiveCaptionUiState(
                    active = false,
                    loadingModel = false,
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
                    beam = activeSessionBeam,
                    lowCpu = false,
                    contextTitle = activeContextTitle
                )
            }.getOrElse { err ->
                liveActive = false
                _liveState.value = LiveCaptionUiState(
                    active = false,
                    loadingModel = false,
                    errorMessage = err.message ?: "Failed to start live caption session"
                )
                return@execute
            }
            activeSessionHandle = session
            _liveState.update {
                it.copy(
                    active = true,
                    loadingModel = false,
                    languageCode = if (autoDetectPending) "auto ($resolvedLang)" else resolvedLang,
                    statusMessage = if (autoDetectPending) "Auto-detecting speech…" else "Live AI: ${TinyAsrFormatters.friendlyLanguageName(resolvedLang)}",
                    errorMessage = null
                )
            }
            drainLiveQueueAsync()
        }
    }

    /**
     * Called directly from ExoPlayer's `LiveCaptionAudioTapProcessor` — MUST remain non-blocking.
     */
    fun enqueueLivePcm(mono16k: FloatArray) {
        if (!liveActive || mono16k.isEmpty()) return
        if (!liveQueue.offer(mono16k)) {
            // Drop oldest chunk rather than stalling audio playback if CPU falls behind.
            liveQueue.poll()
            liveQueue.offer(mono16k)
        }
        drainLiveQueueAsync()
    }

    /**
     * Clears stale live captions after a pause in speech so old lines don't linger on screen.
     */
    fun clearStaleLiveCaptionIfIdle(idleTimeoutMs: Long = 3000L) {
        if (!liveActive) return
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

    fun resetLiveSessionForSeek() {
        if (!liveActive) return
        liveQueue.clear()
        lastCaptionUpdateAtMs = 0L
        worker.execute {
            if (!liveActive) return@execute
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
                    lowCpu = false,
                    contextTitle = activeContextTitle
                )
            }.getOrDefault(0L)
        }
    }

    fun stopLiveCaptions() {
        liveActive = false
        liveQueue.clear()
        lastCaptionUpdateAtMs = 0L
        worker.execute {
            freeSessionLocked()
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
        onComplete: (Result<File>) -> Unit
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
        onComplete: (Result<File>) -> Unit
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
        onComplete: (Result<File>) -> Unit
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

        generationCancelled.set(false)
        _generationState.value = AsrGenerationUiState(
            generating = true,
            progress = 0.02f,
            statusMessage = "Preparing audio…"
        )

        worker.execute {
            // Avoid double-load pressure while generating offline file subtitles.
            val wasLive = liveActive
            if (wasLive) {
                liveActive = false
                liveQueue.clear()
                freeSessionLocked()
            }

            var fileHandle = 0L
            try {
                val wantsAuto = TinyAsrJsonParser.normalizeCode(requestedLanguage) == TinyAsrConstants.AUTO_LANGUAGE &&
                    modelManager.isHelperInstalled(TinyAsrConstants.HELPER_LID)
                val langCandidate = when {
                    wantsAuto -> installed.first()
                    modelManager.resolvePackForLanguage(requestedLanguage) != null -> requestedLanguage
                    else -> installed.first()
                }

                // Step 1: Decode audio track + optionally detect language from first ~8 seconds.
                val detectSamples = if (wantsAuto && installed.size > 1) ArrayList<Float>(16_000 * 10) else null
                val words = ArrayList<AsrWord>(512)
                var loadedModelsHandle = 0L
                var resolvedLang = langCandidate
                val pendingPreChunks = if (detectSamples != null) ArrayList<FloatArray>() else null

                if (detectSamples == null) {
                    _generationState.update { it.copy(statusMessage = "Loading ${TinyAsrFormatters.friendlyLanguageName(langCandidate)} model…") }
                    val res = modelManager.ensureModelsLoadedFor(langCandidate)
                    val pair = res.getOrThrow()
                    loadedModelsHandle = pair.first
                    resolvedLang = pair.second
                    fileHandle = TinyAsrNative.nativeFileNew(loadedModelsHandle, resolvedLang, beamWidth, mediaTitle.ifBlank { null })
                }

                val durationMs = AudioTrackFileDecoder.decodeTo16kMono(
                    context = context,
                    mediaUriString = mediaUri,
                    isCancelled = { generationCancelled.get() }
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
                            val pair = modelManager.ensureModelsLoadedFor(chosen).getOrThrow()
                            loadedModelsHandle = pair.first
                            resolvedLang = pair.second
                            fileHandle = TinyAsrNative.nativeFileNew(loadedModelsHandle, resolvedLang, beamWidth, mediaTitle.ifBlank { null })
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
                    val pair = modelManager.ensureModelsLoadedFor(chosen).getOrThrow()
                    loadedModelsHandle = pair.first
                    resolvedLang = pair.second
                    fileHandle = TinyAsrNative.nativeFileNew(loadedModelsHandle, resolvedLang, beamWidth, mediaTitle.ifBlank { null })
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
                    val note = if (extension == "lrc") {
                        "No vocals/speech detected. TinyASR is trained on speech, so loud music tracks can be skipped by Silero VAD."
                    } else {
                        "No speech detected in audio track${if (durationMs > 0) "" else " (empty stream)"}."
                    }
                    error(note)
                }

                val safeWords = TinyAsrFormatters.sanitizeWords(words, durationMs / 1000.0)
                val segments = segmenter(safeWords)
                val formatted = formatter(segments, mediaTitle)
                val outDir = File(context.filesDir, subDir).apply { mkdirs() }
                val hash = mediaUri.hashCode().toUInt().toString(16)
                val safeLang = resolvedLang.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                val outFile = File(outDir, "${hash}_${safeLang}.$extension")
                outFile.writeText(formatted, Charsets.UTF_8)

                _generationState.value = AsrGenerationUiState(
                    generating = false,
                    progress = 1f,
                    statusMessage = "Generated ${segments.size} lines (${TinyAsrFormatters.friendlyLanguageName(resolvedLang)})",
                    savedFilePath = outFile.absolutePath
                )
                onComplete(Result.success(outFile))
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
                while (liveActive) {
                    val chunk = liveQueue.poll() ?: break
                    val session = activeSessionHandle
                    if (session == 0L) continue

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
                                val reload = modelManager.ensureModelsLoadedFor(detected.first)
                                reload.onSuccess { (newModels, newLang) ->
                                    freeSessionLocked()
                                    committedWords.clear()
                                    openWords = emptyList()
                                    tailWords = emptyList()
                                    clearCueOnNextWord = false
                                    activeSessionModelsHandle = newModels
                                    activeSessionLang = newLang
                                    activeSessionHandle = runCatching {
                                        TinyAsrNative.nativeSessionNew(newModels, newLang, activeSessionBeam, false, activeContextTitle)
                                    }.getOrDefault(0L)
                                    if (activeSessionHandle != 0L) {
                                        val replay = autoDetectBuffer.toFloatArray()
                                        handleLiveEventJson(TinyAsrNative.nativeSessionPush(activeSessionHandle, replay))
                                    }
                                    _liveState.update {
                                        it.copy(
                                            languageCode = newLang,
                                            statusMessage = "Live AI: ${TinyAsrFormatters.friendlyLanguageName(newLang)}"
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
            } finally {
                liveDraining.set(false)
                if (liveActive && liveQueue.isNotEmpty()) {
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

    private fun freeSessionLocked() {
        val h = activeSessionHandle
        if (h != 0L) {
            activeSessionHandle = 0L
            runCatching { TinyAsrNative.nativeSessionFree(h) }
        }
    }
}
