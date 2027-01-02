package com.ismartplayer.playback.model

import androidx.media3.common.text.Cue
import com.ismartplayer.domain.model.AspectRatioMode
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.model.RepeatModeOption
import com.ismartplayer.playback.lyrics.LyricsCandidate
import com.ismartplayer.playback.lyrics.LyricsTrack
import com.ismartplayer.playback.subtitle.StyledAssCue

data class TrackOption(
    val id: String,
    val label: String,
    val language: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean,
    val isExternal: Boolean = false,
    val externalUri: String? = null
)

data class PlaybackStats(
    val videoCodec: String = "—",
    val audioCodec: String = "—",
    val resolution: String = "—",
    val frameRate: Float = 0f,
    val videoBitrateBps: Int = 0,
    val audioBitrateBps: Int = 0,
    val droppedFrames: Long = 0L,
    val decoderName: String = "—",
    val isHardwareDecoder: Boolean = false,
    val bufferedDurationMs: Long = 0L,
    val audioSampleRateHz: Int = 0,
    val audioChannels: Int = 0
)

data class PlaybackUiState(
    val currentItem: PlayableItem? = null,
    val queue: List<PlayableItem> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val repeatMode: RepeatModeOption = RepeatModeOption.OFF,
    val shuffleEnabled: Boolean = false,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val audioTracks: List<TrackOption> = emptyList(),
    val subtitleTracks: List<TrackOption> = emptyList(),
    val externalSubtitles: List<TrackOption> = emptyList(),
    val subtitlesEnabled: Boolean = true,
    val activeExternalSubtitleUri: String? = null,
    val subtitleDelayMs: Long = 0L,
    val audioDelayMs: Long = 0L,
    val monoAudio: Boolean = false,
    val audioOnlyMode: Boolean = false,
    val sleepTimerRemainingMs: Long = 0L,
    val errorMessage: String? = null,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val stats: PlaybackStats = PlaybackStats(),
    val volumeBoostPercent: Int = 100,
    val volumeBoostSupported: Boolean = false,
    val repeatStartMs: Long? = null,
    val repeatEndMs: Long? = null,
    val subtitleCues: List<Cue> = emptyList(),
    val styledAssCues: List<StyledAssCue> = emptyList(),
    val hasRichAssOverlay: Boolean = false,
    val isAssRichSubtitle: Boolean = false,
    val subtitleStatusBanner: String? = null,
    val autoPlayNextCountdownSec: Int? = null,
    val isSoftwareFallbackActive: Boolean = false,
    val lyrics: LyricsTrack? = null,
    val lyricsLoading: Boolean = false,
    val lyricsError: String? = null,
    val lyricsOffsetMs: Long = 0L,
    val activeLyricIndex: Int = -1,
    val lyricsSearching: Boolean = false,
    val lyricsSearchResults: List<LyricsCandidate> = emptyList(),
    val lyricsSearchError: String? = null,
    val liveCaption: com.ismartplayer.core.asr.LiveCaptionUiState = com.ismartplayer.core.asr.LiveCaptionUiState(),
    val asrGeneration: com.ismartplayer.core.asr.AsrGenerationUiState = com.ismartplayer.core.asr.AsrGenerationUiState()
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val hasActiveMedia: Boolean get() = currentItem != null
    val hasAbRepeat: Boolean get() = repeatStartMs != null && repeatEndMs != null && repeatEndMs > repeatStartMs
}
