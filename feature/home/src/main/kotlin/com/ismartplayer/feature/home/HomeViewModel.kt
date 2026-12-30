package com.ismartplayer.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.domain.model.AudioItem
import com.ismartplayer.domain.model.MediaFolder
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.model.PlaybackHistoryItem
import com.ismartplayer.domain.model.PlaybackProgress
import com.ismartplayer.domain.model.Playlist
import com.ismartplayer.domain.model.SortOrder
import com.ismartplayer.domain.model.VideoFilter
import com.ismartplayer.domain.model.VideoItem
import com.ismartplayer.domain.repository.LibraryStateRepository
import com.ismartplayer.domain.repository.MediaRepository
import com.ismartplayer.domain.repository.MusicRepository
import com.ismartplayer.domain.repository.PlaylistRepository
import com.ismartplayer.domain.repository.PrivateFolderRepository
import com.ismartplayer.domain.repository.SettingsRepository
import com.ismartplayer.domain.usecase.FilterAndSortVideosUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val query: String = "",
    val isGridView: Boolean = true,
    val sortOrder: SortOrder = SortOrder.DATE_ADDED,
    val ascending: Boolean = false,
    val filter: VideoFilter = VideoFilter.ALL,
    val isScanning: Boolean = false,
    val statusMessage: String? = null,
    val selectedUris: Set<String> = emptySet(),
    val themeMode: String = "DARK",
    val accentPalette: String = "ELECTRIC_VIOLET",
    val dynamicColorsEnabled: Boolean = false,
    val themeEffectsLevel: String = "CINEMATIC",
    val continueWatching: List<PlaybackProgress> = emptyList(),
    val recentlyPlayed: List<PlaybackHistoryItem> = emptyList(),
    val recentlyAdded: List<VideoItem> = emptyList(),
    val favoriteVideos: List<VideoItem> = emptyList(),
    val mostPlayed: List<VideoItem> = emptyList(),
    val folders: List<MediaFolder> = emptyList(),
    val musicPreview: List<AudioItem> = emptyList(),
    val playlists: List<Playlist> = emptyList()
)

private data class SecondaryHomeBundle(
    val folders: List<MediaFolder>,
    val songs: List<AudioItem>,
    val playlists: List<Playlist>,
    val themeMode: String,
    val accentPalette: String,
    val dynamicColorsEnabled: Boolean,
    val themeEffectsLevel: String
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val mediaRepository: MediaRepository,
    private val musicRepository: MusicRepository,
    private val playlistRepository: PlaylistRepository,
    private val libraryStateRepository: LibraryStateRepository,
    private val privateFolderRepository: PrivateFolderRepository,
    private val settingsRepository: SettingsRepository,
    private val filterAndSortVideosUseCase: FilterAndSortVideosUseCase
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val sortOrder = MutableStateFlow(SortOrder.DATE_ADDED)
    private val ascending = MutableStateFlow(false)
    private val filter = MutableStateFlow(VideoFilter.ALL)
    private val isGrid = MutableStateFlow(true)
    private val isScanning = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)
    private val selectedUris = MutableStateFlow<Set<String>>(emptySet())

    private val mediaBundle = combine(
        mediaRepository.observeVideos(),
        libraryStateRepository.observeContinueWatching(12),
        libraryStateRepository.observeHistory(12),
        mediaRepository.observeMostPlayedVideos(12)
    ) { videos, continueList, history, mostPlayed ->
        listOf(videos, continueList, history, mostPlayed)
    }

    private val secondaryBundle = combine(
        mediaRepository.observeFolders(),
        musicRepository.observeAllSongs(),
        playlistRepository.observePlaylists(),
        settingsRepository.preferences
    ) { folders, songs, playlists, prefs ->
        SecondaryHomeBundle(
            folders = folders,
            songs = songs.take(10),
            playlists = playlists.take(8),
            themeMode = prefs.themeMode,
            accentPalette = prefs.accentPalette,
            dynamicColorsEnabled = prefs.dynamicColorsEnabled,
            themeEffectsLevel = prefs.themeEffectsLevel
        )
    }

    private val controlsBundle = combine(query, sortOrder, ascending, filter, isGrid) { q, s, a, f, g ->
        arrayOf<Any>(q, s, a, f, g)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        mediaBundle,
        secondaryBundle,
        controlsBundle,
        isScanning,
        combine(statusMessage, selectedUris) { msg, sel -> msg to sel }
    ) { bundle, secondary, controls, scanning, extra ->
        @Suppress("UNCHECKED_CAST")
        val allVideos = bundle[0] as List<VideoItem>
        @Suppress("UNCHECKED_CAST")
        val continueList = bundle[1] as List<PlaybackProgress>
        @Suppress("UNCHECKED_CAST")
        val history = bundle[2] as List<PlaybackHistoryItem>
        @Suppress("UNCHECKED_CAST")
        val mostPlayed = bundle[3] as List<VideoItem>

        val q = controls[0] as String
        val s = controls[1] as SortOrder
        val asc = controls[2] as Boolean
        val f = controls[3] as VideoFilter
        val grid = controls[4] as Boolean

        val filtered = filterAndSortVideosUseCase(allVideos, q, f, s, asc)

        HomeUiState(
            query = q,
            isGridView = grid,
            sortOrder = s,
            ascending = asc,
            filter = f,
            isScanning = scanning,
            statusMessage = extra.first,
            selectedUris = extra.second,
            themeMode = secondary.themeMode,
            accentPalette = secondary.accentPalette,
            dynamicColorsEnabled = secondary.dynamicColorsEnabled,
            themeEffectsLevel = secondary.themeEffectsLevel,
            continueWatching = continueList,
            recentlyPlayed = history,
            recentlyAdded = filtered.take(16),
            favoriteVideos = allVideos.filter { it.isFavorite },
            mostPlayed = mostPlayed,
            folders = secondary.folders.take(10),
            musicPreview = secondary.songs,
            playlists = secondary.playlists
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    fun setQuery(value: String) { query.value = value }
    fun setSortOrder(order: SortOrder) { sortOrder.value = order }
    fun toggleSortDirection() { ascending.value = !ascending.value }
    fun setFilter(value: VideoFilter) { filter.value = value }
    fun toggleViewMode() { isGrid.value = !isGrid.value }
    fun clearMessage() { statusMessage.value = null }

    fun setThemeMode(mode: String) {
        viewModelScope.launch { settingsRepository.update { it.copy(themeMode = mode) } }
    }

    fun setAccentPalette(palette: String) {
        viewModelScope.launch { settingsRepository.update { it.copy(accentPalette = palette) } }
    }

    fun setThemeModeAndAccent(mode: String, palette: String) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(themeMode = mode, accentPalette = palette, dynamicColorsEnabled = false) }
        }
    }

    fun setDynamicColors(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.update { it.copy(dynamicColorsEnabled = enabled) } }
    }

    fun setThemeEffectsLevel(level: String) {
        viewModelScope.launch { settingsRepository.update { it.copy(themeEffectsLevel = level) } }
    }

    fun toggleSelection(uri: String) {
        selectedUris.value = selectedUris.value.toMutableSet().also {
            if (!it.add(uri)) it.remove(uri)
        }
    }

    fun selectAllVisible() {
        selectedUris.value = uiState.value.recentlyAdded.map { it.contentUri }.toSet()
    }

    fun clearSelection() { selectedUris.value = emptySet() }

    fun scanMedia() {
        if (isScanning.value) return
        viewModelScope.launch {
            isScanning.value = true
            val prefs = settingsRepository.preferences.first()
            when (val res = mediaRepository.scanDeviceMedia(prefs.showHiddenFolders)) {
                is AppResult.Success -> statusMessage.value =
                    "Scanned ${res.data.videoCount} videos, ${res.data.audioCount} songs in ${res.data.folderCount} folders"
                is AppResult.Error -> statusMessage.value = res.message
            }
            isScanning.value = false
        }
    }

    fun toggleFavorite(video: VideoItem) {
        viewModelScope.launch {
            val fav = libraryStateRepository.toggleFavorite(video.toPlayable())
            statusMessage.value = if (fav) "Added to Favorites" else "Removed from Favorites"
        }
    }

    fun moveSelectedToPrivate() {
        val targets = uiState.value.recentlyAdded.filter { it.contentUri in selectedUris.value }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            var moved = 0
            targets.forEach { v ->
                val res = privateFolderRepository.importIntoVault(v.contentUri, v.fileName, MediaType.VIDEO)
                if (res is AppResult.Success) moved++
            }
            clearSelection()
            statusMessage.value = "Encrypted $moved item(s) into Private Folder"
        }
    }

    fun handleDeleteCompleted(deletedUris: List<String>, cancelled: Boolean, errorMessage: String?) {
        viewModelScope.launch {
            if (deletedUris.isNotEmpty()) {
                mediaRepository.removeDeletedMediaRecords(deletedUris)
                val prefs = settingsRepository.preferences.first()
                mediaRepository.scanDeviceMedia(prefs.showHiddenFolders)
            }
            statusMessage.value = when {
                deletedUris.isNotEmpty() -> "Deleted ${deletedUris.size} item(s)"
                cancelled -> "Delete cancelled"
                !errorMessage.isNullOrBlank() -> errorMessage
                else -> "Unable to delete selected item(s)"
            }
            clearSelection()
        }
    }

    fun deleteSelected() {
        val uris = selectedUris.value.toList()
        if (uris.isEmpty()) return
        viewModelScope.launch {
            when (val res = mediaRepository.deleteMediaUris(uris)) {
                is AppResult.Success -> statusMessage.value = "Deleted ${res.data} item(s)"
                is AppResult.Error -> statusMessage.value = res.message
            }
            clearSelection()
        }
    }

    fun addToPlaylist(playlistId: Long, videos: List<VideoItem>) {
        viewModelScope.launch {
            playlistRepository.addItemsToPlaylist(playlistId, videos.map { it.toPlayable() })
            clearSelection()
            statusMessage.value = "Added ${videos.size} item(s) to playlist"
        }
    }

    fun createPlaylistAndAdd(name: String, videos: List<VideoItem>) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(name, mediaType = "VIDEO")
            playlistRepository.addItemsToPlaylist(id, videos.map { it.toPlayable() })
            clearSelection()
            statusMessage.value = "Created playlist \"$name\""
        }
    }

    fun VideoItem.toPlayable(): PlayableItem = PlayableItem(
        id = id,
        uri = contentUri,
        title = title,
        subtitle = folderName,
        artworkUri = contentUri,
        durationMs = durationMs,
        mediaType = MediaType.VIDEO,
        mimeType = mimeType
    )
}
