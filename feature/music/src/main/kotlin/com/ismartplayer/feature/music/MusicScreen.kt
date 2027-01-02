package com.ismartplayer.feature.music

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.designsystem.components.EmptyStateView
import com.ismartplayer.core.designsystem.components.MediaSearchBar
import com.ismartplayer.core.designsystem.components.PermissionBanner
import com.ismartplayer.core.designsystem.theme.themeCardBorder
import com.ismartplayer.core.designsystem.theme.themeGlassSurface
import com.ismartplayer.core.permissions.MediaPermissions
import com.ismartplayer.domain.model.AlbumGroup
import com.ismartplayer.domain.model.ArtistGroup
import com.ismartplayer.domain.model.AudioItem
import com.ismartplayer.domain.model.GenreGroup
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.model.PlaybackHistoryItem
import com.ismartplayer.domain.model.Playlist
import com.ismartplayer.domain.model.RepeatModeOption
import com.ismartplayer.domain.repository.LibraryStateRepository
import com.ismartplayer.domain.repository.MediaRepository
import com.ismartplayer.domain.repository.MusicRepository
import com.ismartplayer.domain.repository.PlaylistRepository
import com.ismartplayer.domain.repository.SettingsRepository
import com.ismartplayer.playback.controller.PlaybackEngineHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MusicUiState(
    val query: String = "",
    val songs: List<AudioItem> = emptyList(),
    val albums: List<AlbumGroup> = emptyList(),
    val artists: List<ArtistGroup> = emptyList(),
    val genres: List<GenreGroup> = emptyList(),
    val recentAudio: List<PlaybackHistoryItem> = emptyList(),
    val favoriteSongs: List<AudioItem> = emptyList(),
    val playlists: List<Playlist> = emptyList()
)

@UnstableApi
@HiltViewModel
class MusicViewModel @Inject constructor(
    private val musicRepository: MusicRepository,
    private val mediaRepository: MediaRepository,
    private val playlistRepository: PlaylistRepository,
    private val libraryStateRepository: LibraryStateRepository,
    private val settingsRepository: SettingsRepository,
    val engineHolder: PlaybackEngineHolder
) : ViewModel() {

    private val query = MutableStateFlow("")

    val uiState: StateFlow<MusicUiState> = combine(
        query,
        musicRepository.observeAllSongs(),
        musicRepository.observeAlbums(),
        musicRepository.observeArtists(),
        combine(
            musicRepository.observeGenres(),
            libraryStateRepository.observeHistory(40),
            playlistRepository.observePlaylists()
        ) { genres, history, playlists -> Triple(genres, history, playlists) }
    ) { q, songs, albums, artists, extra ->
        val filteredSongs = if (q.isBlank()) songs else songs.filter {
            it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
        }
        MusicUiState(
            query = q,
            songs = filteredSongs,
            albums = albums.filter { q.isBlank() || it.name.contains(q, true) || it.artist.contains(q, true) },
            artists = artists.filter { q.isBlank() || it.name.contains(q, true) },
            genres = extra.first.filter { q.isBlank() || it.name.contains(q, true) },
            recentAudio = extra.second.filter { it.mediaType == MediaType.AUDIO },
            favoriteSongs = filteredSongs.filter { it.isFavorite },
            playlists = extra.third
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), MusicUiState())

    fun setQuery(q: String) { query.value = q }

    fun scan() {
        viewModelScope.launch {
            val prefs = settingsRepository.preferences.first()
            mediaRepository.scanDeviceMedia(prefs.showHiddenFolders)
        }
    }

    fun playSong(song: AudioItem, list: List<AudioItem>) {
        val queue = list.map { it.toPlayable() }
        engineHolder.playItem(song.toPlayable(), queue)
    }

    fun toggleFavorite(song: AudioItem) {
        viewModelScope.launch { libraryStateRepository.toggleFavorite(song.toPlayable()) }
    }

    fun toggleCurrentFavorite() {
        val current = engineHolder.uiState.value.currentItem ?: return
        viewModelScope.launch { libraryStateRepository.toggleFavorite(current) }
    }

    fun saveQueueAsPlaylist(name: String) {
        val q = engineHolder.uiState.value.queue
        if (q.isEmpty()) return
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(name.ifBlank { "Music Queue" }, mediaType = "AUDIO")
            playlistRepository.addItemsToPlaylist(id, q)
        }
    }

    private fun AudioItem.toPlayable(): PlayableItem = PlayableItem(
        id = id,
        uri = contentUri,
        title = title,
        subtitle = "$artist • $album",
        artworkUri = albumArtUri,
        durationMs = durationMs,
        mediaType = MediaType.AUDIO,
        mimeType = mimeType
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicScreen(
    onOpenMusicPlayer: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenEqualizer: () -> Unit,
    viewModel: MusicViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var permState by remember { mutableStateOf(MediaPermissions.currentState(context)) }
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Songs", "Albums", "Artists", "Genres", "Folders", "Playlists", "Recent", "Favorites")

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permState = MediaPermissions.currentState(context)
        if (permState.hasAudioAccess) viewModel.scan()
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Music Library") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                actions = {
                    IconButton(onClick = onOpenEqualizer) {
                        Icon(Icons.Rounded.Equalizer, contentDescription = "Equalizer")
                    }
                    IconButton(onClick = viewModel::scan) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Rescan music")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            MediaSearchBar(query = state.query, onQueryChange = viewModel::setQuery, placeholder = "Search songs, albums, artists…")

            ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label) }
                    )
                }
            }

            if (permState.needsAudioPermission) {
                PermissionBanner(
                    title = "Grant audio permission",
                    description = "Allow access to play music stored on your device.",
                    buttonLabel = "Allow",
                    onGrantClick = { permLauncher.launch(MediaPermissions.audioPermissions()) }
                )
            }

            when (selectedTab) {
                0 -> SongList(state.songs, { viewModel.playSong(it, state.songs); onOpenMusicPlayer() }, viewModel::toggleFavorite)
                1 -> LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
                    items(state.albums) { album ->
                        GroupRow(Icons.Rounded.Album, album.name, "${album.artist} • ${album.trackCount} tracks") {
                            val tracks = state.songs.filter { it.album == album.name }
                            if (tracks.isNotEmpty()) { viewModel.playSong(tracks.first(), tracks); onOpenMusicPlayer() }
                        }
                    }
                }
                2 -> LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
                    items(state.artists) { artist ->
                        GroupRow(Icons.Rounded.Person, artist.name, "${artist.albumCount} albums • ${artist.trackCount} tracks") {
                            val tracks = state.songs.filter { it.artist == artist.name }
                            if (tracks.isNotEmpty()) { viewModel.playSong(tracks.first(), tracks); onOpenMusicPlayer() }
                        }
                    }
                }
                3 -> LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
                    items(state.genres) { g ->
                        GroupRow(Icons.Rounded.MusicNote, g.name, "${g.trackCount} tracks") {
                            val tracks = state.songs.filter { it.genre == g.name }
                            if (tracks.isNotEmpty()) { viewModel.playSong(tracks.first(), tracks); onOpenMusicPlayer() }
                        }
                    }
                }
                4 -> {
                    val grouped = state.songs.groupBy { it.folderName }
                    LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
                        items(grouped.entries.toList()) { (folder, list) ->
                            GroupRow(Icons.Rounded.Folder, folder, "${list.size} audio files") {
                                if (list.isNotEmpty()) { viewModel.playSong(list.first(), list); onOpenMusicPlayer() }
                            }
                        }
                    }
                }
                5 -> LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
                    items(state.playlists) { pl ->
                        GroupRow(Icons.AutoMirrored.Rounded.QueueMusic, pl.name, "${pl.itemCount} items", onOpenPlaylists)
                    }
                }
                6 -> LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
                    items(state.recentAudio) { hist ->
                        GroupRow(Icons.Rounded.MusicNote, hist.title, "${hist.subtitle} • ${Formatters.formatDuration(hist.durationMs)}") {
                            val p = PlayableItem(hist.mediaId, hist.mediaUri, hist.title, hist.subtitle, durationMs = hist.durationMs, mediaType = MediaType.AUDIO)
                            viewModel.engineHolder.playItem(p)
                            onOpenMusicPlayer()
                        }
                    }
                }
                7 -> SongList(state.favoriteSongs, { viewModel.playSong(it, state.favoriteSongs); onOpenMusicPlayer() }, viewModel::toggleFavorite)
            }
        }
    }
}

@Composable
private fun SongList(
    songs: List<AudioItem>,
    onPlay: (AudioItem) -> Unit,
    onFavorite: (AudioItem) -> Unit
) {
    if (songs.isEmpty()) {
        EmptyStateView(
            icon = Icons.Rounded.MusicNote,
            title = "No songs found",
            subtitle = "Add audio files or refresh your library scan."
        )
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 100.dp)) {
        items(songs, key = { it.id }) { song ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable { onPlay(song) }
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        if (song.albumArtUri.isNotBlank()) {
                            AsyncImage(
                                model = song.albumArtUri,
                                contentDescription = song.album,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.secondary)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${song.artist} • ${Formatters.formatDuration(song.durationMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onFavorite(song) }) {
                        Icon(
                            if (song.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (song.isFavorite) Color(0xFFFF4D6D) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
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
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerScreen(
    onBack: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    viewModel: MusicViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.engineHolder.uiState.collectAsStateWithLifecycle()
    val current = state.currentItem
    var showQueue by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val coroutineScope = rememberCoroutineScope()
    val showLyrics = pagerState.currentPage == 1

    val lyricsPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val displayName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()
            viewModel.engineHolder.loadExternalLyricsUri(uri, displayName)
            coroutineScope.launch { pagerState.animateScrollToPage(1) }
        }
    }

    LaunchedEffect(current?.uri) {
        if (current != null) {
            viewModel.engineHolder.loadLyricsForCurrent(force = false)
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                },
                title = { Text("Now Playing", style = MaterialTheme.typography.titleMedium) },
                actions = {
                    IconButton(onClick = {
                        val target = if (pagerState.currentPage == 1) 0 else 1
                        coroutineScope.launch { pagerState.animateScrollToPage(target) }
                    }) {
                        Icon(
                            Icons.Rounded.Lyrics,
                            "Lyrics",
                            tint = if (showLyrics || state.lyrics != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                    IconButton(onClick = onOpenSleepTimer) { Icon(Icons.Rounded.Bedtime, "Sleep Timer") }
                    IconButton(onClick = onOpenEqualizer) { Icon(Icons.Rounded.Equalizer, "Equalizer") }
                    IconButton(onClick = { showQueue = true }) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Queue") }
                }
            )
        }
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val isLandscape = maxWidth > maxHeight || maxHeight < 520.dp

            val pagerContent: @Composable (Modifier) -> Unit = { pagerMod ->
                Column(
                    modifier = pagerMod,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalPager(
                        state = pagerState,
                        pageSpacing = 16.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) { page ->
                        if (page == 1) {
                            val artistHint = remember(current?.subtitle) {
                                com.ismartplayer.playback.lyrics.LyricsLoader.parseArtistAndAlbum(current?.subtitle).first
                            }
                            LyricsPanel(
                                currentTitle = current?.title.orEmpty(),
                                currentArtistHint = artistHint,
                                lyrics = state.lyrics,
                                activeLineIndex = state.activeLyricIndex,
                                offsetMs = state.lyricsOffsetMs,
                                isLoading = state.lyricsLoading,
                                errorMessage = state.lyricsError,
                                isSearching = state.lyricsSearching,
                                searchResults = state.lyricsSearchResults,
                                searchError = state.lyricsSearchError,
                                onSeekToMs = { viewModel.engineHolder.seekTo(it) },
                                onPickFile = {
                                    lyricsPickerLauncher.launch(arrayOf("text/*", "application/octet-stream"))
                                },
                                onFetchOnline = viewModel.engineHolder::fetchLyricsOnline,
                                onSearchOnline = viewModel.engineHolder::searchLyricsOnline,
                                onSelectCandidate = viewModel.engineHolder::selectLyricsCandidate,
                                onClearSearch = viewModel.engineHolder::clearLyricsSearch,
                                onReloadOffline = { viewModel.engineHolder.loadLyricsForCurrent(force = true) },
                                onRemoveLyrics = viewModel.engineHolder::removeLyrics,
                                onAdjustOffset = viewModel.engineHolder::adjustLyricsOffset,
                                onResetOffset = viewModel.engineHolder::resetLyricsOffset,
                                onGenerateAiLyrics = { viewModel.engineHolder.generateAiLyricsForCurrent() },
                                aiGenerating = state.asrGeneration.generating,
                                aiProgress = state.asrGeneration.progress,
                                aiStatus = state.asrGeneration.statusMessage,
                                onCancelAi = viewModel.engineHolder::cancelAsrGeneration,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(if (isLandscape) 0.92f else 0.88f)
                                        .aspectRatio(1f)
                                        .clip(MaterialTheme.shapes.extraLarge)
                                        .clickable {
                                            coroutineScope.launch { pagerState.animateScrollToPage(1) }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    DefaultMusicArtwork(
                                        isPlaying = state.isPlaying,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (!current?.artworkUri.isNullOrBlank()) {
                                        AsyncImage(
                                            model = current?.artworkUri,
                                            contentDescription = current?.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Swipe indicator pill (Artwork ↔ Lyrics)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(2) { index ->
                            val active = pagerState.currentPage == index
                            val dotWidth by animateDpAsState(if (active) 20.dp else 6.dp, label = "pagerDotW")
                            Box(
                                modifier = Modifier
                                    .height(6.dp)
                                    .width(dotWidth)
                                    .clip(CircleShape)
                                    .background(
                                        if (active) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                    )
                                    .clickable {
                                        coroutineScope.launch { pagerState.animateScrollToPage(index) }
                                    }
                            )
                        }
                    }
                }
            }

            val controlsContent: @Composable (Modifier) -> Unit = { ctrlMod ->
                Column(
                    modifier = ctrlMod,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (isLandscape) 6.dp else 10.dp, Alignment.CenterVertically)
                ) {
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            current?.title ?: "Nothing playing",
                            style = if (isLandscape) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = if (isLandscape) 2 else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(if (isLandscape) 2.dp else 4.dp))
                        Text(
                            current?.subtitle.orEmpty().ifBlank { "iSmartPlayer Audio Engine" },
                            style = if (isLandscape) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!showLyrics && state.lyrics != null) {
                            val previewLine = when {
                                state.lyrics!!.isSynced && state.activeLyricIndex in state.lyrics!!.lines.indices ->
                                    state.lyrics!!.lines[state.activeLyricIndex].text.ifBlank { "♪  ♪  ♪" }
                                state.lyrics!!.lines.isNotEmpty() ->
                                    state.lyrics!!.lines.firstOrNull { it.text.isNotBlank() }?.text ?: "Swipe for lyrics"
                                else -> "Swipe for lyrics"
                            }
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = themeGlassSurface(selected = false),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                border = themeCardBorder(selected = false),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        coroutineScope.launch { pagerState.animateScrollToPage(1) }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Lyrics,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = previewLine,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        val maxDur = state.durationMs.coerceAtLeast(1L).toFloat()
                        Slider(
                            value = state.positionMs.coerceIn(0L, state.durationMs.coerceAtLeast(1L)).toFloat(),
                            onValueChange = { viewModel.engineHolder.seekTo(it.toLong()) },
                            valueRange = 0f..maxDur
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(Formatters.formatDuration(state.positionMs), style = MaterialTheme.typography.labelMedium)
                            Text(Formatters.formatDuration(state.durationMs), style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = viewModel.engineHolder::toggleShuffle) {
                            Icon(
                                Icons.Rounded.Shuffle,
                                "Shuffle",
                                tint = if (state.shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = viewModel.engineHolder::previous, modifier = Modifier.size(if (isLandscape) 44.dp else 52.dp)) {
                            Icon(Icons.Rounded.SkipPrevious, "Previous", modifier = Modifier.size(if (isLandscape) 28.dp else 34.dp))
                        }
                        FilledIconButton(
                            onClick = viewModel.engineHolder::togglePlayPause,
                            shape = CircleShape,
                            modifier = Modifier.size(if (isLandscape) 58.dp else 72.dp)
                        ) {
                            Icon(
                                if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                "Play or pause",
                                modifier = Modifier.size(if (isLandscape) 30.dp else 38.dp)
                            )
                        }
                        IconButton(onClick = viewModel.engineHolder::next, modifier = Modifier.size(if (isLandscape) 44.dp else 52.dp)) {
                            Icon(Icons.Rounded.SkipNext, "Next", modifier = Modifier.size(if (isLandscape) 28.dp else 34.dp))
                        }
                        IconButton(onClick = viewModel.engineHolder::cycleRepeatMode) {
                            Icon(
                                if (state.repeatMode == RepeatModeOption.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                                "Repeat",
                                tint = if (state.repeatMode != RepeatModeOption.OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        IconButton(onClick = viewModel::toggleCurrentFavorite) {
                            Icon(Icons.Rounded.FavoriteBorder, "Favorite")
                        }
                        if (state.sleepTimerRemainingMs > 0L) {
                            Text(
                                "Sleep: ${Formatters.formatDuration(state.sleepTimerRemainingMs)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                        IconButton(onClick = { viewModel.saveQueueAsPlaylist("Saved Queue") }) {
                            Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Save queue")
                        }
                    }
                }
            }

            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    pagerContent(Modifier.weight(0.46f).fillMaxHeight())
                    controlsContent(
                        Modifier
                            .weight(0.54f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 4.dp)
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pagerContent(Modifier.fillMaxWidth().weight(1f))
                    controlsContent(Modifier.fillMaxWidth())
                }
            }
        }
    }

    if (showQueue) {
        val queueSheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val maxQueueHeight = (LocalConfiguration.current.screenHeightDp * 0.54f).coerceIn(160f, 340f).dp
        ModalBottomSheet(onDismissRequest = { showQueue = false }, sheetState = queueSheetState) {
            Column(Modifier.padding(bottom = 24.dp)) {
                Text("Up Next (${state.queue.size})", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
                LazyColumn(modifier = Modifier.heightIn(max = maxQueueHeight)) {
                    items(state.queue.size) { index ->
                        val item = state.queue[index]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.engineHolder.playQueue(state.queue, index) }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.title,
                                    color = if (index == state.currentIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(item.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            if (index > 0) {
                                IconButton(onClick = { viewModel.engineHolder.moveQueueItem(index, index - 1) }) {
                                    Icon(Icons.Rounded.ArrowUpward, "Move up", modifier = Modifier.size(18.dp))
                                }
                            }
                            if (index < state.queue.lastIndex) {
                                IconButton(onClick = { viewModel.engineHolder.moveQueueItem(index, index + 1) }) {
                                    Icon(Icons.Rounded.ArrowDownward, "Move down", modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(onClick = { viewModel.engineHolder.removeFromQueue(index) }) {
                                Icon(Icons.Rounded.Delete, "Remove", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
