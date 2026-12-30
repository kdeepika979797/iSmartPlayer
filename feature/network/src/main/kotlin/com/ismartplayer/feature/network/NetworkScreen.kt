package com.ismartplayer.feature.network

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stream
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.common.media.MediaFormats
import com.ismartplayer.core.common.result.AppResult
import com.ismartplayer.core.designsystem.components.EmptyStateView
import com.ismartplayer.domain.model.BrowsedFileItem
import com.ismartplayer.domain.model.MediaType
import com.ismartplayer.domain.model.NetworkServer
import com.ismartplayer.domain.model.NetworkStream
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.domain.repository.MediaDownloadRepository
import com.ismartplayer.domain.repository.NetworkRepository
import com.ismartplayer.domain.repository.PlaylistRepository
import com.ismartplayer.core.common.media.StreamCredentialRegistry
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@UnstableApi
@HiltViewModel
class NetworkViewModel @Inject constructor(
    private val networkRepository: NetworkRepository,
    private val playlistRepository: PlaylistRepository,
    private val mediaDownloadRepository: MediaDownloadRepository
) : ViewModel() {

    val streams: StateFlow<List<NetworkStream>> = networkRepository.observeStreams()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentStreams: StateFlow<List<NetworkStream>> = networkRepository.observeRecentStreams()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val favoriteStreams: StateFlow<List<NetworkStream>> = networkRepository.observeFavoriteStreams()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val servers: StateFlow<List<NetworkServer>> = networkRepository.observeServers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeServer = MutableStateFlow<NetworkServer?>(null)
    val subPathStack = MutableStateFlow<List<String>>(emptyList())
    val browsedItems = MutableStateFlow<List<BrowsedFileItem>>(emptyList())
    val isLoading = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    fun clearMessage() { message.value = null }

    fun validateAndPreparePlayback(
        rawUrl: String,
        title: String,
        username: String?,
        password: String?,
        save: Boolean,
        onReady: (PlayableItem) -> Unit
    ) {
        when (val res = MediaFormats.validateStreamUrl(rawUrl)) {
            is MediaFormats.UrlValidationResult.Invalid -> message.value = res.reason
            is MediaFormats.UrlValidationResult.Valid -> {
                if (!username.isNullOrBlank()) {
                    StreamCredentialRegistry.register(res.normalizedUrl, username, password.orEmpty())
                }
                viewModelScope.launch {
                    if (save) {
                        networkRepository.saveStream(title, res.normalizedUrl, res.protocol, username = username, password = password)
                    }
                    networkRepository.markStreamPlayed(res.normalizedUrl)
                }
                onReady(
                    PlayableItem(
                        id = "stream_${res.normalizedUrl.hashCode()}",
                        uri = res.normalizedUrl,
                        title = title.ifBlank { res.normalizedUrl.substringAfterLast('/').substringBefore('?').ifBlank { res.protocol + " Stream" } },
                        subtitle = res.protocol,
                        mediaType = MediaType.STREAM
                    )
                )
            }
        }
    }

    fun prepareSavedStream(stream: NetworkStream, onReady: (PlayableItem) -> Unit) {
        networkRepository.resolveCredential(stream.credentialKey)?.let { (u, p) ->
            StreamCredentialRegistry.register(stream.url, u, p)
        }
        viewModelScope.launch { networkRepository.markStreamPlayed(stream.url) }
        onReady(
            PlayableItem(
                id = "stream_${stream.id}",
                uri = stream.url,
                title = stream.title,
                subtitle = stream.protocol,
                mediaType = MediaType.STREAM
            )
        )
    }

    fun toggleFavorite(stream: NetworkStream) {
        viewModelScope.launch { networkRepository.toggleStreamFavorite(stream.id, !stream.isFavorite) }
    }

    fun deleteStream(id: Long) {
        viewModelScope.launch { networkRepository.deleteStream(id) }
    }

    fun importRemoteM3u(url: String, username: String?, password: String?) {
        viewModelScope.launch {
            isLoading.value = true
            when (val res = networkRepository.fetchM3uPlaylist(url.trim(), username, password)) {
                is AppResult.Success -> message.value = "Imported ${res.data} stream(s) from M3U playlist"
                is AppResult.Error -> message.value = res.message
            }
            isLoading.value = false
        }
    }

    fun importLocalM3u(name: String, content: String) {
        viewModelScope.launch {
            when (val res = playlistRepository.importM3uToPlaylist(name, content)) {
                is AppResult.Success -> message.value = "Imported local M3U into Playlists"
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun addServer(name: String, protocol: String, host: String, port: Int, sharePath: String, username: String, password: String, useTls: Boolean) {
        viewModelScope.launch {
            val server = NetworkServer(
                name = name,
                protocol = protocol,
                host = host,
                port = port,
                sharePath = sharePath,
                username = username,
                useTls = useTls
            )
            when (val res = networkRepository.saveServer(server, password)) {
                is AppResult.Success -> message.value = "Saved $protocol server \"$name\""
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun deleteServer(id: Long) {
        viewModelScope.launch { networkRepository.deleteServer(id) }
    }

    fun browseServer(server: NetworkServer, subPath: String = "") {
        viewModelScope.launch {
            isLoading.value = true
            activeServer.value = server
            when (val res = networkRepository.browseServer(server, subPath)) {
                is AppResult.Success -> {
                    browsedItems.value = res.data
                    if (subPath.isEmpty()) subPathStack.value = emptyList()
                    else subPathStack.value = subPathStack.value + subPath
                }
                is AppResult.Error -> message.value = res.message
            }
            isLoading.value = false
        }
    }

    fun prepareRemoteFile(server: NetworkServer, item: BrowsedFileItem, onReady: (PlayableItem) -> Unit) {
        networkRepository.resolveCredential(server.credentialKey)?.let { (u, p) ->
            StreamCredentialRegistry.register(item.uri, u, p)
        }
        onReady(
            PlayableItem(
                id = "remote_${item.uri.hashCode()}",
                uri = item.uri,
                title = item.name,
                subtitle = "${server.protocol} • ${server.name}",
                mediaType = if (MediaFormats.isAudioFile(item.name)) MediaType.AUDIO else MediaType.VIDEO,
                mimeType = item.mimeType
            )
        )
    }

    val pendingQualityDownload = MutableStateFlow<Pair<PlayableItem, List<com.ismartplayer.domain.model.StreamQualityOption>>?>(null)

    fun dismissQualityPicker() {
        pendingQualityDownload.value = null
    }

    fun enqueueSelectedQuality(item: PlayableItem, variantUrl: String?) {
        pendingQualityDownload.value = null
        viewModelScope.launch {
            when (val res = mediaDownloadRepository.enqueueDownload(item, variantUrl)) {
                is AppResult.Success -> message.value = "Download started: ${item.title}"
                is AppResult.Error -> message.value = res.message
            }
        }
    }

    fun downloadStream(stream: NetworkStream) {
        networkRepository.resolveCredential(stream.credentialKey)?.let { (u, p) ->
            StreamCredentialRegistry.register(stream.url, u, p)
        }
        val item = PlayableItem(
            id = "stream_${stream.id}",
            uri = stream.url,
            title = stream.title,
            subtitle = stream.protocol,
            mediaType = if (MediaFormats.isAudioFile(stream.url)) MediaType.AUDIO else MediaType.STREAM
        )
        viewModelScope.launch {
            val variants = mediaDownloadRepository.inspectStreamQualities(stream.url, item.mimeType)
            if (variants.size > 1) {
                pendingQualityDownload.value = item to variants
            } else {
                enqueueSelectedQuality(item, variants.firstOrNull()?.url)
            }
        }
    }

    fun downloadRemoteFile(server: NetworkServer, item: BrowsedFileItem) {
        networkRepository.resolveCredential(server.credentialKey)?.let { (u, p) ->
            StreamCredentialRegistry.register(item.uri, u, p)
        }
        val playable = PlayableItem(
            id = "remote_${item.uri.hashCode()}",
            uri = item.uri,
            title = item.name,
            subtitle = "${server.protocol} • ${server.name}",
            mediaType = if (MediaFormats.isAudioFile(item.name)) MediaType.AUDIO else MediaType.VIDEO,
            mimeType = item.mimeType
        )
        enqueueSelectedQuality(playable, null)
    }

    fun closeServerBrowser() {
        val stack = subPathStack.value
        val server = activeServer.value
        if (stack.isNotEmpty() && server != null) {
            val prev = stack.dropLast(1)
            subPathStack.value = prev
            browseServer(server, prev.lastOrNull().orEmpty())
        } else {
            activeServer.value = null
            subPathStack.value = emptyList()
            browsedItems.value = emptyList()
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkScreen(
    onBack: () -> Unit,
    onPlayStream: (PlayableItem) -> Unit,
    viewModel: NetworkViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val streams by viewModel.streams.collectAsStateWithLifecycle()
    val favorites by viewModel.favoriteStreams.collectAsStateWithLifecycle()
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    val activeServer by viewModel.activeServer.collectAsStateWithLifecycle()
    val browsedItems by viewModel.browsedItems.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val msg by viewModel.message.collectAsStateWithLifecycle()
    val pendingQuality by viewModel.pendingQualityDownload.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var pendingDeleteStream by remember { mutableStateOf<com.ismartplayer.domain.model.NetworkStream?>(null) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var urlInput by remember { mutableStateOf("") }
    var titleInput by remember { mutableStateOf("") }
    var userInput by remember { mutableStateOf("") }
    var passInput by remember { mutableStateOf("") }
    var showAuthFields by remember { mutableStateOf(false) }
    var showAddServer by remember { mutableStateOf(false) }

    val m3uPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { content ->
                viewModel.importLocalM3u(uri.lastPathSegment ?: "Network Playlist", content)
            }
        }
    }

    LaunchedEffect(msg) {
        msg?.let { snackbar.showSnackbar(it); viewModel.clearMessage() }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { if (activeServer != null) viewModel.closeServerBrowser() else onBack() }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                title = { Text(activeServer?.name ?: "Network Streams") },
                actions = {
                    IconButton(onClick = { m3uPicker.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Rounded.FileUpload, "Import M3U file")
                    }
                    IconButton(onClick = { showAddServer = true }) {
                        Icon(Icons.Rounded.Add, "Add SMB/WebDAV/FTP server")
                    }
                }
            )
        }
    ) { padding ->
        if (activeServer != null) {
            val server = activeServer!!
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally).padding(20.dp))
                } else {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(browsedItems, key = { it.uri }) { item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (item.isDirectory) {
                                        viewModel.browseServer(server, item.name)
                                    } else {
                                        viewModel.prepareRemoteFile(server, item, onPlayStream)
                                    }
                                }
                            ) {
                                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(if (item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.VideoFile, null, tint = MaterialTheme.colorScheme.primary)
                                    Column(Modifier.weight(1f)) {
                                        Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(if (item.isDirectory) "Folder" else Formatters.formatFileSize(item.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (!item.isDirectory) {
                                        IconButton(onClick = { viewModel.downloadRemoteFile(server, item) }) {
                                            Icon(Icons.Rounded.Download, "Download file", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(padding)) {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(selectedTab == 0, { selectedTab = 0 }, text = { Text("Stream URL") })
                    Tab(selectedTab == 1, { selectedTab = 1 }, text = { Text("Saved") })
                    Tab(selectedTab == 2, { selectedTab = 2 }, text = { Text("Servers") })
                }

                when (selectedTab) {
                    0 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            Text("Play HTTP, HTTPS, HLS (.m3u8), DASH (.mpd), RTSP, SMB, WebDAV or FTP", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = urlInput,
                                onValueChange = { urlInput = it },
                                label = { Text("Stream or M3U Playlist URL") },
                                placeholder = { Text("https://example.com/stream.m3u8") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = titleInput,
                                onValueChange = { titleInput = it },
                                label = { Text("Title (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text("Requires authentication")
                                Switch(checked = showAuthFields, onCheckedChange = { showAuthFields = it })
                            }
                            if (showAuthFields) {
                                OutlinedTextField(userInput, { userInput = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Spacer(Modifier.height(6.dp))
                                OutlinedTextField(passInput, { passInput = it }, label = { Text("Password (stored encrypted)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        viewModel.validateAndPreparePlayback(
                                            urlInput, titleInput,
                                            userInput.takeIf { showAuthFields },
                                            passInput.takeIf { showAuthFields },
                                            save = true,
                                            onReady = onPlayStream
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Play & Save")
                                }
                                OutlinedButton(
                                    onClick = {
                                        viewModel.importRemoteM3u(
                                            urlInput,
                                            userInput.takeIf { showAuthFields },
                                            passInput.takeIf { showAuthFields }
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Import M3U")
                                }
                            }
                        }
                        if (favorites.isNotEmpty()) {
                            item { Text("Favorite Streams", style = MaterialTheme.typography.titleMedium) }
                            items(favorites, key = { "fav_${it.id}" }) { s ->
                                StreamRow(
                                    stream = s,
                                    onPlay = { viewModel.prepareSavedStream(s, onPlayStream) },
                                    onDownload = { viewModel.downloadStream(s) },
                                    onFav = { viewModel.toggleFavorite(s) },
                                    onDelete = { pendingDeleteStream = s }
                                )
                            }
                        }
                    }

                    1 -> if (streams.isEmpty()) {
                        EmptyStateView(Icons.Rounded.Stream, "No saved streams", "Play a URL or import an M3U/M3U8 playlist.")
                    } else {
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(streams, key = { it.id }) { s ->
                                StreamRow(
                                    stream = s,
                                    onPlay = { viewModel.prepareSavedStream(s, onPlayStream) },
                                    onDownload = { viewModel.downloadStream(s) },
                                    onFav = { viewModel.toggleFavorite(s) },
                                    onDelete = { pendingDeleteStream = s }
                                )
                            }
                        }
                    }

                    2 -> if (servers.isEmpty()) {
                        EmptyStateView(
                            Icons.Rounded.Dns,
                            "No network servers configured",
                            "Add SMB, WebDAV, or FTP servers to browse and stream your LAN/NAS media.",
                            actionLabel = "Add Server",
                            onActionClick = { showAddServer = true }
                        )
                    } else {
                        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(servers, key = { it.id }) { server ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth().clickable { viewModel.browseServer(server) }
                                ) {
                                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Rounded.Dns, null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(server.name, style = MaterialTheme.typography.titleMedium)
                                            Text("${server.protocol} • ${server.host}:${server.port}/${server.sharePath}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        IconButton({ viewModel.deleteServer(server.id) }) { Icon(Icons.Rounded.Delete, "Remove") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddServer) {
        var proto by remember { mutableStateOf("SMB") }
        var name by remember { mutableStateOf("") }
        var host by remember { mutableStateOf("") }
        var port by remember { mutableStateOf("445") }
        var share by remember { mutableStateOf("") }
        var user by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        var tls by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { showAddServer = false },
            title = { Text("Add Network Server") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("SMB", "WEBDAV", "FTP").forEach { p ->
                            FilterChip(
                                selected = proto == p,
                                onClick = {
                                    proto = p
                                    port = when (p) { "SMB" -> "445"; "WEBDAV" -> "443"; else -> "21" }
                                },
                                label = { Text(p) }
                            )
                        }
                    }
                    OutlinedTextField(name, { name = it }, label = { Text("Display Name") }, singleLine = true)
                    OutlinedTextField(host, { host = it }, label = { Text("Host / IP") }, singleLine = true)
                    OutlinedTextField(port, { if (it.all(Char::isDigit)) port = it }, label = { Text("Port") }, singleLine = true)
                    OutlinedTextField(share, { share = it }, label = { Text(if (proto == "SMB") "Share Name (e.g. Movies)" else "Base Path") }, singleLine = true)
                    OutlinedTextField(user, { user = it }, label = { Text("Username (optional)") }, singleLine = true)
                    OutlinedTextField(pass, { pass = it }, label = { Text("Password (encrypted)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    if (proto == "WEBDAV") {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Use HTTPS / TLS")
                            Switch(checked = tls, onCheckedChange = { tls = it })
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addServer(name.ifBlank { host }, proto, host, port.toIntOrNull() ?: 445, share, user, pass, tls)
                    showAddServer = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton({ showAddServer = false }) { Text("Cancel") } }
        )
    }

    pendingQuality?.let { (item, options) ->
        AlertDialog(
            onDismissRequest = viewModel::dismissQualityPicker,
            title = { Text("Select Download Quality") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    options.forEach { opt ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.enqueueSelectedQuality(item, opt.url) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(opt.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Icon(Icons.Rounded.Download, null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.enqueueSelectedQuality(item, options.firstOrNull()?.url) }) {
                    Text("Best Quality")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissQualityPicker) { Text("Cancel") }
            }
        )
    }

    pendingDeleteStream?.let { stream ->
        com.ismartplayer.core.designsystem.components.ConfirmDeleteDialog(
            title = "Delete saved stream?",
            message = "Are you sure you want to remove \"${stream.title}\" from saved streams?",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deleteStream(stream.id)
                pendingDeleteStream = null
            },
            onDismiss = { pendingDeleteStream = null }
        )
    }
}

@Composable
private fun StreamRow(
    stream: NetworkStream,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
    onFav: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onPlay)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Stream, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stream.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${stream.protocol} • ${stream.url}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onDownload) {
                Icon(Icons.Rounded.Download, "Download stream", tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onFav) {
                Icon(
                    if (stream.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    "Favorite",
                    tint = if (stream.isFavorite) Color(0xFFFF4D6D) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onDelete) { Icon(Icons.Rounded.Delete, "Delete") }
        }
    }
}
