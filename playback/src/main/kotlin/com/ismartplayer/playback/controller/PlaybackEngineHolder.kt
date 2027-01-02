package com.ismartplayer.playback.controller

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.media.MediaFormats
import com.ismartplayer.core.common.media.StreamCredentialRegistry
import com.ismartplayer.core.datastore.PreferencesDataSource
import com.ismartplayer.domain.model.AspectRatioMode
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.model.PlaybackProgress
import com.ismartplayer.domain.model.RepeatModeOption
import com.ismartplayer.domain.repository.LibraryStateRepository
import com.ismartplayer.domain.repository.MediaRepository
import com.ismartplayer.domain.repository.NetworkRepository
import com.ismartplayer.domain.usecase.GetResumePositionUseCase
import com.ismartplayer.domain.usecase.SavePlaybackProgressUseCase
import com.ismartplayer.core.asr.TinyAsrConstants
import com.ismartplayer.core.asr.TinyAsrEngine
import com.ismartplayer.playback.audio.AudioDelayAndMonoProcessor
import com.ismartplayer.playback.audio.AudioEffectsManager
import com.ismartplayer.playback.audio.LiveCaptionAudioTapProcessor
import com.ismartplayer.playback.lyrics.LrclibClient
import com.ismartplayer.playback.lyrics.LyricsCandidate
import com.ismartplayer.playback.lyrics.LyricsLoader
import com.ismartplayer.playback.lyrics.LyricsParser
import com.ismartplayer.playback.lyrics.LyricsSource
import com.ismartplayer.playback.model.PlaybackStats
import com.ismartplayer.playback.model.PlaybackUiState
import com.ismartplayer.playback.model.TrackOption
import com.ismartplayer.playback.service.ISmartPlayerService
import com.ismartplayer.playback.subtitle.AssScript
import com.ismartplayer.playback.subtitle.AssSubtitleParser
import com.ismartplayer.playback.subtitle.ExternalSubtitleParser
import com.ismartplayer.playback.subtitle.SubtitleEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.Charset
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Process-local holder allowing Compose PlayerView and ViewModels to bind directly to the
 * active ExoPlayer managed by ISmartPlayerService (required for SurfaceView/TextureView,
 * un-zoomed subtitle cue forwarding, A-B repeat, queue management, diagnostics, and audio effects).
 */
@UnstableApi
@Singleton
class PlaybackEngineHolder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesDataSource: PreferencesDataSource,
    private val audioEffectsManager: AudioEffectsManager,
    private val libraryStateRepository: LibraryStateRepository,
    private val mediaRepository: MediaRepository,
    private val networkRepository: NetworkRepository,
    private val saveProgressUseCase: SavePlaybackProgressUseCase,
    private val getResumePositionUseCase: GetResumePositionUseCase,
    val tinyAsrEngine: TinyAsrEngine
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _playerFlow = MutableStateFlow<ExoPlayer?>(null)
    val playerFlow: StateFlow<ExoPlayer?> = _playerFlow.asStateFlow()

    private var audioProcessor: AudioDelayAndMonoProcessor? = null
    private var liveCaptionTap: LiveCaptionAudioTapProcessor? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var tickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var autoPlayCountdownJob: Job? = null
    private var lyricsJob: Job? = null
    private var subtitleAttachJob: Job? = null
    private var lyricsLoadedForUri: String? = null
    private var pendingQueue: Pair<List<PlayableItem>, Int>? = null
    private var decoderRebuilder: ((Boolean) -> ExoPlayer)? = null
    private var activeAssScript: AssScript? = null
    private var activeExternalSubtitleLabel: String? = null
    private var activeExternalTrackId: String? = null
    private var lastSavedAtMs: Long = 0L

    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    init {
        scope.launch {
            tinyAsrEngine.liveState.collect { live ->
                liveCaptionTap?.isTapEnabled = live.active && !live.usingLookahead
                _uiState.update { it.copy(liveCaption = live) }
            }
        }
        scope.launch {
            tinyAsrEngine.generationState.collect { gen ->
                _uiState.update { it.copy(asrGeneration = gen) }
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (!isPlaying) persistCurrentProgress(force = true)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val player = _playerFlow.value ?: return
            _uiState.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = player.duration.coerceAtLeast(0L)
                )
            }
            if (playbackState == Player.STATE_READY) {
                attachAudioEffects(player)
                updateDiagnostics(player)
                detectExternalSubsForCurrent()
                loadLyricsForCurrent(force = false)
            } else if (playbackState == Player.STATE_ENDED) {
                persistCurrentProgress(force = true)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val player = _playerFlow.value ?: return
            val index = player.currentMediaItemIndex
            val queue = _uiState.value.queue
            val item = queue.getOrNull(index)
            val prevState = _uiState.value
            val isPlaylistReset = reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED

            if (!isPlaylistReset) {
                subtitleAttachJob?.cancel()
                activeAssScript = null
                activeExternalSubtitleLabel = null
                activeExternalTrackId = null
                lyricsJob?.cancel()
                lyricsLoadedForUri = null
            }

            if (!isPlaylistReset && _uiState.value.liveCaption.active) {
                if (item != null) {
                    scope.launch {
                        val prefs = preferencesDataSource.preferences.first()
                        tinyAsrEngine.startLiveCaptions(
                            requestedLanguage = prefs.asrLanguageSelection,
                            beamWidth = prefs.asrBeamWidth,
                            contextTitle = item.title,
                            mediaUri = item.uri,
                            startPositionMs = 0L
                        )
                    }
                } else {
                    tinyAsrEngine.stopLiveCaptions()
                }
            }
            _uiState.update {
                it.copy(
                    currentIndex = index,
                    currentItem = item,
                    errorMessage = null,
                    repeatStartMs = null,
                    repeatEndMs = null,
                    subtitleCues = emptyList(),
                    styledAssCues = if (isPlaylistReset) it.styledAssCues else emptyList(),
                    hasRichAssOverlay = if (isPlaylistReset) it.hasRichAssOverlay else false,
                    isAssRichSubtitle = if (isPlaylistReset) it.isAssRichSubtitle else false,
                    subtitleStatusBanner = if (isPlaylistReset) it.subtitleStatusBanner else null,
                    activeExternalSubtitleUri = if (isPlaylistReset) it.activeExternalSubtitleUri else null,
                    externalSubtitles = if (isPlaylistReset) it.externalSubtitles else emptyList(),
                    lyrics = if (isPlaylistReset) it.lyrics else null,
                    lyricsLoading = if (isPlaylistReset) it.lyricsLoading else false,
                    lyricsError = if (isPlaylistReset) it.lyricsError else null,
                    lyricsOffsetMs = if (isPlaylistReset) it.lyricsOffsetMs else 0L,
                    activeLyricIndex = if (isPlaylistReset) it.activeLyricIndex else -1,
                    lyricsSearching = if (isPlaylistReset) it.lyricsSearching else false,
                    lyricsSearchResults = if (isPlaylistReset) it.lyricsSearchResults else emptyList(),
                    lyricsSearchError = if (isPlaylistReset) it.lyricsSearchError else null
                )
            }

            // Video auto-advance -> show 5s Up Next countdown instead of abrupt jump
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                item != null &&
                item.mediaType != MediaType.AUDIO &&
                !prevState.audioOnlyMode &&
                prevState.repeatMode != RepeatModeOption.ONE &&
                queue.size > 1
            ) {
                player.pause()
                player.seekTo(0L)
                startAutoPlayCountdown()
            } else {
                cancelAutoPlayCountdown()
            }

            if (item != null) {
                scope.launch {
                    libraryStateRepository.recordHistory(item, player.currentPosition)
                    mediaRepository.incrementPlayCount(item.uri, item.mediaType)
                    if (item.mediaType == MediaType.STREAM) {
                        networkRepository.markStreamPlayed(item.uri)
                    }
                }
                detectExternalSubsForCurrent()
                loadLyricsForCurrent(force = false)
            }
        }

        override fun onCues(cueGroup: CueGroup) {
            _uiState.update { it.copy(subtitleCues = cueGroup.cues) }
        }

        override fun onMetadata(metadata: Metadata) {
            val st = _uiState.value
            val current = st.currentItem ?: return
            if (current.mediaType != MediaType.AUDIO && !st.audioOnlyMode) return
            if (st.lyrics?.isSynced == true) return
            for (i in 0 until metadata.length()) {
                val entry = metadata.get(i)
                val rawText = when (entry) {
                    is VorbisComment -> {
                        val k = entry.key.uppercase()
                        if (k == "SYNCEDLYRICS" || k == "LYRICS" || k == "UNSYNCEDLYRICS" || k == "LYRIC") {
                            entry.value
                        } else null
                    }
                    is TextInformationFrame -> {
                        val id = entry.id.uppercase()
                        if (id == "USLT" || id == "LYRICS") entry.values.firstOrNull() else null
                    }
                    else -> null
                } ?: continue
                val parsed = LyricsParser.parse(rawText, LyricsSource.EMBEDDED, "Embedded (Stream)") ?: continue
                if (parsed.isSynced || st.lyrics == null) {
                    lyricsLoadedForUri = current.uri
                    _uiState.update {
                        it.copy(
                            lyrics = parsed,
                            lyricsError = null,
                            activeLyricIndex = parsed.activeLineIndex(it.positionMs, it.lyricsOffsetMs)
                        )
                    }
                    if (parsed.isSynced) return
                }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            syncTracks(tracks)
            _playerFlow.value?.let { updateDiagnostics(it) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            _uiState.update {
                it.copy(
                    videoWidth = videoSize.width,
                    videoHeight = videoSize.height
                )
            }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _uiState.update { it.copy(playbackSpeed = playbackParameters.speed) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val friendly = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "Network error: Unable to reach the media stream. Check your connection and retry."
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                    "Server rejected playback request. Check URL or authentication credentials."
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED ->
                    "Codec error: Hardware decoder failed for this stream. Try FFmpeg software decoding below."
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ->
                    "Container format not supported by ExoPlayer native extractors."
                else -> error.localizedMessage ?: "Playback failed (${error.errorCodeName})"
            }
            _uiState.update { it.copy(errorMessage = friendly, isBuffering = false) }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            _playerFlow.value?.let { attachAudioEffects(it) }
        }
    }

    fun registerDecoderRebuilder(rebuilder: ((Boolean) -> ExoPlayer)?) {
        decoderRebuilder = rebuilder
    }

    fun ensureServiceStarted() {
        val intent = Intent(context, ISmartPlayerService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(context, intent)
        } else {
            context.startService(intent)
        }
        if (controllerFuture == null) {
            val token = SessionToken(context, ComponentName(context, ISmartPlayerService::class.java))
            controllerFuture = MediaController.Builder(context, token).buildAsync()
        }
    }

    fun recoverIfNeeded() {
        val current = _uiState.value
        if (_playerFlow.value == null && current.currentItem != null) {
            val queue = if (current.queue.isNotEmpty()) current.queue else listOf(current.currentItem!!)
            val idx = current.currentIndex.coerceIn(0, queue.lastIndex)
            pendingQueue = queue to idx
            ensureServiceStarted()
        }
    }

    fun attachPlayer(
        player: ExoPlayer,
        processor: AudioDelayAndMonoProcessor,
        liveTap: LiveCaptionAudioTapProcessor? = null
    ) {
        audioProcessor = processor
        liveCaptionTap = liveTap
        liveTap?.onPcm16kReady = { mono16k -> tinyAsrEngine.enqueueLivePcm(mono16k) }
        liveTap?.isTapEnabled = _uiState.value.liveCaption.active && !_uiState.value.liveCaption.usingLookahead
        _playerFlow.value?.removeListener(playerListener)
        _playerFlow.value = player
        player.addListener(playerListener)
        startTicker()

        pendingQueue?.let { (items, index) ->
            pendingQueue = null
            loadQueueInternal(player, items, index)
        }
    }

    fun detachPlayer() {
        persistCurrentProgress(force = true)
        tinyAsrEngine.stopLiveCaptions()
        liveCaptionTap?.isTapEnabled = false
        liveCaptionTap?.onPcm16kReady = null
        liveCaptionTap = null
        tickerJob?.cancel()
        tickerJob = null
        autoPlayCountdownJob?.cancel()
        autoPlayCountdownJob = null
        _playerFlow.value?.removeListener(playerListener)
        _playerFlow.value = null
        audioProcessor = null
    }

    fun playItem(item: PlayableItem, queue: List<PlayableItem> = listOf(item)) {
        val index = queue.indexOfFirst { it.uri == item.uri }.coerceAtLeast(0)
        playQueue(queue, index)
    }

    fun playQueue(items: List<PlayableItem>, startIndex: Int = 0) {
        if (items.isEmpty()) return
        cancelAutoPlayCountdown()
        val safeIndex = startIndex.coerceIn(0, items.lastIndex)
        ensureServiceStarted()
        val player = _playerFlow.value
        if (player == null) {
            pendingQueue = items to safeIndex
            _uiState.update { it.copy(queue = items, currentIndex = safeIndex, currentItem = items[safeIndex], isBuffering = true) }
        } else {
            loadQueueInternal(player, items, safeIndex)
        }
    }

    fun jumpToQueueIndex(index: Int) {
        val player = _playerFlow.value ?: return
        val queue = _uiState.value.queue
        if (index !in queue.indices) return
        cancelAutoPlayCountdown()
        player.seekTo(index, 0L)
        player.play()
    }

    fun clearUpcomingQueue() {
        val player = _playerFlow.value ?: return
        val cur = player.currentMediaItemIndex
        val currentQueue = _uiState.value.queue
        val currentItem = currentQueue.getOrNull(cur) ?: return
        val afterCount = player.mediaItemCount - (cur + 1)
        if (afterCount > 0) {
            player.removeMediaItems(cur + 1, player.mediaItemCount)
        }
        val kept = currentQueue.take(cur + 1)
        _uiState.update { it.copy(queue = kept, currentIndex = cur, currentItem = currentItem) }
    }

    private fun loadQueueInternal(player: ExoPlayer, items: List<PlayableItem>, startIndex: Int) {
        scope.launch {
            val prefs = preferencesDataSource.preferences.first()
            val targetItem = items[startIndex]
            val savedProgress = libraryStateRepository.getProgress(targetItem.uri)
            val resumeMs = if (targetItem.startPositionMs > 0L) {
                targetItem.startPositionMs
            } else {
                getResumePositionUseCase(targetItem.uri)
            }
            val initialAspect = savedProgress?.aspectRatioMode ?: runCatching {
                AspectRatioMode.valueOf(prefs.defaultAspectRatio)
            }.getOrDefault(AspectRatioMode.FIT)
            val initialSpeed = if (prefs.rememberSpeedPerVideo && savedProgress != null) {
                savedProgress.playbackSpeed
            } else {
                prefs.defaultSpeed
            }

            subtitleAttachJob?.cancel()
            activeAssScript = null
            activeExternalSubtitleLabel = null
            activeExternalTrackId = null
            val mediaItems = items.map { it.toMedia3Item() }
            _uiState.update {
                it.copy(
                    queue = items,
                    currentIndex = startIndex,
                    currentItem = targetItem,
                    aspectRatioMode = initialAspect,
                    playbackSpeed = initialSpeed,
                    subtitleTracks = emptyList(),
                    externalSubtitles = emptyList(),
                    subtitlesEnabled = true,
                    activeExternalSubtitleUri = null,
                    subtitleDelayMs = savedProgress?.subtitleDelayMs ?: prefs.subtitleDelayMs,
                    audioDelayMs = savedProgress?.audioDelayMs ?: prefs.defaultAudioDelayMs,
                    monoAudio = prefs.monoAudioEnabled,
                    errorMessage = null,
                    isBuffering = true,
                    audioOnlyMode = targetItem.mediaType == MediaType.AUDIO,
                    repeatStartMs = null,
                    repeatEndMs = null,
                    subtitleCues = emptyList(),
                    styledAssCues = emptyList(),
                    hasRichAssOverlay = false,
                    isAssRichSubtitle = false,
                    subtitleStatusBanner = null,
                    autoPlayNextCountdownSec = null,
                    isSoftwareFallbackActive = !prefs.hardwareDecodingEnabled
                )
            }
            audioProcessor?.monoEnabled = prefs.monoAudioEnabled
            audioProcessor?.delayMs = savedProgress?.audioDelayMs ?: prefs.defaultAudioDelayMs

            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()
            player.setMediaItems(mediaItems, startIndex, resumeMs)
            player.setPlaybackSpeed(initialSpeed)
            player.prepare()
            player.play()
        }
    }

    fun togglePlayPause() {
        val player = _playerFlow.value ?: return
        cancelAutoPlayCountdown()
        if (player.isPlaying) player.pause() else player.play()
    }

    fun play() {
        cancelAutoPlayCountdown()
        _playerFlow.value?.play()
    }

    fun pause() {
        cancelAutoPlayCountdown()
        _playerFlow.value?.pause()
    }

    fun next() {
        val player = _playerFlow.value ?: return
        cancelAutoPlayCountdown()
        if (player.hasNextMediaItem()) player.seekToNextMediaItem()
    }

    fun previous() {
        val player = _playerFlow.value ?: return
        cancelAutoPlayCountdown()
        if (player.currentPosition > 3000L) {
            player.seekTo(0L)
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
        } else {
            player.seekTo(0L)
        }
    }

    fun seekTo(positionMs: Long) {
        val player = _playerFlow.value ?: return
        val max = player.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, max)
        player.seekTo(target)
        if (_uiState.value.liveCaption.active) {
            tinyAsrEngine.resetLiveSessionForSeek(target)
        }
        val assCues = activeAssScript?.activeCuesAt(target, _uiState.value.subtitleDelayMs).orEmpty()
        _uiState.update { it.copy(positionMs = target, styledAssCues = assCues) }
    }

    fun seekRelative(deltaMs: Long) {
        val player = _playerFlow.value ?: return
        seekTo(player.currentPosition + deltaMs)
    }

    fun stepFrame(forward: Boolean) {
        val player = _playerFlow.value ?: return
        player.pause()
        val fps = _uiState.value.stats.frameRate.takeIf { it > 1f } ?: 30f
        val frameMs = (1000f / fps).toLong().coerceAtLeast(16L)
        seekRelative(if (forward) frameMs else -frameMs)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        _playerFlow.value?.setPlaybackSpeed(clamped)
        _uiState.update { it.copy(playbackSpeed = clamped) }
    }

    fun setVolumeBoostPercent(percent: Int): Boolean {
        val clamped = percent.coerceIn(100, 200)
        val supported = audioEffectsManager.setVolumeBoostPercent(clamped)
        _uiState.update { it.copy(volumeBoostPercent = clamped, volumeBoostSupported = supported) }
        return supported
    }

    // A-B Repeat Loop
    fun setRepeatPointA(): Long {
        val pos = _playerFlow.value?.currentPosition?.coerceAtLeast(0L) ?: 0L
        _uiState.update {
            val end = it.repeatEndMs
            it.copy(
                repeatStartMs = pos,
                repeatEndMs = if (end != null && end <= pos) null else end
            )
        }
        return pos
    }

    fun setRepeatPointB(): Long? {
        val pos = _playerFlow.value?.currentPosition?.coerceAtLeast(0L) ?: return null
        val start = _uiState.value.repeatStartMs ?: 0L
        if (pos <= start + 500L) return null
        _uiState.update { it.copy(repeatStartMs = start, repeatEndMs = pos) }
        return pos
    }

    fun clearAbRepeat() {
        _uiState.update { it.copy(repeatStartMs = null, repeatEndMs = null) }
    }

    // Auto-Play Next Countdown
    private fun startAutoPlayCountdown() {
        cancelAutoPlayCountdown()
        autoPlayCountdownJob = scope.launch {
            for (sec in 5 downTo 1) {
                _uiState.update { it.copy(autoPlayNextCountdownSec = sec) }
                delay(1000L)
            }
            _uiState.update { it.copy(autoPlayNextCountdownSec = null) }
            _playerFlow.value?.play()
        }
    }

    fun playNextCountdownNow() {
        cancelAutoPlayCountdown()
        _playerFlow.value?.play()
    }

    fun cancelAutoPlayCountdown() {
        autoPlayCountdownJob?.cancel()
        autoPlayCountdownJob = null
        if (_uiState.value.autoPlayNextCountdownSec != null) {
            _uiState.update { it.copy(autoPlayNextCountdownSec = null) }
        }
    }

    fun cycleRepeatMode() {
        val player = _playerFlow.value ?: return
        val next = when (_uiState.value.repeatMode) {
            RepeatModeOption.OFF -> RepeatModeOption.ALL
            RepeatModeOption.ALL -> RepeatModeOption.ONE
            RepeatModeOption.ONE -> RepeatModeOption.OFF
        }
        player.repeatMode = when (next) {
            RepeatModeOption.OFF -> Player.REPEAT_MODE_OFF
            RepeatModeOption.ONE -> Player.REPEAT_MODE_ONE
            RepeatModeOption.ALL -> Player.REPEAT_MODE_ALL
        }
        _uiState.update { it.copy(repeatMode = next) }
    }

    fun toggleShuffle() {
        val player = _playerFlow.value ?: return
        val next = !_uiState.value.shuffleEnabled
        player.shuffleModeEnabled = next
        _uiState.update { it.copy(shuffleEnabled = next) }
    }

    fun setAspectRatioMode(mode: AspectRatioMode) {
        _uiState.update { it.copy(aspectRatioMode = mode) }
    }

    fun cycleAspectRatio(): AspectRatioMode {
        val all = AspectRatioMode.entries
        val next = all[(_uiState.value.aspectRatioMode.ordinal + 1) % all.size]
        setAspectRatioMode(next)
        return next
    }

    fun toggleAudioOnlyMode() {
        _uiState.update { it.copy(audioOnlyMode = !it.audioOnlyMode) }
    }

    fun setMonoAudio(enabled: Boolean) {
        audioProcessor?.monoEnabled = enabled
        _uiState.update { it.copy(monoAudio = enabled) }
    }

    fun setAudioDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(0L, 2000L)
        audioProcessor?.delayMs = clamped
        _uiState.update { it.copy(audioDelayMs = clamped) }
    }

    fun selectAudioTrack(option: TrackOption) {
        val player = _playerFlow.value ?: return
        val group = player.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        val params = player.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
        player.trackSelectionParameters = params
    }

    fun clearSubtitleStatusBanner() {
        _uiState.update { it.copy(subtitleStatusBanner = null) }
    }

    fun selectSubtitleTrack(option: TrackOption?) {
        val player = _playerFlow.value ?: return
        subtitleAttachJob?.cancel()
        if (_uiState.value.liveCaption.active) {
            stopLiveCaptions()
        }
        if (option == null) {
            activeAssScript = null
            activeExternalSubtitleLabel = null
            activeExternalTrackId = null
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
            _uiState.update {
                it.copy(
                    subtitlesEnabled = false,
                    activeExternalSubtitleUri = null,
                    styledAssCues = emptyList(),
                    hasRichAssOverlay = false,
                    isAssRichSubtitle = false,
                    subtitleCues = emptyList(),
                    subtitleTracks = it.subtitleTracks.map { t -> t.copy(isSelected = false) },
                    externalSubtitles = it.externalSubtitles.map { e -> e.copy(isSelected = false) }
                )
            }
            return
        }
        if (option.isExternal && option.externalUri != null) {
            attachExternalSubtitle(option.externalUri, option.label)
            return
        }
        activeAssScript = null
        activeExternalSubtitleLabel = null
        activeExternalTrackId = null
        val group = player.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
        _uiState.update {
            it.copy(
                subtitlesEnabled = true,
                activeExternalSubtitleUri = null,
                styledAssCues = emptyList(),
                hasRichAssOverlay = false,
                isAssRichSubtitle = false,
                subtitleTracks = it.subtitleTracks.map { t -> t.copy(isSelected = t.id == option.id) },
                externalSubtitles = it.externalSubtitles.map { e -> e.copy(isSelected = false) }
            )
        }
    }

    fun attachExternalSubtitle(uriString: String, label: String? = null, debounceMs: Long = 0L) {
        val player = _playerFlow.value ?: return
        val current = _uiState.value.currentItem ?: return
        subtitleAttachJob?.cancel()
        subtitleAttachJob = scope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val prefs = preferencesDataSource.preferences.first()
            val delayMs = _uiState.value.subtitleDelayMs
            val resolvedLabel = label?.takeIf { it.isNotBlank() }
                ?: uriString.substringAfterLast('/').ifBlank { "External Subtitle" }
            val ext = Formatters.extensionOf(uriString)
                .ifBlank { Formatters.extensionOf(resolvedLabel) }
            val normalizedTarget = SubtitleEngine.normalizeSubtitleKey(uriString)

            // Read & parse SRT, VTT, and ASS/SSA directly on IO so subtitles render immediately
            // in the Compose overlay without reloading ExoPlayer or hitting Media3 #1722 silent disables.
            val readAndParseResult = withContext(Dispatchers.IO) {
                runCatching {
                    val uri = Uri.parse(uriString)
                    val rawBytes = if (uri.scheme == "file" || uriString.startsWith("/")) {
                        File(uri.path ?: uriString).readBytes()
                    } else {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    } ?: error("Could not open subtitle file.")
                    val text = ExternalSubtitleParser.decodeBytes(rawBytes, prefs.subtitleEncoding)
                    ExternalSubtitleParser.parse(text, ext)
                }
            }

            if (readAndParseResult.isSuccess) {
                val parsed = readAndParseResult.getOrNull()
                if (parsed != null && parsed.cues.isNotEmpty()) {
                    activeAssScript = parsed
                    activeExternalSubtitleLabel = resolvedLabel
                    activeExternalTrackId = null
                    player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    val nowPos = player.currentPosition.coerceAtLeast(0L)
                    _uiState.update { cur ->
                        val updatedExternals = mergeExternalOption(cur.externalSubtitles, uriString, resolvedLabel, normalizedTarget)
                        cur.copy(
                            subtitlesEnabled = true,
                            activeExternalSubtitleUri = uriString,
                            hasRichAssOverlay = true,
                            isAssRichSubtitle = parsed.isRichAss,
                            subtitleCues = emptyList(),
                            styledAssCues = parsed.activeCuesAt(nowPos, delayMs),
                            subtitleTracks = cur.subtitleTracks.map { t -> t.copy(isSelected = false) },
                            externalSubtitles = updatedExternals,
                            subtitleStatusBanner = if (debounceMs == 0L) "Loaded ${parsed.cues.size} subtitle lines" else null
                        )
                    }
                    return@launch
                } else if (parsed != null && parsed.cues.isEmpty()) {
                    _uiState.update {
                        it.copy(subtitleStatusBanner = "No readable subtitle lines found in $resolvedLabel")
                    }
                    return@launch
                }
            } else if (ext in setOf("srt", "vtt", "ass", "ssa")) {
                val errMsg = readAndParseResult.exceptionOrNull()?.message.orEmpty()
                _uiState.update {
                    it.copy(
                        subtitleStatusBanner = "Could not load subtitle: ${errMsg.ifBlank { resolvedLabel }}"
                    )
                }
                return@launch
            }

            // Fallback to Media3 native parser for unrecognized formats (e.g. TTML/XML/DFXP).
            activeAssScript = null
            val prepared = withContext(Dispatchers.IO) {
                runCatching {
                    SubtitleEngine.prepareSubtitleFile(
                        context = context,
                        sourceUriString = uriString,
                        encodingName = prefs.subtitleEncoding,
                        delayMs = delayMs,
                        formatHint = resolvedLabel
                    )
                }.getOrNull()
            }
            val finalUri = prepared?.let { Uri.fromFile(it) } ?: Uri.parse(uriString)
            val mimeHint = if (Formatters.extensionOf(uriString).isNotBlank()) uriString else resolvedLabel
            val mime = MediaFormats.subtitleMimeType(mimeHint)
            val extTrackId = "$EXT_SUB_ID_PREFIX${finalUri.toString().hashCode().toUInt().toString(16)}"
            activeExternalTrackId = extTrackId
            activeExternalSubtitleLabel = resolvedLabel

            val subConfig = MediaItem.SubtitleConfiguration.Builder(finalUri)
                .setId(extTrackId)
                .setMimeType(mime)
                .setLabel(resolvedLabel)
                .setLanguage(prefs.defaultSubtitleLanguage)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED)
                .build()

            val pos = player.currentPosition.coerceAtLeast(0L)
            val wasPlayWhenReady = player.playWhenReady
            val updated = current.toMedia3Item().buildUpon()
                .setSubtitleConfigurations(listOf(subConfig))
                .build()
            val idx = player.currentMediaItemIndex.coerceAtLeast(0)
            val rebuiltQueue = _uiState.value.queue.mapIndexed { qIdx, qItem ->
                if (qIdx == idx) updated else qItem.toMedia3Item()
            }.ifEmpty { listOf(updated) }
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()
            // Use setMediaItems so DefaultMediaSourceFactory always builds a fresh MergingMediaSource.
            player.setMediaItems(rebuiltQueue, idx, pos)
            player.prepare()
            player.playWhenReady = wasPlayWhenReady
            _uiState.update { cur ->
                val updatedExternals = mergeExternalOption(cur.externalSubtitles, uriString, resolvedLabel, normalizedTarget)
                cur.copy(
                    subtitlesEnabled = true,
                    activeExternalSubtitleUri = uriString,
                    hasRichAssOverlay = false,
                    isAssRichSubtitle = false,
                    styledAssCues = emptyList(),
                    subtitleCues = emptyList(),
                    subtitleTracks = cur.subtitleTracks.map { t -> t.copy(isSelected = false) },
                    externalSubtitles = updatedExternals,
                    subtitleStatusBanner = if (debounceMs == 0L) "Loaded $resolvedLabel" else null
                )
            }
        }
    }

    private fun mergeExternalOption(
        existing: List<TrackOption>,
        uriString: String,
        resolvedLabel: String,
        normalizedTarget: String
    ): List<TrackOption> {
        val updated = existing.map { opt ->
            val optNorm = opt.externalUri?.let { SubtitleEngine.normalizeSubtitleKey(it) }
            opt.copy(isSelected = optNorm == normalizedTarget)
        }
        val alreadyPresent = existing.any { opt ->
            opt.externalUri?.let { SubtitleEngine.normalizeSubtitleKey(it) } == normalizedTarget
        }
        val isDownloadedFile = normalizedTarget.contains("/downloaded_subtitles/")
        return if (alreadyPresent || isDownloadedFile) {
            updated
        } else {
            updated + TrackOption(
                id = "ext_picked_${normalizedTarget.hashCode().toUInt().toString(16)}",
                label = resolvedLabel,
                language = "",
                groupIndex = -1,
                trackIndex = updated.size,
                isSelected = true,
                isExternal = true,
                externalUri = uriString
            )
        }
    }

    fun setSubtitleDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-15_000L, 15_000L)
        val assCues = _playerFlow.value?.let { activeAssScript?.activeCuesAt(it.currentPosition, clamped) }.orEmpty()
        _uiState.update { it.copy(subtitleDelayMs = clamped, styledAssCues = assCues) }
        val st = _uiState.value
        val activeExt = st.activeExternalSubtitleUri
        if (activeAssScript == null && st.subtitlesEnabled && !activeExt.isNullOrBlank()) {
            attachExternalSubtitle(activeExt, activeExternalSubtitleLabel, debounceMs = 180L)
        }
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _uiState.update { it.copy(sleepTimerRemainingMs = 0L) }
            return
        }
        val totalMs = minutes * 60_000L
        _uiState.update { it.copy(sleepTimerRemainingMs = totalMs) }
        sleepTimerJob = scope.launch {
            var remaining = totalMs
            while (remaining > 0L) {
                delay(1000L)
                remaining = (remaining - 1000L).coerceAtLeast(0L)
                _uiState.update { it.copy(sleepTimerRemainingMs = remaining) }
            }
            pause()
        }
    }

    fun removeFromQueue(index: Int) {
        val player = _playerFlow.value ?: return
        val queue = _uiState.value.queue.toMutableList()
        if (index !in queue.indices) return
        queue.removeAt(index)
        player.removeMediaItem(index)
        _uiState.update {
            it.copy(
                queue = queue,
                currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
                currentItem = queue.getOrNull(player.currentMediaItemIndex)
            )
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val player = _playerFlow.value ?: return
        val queue = _uiState.value.queue.toMutableList()
        if (fromIndex !in queue.indices || toIndex !in queue.indices || fromIndex == toIndex) return
        val item = queue.removeAt(fromIndex)
        queue.add(toIndex, item)
        player.moveMediaItem(fromIndex, toIndex)
        _uiState.update { it.copy(queue = queue, currentIndex = player.currentMediaItemIndex) }
    }

    fun retry() {
        val player = _playerFlow.value ?: return
        _uiState.update { it.copy(errorMessage = null, isBuffering = true) }
        player.prepare()
        player.play()
    }

    fun retryWithSoftwareDecoding() {
        val rebuilder = decoderRebuilder ?: run {
            retry()
            return
        }
        val state = _uiState.value
        val items = state.queue
        if (items.isEmpty()) return
        val idx = state.currentIndex.coerceIn(0, items.lastIndex)
        val resumePos = (_playerFlow.value?.currentPosition ?: state.positionMs).coerceAtLeast(0L)
        val speed = state.playbackSpeed

        scope.launch {
            preferencesDataSource.update { it.copy(hardwareDecodingEnabled = false) }
            _uiState.update {
                it.copy(
                    errorMessage = null,
                    isBuffering = true,
                    isSoftwareFallbackActive = true
                )
            }
            _playerFlow.value?.removeListener(playerListener)
            val newPlayer = rebuilder(true)
            _playerFlow.value = newPlayer
            newPlayer.addListener(playerListener)
            newPlayer.setMediaItems(items.map { it.toMedia3Item() }, idx, resumePos)
            newPlayer.setPlaybackSpeed(speed)
            newPlayer.prepare()
            newPlayer.play()
            startTicker()
        }
    }

    fun stopAndClear() {
        persistCurrentProgress(force = true)
        cancelAutoPlayCountdown()
        lyricsJob?.cancel()
        subtitleAttachJob?.cancel()
        lyricsLoadedForUri = null
        activeAssScript = null
        activeExternalSubtitleLabel = null
        activeExternalTrackId = null
        _playerFlow.value?.stop()
        _playerFlow.value?.clearMediaItems()
        sleepTimerJob?.cancel()
        audioEffectsManager.setVolumeBoostPercent(100)
        _uiState.update { PlaybackUiState() }
    }

    fun loadLyricsForCurrent(force: Boolean = false) {
        val st = _uiState.value
        val item = st.currentItem ?: return
        if (item.mediaType != MediaType.AUDIO && !st.audioOnlyMode && !force) return
        if (!force && lyricsLoadedForUri == item.uri) return
        val targetUri = item.uri
        lyricsJob?.cancel()
        _uiState.update { it.copy(lyricsLoading = true, lyricsError = null) }
        lyricsJob = scope.launch {
            val found = withContext(Dispatchers.IO) {
                LyricsLoader.loadOffline(context, targetUri, item.title)
            }
            if (_uiState.value.currentItem?.uri != targetUri) return@launch
            lyricsLoadedForUri = targetUri
            _uiState.update {
                it.copy(
                    lyrics = found,
                    lyricsLoading = false,
                    lyricsError = null,
                    activeLyricIndex = found?.activeLineIndex(it.positionMs, it.lyricsOffsetMs) ?: -1
                )
            }
        }
    }

    fun loadExternalLyricsUri(uri: Uri, displayName: String? = null) {
        val targetUri = _uiState.value.currentItem?.uri
        lyricsJob?.cancel()
        _uiState.update { it.copy(lyricsLoading = true, lyricsError = null) }
        lyricsJob = scope.launch {
            val parsed = withContext(Dispatchers.IO) {
                LyricsLoader.loadFromUri(context, uri, displayName)
            }
            if (parsed == null) {
                _uiState.update {
                    it.copy(
                        lyricsLoading = false,
                        lyricsError = "Could not read lyrics from the selected file (.lrc or .txt)."
                    )
                }
            } else {
                lyricsLoadedForUri = targetUri
                _uiState.update {
                    it.copy(
                        lyrics = parsed,
                        lyricsLoading = false,
                        lyricsError = null,
                        lyricsOffsetMs = 0L,
                        activeLyricIndex = parsed.activeLineIndex(it.positionMs, 0L)
                    )
                }
            }
        }
    }

    fun fetchLyricsOnline() {
        val item = _uiState.value.currentItem ?: return
        val targetUri = item.uri
        val (artist, album) = LyricsLoader.parseArtistAndAlbum(item.subtitle)
        val durationMs = _uiState.value.durationMs.takeIf { it > 0L } ?: item.durationMs
        lyricsJob?.cancel()
        _uiState.update { it.copy(lyricsLoading = true, lyricsError = null) }
        lyricsJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    LrclibClient.fetchLyricsWithQuery(
                        title = item.title,
                        artist = artist,
                        album = album,
                        durationMs = durationMs
                    )
                }
            }
            if (_uiState.value.currentItem?.uri != targetUri) return@launch
            result.onSuccess { outcome ->
                val track = outcome.track
                if (track != null) {
                    withContext(Dispatchers.IO) {
                        LyricsLoader.saveToCache(context, targetUri, track)
                    }
                    lyricsLoadedForUri = targetUri
                    _uiState.update {
                        it.copy(
                            lyrics = track,
                            lyricsLoading = false,
                            lyricsError = null,
                            lyricsOffsetMs = 0L,
                            activeLyricIndex = track.activeLineIndex(it.positionMs, 0L)
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            lyricsLoading = false,
                            lyricsError = "No lyrics found on LRCLIB for \"${outcome.queryUsed}\". Tap Search to edit title/artist."
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        lyricsLoading = false,
                        lyricsError = "LRCLIB lookup failed: ${err.message ?: "Check internet connection"}"
                    )
                }
            }
        }
    }

    fun searchLyricsOnline(queryTitle: String, queryArtist: String) {
        val cleanTitle = queryTitle.trim()
        val cleanArtist = queryArtist.trim()
        if (cleanTitle.isBlank()) {
            _uiState.update { it.copy(lyricsSearchError = "Enter a song title to search.") }
            return
        }
        val durationMs = _uiState.value.durationMs.takeIf { it > 0L } ?: (_uiState.value.currentItem?.durationMs ?: 0L)
        _uiState.update { it.copy(lyricsSearching = true, lyricsSearchError = null, lyricsSearchResults = emptyList()) }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    LrclibClient.searchCandidates(
                        title = cleanTitle,
                        artist = cleanArtist.takeIf { it.isNotBlank() },
                        durationMs = durationMs
                    )
                }
            }
            result.onSuccess { candidates ->
                _uiState.update {
                    it.copy(
                        lyricsSearching = false,
                        lyricsSearchResults = candidates,
                        lyricsSearchError = if (candidates.isEmpty()) "No matches found for \"$cleanTitle\"." else null
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        lyricsSearching = false,
                        lyricsSearchError = "Search failed: ${err.message ?: "Check internet connection"}"
                    )
                }
            }
        }
    }

    fun selectLyricsCandidate(candidate: LyricsCandidate) {
        val targetUri = _uiState.value.currentItem?.uri
        if (targetUri != null) {
            scope.launch {
                withContext(Dispatchers.IO) {
                    LyricsLoader.saveToCache(context, targetUri, candidate.track)
                }
            }
            lyricsLoadedForUri = targetUri
        }
        _uiState.update {
            it.copy(
                lyrics = candidate.track,
                lyricsLoading = false,
                lyricsError = null,
                lyricsOffsetMs = 0L,
                activeLyricIndex = candidate.track.activeLineIndex(it.positionMs, 0L),
                lyricsSearchResults = emptyList(),
                lyricsSearchError = null
            )
        }
    }

    fun clearLyricsSearch() {
        _uiState.update {
            it.copy(lyricsSearching = false, lyricsSearchResults = emptyList(), lyricsSearchError = null)
        }
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        _uiState.update {
            val next = (it.lyricsOffsetMs + deltaMs).coerceIn(-30_000L, 30_000L)
            it.copy(
                lyricsOffsetMs = next,
                activeLyricIndex = it.lyrics?.activeLineIndex(it.positionMs, next) ?: -1
            )
        }
    }

    fun resetLyricsOffset() {
        _uiState.update {
            it.copy(
                lyricsOffsetMs = 0L,
                activeLyricIndex = it.lyrics?.activeLineIndex(it.positionMs, 0L) ?: -1
            )
        }
    }

    fun removeLyrics() {
        val currentUri = _uiState.value.currentItem?.uri
        lyricsJob?.cancel()
        if (currentUri != null) {
            // Keep lyricsLoadedForUri set so reopening Now Playing does not immediately re-extract removed lyrics.
            lyricsLoadedForUri = currentUri
            scope.launch {
                withContext(Dispatchers.IO) {
                    LyricsLoader.deleteCachedLyrics(context, currentUri)
                }
            }
        }
        _uiState.update {
            it.copy(
                lyrics = null,
                lyricsLoading = false,
                lyricsError = null,
                lyricsOffsetMs = 0L,
                activeLyricIndex = -1
            )
        }
    }

    fun clearLyrics() {
        lyricsJob?.cancel()
        lyricsLoadedForUri = null
        _uiState.update {
            it.copy(
                lyrics = null,
                lyricsLoading = false,
                lyricsError = null,
                lyricsOffsetMs = 0L,
                activeLyricIndex = -1
            )
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            var lastDiagAtMs = 0L
            while (true) {
                val player = _playerFlow.value
                val st = _uiState.value
                if (player != null && player.mediaItemCount > 0) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.coerceAtLeast(0L)
                    val buf = player.bufferedPosition.coerceAtLeast(0L)

                    // Enforce A-B Repeat loop
                    val loopA = st.repeatStartMs
                    val loopB = st.repeatEndMs
                    if (player.isPlaying && loopA != null && loopB != null && loopB > loopA && pos >= loopB) {
                        player.seekTo(loopA)
                    }

                    val assCues = if (st.hasRichAssOverlay && st.subtitlesEnabled) {
                        activeAssScript?.activeCuesAt(pos, st.subtitleDelayMs).orEmpty()
                    } else {
                        emptyList()
                    }
                    if (st.liveCaption.active) {
                        tinyAsrEngine.updateLookaheadPosition(pos)
                        tinyAsrEngine.clearStaleLiveCaptionIfIdle(3000L)
                    }
                    val lyricPos = (pos - st.audioDelayMs.coerceAtLeast(0L)).coerceAtLeast(0L)
                    val activeLyric = st.lyrics?.activeLineIndex(lyricPos, st.lyricsOffsetMs) ?: -1

                    // Only emit when values actually changed so paused/idle screens don't recompose endlessly.
                    if (pos != st.positionMs ||
                        dur != st.durationMs ||
                        buf != st.bufferedPositionMs ||
                        assCues != st.styledAssCues ||
                        activeLyric != st.activeLyricIndex
                    ) {
                        _uiState.update {
                            it.copy(
                                positionMs = pos,
                                durationMs = dur,
                                bufferedPositionMs = buf,
                                styledAssCues = assCues,
                                activeLyricIndex = activeLyric
                            )
                        }
                    }
                    val now = System.currentTimeMillis()
                    if (player.isPlaying) {
                        if (now - lastDiagAtMs >= 2000L) {
                            lastDiagAtMs = now
                            updateDiagnostics(player)
                        }
                        if (now - lastSavedAtMs > 5000L) {
                            persistCurrentProgress(force = false)
                        }
                    }
                }
                val live = _playerFlow.value?.isPlaying == true
                val cur = _uiState.value
                val intervalMs = when {
                    live && (cur.hasAbRepeat || cur.hasRichAssOverlay || cur.lyrics?.isSynced == true) -> 120L
                    live -> 450L
                    else -> 800L
                }
                delay(intervalMs)
            }
        }
    }

    private fun persistCurrentProgress(force: Boolean) {
        val player = _playerFlow.value ?: return
        val item = _uiState.value.currentItem ?: return
        if (item.mediaType == MediaType.STREAM) return
        if (!force && !player.isPlaying) return
        lastSavedAtMs = System.currentTimeMillis()
        val state = _uiState.value
        scope.launch {
            saveProgressUseCase(
                PlaybackProgress(
                    mediaUri = item.uri,
                    mediaId = item.id,
                    title = item.title,
                    mediaType = item.mediaType,
                    positionMs = player.currentPosition.coerceAtLeast(0L),
                    durationMs = player.duration.coerceAtLeast(item.durationMs),
                    playbackSpeed = state.playbackSpeed,
                    aspectRatioMode = state.aspectRatioMode,
                    subtitleDelayMs = state.subtitleDelayMs,
                    audioDelayMs = state.audioDelayMs,
                    subtitleTrackUri = state.activeExternalSubtitleUri
                )
            )
        }
    }

    private fun attachAudioEffects(player: ExoPlayer) {
        scope.launch {
            val prefs = preferencesDataSource.preferences.first()
            audioEffectsManager.attachToSession(
                audioSessionId = player.audioSessionId,
                enabled = prefs.equalizerEnabled,
                presetName = prefs.equalizerPreset,
                savedBandLevelsCsv = prefs.equalizerBandLevelsCsv,
                bassStrength = prefs.bassBoostStrength,
                virtualizerStrength = prefs.virtualizerStrength
            )
            val snap = audioEffectsManager.state.value
            _uiState.update {
                it.copy(
                    volumeBoostSupported = snap.volumeBoostSupported,
                    volumeBoostPercent = snap.volumeBoostPercent
                )
            }
        }
    }

    private fun syncTracks(tracks: Tracks) {
        val audio = mutableListOf<TrackOption>()
        val subs = mutableListOf<TrackOption>()
        val st = _uiState.value
        val expectedExtId = activeExternalTrackId
        val expectedExtLabel = activeExternalSubtitleLabel
        val activeExtNorm = st.activeExternalSubtitleUri?.let { SubtitleEngine.normalizeSubtitleKey(it) }
        var matchedExtGroup: TrackGroup? = null
        var matchedExtTrackIdx = -1
        var matchedExtSelected = false

        tracks.groups.forEachIndexed { gIdx, group ->
            for (tIdx in 0 until group.length) {
                val fmt = group.getTrackFormat(tIdx)
                val isInjectedExternal = group.type == C.TRACK_TYPE_TEXT &&
                    fmt.id?.startsWith(EXT_SUB_ID_PREFIX) == true
                if (isInjectedExternal) {
                    if (st.subtitlesEnabled && !st.hasRichAssOverlay && expectedExtId != null &&
                        (fmt.id == expectedExtId || (expectedExtLabel != null && fmt.label == expectedExtLabel))
                    ) {
                        matchedExtGroup = group.mediaTrackGroup
                        matchedExtTrackIdx = tIdx
                        matchedExtSelected = group.isTrackSelected(tIdx)
                    }
                    continue
                }
                val lang = fmt.language.orEmpty()
                val label = fmt.label ?: lang.takeIf { it.isNotBlank() }?.uppercase() ?: "Track ${tIdx + 1}"
                val opt = TrackOption(
                    id = "${gIdx}_$tIdx",
                    label = if (group.type == C.TRACK_TYPE_AUDIO && fmt.channelCount > 0) {
                        "$label (${fmt.channelCount}ch)"
                    } else {
                        label
                    },
                    language = lang,
                    groupIndex = gIdx,
                    trackIndex = tIdx,
                    isSelected = when (group.type) {
                        C.TRACK_TYPE_TEXT ->
                            group.isTrackSelected(tIdx) && st.subtitlesEnabled &&
                                st.activeExternalSubtitleUri == null && !st.hasRichAssOverlay
                        else -> group.isTrackSelected(tIdx)
                    }
                )
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> audio.add(opt)
                    C.TRACK_TYPE_TEXT -> subs.add(opt)
                }
            }
        }
        val targetExtGroup = matchedExtGroup
        if (targetExtGroup != null && matchedExtTrackIdx >= 0 && !matchedExtSelected) {
            _playerFlow.value?.let { player ->
                player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(TrackSelectionOverride(targetExtGroup, matchedExtTrackIdx))
                    .build()
            }
        }
        _uiState.update { cur ->
            val updatedExternals = cur.externalSubtitles.map { ext ->
                val extNorm = ext.externalUri?.let { SubtitleEngine.normalizeSubtitleKey(it) }
                ext.copy(isSelected = cur.subtitlesEnabled && activeExtNorm != null && extNorm == activeExtNorm)
            }
            cur.copy(audioTracks = audio, subtitleTracks = subs, externalSubtitles = updatedExternals)
        }
    }

    private fun detectExternalSubsForCurrent() {
        val current = _uiState.value.currentItem ?: return
        if (current.mediaType != MediaType.VIDEO) return
        scope.launch {
            val prefs = preferencesDataSource.preferences.first()
            if (!prefs.subtitleAutoDetectExternal) return@launch
            val found = SubtitleEngine.detectExternalSubtitlesNear(context, current.uri, current.title)
            _uiState.update { cur ->
                val activeNorm = cur.activeExternalSubtitleUri?.let { SubtitleEngine.normalizeSubtitleKey(it) }
                val detected = found.mapIndexed { idx, f ->
                    val norm = SubtitleEngine.normalizeSubtitleKey(f.uri)
                    TrackOption(
                        id = "ext_$idx",
                        label = "${f.displayName} [${f.formatLabel}]",
                        language = "",
                        groupIndex = -1,
                        trackIndex = idx,
                        isSelected = cur.subtitlesEnabled && activeNorm != null && norm == activeNorm,
                        isExternal = true,
                        externalUri = f.uri
                    )
                }
                val detectedKeys = detected.mapNotNull { it.externalUri?.let(SubtitleEngine::normalizeSubtitleKey) }.toSet()
                val retainedPicked = cur.externalSubtitles.filter { opt ->
                    val uri = opt.externalUri ?: return@filter false
                    uri.startsWith("content://") && SubtitleEngine.normalizeSubtitleKey(uri) !in detectedKeys
                }.map { opt ->
                    val norm = opt.externalUri?.let { SubtitleEngine.normalizeSubtitleKey(it) }
                    opt.copy(isSelected = cur.subtitlesEnabled && activeNorm != null && norm == activeNorm)
                }
                cur.copy(externalSubtitles = detected + retainedPicked)
            }
        }
    }

    private fun updateDiagnostics(player: ExoPlayer) {
        val vf = player.videoFormat
        val af = player.audioFormat
        val decoderName = player.videoDecoderCounters?.let {
            vf?.codecs ?: vf?.sampleMimeType ?: "—"
        } ?: "—"
        val hwDecoder = !_uiState.value.isSoftwareFallbackActive && vf != null && !decoderName.contains("sw", ignoreCase = true)
        _uiState.update {
            it.copy(
                stats = PlaybackStats(
                    videoCodec = vf?.sampleMimeType ?: "—",
                    audioCodec = af?.sampleMimeType ?: "—",
                    resolution = if (vf != null && vf.width > 0) "${vf.width} × ${vf.height}" else "—",
                    frameRate = vf?.frameRate?.takeIf { f -> f > 0 } ?: 0f,
                    videoBitrateBps = vf?.bitrate?.takeIf { b -> b > 0 } ?: 0,
                    audioBitrateBps = af?.bitrate?.takeIf { b -> b > 0 } ?: 0,
                    droppedFrames = player.videoDecoderCounters?.droppedBufferCount?.toLong() ?: 0L,
                    decoderName = if (_uiState.value.isSoftwareFallbackActive) "FFmpeg SW (${vf?.codecs ?: "soft"})" else (vf?.codecs ?: "MediaCodec"),
                    isHardwareDecoder = hwDecoder,
                    bufferedDurationMs = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L),
                    audioSampleRateHz = af?.sampleRate?.takeIf { r -> r > 0 } ?: 0,
                    audioChannels = af?.channelCount?.takeIf { c -> c > 0 } ?: 0
                )
            )
        }
    }

    fun toggleLiveCaptions(languageOverride: String? = null) {
        if (_uiState.value.liveCaption.active) {
            stopLiveCaptions()
            return
        }
        val item = _uiState.value.currentItem ?: return
        scope.launch {
            val prefs = preferencesDataSource.preferences.first()
            val lang = languageOverride?.takeIf { it.isNotBlank() } ?: prefs.asrLanguageSelection
            // Disable competing subtitle tracks cleanly while live AI captions run.
            _uiState.update { it.copy(subtitlesEnabled = true) }
            tinyAsrEngine.startLiveCaptions(
                requestedLanguage = lang,
                beamWidth = prefs.asrBeamWidth,
                contextTitle = item.title,
                mediaUri = item.uri,
                startPositionMs = (_playerFlow.value?.currentPosition ?: 0L).coerceAtLeast(0L)
            )
        }
    }

    fun stopLiveCaptions() {
        tinyAsrEngine.stopLiveCaptions()
        liveCaptionTap?.isTapEnabled = false
    }

    fun cancelAsrGeneration() {
        tinyAsrEngine.cancelGeneration()
    }

    fun generateAiSubtitlesForCurrent(languageOverride: String? = null) {
        val item = _uiState.value.currentItem ?: return
        scope.launch {
            val prefs = preferencesDataSource.preferences.first()
            val lang = languageOverride?.takeIf { it.isNotBlank() } ?: prefs.asrLanguageSelection
            tinyAsrEngine.generateSubtitlesToSrt(
                mediaUri = item.uri,
                mediaTitle = item.title,
                requestedLanguage = lang,
                beamWidth = prefs.asrBeamWidth
            ) { result ->
                scope.launch {
                    result.onSuccess { saved ->
                        attachExternalSubtitle(
                            uriString = saved.uriString,
                            label = "TinyASR (${saved.displayName})",
                            debounceMs = 0L
                        )
                        val locHint = if (saved.savedBesideSource) {
                            "Saved beside source: ${saved.locationLabel}/${saved.displayName}"
                        } else {
                            "Saved in ${saved.locationLabel}/${saved.displayName} (folder read-only)"
                        }
                        _uiState.update {
                            it.copy(subtitleStatusBanner = locHint)
                        }
                    }.onFailure { err ->
                        _uiState.update {
                            it.copy(subtitleStatusBanner = err.message ?: "AI subtitle generation failed")
                        }
                    }
                }
            }
        }
    }

    fun generateAiLyricsForCurrent(languageOverride: String? = null) {
        val item = _uiState.value.currentItem ?: return
        val targetUri = item.uri
        scope.launch {
            val prefs = preferencesDataSource.preferences.first()
            val lang = languageOverride?.takeIf { it.isNotBlank() } ?: prefs.asrLanguageSelection
            _uiState.update { it.copy(lyricsLoading = true, lyricsError = null) }
            tinyAsrEngine.generateLyricsToLrc(
                mediaUri = item.uri,
                mediaTitle = item.title,
                requestedLanguage = lang,
                beamWidth = prefs.asrBeamWidth
            ) { result ->
                scope.launch {
                    result.onSuccess { saved ->
                        val parsed = withContext(Dispatchers.IO) {
                            LyricsLoader.loadFromUri(context, Uri.parse(saved.uriString), saved.displayName)
                        }
                        if (parsed != null && _uiState.value.currentItem?.uri == targetUri) {
                            lyricsLoadedForUri = targetUri
                            val sourceTag = if (saved.savedBesideSource) {
                                "TinyASR AI • ${saved.displayName}"
                            } else {
                                "TinyASR AI (app storage)"
                            }
                            val labeled = parsed.copy(sourceLabel = sourceTag)
                            _uiState.update {
                                it.copy(
                                    lyrics = labeled,
                                    lyricsLoading = false,
                                    lyricsError = null,
                                    lyricsOffsetMs = 0L,
                                    activeLyricIndex = labeled.activeLineIndex(it.positionMs, 0L)
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(lyricsLoading = false, lyricsError = "Generated .lrc file could not be parsed.")
                            }
                        }
                    }.onFailure { err ->
                        _uiState.update {
                            it.copy(
                                lyricsLoading = false,
                                lyricsError = err.message ?: "AI lyrics generation failed"
                            )
                        }
                    }
                }
            }
        }
    }

    private fun PlayableItem.toMedia3Item(): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setArtist(if (mediaType == MediaType.AUDIO) subtitle else null)
            .setArtworkUri(artworkUri?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) })
            .build()
        val builder = MediaItem.Builder()
            .setMediaId(id)
            .setUri(Uri.parse(uri))
            .setMediaMetadata(metadata)
        val detectedMime = MediaFormats.normalizePlaybackMimeType(uri, mimeType)
        if (detectedMime != null) {
            builder.setMimeType(detectedMime)
        }
        return builder.build()
    }

    companion object {
        private const val EXT_SUB_ID_PREFIX = "ismart_ext_"
    }
}
