package com.ismartplayer.feature.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.datastore.SmartPlayerPreferences
import com.ismartplayer.domain.model.Bookmark
import com.ismartplayer.domain.model.SubtitleSearchResult
import com.ismartplayer.domain.repository.LibraryStateRepository
import com.ismartplayer.domain.repository.SettingsRepository
import com.ismartplayer.domain.repository.SubtitleDownloadRepository
import com.ismartplayer.playback.controller.PlaybackEngineHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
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
    private val subtitleDownloadRepository: SubtitleDownloadRepository
) : ViewModel() {

    val preferences: StateFlow<SmartPlayerPreferences> = settingsRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SmartPlayerPreferences())

    val bookmarks: StateFlow<List<Bookmark>> = engineHolder.uiState
        .map { it.currentItem?.uri.orEmpty() }
        .flatMapLatest { uri ->
            if (uri.isBlank()) flowOf(emptyList()) else libraryStateRepository.observeBookmarks(uri)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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

    fun refreshApiKeyStatus() {
        _subtitleSearch.value = _subtitleSearch.value.copy(hasApiKey = subtitleDownloadRepository.hasApiKey())
    }

    fun searchSubtitles(query: String, language: String) {
        val currentUri = engineHolder.uiState.value.currentItem?.uri
        viewModelScope.launch {
            _subtitleSearch.value = SubtitleSearchUiState(
                isSearching = true,
                hasApiKey = subtitleDownloadRepository.hasApiKey()
            )
            when (val res = subtitleDownloadRepository.searchSubtitles(query, language, currentUri)) {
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
                    engineHolder.attachExternalSubtitle(
                        uriString = "file://${res.data.localFilePath}",
                        label = "${res.data.language.uppercase()} • ${res.data.fileName}"
                    )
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
