package com.ismartplayer.feature.folders

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.media.MediaFormats
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.designsystem.components.EmptyStateView
import com.ismartplayer.core.designsystem.components.MediaSearchBar
import com.ismartplayer.core.designsystem.components.VideoListRow
import com.ismartplayer.core.designsystem.theme.themeCardBorder
import com.ismartplayer.core.designsystem.theme.themeGlassSurface
import com.ismartplayer.domain.model.BrowsedFileItem
import com.ismartplayer.domain.model.FolderBreadcrumb
import com.ismartplayer.domain.model.FolderBrowserEntry
import com.ismartplayer.domain.model.FolderHierarchy
import com.ismartplayer.domain.model.MediaFolder
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.model.StorageVolumeInfo
import com.ismartplayer.domain.model.VideoItem
import com.ismartplayer.domain.repository.MediaRepository
import com.ismartplayer.domain.repository.PlaylistRepository
import com.ismartplayer.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class FolderControls(
    val query: String,
    val currentPath: String,
    val volumes: List<StorageVolumeInfo>,
    val message: String?
)

data class FoldersUiState(
    val query: String = "",
    val showHidden: Boolean = false,
    val currentPath: String = "",
    val rootPrefix: String = "",
    val breadcrumbs: List<FolderBreadcrumb> = listOf(FolderBreadcrumb("", "All Folders")),
    val isCurrentExcluded: Boolean = false,
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val childFolders: List<FolderBrowserEntry> = emptyList(),
    val folderVideos: List<VideoItem> = emptyList(),
    val playlistVideos: List<VideoItem> = emptyList(),
    val searchFolders: List<MediaFolder> = emptyList(),
    val searchVideos: List<VideoItem> = emptyList(),
    val excludedPaths: List<String> = emptyList(),
    val safStack: List<Pair<String, String>> = emptyList(),
    val safItems: List<BrowsedFileItem> = emptyList(),
    val message: String? = null
)

@HiltViewModel
class FoldersViewModel @Inject constructor(
    private val mediaRepository: MediaRepository,
    private val playlistRepository: PlaylistRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val currentPath = MutableStateFlow("")
    private val volumes = MutableStateFlow<List<StorageVolumeInfo>>(emptyList())
    private val safStack = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    private val safItems = MutableStateFlow<List<BrowsedFileItem>>(emptyList())
    private val message = MutableStateFlow<String?>(null)

    private val controlsFlow = combine(query, currentPath, volumes, message) { q, p, v, m ->
        FolderControls(q, p, v, m)
    }

    val uiState: StateFlow<FoldersUiState> = combine(
        combine(
            mediaRepository.observeAllFolders(),
            mediaRepository.observeExcludedFolderPaths()
        ) { folders, excluded -> folders to excluded },
        mediaRepository.observeVideos(),
        settingsRepository.preferences,
        controlsFlow,
        combine(safStack, safItems) { st, si -> st to si }
    ) { (allFolders, excludedPaths), allVideos, prefs, ctrl, saf ->
        val q = ctrl.query.trim()
        val visibleFolders = allFolders.filter { folder -> prefs.showHiddenFolders || !folder.isHidden }
        val rootPrefix = FolderHierarchy.commonRootPrefix(visibleFolders)
        val normCurrent = FolderHierarchy.normalizePath(ctrl.currentPath)
        val breadcrumbs = FolderHierarchy.breadcrumbsForPath(normCurrent, rootPrefix)

        val children = FolderHierarchy.buildChildrenForPath(
            allFolders = visibleFolders,
            currentPath = normCurrent,
            excludedPaths = excludedPaths,
            rootPrefix = rootPrefix
        )
        val directVideos = if (normCurrent.isNotEmpty()) {
            FolderHierarchy.videosDirectlyIn(allVideos, normCurrent)
        } else {
            emptyList()
        }
        val nestedVideos = if (normCurrent.isNotEmpty()) {
            FolderHierarchy.videosUnder(allVideos, normCurrent)
        } else {
            emptyList()
        }
        val searchFolders = if (q.isNotBlank()) {
            visibleFolders.filter {
                it.name.contains(q, ignoreCase = true) || it.path.contains(q, ignoreCase = true)
            }
        } else {
            emptyList()
        }
        val searchVideos = if (q.isNotBlank()) {
            val scopeVideos = if (normCurrent.isNotEmpty()) nestedVideos else allVideos
            scopeVideos.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.fileName.contains(q, ignoreCase = true) ||
                    it.folderName.contains(q, ignoreCase = true)
            }
        } else {
            emptyList()
        }
        val isCurrentExcluded = normCurrent.isNotEmpty() &&
            FolderHierarchy.isPathExcluded(normCurrent, null, excludedPaths)

        FoldersUiState(
            query = ctrl.query,
            showHidden = prefs.showHiddenFolders,
            currentPath = normCurrent,
            rootPrefix = rootPrefix,
            breadcrumbs = breadcrumbs,
            isCurrentExcluded = isCurrentExcluded,
            volumes = ctrl.volumes,
            childFolders = children,
            folderVideos = directVideos,
            playlistVideos = directVideos.ifEmpty { nestedVideos },
            searchFolders = searchFolders,
            searchVideos = searchVideos,
            excludedPaths = excludedPaths,
            safStack = saf.first,
            safItems = saf.second,
            message = ctrl.message
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FoldersUiState())

    init {
        viewModelScope.launch {
            volumes.value = mediaRepository.listStorageVolumes()
        }
    }

    fun setQuery(q: String) { query.value = q }
    fun openPath(path: String) { currentPath.value = FolderHierarchy.normalizePath(path); query.value = "" }
    fun navigateUp() {
        currentPath.value = FolderHierarchy.parentPath(currentPath.value, uiState.value.rootPrefix)
        query.value = ""
    }
    fun clearMessage() { message.value = null }

    fun toggleShowHidden() {
        viewModelScope.launch {
            settingsRepository.update { it.copy(showHiddenFolders = !it.showHiddenFolders) }
            refreshScan()
        }
    }

    fun refreshScan(customMessage: String? = null) {
        viewModelScope.launch {
            val prefs = settingsRepository.preferences.first()
            volumes.value = mediaRepository.listStorageVolumes()
            when (val res = mediaRepository.scanDeviceMedia(prefs.showHiddenFolders)) {
                is AppResult.Success -> message.value = customMessage ?: "Refreshed ${res.data.folderCount} folders"
                is AppResult.Error -> message.value = customMessage?.let { "$it (rescan failed: ${res.message})" } ?: res.message
            }
        }
    }

    fun excludeFolderPath(path: String, displayName: String, navigateParentIfCurrent: Boolean = false) {
        viewModelScope.launch {
            val norm = FolderHierarchy.normalizePath(path).ifEmpty { path }
            mediaRepository.excludeFolder(norm, displayName)
            if (navigateParentIfCurrent && FolderHierarchy.normalizePath(currentPath.value).equals(norm, ignoreCase = true)) {
                currentPath.value = FolderHierarchy.parentPath(norm, uiState.value.rootPrefix)
            }
            val prefs = settingsRepository.preferences.first()
            mediaRepository.scanDeviceMedia(prefs.showHiddenFolders)
            message.value = "Excluded \"$displayName\" from scans (restore below)"
        }
    }

    fun restoreExcludedFolder(path: String) {
        viewModelScope.launch {
            val name = FolderHierarchy.displayName(path)
            mediaRepository.includeFolder(path)
            val prefs = settingsRepository.preferences.first()
            when (val res = mediaRepository.scanDeviceMedia(prefs.showHiddenFolders)) {
                is AppResult.Success -> message.value = "Restored \"$name\" (${res.data.folderCount} folders)"
                is AppResult.Error -> message.value = "Restored \"$name\", rescan failed: ${res.message}"
            }
        }
    }

    fun toggleExcludeCurrentPath() {
        val path = uiState.value.currentPath
        if (path.isBlank()) return
        val name = FolderHierarchy.displayName(path)
        if (uiState.value.isCurrentExcluded) {
            restoreExcludedFolder(path)
        } else {
            excludeFolderPath(path, name, navigateParentIfCurrent = true)
        }
    }

    fun createPlaylistFromCurrentFolder(folderName: String, videos: List<VideoItem>) {
        viewModelScope.launch {
            if (videos.isEmpty()) {
                message.value = "No videos in $folderName"
                return@launch
            }
            val id = playlistRepository.createPlaylist(folderName, "Created from folder", "VIDEO")
            playlistRepository.addItemsToPlaylist(
                id,
                videos.map {
                    PlayableItem(it.id, it.contentUri, it.title, it.folderName, it.contentUri, it.durationMs, MediaType.VIDEO, it.mimeType)
                }
            )
            message.value = "Created playlist \"$folderName\" (${videos.size} videos)"
        }
    }

    fun openSafRoot(treeUri: String, label: String) {
        viewModelScope.launch {
            when (val res = mediaRepository.browseSafTree(treeUri)) {
                is AppResult.Success -> {
                    safStack.value = listOf(treeUri to label)
                    safItems.value = res.data
                }
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun navigateSafInto(item: BrowsedFileItem) {
        viewModelScope.launch {
            when (val res = mediaRepository.browseSafTree(item.uri)) {
                is AppResult.Success -> {
                    safStack.value = safStack.value + (item.uri to item.name)
                    safItems.value = res.data
                }
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun navigateSafUp() {
        val current = safStack.value
        if (current.size <= 1) {
            safStack.value = emptyList()
            safItems.value = emptyList()
            return
        }
        val next = current.dropLast(1)
        viewModelScope.launch {
            when (val res = mediaRepository.browseSafTree(next.last().first)) {
                is AppResult.Success -> {
                    safStack.value = next
                    safItems.value = res.data
                }
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun renameFile(uri: String, newName: String) {
        viewModelScope.launch {
            when (val res = mediaRepository.renameMedia(uri, newName)) {
                is AppResult.Success -> {
                    refreshScan("Renamed to ${res.data}")
                }
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun handleDeleteCompleted(deletedUris: List<String>, cancelled: Boolean, errorMessage: String?) {
        viewModelScope.launch {
            if (deletedUris.isNotEmpty()) {
                mediaRepository.removeDeletedMediaRecords(deletedUris)
                refreshScan(if (deletedUris.size == 1) "Deleted file" else "Deleted ${deletedUris.size} files")
            } else {
                message.value = when {
                    cancelled -> "Delete cancelled"
                    !errorMessage.isNullOrBlank() -> errorMessage
                    else -> "Unable to delete file"
                }
            }
        }
    }

    fun deleteFile(uri: String) {
        viewModelScope.launch {
            when (val res = mediaRepository.deleteMediaUris(listOf(uri))) {
                is AppResult.Success -> {
                    refreshScan(if (res.data > 0) "Deleted file" else "Unable to delete file")
                }
                is AppResult.Error -> message.value = res.message
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoldersScreen(
    onPlayMedia: (PlayableItem, List<PlayableItem>) -> Unit,
    onOpenVideoInfo: (String) -> Unit,
    viewModel: FoldersViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val deleteController = com.ismartplayer.core.designsystem.components.rememberMediaDeleteController(
        onComplete = viewModel::handleDeleteCompleted
    )
    var renameTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var excludedExpanded by remember { mutableStateOf(true) }

    val safLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            viewModel.openSafRoot(uri.toString(), uri.lastPathSegment ?: "Storage Folder")
        }
    }

    BackHandler(enabled = state.safStack.isNotEmpty() || state.currentPath.isNotEmpty()) {
        if (state.safStack.isNotEmpty()) viewModel.navigateSafUp() else viewModel.navigateUp()
    }

    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); viewModel.clearMessage() }
    }

    val titleText = state.safStack.lastOrNull()?.second
        ?: if (state.currentPath.isNotEmpty()) FolderHierarchy.displayName(state.currentPath) else "Folders & Files"

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                navigationIcon = {
                    if (state.currentPath.isNotEmpty() || state.safStack.isNotEmpty()) {
                        IconButton(onClick = {
                            if (state.safStack.isNotEmpty()) viewModel.navigateSafUp() else viewModel.navigateUp()
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                title = {
                    Text(
                        text = titleText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                actions = {
                    IconButton(onClick = viewModel::toggleShowHidden) {
                        Icon(
                            if (state.showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                            contentDescription = "Toggle hidden folders"
                        )
                    }
                    IconButton(onClick = { safLauncher.launch(null) }) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Browse storage via SAF")
                    }
                    IconButton(onClick = { viewModel.refreshScan() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh folders")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            MediaSearchBar(
                query = state.query,
                onQueryChange = viewModel::setQuery,
                placeholder = "Search folders or videos…"
            )

            when {
                state.safStack.isNotEmpty() -> {
                    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                        items(state.safItems, key = { it.uri }) { item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = themeGlassSurface(),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                border = themeCardBorder(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .clickable {
                                        if (item.isDirectory) {
                                            viewModel.navigateSafInto(item)
                                        } else {
                                            val type = if (MediaFormats.isAudioFile(item.name)) MediaType.AUDIO else MediaType.VIDEO
                                            val playable = PlayableItem(
                                                id = "saf_${item.uri.hashCode()}",
                                                uri = item.uri,
                                                title = item.name,
                                                mediaType = type,
                                                mimeType = item.mimeType
                                            )
                                            onPlayMedia(playable, listOf(playable))
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = when {
                                            item.isDirectory -> Icons.Rounded.Folder
                                            MediaFormats.isAudioFile(item.name) -> Icons.Rounded.MusicNote
                                            else -> Icons.Rounded.VideoFile
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            if (item.isDirectory) "Folder" else Formatters.formatFileSize(item.sizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (!item.isDirectory) {
                                        IconButton(onClick = { renameTarget = item.uri to item.name; renameInput = item.name }) {
                                            Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = "Rename")
                                        }
                                    } else {
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                state.query.isNotBlank() -> {
                    val searchQueue = state.searchVideos.map {
                        PlayableItem(it.id, it.contentUri, it.title, it.folderName, it.contentUri, it.durationMs, MediaType.VIDEO, it.mimeType)
                    }
                    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                        if (state.searchFolders.isEmpty() && state.searchVideos.isEmpty()) {
                            item {
                                EmptyStateView(
                                    icon = Icons.Rounded.Folder,
                                    title = "No matches found",
                                    subtitle = "No folders or videos matched \"${state.query}\"."
                                )
                            }
                        }
                        if (state.searchFolders.isNotEmpty()) {
                            item {
                                Text(
                                    "Folders",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            }
                            items(state.searchFolders, key = { "sf_${it.id}_${it.path}" }) { folder ->
                                val normPath = FolderHierarchy.normalizePath(folder.path)
                                FolderEntryCard(
                                    name = folder.name,
                                    subtitle = "$normPath • ${folder.videoCount} videos • ${folder.audioCount} audio",
                                    isExcluded = folder.isExcluded,
                                    showChevron = true,
                                    onClick = { viewModel.openPath(normPath) },
                                    onToggleExclude = {
                                        if (folder.isExcluded) {
                                            viewModel.restoreExcludedFolder(folder.path)
                                        } else {
                                            viewModel.excludeFolderPath(folder.path, folder.name)
                                        }
                                    },
                                    onSharePath = {
                                        val i = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, normPath)
                                        }
                                        context.startActivity(Intent.createChooser(i, folder.name))
                                    }
                                )
                            }
                        }
                        if (state.searchVideos.isNotEmpty()) {
                            item {
                                Text(
                                    "Videos",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            }
                            items(state.searchVideos, key = { "sv_${it.id}" }) { v ->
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
                                    onClick = { onPlayMedia(searchQueue.first { it.uri == v.contentUri }, searchQueue) },
                                    onLongClick = { renameTarget = v.contentUri to v.fileName; renameInput = v.fileName },
                                    onMenuClick = { onOpenVideoInfo(v.contentUri) }
                                )
                            }
                        }
                    }
                }

                else -> {
                    val directQueue = state.folderVideos.map {
                        PlayableItem(it.id, it.contentUri, it.title, it.folderName, it.contentUri, it.durationMs, MediaType.VIDEO, it.mimeType)
                    }
                    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                        // Breadcrumb trail when browsing inside folders
                        if (state.currentPath.isNotEmpty()) {
                            item {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    items(state.breadcrumbs, key = { it.path.ifEmpty { "__root__" } }) { crumb ->
                                        val isCurrent = crumb.path == state.currentPath
                                        FilterChip(
                                            selected = isCurrent,
                                            onClick = { if (!isCurrent) viewModel.openPath(crumb.path) },
                                            label = { Text(crumb.label, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            viewModel.createPlaylistFromCurrentFolder(
                                                FolderHierarchy.displayName(state.currentPath),
                                                state.playlistVideos
                                            )
                                        },
                                        label = {
                                            val count = state.playlistVideos.size
                                            Text(if (count > 0) "Create Playlist ($count)" else "Create Playlist")
                                        },
                                        leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null, modifier = Modifier.size(16.dp)) }
                                    )
                                    FilterChip(
                                        selected = state.isCurrentExcluded,
                                        onClick = viewModel::toggleExcludeCurrentPath,
                                        label = { Text(if (state.isCurrentExcluded) "Restore Folder" else "Exclude Folder") },
                                        leadingIcon = {
                                            Icon(
                                                if (state.isCurrentExcluded) Icons.Rounded.Restore else Icons.Rounded.FolderOff,
                                                null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    )
                                }
                            }
                        } else {
                            // Root view: storage volumes
                            if (state.volumes.isNotEmpty()) {
                                item {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        items(state.volumes, key = { it.id }) { vol ->
                                            val usedFrac = if (vol.totalBytes > 0L) {
                                                ((vol.totalBytes - vol.freeBytes).toFloat() / vol.totalBytes.toFloat()).coerceIn(0f, 1f)
                                            } else 0f
                                            Surface(
                                                shape = RoundedCornerShape(16.dp),
                                                color = themeGlassSurface(),
                                                contentColor = MaterialTheme.colorScheme.onSurface,
                                                border = themeCardBorder(),
                                                modifier = Modifier.clickable { safLauncher.launch(null) }
                                            ) {
                                                Column(modifier = Modifier.padding(14.dp)) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Icon(
                                                            if (vol.isRemovable) Icons.Rounded.SdStorage else Icons.Rounded.Storage,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary
                                                        )
                                                        Text(vol.label, style = MaterialTheme.typography.titleSmall)
                                                    }
                                                    if (vol.totalBytes > 0L) {
                                                        Spacer(Modifier.height(6.dp))
                                                        LinearProgressIndicator(progress = { usedFrac }, modifier = Modifier.fillMaxWidth())
                                                        Spacer(Modifier.height(4.dp))
                                                        Text(
                                                            "${Formatters.formatFileSize(vol.freeBytes)} free of ${Formatters.formatFileSize(vol.totalBytes)}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    } else {
                                                        Text("Tap to browse via SAF", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Root view: Excluded folders restore card so hidden exclusions are always recoverable
                            if (state.excludedPaths.isNotEmpty()) {
                                item {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = themeGlassSurface(),
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        border = themeCardBorder(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { excludedExpanded = !excludedExpanded },
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.FolderOff,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        "Excluded from scan (${state.excludedPaths.size})",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    Text(
                                                        if (excludedExpanded) "Tap Restore to bring folders & videos back" else "Tap to view and restore excluded folders",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                                TextButton(onClick = { excludedExpanded = !excludedExpanded }) {
                                                    Text(if (excludedExpanded) "Hide" else "Show")
                                                }
                                            }
                                            if (excludedExpanded) {
                                                Spacer(Modifier.height(6.dp))
                                                state.excludedPaths.forEach { exPath ->
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(vertical = 3.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Column(Modifier.weight(1f)) {
                                                            Text(
                                                                FolderHierarchy.displayName(exPath),
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                FolderHierarchy.normalizePath(exPath),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                        TextButton(onClick = { viewModel.restoreExcludedFolder(exPath) }) {
                                                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                                            Text(" Restore")
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Subfolders at current level
                        if (state.childFolders.isNotEmpty()) {
                            if (state.currentPath.isNotEmpty()) {
                                item {
                                    Text(
                                        "Subfolders",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            items(state.childFolders, key = { "cf_${it.fullPath.lowercase()}" }) { entry ->
                                val parts = buildList {
                                    if (entry.subfolderCount > 0) {
                                        add("${entry.subfolderCount} subfolder${if (entry.subfolderCount == 1) "" else "s"}")
                                    }
                                    add("${entry.totalVideoCount} video${if (entry.totalVideoCount == 1) "" else "s"}")
                                    if (entry.totalAudioCount > 0) add("${entry.totalAudioCount} audio")
                                    add(Formatters.formatFileSize(entry.totalSizeBytes))
                                }
                                FolderEntryCard(
                                    name = entry.name,
                                    subtitle = parts.joinToString(" • "),
                                    isExcluded = entry.isExcluded,
                                    showChevron = true,
                                    onClick = { viewModel.openPath(entry.fullPath) },
                                    onToggleExclude = {
                                        if (entry.isExcluded) {
                                            viewModel.restoreExcludedFolder(entry.fullPath)
                                        } else {
                                            viewModel.excludeFolderPath(entry.fullPath, entry.name)
                                        }
                                    },
                                    onSharePath = {
                                        val i = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, entry.fullPath)
                                        }
                                        context.startActivity(Intent.createChooser(i, entry.name))
                                    }
                                )
                            }
                        }

                        // Direct videos inside current folder
                        if (state.currentPath.isNotEmpty() && state.folderVideos.isNotEmpty()) {
                            item {
                                Text(
                                    if (state.childFolders.isNotEmpty()) "Videos in this folder" else "Videos",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                )
                            }
                            items(state.folderVideos, key = { it.id }) { v ->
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
                                    onClick = { onPlayMedia(directQueue.first { it.uri == v.contentUri }, directQueue) },
                                    onLongClick = { renameTarget = v.contentUri to v.fileName; renameInput = v.fileName },
                                    onMenuClick = { onOpenVideoInfo(v.contentUri) }
                                )
                            }
                        }

                        // Empty states
                        if (state.childFolders.isEmpty() && state.folderVideos.isEmpty()) {
                            item {
                                if (state.currentPath.isNotEmpty()) {
                                    EmptyStateView(
                                        icon = Icons.Rounded.Folder,
                                        title = "No playable videos here",
                                        subtitle = "This folder may contain only audio files, excluded items, or subfolders without scanned media."
                                    )
                                } else {
                                    EmptyStateView(
                                        icon = Icons.Rounded.Folder,
                                        title = "No media folders yet",
                                        subtitle = if (state.excludedPaths.isNotEmpty()) {
                                            "Some folders are excluded above. Restore them or browse storage via Storage Access Framework."
                                        } else {
                                            "Tap the folder+ icon to browse Internal Storage or SD card via Storage Access Framework."
                                        },
                                        actionLabel = "Browse Storage",
                                        onActionClick = { safLauncher.launch(null) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { (uri, oldName) ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Manage File") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("File name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (renameInput.isNotBlank() && renameInput != oldName) {
                        viewModel.renameFile(uri, renameInput)
                    }
                    renameTarget = null
                }) { Text("Rename") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        renameTarget = null
                        deleteController.requestDelete(uri, oldName)
                    }) {
                        Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                        Text(" Delete", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
                }
            }
        )
    }
}

@Composable
private fun FolderEntryCard(
    name: String,
    subtitle: String,
    isExcluded: Boolean,
    showChevron: Boolean,
    onClick: () -> Unit,
    onToggleExclude: () -> Unit,
    onSharePath: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = themeGlassSurface(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = themeCardBorder(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                if (isExcluded) Icons.Rounded.FolderOff else Icons.Rounded.Folder,
                contentDescription = null,
                tint = if (isExcluded) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    name + if (isExcluded) " (Excluded)" else "",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showChevron) {
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Folder options")
            }
            DropdownMenu(menuExpanded, { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text(if (isExcluded) "Restore to scans" else "Exclude from scans") },
                    leadingIcon = { Icon(if (isExcluded) Icons.Rounded.Restore else Icons.Rounded.FolderOff, null) },
                    onClick = { onToggleExclude(); menuExpanded = false }
                )
                DropdownMenuItem(
                    text = { Text("Share folder path") },
                    leadingIcon = { Icon(Icons.Rounded.Share, null) },
                    onClick = { onSharePath(); menuExpanded = false }
                )
            }
        }
    }
}
