package com.ismartplayer.feature.videos

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.designsystem.components.EmptyStateView
import com.ismartplayer.core.designsystem.components.MediaSearchBar
import com.ismartplayer.core.designsystem.components.MultiSelectActionBar
import com.ismartplayer.core.designsystem.components.PermissionBanner
import com.ismartplayer.core.designsystem.components.VideoGridCard
import com.ismartplayer.core.designsystem.components.VideoListRow
import com.ismartplayer.core.permissions.MediaPermissions
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.model.SortOrder
import com.ismartplayer.domain.model.VideoFilter
import com.ismartplayer.domain.model.VideoItem
import com.ismartplayer.domain.repository.LibraryStateRepository
import com.ismartplayer.domain.repository.MediaRepository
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

data class VideosUiState(
    val videos: List<VideoItem> = emptyList(),
    val query: String = "",
    val sortOrder: SortOrder = SortOrder.DATE_ADDED,
    val ascending: Boolean = false,
    val filter: VideoFilter = VideoFilter.ALL,
    val isGridView: Boolean = true,
    val selectedUris: Set<String> = emptySet(),
    val message: String? = null
)

@HiltViewModel
class VideosViewModel @Inject constructor(
    private val mediaRepository: MediaRepository,
    private val libraryStateRepository: LibraryStateRepository,
    private val playlistRepository: PlaylistRepository,
    private val privateFolderRepository: PrivateFolderRepository,
    private val settingsRepository: SettingsRepository,
    private val filterAndSortVideosUseCase: FilterAndSortVideosUseCase
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val sortOrder = MutableStateFlow(SortOrder.DATE_ADDED)
    private val ascending = MutableStateFlow(false)
    private val filter = MutableStateFlow(VideoFilter.ALL)
    private val isGrid = MutableStateFlow(true)
    private val selected = MutableStateFlow<Set<String>>(emptySet())
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<VideosUiState> = combine(
        mediaRepository.observeVideos(),
        combine(query, sortOrder, ascending, filter, isGrid) { q, s, a, f, g -> arrayOf<Any>(q, s, a, f, g) },
        combine(selected, message) { sel, msg -> sel to msg }
    ) { videos, ctrl, extra ->
        val q = ctrl[0] as String
        val s = ctrl[1] as SortOrder
        val a = ctrl[2] as Boolean
        val f = ctrl[3] as VideoFilter
        val g = ctrl[4] as Boolean
        VideosUiState(
            videos = filterAndSortVideosUseCase(videos, q, f, s, a),
            query = q,
            sortOrder = s,
            ascending = a,
            filter = f,
            isGridView = g,
            selectedUris = extra.first,
            message = extra.second
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), VideosUiState())

    fun setQuery(v: String) { query.value = v }
    fun setSortOrder(v: SortOrder) { sortOrder.value = v }
    fun toggleDirection() { ascending.value = !ascending.value }
    fun setFilter(v: VideoFilter) { filter.value = v }
    fun toggleViewMode() { isGrid.value = !isGrid.value }
    fun clearMessage() { message.value = null }

    fun toggleSelect(uri: String) {
        selected.value = selected.value.toMutableSet().also { if (!it.add(uri)) it.remove(uri) }
    }
    fun selectAll() { selected.value = uiState.value.videos.map { it.contentUri }.toSet() }
    fun clearSelection() { selected.value = emptySet() }

    fun scan() {
        viewModelScope.launch {
            val prefs = settingsRepository.preferences.first()
            when (val res = mediaRepository.scanDeviceMedia(prefs.showHiddenFolders)) {
                is AppResult.Success -> message.value = "Found ${res.data.videoCount} videos"
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun handleDeleteCompleted(deletedUris: List<String>, cancelled: Boolean, errorMessage: String?) {
        viewModelScope.launch {
            if (deletedUris.isNotEmpty()) {
                mediaRepository.removeDeletedMediaRecords(deletedUris)
                val prefs = settingsRepository.preferences.first()
                mediaRepository.scanDeviceMedia(prefs.showHiddenFolders)
            }
            message.value = when {
                deletedUris.isNotEmpty() -> "Deleted ${deletedUris.size} video(s)"
                cancelled -> "Delete cancelled"
                !errorMessage.isNullOrBlank() -> errorMessage
                else -> "Unable to delete selected video(s)"
            }
            clearSelection()
        }
    }

    fun deleteSelected() {
        viewModelScope.launch {
            val res = mediaRepository.deleteMediaUris(selected.value.toList())
            message.value = when (res) {
                is AppResult.Success -> "Deleted ${res.data} video(s)"
                is AppResult.Error -> res.message
            }
            clearSelection()
        }
    }

    fun moveSelectedToPrivate() {
        viewModelScope.launch {
            val items = uiState.value.videos.filter { it.contentUri in selected.value }
            var count = 0
            items.forEach {
                if (privateFolderRepository.importIntoVault(it.contentUri, it.fileName, MediaType.VIDEO) is AppResult.Success) count++
            }
            message.value = "Encrypted $count video(s) into Private Folder"
            clearSelection()
        }
    }

    fun addSelectedToDefaultPlaylist() {
        viewModelScope.launch {
            val items = uiState.value.videos.filter { it.contentUri in selected.value }.map {
                PlayableItem(it.id, it.contentUri, it.title, it.folderName, it.contentUri, it.durationMs, MediaType.VIDEO, it.mimeType)
            }
            if (items.isEmpty()) return@launch
            val id = playlistRepository.createPlaylist("Saved Videos", mediaType = "VIDEO")
            playlistRepository.addItemsToPlaylist(id, items)
            message.value = "Added ${items.size} video(s) to \"Saved Videos\""
            clearSelection()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideosScreen(
    onPlayMedia: (PlayableItem, List<PlayableItem>) -> Unit,
    onOpenVideoInfo: (String) -> Unit,
    viewModel: VideosViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var permState by remember { mutableStateOf(MediaPermissions.currentState(context)) }
    var showSortMenu by remember { mutableStateOf(false) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permState = MediaPermissions.currentState(context)
        if (permState.hasAnyMediaAccess) viewModel.scan()
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val p = PlayableItem(
                id = "saf_${uri.hashCode()}",
                uri = uri.toString(),
                title = uri.lastPathSegment ?: "Picked Video",
                mediaType = MediaType.VIDEO
            )
            onPlayMedia(p, listOf(p))
        }
    }

    val deleteController = com.ismartplayer.core.designsystem.components.rememberMediaDeleteController(
        onComplete = viewModel::handleDeleteCompleted
    )

    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); viewModel.clearMessage() }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Videos (${state.videos.size})") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                actions = {
                    IconButton(onClick = { filePicker.launch(arrayOf("video/*")) }) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = "Open video file")
                    }
                    IconButton(onClick = viewModel::scan) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Rescan videos")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            MultiSelectActionBar(
                selectedCount = state.selectedUris.size,
                onClear = viewModel::clearSelection,
                onSelectAll = viewModel::selectAll,
                onAddToPlaylist = viewModel::addSelectedToDefaultPlaylist,
                onShare = {
                    val uris = state.selectedUris.map { Uri.parse(it) }
                    if (uris.isNotEmpty()) {
                        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                            type = "video/*"
                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share videos"))
                    }
                },
                onMoveToPrivate = viewModel::moveSelectedToPrivate,
                onDelete = {
                    val targets = state.selectedUris.toList()
                    val label = if (targets.size == 1) {
                        state.videos.firstOrNull { it.contentUri == targets.first() }?.fileName ?: "this video"
                    } else {
                        "${targets.size} videos"
                    }
                    deleteController.requestDelete(targets, label)
                }
            )

            MediaSearchBar(
                query = state.query,
                onQueryChange = viewModel::setQuery,
                placeholder = "Search all videos…",
                isGridView = state.isGridView,
                onToggleViewMode = viewModel::toggleViewMode
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    Box {
                        FilterChip(
                            selected = true,
                            onClick = { showSortMenu = true },
                            label = { Text(state.sortOrder.label) },
                            trailingIcon = {
                                Icon(
                                    if (state.ascending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                        DropdownMenu(showSortMenu, { showSortMenu = false }) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(order.label) },
                                    onClick = {
                                        if (state.sortOrder == order) viewModel.toggleDirection()
                                        else viewModel.setSortOrder(order)
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
                items(VideoFilter.entries) { f ->
                    FilterChip(state.filter == f, { viewModel.setFilter(f) }, { Text(f.label) })
                }
            }

            if (permState.needsVideoPermission) {
                PermissionBanner(
                    title = "Grant video permission",
                    description = "Required to scan videos stored on your device.",
                    buttonLabel = "Grant",
                    onGrantClick = { permLauncher.launch(MediaPermissions.videoPermissions()) }
                )
            }

            if (state.videos.isEmpty()) {
                EmptyStateView(
                    icon = Icons.Rounded.VideoLibrary,
                    title = "No videos match",
                    subtitle = "Try clearing filters, picking a file via SAF, or rescanning device storage.",
                    actionLabel = "Open Video File",
                    onActionClick = { filePicker.launch(arrayOf("video/*")) }
                )
            } else {
                val queue = state.videos.map {
                    PlayableItem(it.id, it.contentUri, it.title, it.folderName, it.contentUri, it.durationMs, MediaType.VIDEO, it.mimeType)
                }
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    if (state.isGridView) {
                        items(state.videos.chunked(2)) { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { v ->
                                    VideoGridCard(
                                        title = v.title,
                                        thumbnailModel = v.contentUri,
                                        durationMs = v.durationMs,
                                        width = v.width,
                                        height = v.height,
                                        fileSizeBytes = v.fileSizeBytes,
                                        progressFraction = v.progressFraction,
                                        isFavorite = v.isFavorite,
                                        isSelected = v.contentUri in state.selectedUris,
                                        onClick = {
                                            if (state.selectedUris.isNotEmpty()) viewModel.toggleSelect(v.contentUri)
                                            else onPlayMedia(queue.first { it.uri == v.contentUri }, queue)
                                        },
                                        onLongClick = { viewModel.toggleSelect(v.contentUri) },
                                        onMenuClick = { onOpenVideoInfo(v.contentUri) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        items(state.videos, key = { it.id }) { v ->
                            VideoListRow(
                                title = v.title,
                                thumbnailModel = v.contentUri,
                                durationMs = v.durationMs,
                                width = v.width,
                                height = v.height,
                                fileSizeBytes = v.fileSizeBytes,
                                mimeLabel = Formatters.extensionOf(v.fileName),
                                progressFraction = v.progressFraction,
                                isFavorite = v.isFavorite,
                                isSelected = v.contentUri in state.selectedUris,
                                onClick = {
                                    if (state.selectedUris.isNotEmpty()) viewModel.toggleSelect(v.contentUri)
                                    else onPlayMedia(queue.first { it.uri == v.contentUri }, queue)
                                },
                                onLongClick = { viewModel.toggleSelect(v.contentUri) },
                                onMenuClick = { onOpenVideoInfo(v.contentUri) }
                            )
                        }
                    }
                }
            }
        }
    }
}
