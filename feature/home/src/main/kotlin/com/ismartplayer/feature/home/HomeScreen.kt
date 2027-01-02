package com.ismartplayer.feature.home

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stream
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.designsystem.components.EmptyStateView
import com.ismartplayer.core.designsystem.components.MediaSearchBar
import com.ismartplayer.core.designsystem.components.MultiSelectActionBar
import com.ismartplayer.core.designsystem.components.PermissionBanner
import com.ismartplayer.core.designsystem.components.SectionHeader
import com.ismartplayer.core.designsystem.components.ThemeGalleryPicker
import com.ismartplayer.core.designsystem.components.VideoGridCard
import com.ismartplayer.core.designsystem.components.VideoListRow
import com.ismartplayer.core.designsystem.theme.LiveThemeHeroBanner
import com.ismartplayer.core.designsystem.theme.themeCardBorder
import com.ismartplayer.core.designsystem.theme.themeGlassSurface
import com.ismartplayer.core.permissions.MediaPermissions
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.model.SortOrder
import com.ismartplayer.domain.model.VideoFilter
import com.ismartplayer.domain.model.VideoItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onPlayMedia: (PlayableItem, List<PlayableItem>) -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenMusic: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenContinueWatching: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenNetwork: () -> Unit,
    onOpenPrivateFolder: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenVideoInfo: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var permState by remember { mutableStateOf(MediaPermissions.currentState(context)) }
    var contextVideo by remember { mutableStateOf<VideoItem?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showPlaylistDialog by remember { mutableStateOf(false) }
    var showThemeSheet by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        permState = MediaPermissions.currentState(context)
        if (permState.hasAnyMediaAccess) viewModel.scanMedia()
    }
    val deleteController = com.ismartplayer.core.designsystem.components.rememberMediaDeleteController(
        onComplete = viewModel::handleDeleteCompleted
    )

    LaunchedEffect(Unit) {
        permState = MediaPermissions.currentState(context)
        if (permState.hasAnyMediaAccess && state.recentlyAdded.isEmpty()) {
            viewModel.scanMedia()
        }
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = "iSmartPlayer",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showThemeSheet = true }) {
                        Icon(Icons.Rounded.Palette, contentDescription = "Themes", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = onOpenNetwork) {
                        Icon(Icons.Rounded.Stream, contentDescription = "Network Streams")
                    }
                    IconButton(onClick = { viewModel.scanMedia() }) {
                        if (state.isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh library")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            MultiSelectActionBar(
                selectedCount = state.selectedUris.size,
                onClear = viewModel::clearSelection,
                onSelectAll = viewModel::selectAllVisible,
                onAddToPlaylist = { showPlaylistDialog = true },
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
                        state.recentlyAdded.firstOrNull { it.contentUri == targets.first() }?.fileName ?: "this video"
                    } else {
                        "${targets.size} videos"
                    }
                    deleteController.requestDelete(targets, label)
                }
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                item {
                    MediaSearchBar(
                        query = state.query,
                        onQueryChange = viewModel::setQuery,
                        placeholder = "Search videos, folders, music…",
                        isGridView = state.isGridView,
                        onToggleViewMode = viewModel::toggleViewMode
                    )
                }

                // Live animated theme vibe card
                item {
                    LiveThemeHeroBanner(onOpenThemes = { showThemeSheet = true })
                }

                // Quick action hubs
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item { QuickHubChip("Favorites", Icons.Rounded.Favorite, onOpenFavorites) }
                        item { QuickHubChip("History", Icons.Rounded.History, onOpenHistory) }
                        item { QuickHubChip("Playlists", Icons.Rounded.PlaylistPlay, onOpenPlaylists) }
                        item { QuickHubChip("Network", Icons.Rounded.Stream, onOpenNetwork) }
                        item { QuickHubChip("Private", Icons.Rounded.Lock, onOpenPrivateFolder) }
                        item { QuickHubChip("Downloads", Icons.Rounded.Download, onOpenDownloads) }
                    }
                }

                if (permState.needsVideoPermission || permState.needsAudioPermission) {
                    item {
                        PermissionBanner(
                            title = "Access your media library",
                            description = "iSmartPlayer runs 100% offline. Grant local media permission to browse your videos and music.",
                            buttonLabel = "Allow",
                            onGrantClick = { permissionLauncher.launch(MediaPermissions.allMediaPermissions()) }
                        )
                    }
                }

                // Sort & filter strip
                item {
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
                                            imageVector = if (state.ascending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                            contentDescription = "Sort direction",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                    SortOrder.entries.forEach { order ->
                                        DropdownMenuItem(
                                            text = { Text(order.label) },
                                            onClick = {
                                                if (state.sortOrder == order) viewModel.toggleSortDirection()
                                                else viewModel.setSortOrder(order)
                                                showSortMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        items(VideoFilter.entries) { f ->
                            FilterChip(
                                selected = state.filter == f,
                                onClick = { viewModel.setFilter(f) },
                                label = { Text(f.label) }
                            )
                        }
                    }
                }

                // 1. Continue Watching
                if (state.continueWatching.isNotEmpty()) {
                    item {
                        SectionHeader("Continue Watching", "See All", onOpenContinueWatching)
                    }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(state.continueWatching, key = { it.mediaUri }) { item ->
                                val frac = if (item.durationMs > 0) item.positionMs.toFloat() / item.durationMs else 0f
                                VideoGridCard(
                                    title = item.title,
                                    thumbnailModel = item.mediaUri,
                                    durationMs = item.durationMs,
                                    width = 0,
                                    height = 0,
                                    fileSizeBytes = 0L,
                                    progressFraction = frac,
                                    subtitleInfo = "Resume at ${Formatters.formatDuration(item.positionMs)}",
                                    onClick = {
                                        onPlayMedia(
                                            PlayableItem(
                                                id = item.mediaId,
                                                uri = item.mediaUri,
                                                title = item.title,
                                                durationMs = item.durationMs,
                                                mediaType = item.mediaType,
                                                startPositionMs = item.positionMs
                                            ),
                                            listOf(
                                                PlayableItem(
                                                    id = item.mediaId,
                                                    uri = item.mediaUri,
                                                    title = item.title,
                                                    durationMs = item.durationMs,
                                                    mediaType = item.mediaType,
                                                    startPositionMs = item.positionMs
                                                )
                                            )
                                        )
                                    },
                                    onLongClick = { onOpenVideoInfo(item.mediaUri) },
                                    onMenuClick = { onOpenVideoInfo(item.mediaUri) },
                                    modifier = Modifier.width(208.dp)
                                )
                            }
                        }
                    }
                }

                // 2. Recently Played
                if (state.recentlyPlayed.isNotEmpty()) {
                    item { SectionHeader("Recently Played", "History", onOpenHistory) }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.recentlyPlayed, key = { "hist_${it.mediaUri}" }) { hist ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .width(180.dp)
                                        .clickable {
                                            val playable = PlayableItem(
                                                id = hist.mediaId,
                                                uri = hist.mediaUri,
                                                title = hist.title,
                                                subtitle = hist.subtitle,
                                                durationMs = hist.durationMs,
                                                mediaType = hist.mediaType,
                                                startPositionMs = hist.lastPositionMs
                                            )
                                            onPlayMedia(playable, listOf(playable))
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (hist.mediaType == MediaType.AUDIO) Icons.Rounded.MusicNote else Icons.Rounded.PlayArrow,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(hist.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "Played ${hist.playCount}× • ${Formatters.formatDuration(hist.lastPositionMs)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Recently Added Videos
                item { SectionHeader("Recently Added") }
                if (state.recentlyAdded.isEmpty()) {
                    item {
                        EmptyStateView(
                            icon = Icons.Rounded.VideoLibrary,
                            title = if (permState.needsVideoPermission) "No access to videos yet" else "No videos found",
                            subtitle = "Add videos to your device or tap Refresh to scan MediaStore.",
                            actionLabel = if (permState.needsVideoPermission) "Grant Permission" else "Scan Library",
                            onActionClick = {
                                if (permState.needsVideoPermission) {
                                    permissionLauncher.launch(MediaPermissions.allMediaPermissions())
                                } else {
                                    viewModel.scanMedia()
                                }
                            }
                        )
                    }
                } else if (state.isGridView) {
                    val rows = state.recentlyAdded.chunked(2)
                    items(rows) { pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { video ->
                                VideoGridCard(
                                    title = video.title,
                                    thumbnailModel = video.contentUri,
                                    durationMs = video.durationMs,
                                    width = video.width,
                                    height = video.height,
                                    fileSizeBytes = video.fileSizeBytes,
                                    progressFraction = video.progressFraction,
                                    isFavorite = video.isFavorite,
                                    isSelected = video.contentUri in state.selectedUris,
                                    onClick = {
                                        if (state.selectedUris.isNotEmpty()) viewModel.toggleSelection(video.contentUri)
                                        else {
                                            val queue = state.recentlyAdded.map {
                                                PlayableItem(it.id, it.contentUri, it.title, it.folderName, it.contentUri, it.durationMs, MediaType.VIDEO, it.mimeType)
                                            }
                                            onPlayMedia(queue.first { it.uri == video.contentUri }, queue)
                                        }
                                    },
                                    onLongClick = { viewModel.toggleSelection(video.contentUri) },
                                    onMenuClick = { contextVideo = video },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                } else {
                    items(state.recentlyAdded, key = { it.id }) { video ->
                        VideoListRow(
                            title = video.title,
                            thumbnailModel = video.contentUri,
                            durationMs = video.durationMs,
                            width = video.width,
                            height = video.height,
                            fileSizeBytes = video.fileSizeBytes,
                            mimeLabel = Formatters.extensionOf(video.fileName),
                            progressFraction = video.progressFraction,
                            isFavorite = video.isFavorite,
                            isSelected = video.contentUri in state.selectedUris,
                            onClick = {
                                if (state.selectedUris.isNotEmpty()) viewModel.toggleSelection(video.contentUri)
                                else {
                                    val queue = state.recentlyAdded.map {
                                        PlayableItem(it.id, it.contentUri, it.title, it.folderName, it.contentUri, it.durationMs, MediaType.VIDEO, it.mimeType)
                                    }
                                    onPlayMedia(queue.first { it.uri == video.contentUri }, queue)
                                }
                            },
                            onLongClick = { viewModel.toggleSelection(video.contentUri) },
                            onMenuClick = { contextVideo = video }
                        )
                    }
                }

                // 4. Favorite Videos
                if (state.favoriteVideos.isNotEmpty()) {
                    item { SectionHeader("Favorite Videos", "All", onOpenFavorites) }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.favoriteVideos, key = { "fav_${it.id}" }) { video ->
                                VideoGridCard(
                                    title = video.title,
                                    thumbnailModel = video.contentUri,
                                    durationMs = video.durationMs,
                                    width = video.width,
                                    height = video.height,
                                    fileSizeBytes = video.fileSizeBytes,
                                    progressFraction = video.progressFraction,
                                    isFavorite = true,
                                    onClick = {
                                        val p = PlayableItem(video.id, video.contentUri, video.title, video.folderName, video.contentUri, video.durationMs, MediaType.VIDEO, video.mimeType)
                                        onPlayMedia(p, listOf(p))
                                    },
                                    onLongClick = { contextVideo = video },
                                    onMenuClick = { contextVideo = video },
                                    modifier = Modifier.width(184.dp)
                                )
                            }
                        }
                    }
                }

                // 5. Most Played
                if (state.mostPlayed.isNotEmpty()) {
                    item { SectionHeader("Most Played") }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.mostPlayed, key = { "mp_${it.id}" }) { video ->
                                VideoGridCard(
                                    title = video.title,
                                    thumbnailModel = video.contentUri,
                                    durationMs = video.durationMs,
                                    width = video.width,
                                    height = video.height,
                                    fileSizeBytes = video.fileSizeBytes,
                                    progressFraction = video.progressFraction,
                                    subtitleInfo = "${video.playCount} plays • ${Formatters.formatFileSize(video.fileSizeBytes)}",
                                    onClick = {
                                        val p = PlayableItem(video.id, video.contentUri, video.title, video.folderName, video.contentUri, video.durationMs, MediaType.VIDEO, video.mimeType)
                                        onPlayMedia(p, listOf(p))
                                    },
                                    onLongClick = { contextVideo = video },
                                    onMenuClick = { contextVideo = video },
                                    modifier = Modifier.width(184.dp)
                                )
                            }
                        }
                    }
                }

                // 6. Video Folders
                if (state.folders.isNotEmpty()) {
                    item { SectionHeader("Video Folders") }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.folders, key = { it.id }) { folder ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .width(164.dp)
                                        .clickable { onOpenFolder(folder.id) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                        Column {
                                            Text(folder.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${folder.videoCount} videos",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 7. Music Library Preview
                if (state.musicPreview.isNotEmpty()) {
                    item { SectionHeader("Music Library", "Open", onOpenMusic) }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.musicPreview, key = { it.id }) { song ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .width(176.dp)
                                        .clickable {
                                            val queue = state.musicPreview.map {
                                                PlayableItem(it.id, it.contentUri, it.title, it.artist, it.albumArtUri, it.durationMs, MediaType.AUDIO, it.mimeType)
                                            }
                                            onPlayMedia(queue.first { it.uri == song.contentUri }, queue)
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.secondaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(song.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(song.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 8. Playlists Preview
                if (state.playlists.isNotEmpty()) {
                    item { SectionHeader("Playlists", "Manage", onOpenPlaylists) }
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.playlists, key = { it.id }) { pl ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .width(160.dp)
                                        .clickable(onClick = onOpenPlaylists)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Icon(Icons.Rounded.PlaylistPlay, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.height(4.dp))
                                        Text(pl.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${pl.itemCount} items", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Long-press / overflow context menu sheet
    contextVideo?.let { video ->
        val ctxSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { contextVideo = null }, sheetState = ctxSheetState) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                ContextMenuRow("Play now", Icons.Rounded.PlayArrow) {
                    val p = PlayableItem(video.id, video.contentUri, video.title, video.folderName, video.contentUri, video.durationMs, MediaType.VIDEO, video.mimeType)
                    onPlayMedia(p, listOf(p))
                    contextVideo = null
                }
                ContextMenuRow(if (video.isFavorite) "Remove from Favorites" else "Add to Favorites", Icons.Rounded.Favorite) {
                    viewModel.toggleFavorite(video)
                    contextVideo = null
                }
                ContextMenuRow("Add to Playlist", Icons.Rounded.PlaylistPlay) {
                    viewModel.clearSelection()
                    viewModel.toggleSelection(video.contentUri)
                    showPlaylistDialog = true
                    contextVideo = null
                }
                ContextMenuRow("Video Information", Icons.Rounded.VideoLibrary) {
                    onOpenVideoInfo(video.contentUri)
                    contextVideo = null
                }
                ContextMenuRow("Share", Icons.Rounded.Download) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = video.mimeType
                        putExtra(Intent.EXTRA_STREAM, Uri.parse(video.contentUri))
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, video.title))
                    contextVideo = null
                }
                ContextMenuRow("Move to Private Folder", Icons.Rounded.Lock) {
                    viewModel.clearSelection()
                    viewModel.toggleSelection(video.contentUri)
                    viewModel.moveSelectedToPrivate()
                    contextVideo = null
                }
                ContextMenuRow("Delete", Icons.Rounded.Delete) {
                    contextVideo = null
                    deleteController.requestDelete(video.contentUri, video.fileName.ifBlank { video.title })
                }
            }
        }
    }

    if (showPlaylistDialog) {
        val selectedVideos = state.recentlyAdded.filter { it.contentUri in state.selectedUris }
        AlertDialog(
            onDismissRequest = { showPlaylistDialog = false },
            title = { Text("Add to Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.playlists.forEach { pl ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.addToPlaylist(pl.id, selectedVideos)
                                    showPlaylistDialog = false
                                }
                        ) {
                            Text("${pl.name} (${pl.itemCount})", modifier = Modifier.padding(12.dp))
                        }
                    }
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("New playlist name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createPlaylistAndAdd(newPlaylistName, selectedVideos)
                        newPlaylistName = ""
                        showPlaylistDialog = false
                    }
                ) { Text("Create & Add") }
            },
            dismissButton = {
                TextButton(onClick = { showPlaylistDialog = false }) { Text("Cancel") }
            }
        )
    }
    if (showThemeSheet) {
        val themeSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { showThemeSheet = false }, sheetState = themeSheetState) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Themes & Accent", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                ThemeGalleryPicker(
                    selectedModeName = state.themeMode,
                    selectedAccentName = state.accentPalette,
                    dynamicColorsEnabled = state.dynamicColorsEnabled,
                    onSelectMode = { mode -> viewModel.setThemeMode(mode.name) },
                    onSelectAccent = { pal -> viewModel.setAccentPalette(pal.name) },
                    onSelectModeAndAccent = { mode, pal -> viewModel.setThemeModeAndAccent(mode.name, pal.name) },
                    selectedEffectsLevel = state.themeEffectsLevel,
                    onSelectEffectsLevel = viewModel::setThemeEffectsLevel,
                    onToggleDynamicColors = viewModel::setDynamicColors
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun QuickHubChip(label: String, icon: ImageVector, onClick: () -> Unit) {
    val chipShape = MaterialTheme.shapes.small
    Surface(
        shape = chipShape,
        color = themeGlassSurface(selected = false),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = themeCardBorder(selected = false),
        modifier = Modifier.clip(chipShape).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
        }
    }
}

@Composable
private fun ContextMenuRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
