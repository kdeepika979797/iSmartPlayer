package com.ismartplayer.feature.player

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.datastore.SmartPlayerPreferences
import com.ismartplayer.domain.model.Bookmark
import com.ismartplayer.domain.model.DownloadStatus
import com.ismartplayer.domain.model.MediaDownloadItem
import com.ismartplayer.domain.model.StreamQualityOption
import com.ismartplayer.domain.model.SubtitleDownloadItem
import com.ismartplayer.domain.model.SubtitleSearchResult
import com.ismartplayer.domain.repository.LibraryStateRepository
import com.ismartplayer.domain.repository.MediaDownloadRepository
import com.ismartplayer.domain.repository.SettingsRepository
import com.ismartplayer.domain.repository.SubtitleDownloadRepository
import com.ismartplayer.playback.controller.PlaybackEngineHolder
import com.ismartplayer.playback.subtitle.SubtitleEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class SubtitleSearchUiState(
    val isSearching: Boolean = false,
    val isDownloading: Boolean = false,
    val results: List<SubtitleSearchResult> = emptyList(),
    val error: String? = null,
    val message: String? = null,
    val hasApiKey: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
@UnstableApi
@HiltViewModel
class VideoPlayerViewModel @Inject constructor(
    val engineHolder: PlaybackEngineHolder,
    private val settingsRepository: SettingsRepository,
    private val libraryStateRepository: LibraryStateRepository,
    private val subtitleDownloadRepository: SubtitleDownloadRepository,
    private val mediaDownloadRepository: MediaDownloadRepository
) : ViewModel() {

    val preferences: StateFlow<SmartPlayerPreferences> = settingsRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SmartPlayerPreferences())

    val bookmarks: StateFlow<List<Bookmark>> = engineHolder.uiState
        .map { it.currentItem?.uri.orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { uri ->
            if (uri.isBlank()) flowOf(emptyList()) else libraryStateRepository.observeBookmarks(uri)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadedSubtitles: StateFlow<List<SubtitleDownloadItem>> = engineHolder.uiState
        .map { it.currentItem?.uri.orEmpty() }
        .distinctUntilChanged()
        .flatMapLatest { uri ->
            if (uri.isBlank()) flowOf(emptyList()) else subtitleDownloadRepository.observeSubtitlesForVideo(uri)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val currentDownload: StateFlow<MediaDownloadItem?> = combine(
        engineHolder.uiState.map { it.currentItem?.uri.orEmpty() },
        mediaDownloadRepository.observeDownloads()
    ) { uri, downloads ->
        if (uri.isBlank()) null else downloads.firstOrNull { it.sourceUrl == uri }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _downloadFeedback = MutableStateFlow<String?>(null)
    val downloadFeedback: StateFlow<String?> = _downloadFeedback.asStateFlow()

    private val _qualityOptions = MutableStateFlow<List<StreamQualityOption>>(emptyList())
    val qualityOptions: StateFlow<List<StreamQualityOption>> = _qualityOptions.asStateFlow()

    private val _subtitleSearch = MutableStateFlow(
        SubtitleSearchUiState(hasApiKey = subtitleDownloadRepository.hasApiKey())
    )
    val subtitleSearch: StateFlow<SubtitleSearchUiState> = _subtitleSearch.asStateFlow()

    fun addBookmark(label: String = "") {
        val state = engineHolder.uiState.value
        val current = state.currentItem ?: return
        viewModelScope.launch {
            libraryStateRepository.addBookmark(
                mediaId = current.id,
                mediaUri = current.uri,
                positionMs = state.positionMs,
                label = label.ifBlank { "Bookmark" }
            )
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { libraryStateRepository.deleteBookmark(id) }
    }

    fun clearDownloadFeedback() {
        _downloadFeedback.value = null
    }

    fun dismissQualityPicker() {
        _qualityOptions.value = emptyList()
    }

    fun startCurrentStreamDownload() {
        val current = engineHolder.uiState.value.currentItem ?: return
        viewModelScope.launch {
            val variants = mediaDownloadRepository.inspectStreamQualities(current.uri, current.mimeType)
            if (variants.size > 1) {
                _qualityOptions.value = variants
            } else {
                enqueueWithVariant(variants.firstOrNull()?.url)
            }
        }
    }

    fun enqueueWithVariant(variantUrl: String?) {
        val current = engineHolder.uiState.value.currentItem ?: return
        _qualityOptions.value = emptyList()
        viewModelScope.launch {
            when (val res = mediaDownloadRepository.enqueueDownload(current, variantUrl)) {
                is AppResult.Success -> _downloadFeedback.value = when (res.data.status) {
                    DownloadStatus.DOWNLOADING -> "Already downloading… Check notification or Downloads."
                    else -> "Download started: ${current.title}"
                }
                is AppResult.Error -> _downloadFeedback.value = res.message
            }
        }
    }

    fun pauseCurrentStreamDownload() {
        val dl = currentDownload.value ?: return
        viewModelScope.launch {
            mediaDownloadRepository.pauseDownload(dl.id)
            _downloadFeedback.value = "Download paused"
        }
    }

    fun resumeCurrentStreamDownload() {
        val dl = currentDownload.value ?: return
        viewModelScope.launch {
            when (val res = mediaDownloadRepository.resumeDownload(dl.id)) {
                is AppResult.Success -> _downloadFeedback.value = "Resuming download…"
                is AppResult.Error -> _downloadFeedback.value = res.message
            }
        }
    }

    fun cancelCurrentStreamDownload() {
        val dl = currentDownload.value ?: return
        viewModelScope.launch {
            mediaDownloadRepository.cancelDownload(dl.id)
            _downloadFeedback.value = "Download cancelled"
        }
    }

    fun retryCurrentStreamDownload() {
        val dl = currentDownload.value ?: return
        viewModelScope.launch {
            when (val res = mediaDownloadRepository.retryDownload(dl.id)) {
                is AppResult.Success -> _downloadFeedback.value = "Retrying download…"
                is AppResult.Error -> _downloadFeedback.value = res.message
            }
        }
    }

    fun refreshApiKeyStatus() {
        _subtitleSearch.value = _subtitleSearch.value.copy(hasApiKey = subtitleDownloadRepository.hasApiKey())
    }

    fun searchSubtitles(
        query: String,
        language: String,
        seasonText: String = "",
        episodeText: String = ""
    ) {
        val currentUri = engineHolder.uiState.value.currentItem?.uri
        val season = seasonText.trim().toIntOrNull()?.takeIf { it > 0 }
        val episode = episodeText.trim().toIntOrNull()?.takeIf { it > 0 }
        viewModelScope.launch {
            _subtitleSearch.value = SubtitleSearchUiState(
                isSearching = true,
                hasApiKey = subtitleDownloadRepository.hasApiKey()
            )
            when (
                val res = subtitleDownloadRepository.searchSubtitles(
                    query = query,
                    language = language,
                    videoUri = currentUri,
                    seasonNumber = season,
                    episodeNumber = episode
                )
            ) {
                is AppResult.Success -> _subtitleSearch.value = _subtitleSearch.value.copy(
                    isSearching = false,
                    results = res.data,
                    error = if (res.data.isEmpty()) "No subtitles found for this query/language." else null
                )
                is AppResult.Error -> _subtitleSearch.value = _subtitleSearch.value.copy(
                    isSearching = false,
                    error = res.message
                )
            }
        }
    }

    fun downloadAndAttachSubtitle(result: SubtitleSearchResult) {
        val current = engineHolder.uiState.value.currentItem ?: return
        viewModelScope.launch {
            _subtitleSearch.value = _subtitleSearch.value.copy(isDownloading = true, error = null)
            when (val res = subtitleDownloadRepository.downloadSubtitle(result, current.uri, current.title)) {
                is AppResult.Success -> {
                    applyDownloadedSubtitle(res.data)
                    _subtitleSearch.value = _subtitleSearch.value.copy(
                        isDownloading = false,
                        message = "Downloaded and applied ${res.data.fileName}"
                    )
                }
                is AppResult.Error -> _subtitleSearch.value = _subtitleSearch.value.copy(
                    isDownloading = false,
                    error = res.message
                )
            }
        }
    }

    fun applyDownloadedSubtitle(item: SubtitleDownloadItem) {
        val file = File(item.localFilePath)
        if (!file.exists()) {
            _subtitleSearch.value = _subtitleSearch.value.copy(
                error = "Subtitle file not found on device: ${item.fileName}"
            )
            return
        }
        engineHolder.attachExternalSubtitle(
            uriString = Uri.fromFile(file).toString(),
            label = "${item.language.uppercase()} • ${item.fileName}"
        )
        _subtitleSearch.value = _subtitleSearch.value.copy(
            message = "Applied ${item.fileName}",
            error = null
        )
    }

    fun deleteDownloadedSubtitle(item: SubtitleDownloadItem) {
        viewModelScope.launch {
            val activeNorm = engineHolder.uiState.value.activeExternalSubtitleUri
                ?.let { SubtitleEngine.normalizeSubtitleKey(it) }
            val targetNorm = SubtitleEngine.normalizeSubtitleKey(item.localFilePath)
            subtitleDownloadRepository.deleteSubtitleDownload(item.id)
            if (activeNorm != null && activeNorm == targetNorm) {
                engineHolder.selectSubtitleTrack(null)
            }
        }
    }

    fun clearSubtitleMessage() {
        _subtitleSearch.value = _subtitleSearch.value.copy(message = null, error = null)
    }

    fun updateSubtitleDelay(delayMs: Long) {
        engineHolder.setSubtitleDelayMs(delayMs)
        viewModelScope.launch { settingsRepository.update { it.copy(subtitleDelayMs = delayMs) } }
    }

    fun updateAudioDelay(delayMs: Long) {
        engineHolder.setAudioDelayMs(delayMs)
        viewModelScope.launch { settingsRepository.update { it.copy(defaultAudioDelayMs = delayMs) } }
    }

    fun updateMonoAudio(enabled: Boolean) {
        engineHolder.setMonoAudio(enabled)
        viewModelScope.launch { settingsRepository.update { it.copy(monoAudioEnabled = enabled) } }
    }

    fun saveOpenSubtitlesApiKey(key: String) {
        subtitleDownloadRepository.saveApiKey(key)
        refreshApiKeyStatus()
    }
}
