package com.ismartplayer.feature.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.media.DecoderCapabilityInspector
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.designsystem.components.EmptyStateView
import com.ismartplayer.domain.model.DownloadStatus
import com.ismartplayer.domain.model.EqualizerPresets
import com.ismartplayer.domain.model.FavoriteItem
import com.ismartplayer.domain.model.MediaDownloadItem
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.model.PlaybackHistoryItem
import com.ismartplayer.domain.model.PlaybackProgress
import com.ismartplayer.domain.model.Playlist
import com.ismartplayer.domain.model.PlaylistItem
import com.ismartplayer.domain.model.SubtitleDownloadItem
import com.ismartplayer.domain.model.VideoItem
import com.ismartplayer.domain.repository.LibraryStateRepository
import com.ismartplayer.domain.repository.MediaDownloadRepository
import com.ismartplayer.domain.repository.MediaRepository
import com.ismartplayer.domain.repository.PlaylistRepository
import com.ismartplayer.domain.repository.SettingsRepository
import com.ismartplayer.domain.repository.SubtitleDownloadRepository
import com.ismartplayer.playback.audio.AudioEffectsManager
import com.ismartplayer.playback.controller.PlaybackEngineHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@UnstableApi
@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val libraryStateRepository: LibraryStateRepository,
    private val mediaRepository: MediaRepository,
    private val subtitleDownloadRepository: SubtitleDownloadRepository,
    private val mediaDownloadRepository: MediaDownloadRepository,
    private val settingsRepository: SettingsRepository,
    val audioEffectsManager: AudioEffectsManager,
    val engineHolder: PlaybackEngineHolder
) : ViewModel() {

    val playlists: StateFlow<List<Playlist>> = playlistRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val activePlaylistId = MutableStateFlow<Long?>(null)
    val activePlaylistItems: StateFlow<List<PlaylistItem>> = activePlaylistId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else playlistRepository.observePlaylistItems(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favorites: StateFlow<List<FavoriteItem>> = libraryStateRepository.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<PlaybackHistoryItem>> = libraryStateRepository.observeHistory(200)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val continueWatching: StateFlow<List<PlaybackProgress>> = libraryStateRepository.observeContinueWatching(50)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadedSubtitles: StateFlow<List<SubtitleDownloadItem>> = subtitleDownloadRepository.observeDownloadedSubtitles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mediaDownloads: StateFlow<List<MediaDownloadItem>> = mediaDownloadRepository.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val message = MutableStateFlow<String?>(null)
    val pendingExportM3u = MutableStateFlow<Pair<String, String>?>(null)

    fun selectPlaylist(id: Long?) { activePlaylistId.value = id }
    fun clearMessage() { message.value = null }

    fun createPlaylist(name: String, desc: String = "") {
        if (name.isBlank()) return
        viewModelScope.launch {
            playlistRepository.createPlaylist(name, desc)
            message.value = "Created playlist \"$name\""
        }
    }

    fun renamePlaylist(id: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            playlistRepository.renamePlaylist(id, name)
            message.value = "Renamed playlist"
        }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch {
            playlistRepository.deletePlaylist(id)
            if (activePlaylistId.value == id) activePlaylistId.value = null
            message.value = "Deleted playlist"
        }
    }

    fun removePlaylistItem(playlistId: Long, itemId: Long) {
        viewModelScope.launch { playlistRepository.removeItemFromPlaylist(playlistId, itemId) }
    }

    fun movePlaylistItem(playlistId: Long, items: List<PlaylistItem>, from: Int, to: Int) {
        if (from !in items.indices || to !in items.indices || from == to) return
        val mutable = items.toMutableList()
        val item = mutable.removeAt(from)
        mutable.add(to, item)
        viewModelScope.launch {
            playlistRepository.reorderPlaylist(playlistId, mutable.map { it.id })
        }
    }

    fun importM3u(name: String, content: String) {
        viewModelScope.launch {
            when (val res = playlistRepository.importM3uToPlaylist(name, content)) {
                is AppResult.Success -> message.value = "Imported M3U playlist"
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun prepareExportM3u(playlist: Playlist) {
        viewModelScope.launch {
            when (val res = playlistRepository.exportPlaylistM3u(playlist.id)) {
                is AppResult.Success -> pendingExportM3u.value = "${playlist.name}.m3u8" to res.data
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun clearPendingExport() { pendingExportM3u.value = null }

    fun saveCurrentQueueAsPlaylist(name: String) {
        val q = engineHolder.uiState.value.queue
        if (q.isEmpty()) {
            message.value = "No active playback queue to save"
            return
        }
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(name.ifBlank { "Saved Queue" })
            playlistRepository.addItemsToPlaylist(id, q)
            message.value = "Saved ${q.size} items to playlist"
        }
    }

    fun removeFavorite(uri: String, item: FavoriteItem) {
        viewModelScope.launch {
            libraryStateRepository.toggleFavorite(
                PlayableItem(item.mediaId, uri, item.title, item.subtitle, durationMs = item.durationMs, mediaType = item.mediaType)
            )
        }
    }

    fun deleteHistoryItem(uri: String) {
        viewModelScope.launch { libraryStateRepository.deleteHistoryItem(uri) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            libraryStateRepository.clearHistory()
            message.value = "Watch history cleared"
        }
    }

    fun removeContinueItem(uri: String) {
        viewModelScope.launch { libraryStateRepository.clearProgress(uri) }
    }

    fun deleteSubtitleDownload(id: Long) {
        viewModelScope.launch { subtitleDownloadRepository.deleteSubtitleDownload(id) }
    }

    fun pauseMediaDownload(id: String) {
        viewModelScope.launch {
            mediaDownloadRepository.pauseDownload(id)
            message.value = "Download paused"
        }
    }

    fun resumeMediaDownload(id: String) {
        viewModelScope.launch {
            when (val res = mediaDownloadRepository.resumeDownload(id)) {
                is AppResult.Success -> message.value = "Resuming download…"
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun cancelMediaDownload(id: String) {
        viewModelScope.launch {
            mediaDownloadRepository.cancelDownload(id)
            message.value = "Download cancelled"
        }
    }

    fun retryMediaDownload(id: String) {
        viewModelScope.launch {
            when (val res = mediaDownloadRepository.retryDownload(id)) {
                is AppResult.Success -> message.value = "Retrying download…"
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun removeMediaDownload(id: String, deleteFile: Boolean) {
        viewModelScope.launch {
            mediaDownloadRepository.removeDownload(id, deleteFile)
            message.value = if (deleteFile) "Download and file deleted" else "Removed from Downloads list"
        }
    }

    suspend fun loadVideoDetails(uri: String): VideoItem? = mediaRepository.getVideoByUri(uri)

    // Equalizer persistence helpers
    fun setEqEnabled(enabled: Boolean) {
        audioEffectsManager.setEnabled(enabled)
        viewModelScope.launch { settingsRepository.update { it.copy(equalizerEnabled = enabled) } }
    }

    fun applyEqPreset(preset: String) {
        audioEffectsManager.applyPreset(preset)
        val csv = audioEffectsManager.getBandsCsv()
        viewModelScope.launch {
            settingsRepository.update { it.copy(equalizerPreset = preset, equalizerBandLevelsCsv = csv) }
        }
    }

    fun setEqBand(index: Short, levelMb: Short) {
        audioEffectsManager.setBandLevel(index, levelMb)
        val csv = audioEffectsManager.getBandsCsv()
        viewModelScope.launch {
            settingsRepository.update { it.copy(equalizerPreset = "Custom", equalizerBandLevelsCsv = csv) }
        }
    }

    fun setBassBoost(strength: Int) {
        audioEffectsManager.setBassBoost(strength)
        viewModelScope.launch { settingsRepository.update { it.copy(bassBoostStrength = strength) } }
    }

    fun setVirtualizer(strength: Int) {
        audioEffectsManager.setVirtualizer(strength)
        viewModelScope.launch { settingsRepository.update { it.copy(virtualizerStrength = strength) } }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistsScreen(
    onBack: () -> Unit,
    onPlayQueue: (PlayableItem, List<PlayableItem>) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val activeItems by viewModel.activePlaylistItems.collectAsStateWithLifecycle()
    val msg by viewModel.message.collectAsStateWithLifecycle()
    val pendingExport by viewModel.pendingExportM3u.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    var selectedPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf("") }

    val importM3uLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { content ->
                val title = uri.lastPathSegment?.substringBeforeLast('.') ?: "Imported Playlist"
                viewModel.importM3u(title, content)
            }
        }
    }
    val exportM3uLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        val payload = pendingExport
        if (uri != null && payload != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(payload.second.toByteArray()) }
            }
        }
        viewModel.clearPendingExport()
    }

    LaunchedEffect(pendingExport) {
        pendingExport?.let { exportM3uLauncher.launch(it.first) }
    }
    LaunchedEffect(msg) {
        msg?.let { snackbar.showSnackbar(it); viewModel.clearMessage() }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        if (selectedPlaylist != null) {
                            selectedPlaylist = null
                            viewModel.selectPlaylist(null)
                        } else onBack()
                    }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                },
                title = { Text(selectedPlaylist?.name ?: "Playlists") },
                actions = {
                    if (selectedPlaylist == null) {
                        IconButton(onClick = { viewModel.saveCurrentQueueAsPlaylist("Current Queue") }) {
                            Icon(Icons.Rounded.Save, "Save queue")
                        }
                        IconButton(onClick = { importM3uLauncher.launch(arrayOf("*/*")) }) {
                            Icon(Icons.Rounded.FileUpload, "Import M3U")
                        }
                    } else {
                        IconButton(onClick = { viewModel.prepareExportM3u(selectedPlaylist!!) }) {
                            Icon(Icons.Rounded.Download, "Export M3U")
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (selectedPlaylist == null) {
                FloatingActionButton(onClick = { nameInput = ""; showCreate = true }) {
                    Icon(Icons.Rounded.Add, "Create playlist")
                }
            }
        }
    ) { padding ->
        if (selectedPlaylist == null) {
            if (playlists.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Rounded.PlaylistPlay,
                    title = "No playlists yet",
                    subtitle = "Create a custom playlist or import an M3U/M3U8 file.",
                    actionLabel = "Create Playlist",
                    onActionClick = { nameInput = ""; showCreate = true },
                    modifier = Modifier.padding(padding)
                )
            } else {
                LazyColumn(modifier = Modifier.padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(playlists, key = { it.id }) { pl ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth().clickable {
                                selectedPlaylist = pl
                                viewModel.selectPlaylist(pl.id)
                            }
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.PlaylistPlay, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(pl.name, style = MaterialTheme.typography.titleMedium)
                                    Text("${pl.itemCount} items", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { viewModel.deletePlaylist(pl.id) }) {
                                    Icon(Icons.Rounded.Delete, "Delete playlist", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val pl = selectedPlaylist!!
            val queue = activeItems.map {
                PlayableItem(it.mediaId, it.mediaUri, it.title, it.subtitle, durationMs = it.durationMs, mediaType = it.mediaType)
            }
            LazyColumn(modifier = Modifier.padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    Button(
                        onClick = { if (queue.isNotEmpty()) onPlayQueue(queue.first(), queue) },
                        enabled = queue.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Play All (${queue.size})")
                    }
                }
                items(activeItems.size) { index ->
                    val item = activeItems[index]
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onPlayQueue(queue[index], queue) }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(item.subtitle.ifBlank { Formatters.formatDuration(item.durationMs) }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (index > 0) IconButton({ viewModel.movePlaylistItem(pl.id, activeItems, index, index - 1) }) { Icon(Icons.Rounded.ArrowUpward, "Up", modifier = Modifier.size(18.dp)) }
                            if (index < activeItems.lastIndex) IconButton({ viewModel.movePlaylistItem(pl.id, activeItems, index, index + 1) }) { Icon(Icons.Rounded.ArrowDownward, "Down", modifier = Modifier.size(18.dp)) }
                            IconButton({ viewModel.removePlaylistItem(pl.id, item.id) }) { Icon(Icons.Rounded.Delete, "Remove", modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("New Playlist") },
            text = { OutlinedTextField(nameInput, { nameInput = it }, label = { Text("Name") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = { viewModel.createPlaylist(nameInput); showCreate = false }) { Text("Create") }
            },
            dismissButton = { TextButton({ showCreate = false }) { Text("Cancel") } }
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(
    onBack: () -> Unit,
    onPlayMedia: (PlayableItem, List<PlayableItem>) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val favs by viewModel.favorites.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = { Text("Favorites (${favs.size})") }
            )
        }
    ) { padding ->
        if (favs.isEmpty()) {
            EmptyStateView(Icons.Rounded.Favorite, "No favorites yet", "Mark videos or songs as favorites for quick access.", modifier = Modifier.padding(padding))
        } else {
            val queue = favs.map { PlayableItem(it.mediaId, it.mediaUri, it.title, it.subtitle, durationMs = it.durationMs, mediaType = it.mediaType) }
            LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(favs, key = { it.mediaUri }) { f ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().clickable { onPlayMedia(queue.first { it.uri == f.mediaUri }, queue) }
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Favorite, null, tint = Color(0xFFFF4D6D))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(f.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${f.mediaType.name} • ${Formatters.formatDuration(f.durationMs)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton({ viewModel.removeFavorite(f.mediaUri, f) }) { Icon(Icons.Rounded.Delete, "Remove") }
                        }
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onPlayMedia: (PlayableItem, List<PlayableItem>) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val history by viewModel.history.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = { Text("Watch History") },
                actions = {
                    if (history.isNotEmpty()) {
                        IconButton(viewModel::clearHistory) { Icon(Icons.Rounded.DeleteSweep, "Clear all history") }
                    }
                }
            )
        }
    ) { padding ->
        if (history.isEmpty()) {
            EmptyStateView(Icons.Rounded.History, "History is empty", "Videos and songs you play will appear here.", modifier = Modifier.padding(padding))
        } else {
            LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(history, key = { it.mediaUri }) { h ->
                    val playable = PlayableItem(h.mediaId, h.mediaUri, h.title, h.subtitle, durationMs = h.durationMs, mediaType = h.mediaType, startPositionMs = h.lastPositionMs)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().clickable { onPlayMedia(playable, listOf(playable)) }
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(h.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("At ${Formatters.formatDuration(h.lastPositionMs)} • Played ${h.playCount}×", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton({ viewModel.deleteHistoryItem(h.mediaUri) }) { Icon(Icons.Rounded.Delete, "Remove") }
                        }
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContinueWatchingScreen(
    onBack: () -> Unit,
    onPlayMedia: (PlayableItem, List<PlayableItem>) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val list by viewModel.continueWatching.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = { Text("Continue Watching") }
            )
        }
    ) { padding ->
        if (list.isEmpty()) {
            EmptyStateView(Icons.Rounded.PlayArrow, "Nothing to resume", "Partially watched videos appear here.", modifier = Modifier.padding(padding))
        } else {
            LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.mediaUri }) { p ->
                    val playable = PlayableItem(p.mediaId, p.mediaUri, p.title, durationMs = p.durationMs, mediaType = p.mediaType, startPositionMs = p.positionMs)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth().clickable { onPlayMedia(playable, listOf(playable)) }
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Resume ${Formatters.formatDuration(p.positionMs)} / ${Formatters.formatDuration(p.durationMs)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton({ viewModel.removeContinueItem(p.mediaUri) }) { Icon(Icons.Rounded.Delete, "Dismiss") }
                        }
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    onPlayMedia: (PlayableItem, List<PlayableItem>) -> Unit = { _, _ -> },
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val mediaDownloads by viewModel.mediaDownloads.collectAsStateWithLifecycle()
    val subs by viewModel.downloadedSubtitles.collectAsStateWithLifecycle()
    val msg by viewModel.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var pendingDelete by remember { mutableStateOf<MediaDownloadItem?>(null) }
    var pendingSubtitleDelete by remember { mutableStateOf<com.ismartplayer.domain.model.SubtitleDownloadItem?>(null) }
    var pendingDownloadEntryRemove by remember { mutableStateOf<String?>(null) }
    val downloadDeleteController = com.ismartplayer.core.designsystem.components.rememberMediaDeleteController { deletedUris, cancelled, errorMessage ->
        val idToRemove = pendingDownloadEntryRemove
        pendingDownloadEntryRemove = null
        if (!cancelled && idToRemove != null) {
            // File already deleted (or consented); remove DB entry & staging files cleanly
            viewModel.removeMediaDownload(idToRemove, deleteFile = deletedUris.isEmpty())
        } else if (cancelled && !errorMessage.isNullOrBlank()) {
            // Keep entry in Downloads if user cancelled system delete prompt
        }
    }

    LaunchedEffect(msg) {
        msg?.let { snackbar.showSnackbar(it); viewModel.clearMessage() }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = { Text("Downloads (${mediaDownloads.size + subs.size})") }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selectedTab == 0, { selectedTab = 0 }, text = { Text("Videos & Audio (${mediaDownloads.size})") })
                Tab(selectedTab == 1, { selectedTab = 1 }, text = { Text("Subtitles (${subs.size})") })
            }

            if (selectedTab == 0) {
                if (mediaDownloads.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Rounded.Download,
                        title = "No downloaded videos yet",
                        subtitle = "While streaming a video, tap Download in the player controls or Network Streams screen to save it for offline playback."
                    )
                } else {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(mediaDownloads, key = { it.id }) { dl ->
                            val isActive = dl.status == DownloadStatus.QUEUED || dl.status == DownloadStatus.DOWNLOADING
                            val isPaused = dl.status == DownloadStatus.PAUSED
                            val isCompleted = dl.status == DownloadStatus.COMPLETED && !dl.localUri.isNullOrBlank()
                            val playable = if (isCompleted) {
                                PlayableItem(
                                    id = "dl_${dl.id}",
                                    uri = dl.localUri!!,
                                    title = dl.title,
                                    subtitle = "Offline Download",
                                    mediaType = dl.mediaType,
                                    mimeType = dl.mimeType
                                )
                            } else null

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (playable != null) Modifier.clickable { onPlayMedia(playable, listOf(playable)) } else Modifier)
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Rounded.VideoFile,
                                            contentDescription = null,
                                            tint = when (dl.status) {
                                                DownloadStatus.COMPLETED -> Color(0xFF22C55E)
                                                DownloadStatus.PAUSED -> Color(0xFFF59E0B)
                                                DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                                                else -> MaterialTheme.colorScheme.primary
                                            },
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(dl.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            val speedText = if (dl.speedBytesPerSec > 0L) " • ${Formatters.formatFileSize(dl.speedBytesPerSec)}/s" else ""
                                            val etaText = dl.etaSeconds?.let { " • ${Formatters.formatDuration(it * 1000L)} left" }.orEmpty()
                                            val meta = when (dl.status) {
                                                DownloadStatus.QUEUED -> "Queued…"
                                                DownloadStatus.DOWNLOADING -> when {
                                                    dl.totalSegments > 0 -> "Segment ${dl.completedSegments}/${dl.totalSegments} • ${Formatters.formatFileSize(dl.downloadedBytes)}$speedText$etaText"
                                                    dl.totalBytes > 0L -> "${Formatters.formatFileSize(dl.downloadedBytes)} / ${Formatters.formatFileSize(dl.totalBytes)} (${dl.progressPercent ?: 0}%)$speedText$etaText"
                                                    else -> "Downloading • ${Formatters.formatFileSize(dl.downloadedBytes)}$speedText"
                                                }
                                                DownloadStatus.PAUSED -> when {
                                                    dl.totalSegments > 0 -> "Paused • Segment ${dl.completedSegments}/${dl.totalSegments}"
                                                    dl.totalBytes > 0L -> "Paused • ${Formatters.formatFileSize(dl.downloadedBytes)} / ${Formatters.formatFileSize(dl.totalBytes)}"
                                                    else -> "Paused • ${Formatters.formatFileSize(dl.downloadedBytes)}"
                                                }
                                                DownloadStatus.COMPLETED -> "Saved offline • ${Formatters.formatFileSize(dl.downloadedBytes)}"
                                                DownloadStatus.CANCELLED -> "Cancelled"
                                                DownloadStatus.FAILED -> dl.errorMessage ?: "Download failed"
                                            }
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (dl.status == DownloadStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        when {
                                            isActive -> {
                                                IconButton(onClick = { viewModel.pauseMediaDownload(dl.id) }) {
                                                    Icon(Icons.Rounded.Pause, "Pause download", tint = MaterialTheme.colorScheme.primary)
                                                }
                                                IconButton(onClick = { viewModel.cancelMediaDownload(dl.id) }) {
                                                    Icon(Icons.Rounded.Cancel, "Cancel download", tint = MaterialTheme.colorScheme.error)
                                                }
                                            }
                                            isPaused -> {
                                                IconButton(onClick = { viewModel.resumeMediaDownload(dl.id) }) {
                                                    Icon(Icons.Rounded.PlayArrow, "Resume download", tint = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                            isCompleted -> IconButton(onClick = { playable?.let { onPlayMedia(it, listOf(it)) } }) {
                                                Icon(Icons.Rounded.PlayArrow, "Play offline", tint = MaterialTheme.colorScheme.primary)
                                            }
                                            dl.status == DownloadStatus.FAILED || dl.status == DownloadStatus.CANCELLED -> {
                                                IconButton(onClick = { viewModel.retryMediaDownload(dl.id) }) {
                                                    Icon(Icons.Rounded.Refresh, "Retry download", tint = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                        }
                                        IconButton(onClick = { pendingDelete = dl }) {
                                            Icon(Icons.Rounded.Delete, "Delete download")
                                        }
                                    }
                                    if (isActive || isPaused) {
                                        val frac = dl.progressFraction
                                        if (frac != null) {
                                            LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                                        } else if (isActive) {
                                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (subs.isEmpty()) {
                    EmptyStateView(
                        icon = Icons.Rounded.Subtitles,
                        title = "No downloaded subtitles yet",
                        subtitle = "Download subtitles from the Video Player → Subtitles → Download menu."
                    )
                } else {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(subs, key = { it.id }) { s ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            ) {
                                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Subtitles, null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(s.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${s.videoTitle} • ${s.language.uppercase()} • ${s.source}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton({ pendingSubtitleDelete = s }) { Icon(Icons.Rounded.Delete, "Delete") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingSubtitleDelete?.let { sub ->
        com.ismartplayer.core.designsystem.components.ConfirmDeleteDialog(
            title = "Delete subtitle?",
            message = "Are you sure you want to delete \"${sub.fileName}\" from your device?",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deleteSubtitleDownload(sub.id)
                pendingSubtitleDelete = null
            },
            onDismiss = { pendingSubtitleDelete = null }
        )
    }

    pendingDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Remove download?") },
            text = {
                Text(
                    if (item.status == DownloadStatus.COMPLETED) {
                        "Are you sure you want to remove \"${item.title}\" from the list only, or also permanently delete the saved file from your device?"
                    } else {
                        "Are you sure you want to remove \"${item.title}\" from Downloads?"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = item.localUri
                    if (item.status == DownloadStatus.COMPLETED && !uri.isNullOrBlank()) {
                        pendingDownloadEntryRemove = item.id
                        downloadDeleteController.requestDeleteDirect(uri)
                    } else {
                        viewModel.removeMediaDownload(item.id, deleteFile = item.status == DownloadStatus.COMPLETED)
                    }
                    pendingDelete = null
                }) {
                    Text(if (item.status == DownloadStatus.COMPLETED) "Delete File" else "Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                if (item.status == DownloadStatus.COMPLETED) {
                    TextButton(onClick = {
                        viewModel.removeMediaDownload(item.id, deleteFile = false)
                        pendingDelete = null
                    }) { Text("List Only") }
                } else {
                    TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
                }
            }
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerScreen(
    onBack: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val eq by viewModel.audioEffectsManager.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = { Text("Equalizer") },
                actions = { Switch(checked = eq.isEnabled, onCheckedChange = viewModel::setEqEnabled, modifier = Modifier.padding(end = 12.dp)) }
            )
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (!eq.isSupported) {
                item {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Start playing any audio or video track first", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Android Equalizer, Bass Boost, and Virtualizer attach directly to the active playback audio session when supported by the device.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            item {
                Text("Presets", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(EqualizerPresets.NAMES) { preset ->
                        FilterChip(
                            selected = eq.presetName == preset,
                            onClick = { viewModel.applyEqPreset(preset) },
                            label = { Text(preset) }
                        )
                    }
                }
            }
            item {
                Text("Frequency Bands (${eq.bands.size})", style = MaterialTheme.typography.titleMedium)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    eq.bands.forEach { band ->
                        val freqLabel = if (band.centerFreqHz >= 1000) "${band.centerFreqHz / 1000} kHz" else "${band.centerFreqHz} Hz"
                        Column {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(freqLabel, style = MaterialTheme.typography.labelLarge)
                                Text("${"%.1f".format(band.levelMb / 100f)} dB", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            Slider(
                                value = band.levelMb.toFloat(),
                                onValueChange = { viewModel.setEqBand(band.index, it.toInt().toShort()) },
                                valueRange = eq.minLevelMb.toFloat()..eq.maxLevelMb.toFloat(),
                                enabled = eq.isEnabled
                            )
                        }
                    }
                }
            }
            item {
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                Text("Bass Boost (${eq.bassBoostStrength / 10}%)", style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = eq.bassBoostStrength.toFloat(),
                    onValueChange = { viewModel.setBassBoost(it.toInt()) },
                    valueRange = 0f..1000f,
                    enabled = eq.isEnabled && eq.bassBoostSupported
                )
                Text("Virtualizer (${eq.virtualizerStrength / 10}%)", style = MaterialTheme.typography.titleMedium)
                Slider(
                    value = eq.virtualizerStrength.toFloat(),
                    onValueChange = { viewModel.setVirtualizer(it.toInt()) },
                    valueRange = 0f..1000f,
                    enabled = eq.isEnabled && eq.virtualizerSupported
                )
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerScreen(
    onBack: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val state by viewModel.engineHolder.uiState.collectAsStateWithLifecycle()
    var customMinutes by remember { mutableStateOf("45") }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = { Text("Sleep Timer") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(Icons.Rounded.Bedtime, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp))
            if (state.sleepTimerRemainingMs > 0L) {
                Text(
                    "Pausing in ${Formatters.formatDuration(state.sleepTimerRemainingMs)}",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                OutlinedButton(onClick = { viewModel.engineHolder.startSleepTimer(0) }) { Text("Cancel Timer") }
            } else {
                Text("No active sleep timer", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val presets = listOf(5, 10, 15, 30, 45, 60, 90, 120)
            presets.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { mins ->
                        Button(onClick = { viewModel.engineHolder.startSleepTimer(mins) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(vertical = 10.dp)) {
                            Text("${mins}m")
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = customMinutes,
                    onValueChange = { if (it.all(Char::isDigit)) customMinutes = it },
                    label = { Text("Custom minutes") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = {
                    val m = customMinutes.toIntOrNull() ?: 0
                    if (m > 0) viewModel.engineHolder.startSleepTimer(m)
                }) { Text("Start") }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoInfoScreen(
    mediaUri: String,
    onBack: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    var video by remember { mutableStateOf<VideoItem?>(null) }
    val codecs = remember { DecoderCapabilityInspector.inspect() }
    LaunchedEffect(mediaUri) { video = viewModel.loadVideoDetails(mediaUri) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                title = { Text("Video Information") }
            )
        }
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(video?.title ?: "Media Details", style = MaterialTheme.typography.titleLarge)
                        InfoLine("URI", mediaUri)
                        video?.let { v ->
                            InfoLine("File", v.fileName)
                            InfoLine("Folder", v.relativePath)
                            InfoLine("Resolution", if (v.width > 0) "${v.width} × ${v.height} (${Formatters.formatResolutionLabel(v.width, v.height)})" else "Unknown")
                            InfoLine("Duration", Formatters.formatDuration(v.durationMs))
                            InfoLine("Size", Formatters.formatFileSize(v.fileSizeBytes))
                            InfoLine("MIME", v.mimeType)
                            InfoLine("Play Count", v.playCount.toString())
                        }
                    }
                }
            }
            item { Text("Device Decoder Capabilities", style = MaterialTheme.typography.titleMedium) }
            items(codecs) { c ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(c.label, style = MaterialTheme.typography.titleSmall)
                            Text(c.preferredDecoderName ?: "Not supported on device", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            text = when {
                                c.hasHardwareDecoder -> "HW"
                                c.hasSoftwareDecoder -> "SW"
                                else -> "N/A"
                            },
                            color = when {
                                c.hasHardwareDecoder -> Color(0xFF22C55E)
                                c.hasSoftwareDecoder -> Color(0xFFF59E0B)
                                else -> MaterialTheme.colorScheme.error
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
