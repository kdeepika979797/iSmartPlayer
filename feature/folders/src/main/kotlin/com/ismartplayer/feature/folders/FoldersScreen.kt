package com.ismartplayer.feature.folders

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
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
import com.ismartplayer.domain.model.BrowsedFileItem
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

data class FoldersUiState(
    val query: String = "",
    val showHidden: Boolean = false,
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val folders: List<MediaFolder> = emptyList(),
    val activeFolder: MediaFolder? = null,
    val folderVideos: List<VideoItem> = emptyList(),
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
    private val activeFolder = MutableStateFlow<MediaFolder?>(null)
    private val volumes = MutableStateFlow<List<StorageVolumeInfo>>(emptyList())
    private val safStack = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    private val safItems = MutableStateFlow<List<BrowsedFileItem>>(emptyList())
    private val message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<FoldersUiState> = combine(
        mediaRepository.observeAllFolders(),
        mediaRepository.observeVideos(),
        settingsRepository.preferences,
        combine(query, activeFolder, volumes, message) { q, af, v, m -> arrayOf<Any?>(q, af, v, m) },
        combine(safStack, safItems) { st, si -> st to si }
    ) { allFolders, allVideos, prefs, ctrl, saf ->
        val q = ctrl[0] as String
        val af = ctrl[1] as MediaFolder?
        @Suppress("UNCHECKED_CAST")
        val vols = ctrl[2] as List<StorageVolumeInfo>
        val msg = ctrl[3] as String?

        val visibleFolders = allFolders.filter { folder ->
            (prefs.showHiddenFolders || !folder.isHidden) &&
                (q.isBlank() || folder.name.contains(q, true) || folder.path.contains(q, true))
        }
        val vids = if (af != null) {
            allVideos.filter { it.folderId == af.id && (q.isBlank() || it.title.contains(q, true)) }
        } else {
            emptyList()
        }
        FoldersUiState(
            query = q,
            showHidden = prefs.showHiddenFolders,
            volumes = vols,
            folders = visibleFolders,
            activeFolder = af,
            folderVideos = vids,
            safStack = saf.first,
            safItems = saf.second,
            message = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FoldersUiState())

    init {
        viewModelScope.launch {
            volumes.value = mediaRepository.listStorageVolumes()
        }
    }

    fun setQuery(q: String) { query.value = q }
    fun openFolder(folder: MediaFolder) { activeFolder.value = folder; query.value = "" }
    fun closeFolder() { activeFolder.value = null; query.value = "" }
    fun clearMessage() { message.value = null }

    fun toggleShowHidden() {
        viewModelScope.launch {
            settingsRepository.update { it.copy(showHiddenFolders = !it.showHiddenFolders) }
            refreshScan()
        }
    }

    fun refreshScan() {
        viewModelScope.launch {
            val prefs = settingsRepository.preferences.first()
            volumes.value = mediaRepository.listStorageVolumes()
            when (val res = mediaRepository.scanDeviceMedia(prefs.showHiddenFolders)) {
                is AppResult.Success -> message.value = "Refreshed ${res.data.folderCount} folders"
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun toggleExcludeFolder(folder: MediaFolder) {
        viewModelScope.launch {
            if (folder.isExcluded) {
                mediaRepository.includeFolder(folder.path)
                message.value = "Included ${folder.name}"
            } else {
                mediaRepository.excludeFolder(folder.path, folder.name)
                message.value = "Excluded ${folder.name} from scans"
            }
        }
    }

    fun createPlaylistFromFolder(folder: MediaFolder, videos: List<VideoItem>) {
        viewModelScope.launch {
            if (videos.isEmpty()) {
                message.value = "No videos in ${folder.name}"
                return@launch
            }
            val id = playlistRepository.createPlaylist(folder.name, "Created from folder", "VIDEO")
            playlistRepository.addItemsToPlaylist(
                id,
                videos.map { PlayableItem(it.id, it.contentUri, it.title, it.folderName, it.contentUri, it.durationMs, MediaType.VIDEO, it.mimeType) }
            )
            message.value = "Created playlist \"${folder.name}\" (${videos.size} videos)"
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
                    message.value = "Renamed to ${res.data}"
                    refreshScan()
                }
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun deleteFile(uri: String) {
        viewModelScope.launch {
            when (val res = mediaRepository.deleteMediaUris(listOf(uri))) {
                is AppResult.Success -> {
                    message.value = if (res.data > 0) "Deleted file" else "Unable to delete file"
                    refreshScan()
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
    var renameTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var renameInput by remember { mutableStateOf("") }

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

    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); viewModel.clearMessage() }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                navigationIcon = {
                    if (state.activeFolder != null || state.safStack.isNotEmpty()) {
                        IconButton(onClick = {
                            if (state.safStack.isNotEmpty()) viewModel.navigateSafUp() else viewModel.closeFolder()
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                title = {
                    Text(
                        text = state.safStack.lastOrNull()?.second
                            ?: state.activeFolder?.name
                            ?: "Folders & Files",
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
                    IconButton(onClick = viewModel::refreshScan) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh folders")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            MediaSearchBar(query = state.query, onQueryChange = viewModel::setQuery, placeholder = "Search folders or files…")

            when {
                state.safStack.isNotEmpty() -> {
                    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                        items(state.safItems, key = { it.uri }) { item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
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
                                    }
                                }
                            }
                        }
                    }
                }

                state.activeFolder != null -> {
                    val folder = state.activeFolder!!
                    val queue = state.folderVideos.map {
                        PlayableItem(it.id, it.contentUri, it.title, it.folderName, it.contentUri, it.durationMs, MediaType.VIDEO, it.mimeType)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = { viewModel.createPlaylistFromFolder(folder, state.folderVideos) },
                            label = { Text("Create Playlist") },
                            leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null, modifier = Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = folder.isExcluded,
                            onClick = { viewModel.toggleExcludeFolder(folder) },
                            label = { Text(if (folder.isExcluded) "Excluded" else "Exclude Folder") }
                        )
                    }
                    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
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
                                onClick = { onPlayMedia(queue.first { it.uri == v.contentUri }, queue) },
                                onLongClick = { renameTarget = v.contentUri to v.fileName; renameInput = v.fileName },
                                onMenuClick = { onOpenVideoInfo(v.contentUri) }
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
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
                                            color = MaterialTheme.colorScheme.surface,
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

                        if (state.folders.isEmpty()) {
                            item {
                                EmptyStateView(
                                    icon = Icons.Rounded.Folder,
                                    title = "No media folders yet",
                                    subtitle = "Tap the folder+ icon to browse Internal Storage or SD card via Storage Access Framework.",
                                    actionLabel = "Browse Storage",
                                    onActionClick = { safLauncher.launch(null) }
                                )
                            }
                        } else {
                            items(state.folders, key = { "${it.id}_${it.path}" }) { folder ->
                                var menuExpanded by remember { mutableStateOf(false) }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                        .clickable { viewModel.openFolder(folder) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Folder,
                                            contentDescription = null,
                                            tint = if (folder.isExcluded) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(34.dp)
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                folder.name + if (folder.isExcluded) " (Excluded)" else "",
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${folder.videoCount} videos • ${folder.audioCount} audio • ${Formatters.formatFileSize(folder.totalSizeBytes)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { menuExpanded = true }) {
                                            Icon(Icons.Rounded.MoreVert, contentDescription = "Folder options")
                                        }
                                        DropdownMenu(menuExpanded, { menuExpanded = false }) {
                                            DropdownMenuItem(
                                                text = { Text(if (folder.isExcluded) "Include in scans" else "Exclude from scans") },
                                                onClick = { viewModel.toggleExcludeFolder(folder); menuExpanded = false }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Share folder path") },
                                                leadingIcon = { Icon(Icons.Rounded.Share, null) },
                                                onClick = {
                                                    val i = Intent(Intent.ACTION_SEND).apply {
                                                        type = "text/plain"
                                                        putExtra(Intent.EXTRA_TEXT, folder.path)
                                                    }
                                                    context.startActivity(Intent.createChooser(i, folder.name))
                                                    menuExpanded = false
                                                }
                                            )
                                        }
                                    }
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
                        viewModel.deleteFile(uri)
                        renameTarget = null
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
