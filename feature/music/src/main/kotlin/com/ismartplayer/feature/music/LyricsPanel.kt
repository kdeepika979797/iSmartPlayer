package com.ismartplayer.feature.music

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.designsystem.theme.themeCardBorder
import com.ismartplayer.core.designsystem.theme.themeGlassSurface
import com.ismartplayer.playback.lyrics.LrclibClient
import com.ismartplayer.playback.lyrics.LyricsCandidate
import com.ismartplayer.playback.lyrics.LyricsTrack
import java.util.Locale

@Composable
fun LyricsPanel(
    currentTitle: String,
    currentArtistHint: String?,
    lyrics: LyricsTrack?,
    activeLineIndex: Int,
    offsetMs: Long,
    isLoading: Boolean,
    errorMessage: String?,
    isSearching: Boolean,
    searchResults: List<LyricsCandidate>,
    searchError: String?,
    onSeekToMs: (Long) -> Unit,
    onPickFile: () -> Unit,
    onFetchOnline: () -> Unit,
    onSearchOnline: (title: String, artist: String) -> Unit,
    onSelectCandidate: (LyricsCandidate) -> Unit,
    onClearSearch: () -> Unit,
    onReloadOffline: () -> Unit,
    onRemoveLyrics: () -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onGenerateAiLyrics: (() -> Unit)? = null,
    aiGenerating: Boolean = false,
    aiProgress: Float = 0f,
    aiStatus: String? = null,
    onCancelAi: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var showSearchDialog by remember { mutableStateOf(false) }

    LaunchedEffect(activeLineIndex, lyrics?.isSynced) {
        if (lyrics?.isSynced == true && activeLineIndex in lyrics.lines.indices) {
            listState.animateScrollToItem((activeLineIndex - 2).coerceAtLeast(0))
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        shape = MaterialTheme.shapes.extraLarge,
        color = themeGlassSurface(selected = false),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = themeCardBorder(selected = false)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header with source pill & quick actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = when {
                            lyrics == null -> "Lyrics"
                            lyrics.isSynced -> "Synced • ${lyrics.sourceLabel}"
                            else -> "Unsynced • ${lyrics.sourceLabel}"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showSearchDialog = true }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search LRCLIB manually",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onPickFile, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Load .lrc or .txt file",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onFetchOnline, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDownload,
                            contentDescription = "Quick download from LRCLIB",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onReloadOffline, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reload local lyrics",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (lyrics != null) {
                        IconButton(onClick = onRemoveLyrics, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove lyrics",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Show inline error banner even if previous lyrics remain displayed
            if (errorMessage != null && lyrics != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Timing nudge bar for synced lyrics
            if (lyrics?.isSynced == true) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    TextButton(
                        onClick = { onAdjustOffset(-1000L) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("-1s", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(
                        onClick = { onAdjustOffset(-500L) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("-0.5s", style = MaterialTheme.typography.labelSmall)
                    }
                    val offsetSec = String.format(Locale.US, "%+.1fs", offsetMs / 1000.0)
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (offsetMs != 0L) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.08f),
                        contentColor = if (offsetMs != 0L) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onResetOffset)
                    ) {
                        Text(
                            text = if (offsetMs == 0L) "Sync 0.0s" else "Sync $offsetSec",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                        )
                    }
                    TextButton(
                        onClick = { onAdjustOffset(500L) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("+0.5s", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(
                        onClick = { onAdjustOffset(1000L) },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("+1s", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            // Lyrics body
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isLoading || aiGenerating -> {
                        Column(
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 24.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                            Text(
                                text = if (aiGenerating) {
                                    aiStatus ?: "Generating offline lyrics (Beta)…"
                                } else {
                                    "Searching lyrics…"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            if (aiGenerating) {
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { aiProgress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(0.75f)
                                )
                                if (onCancelAi != null) {
                                    TextButton(onClick = onCancelAi) {
                                        Text("Cancel")
                                    }
                                }
                            }
                        }
                    }

                    lyrics != null && lyrics.lines.isNotEmpty() -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 36.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(lyrics.lines) { idx, line ->
                                val isActive = lyrics.isSynced && idx == activeLineIndex
                                val isPast = lyrics.isSynced && activeLineIndex >= 0 && idx < activeLineIndex
                                val displayText = line.text.ifBlank { "♪  ♪  ♪" }
                                val targetColor = when {
                                    isActive -> MaterialTheme.colorScheme.primary
                                    !lyrics.isSynced -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f)
                                    isPast -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
                                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f)
                                }
                                val animColor by animateColorAsState(targetColor, label = "lyricColor")
                                val animScale by animateFloatAsState(
                                    targetValue = if (isActive) 1.03f else 1.0f,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    label = "lyricScale"
                                )
                                val canSeek = lyrics.isSynced && line.timeMs != null
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                                    contentColor = animColor,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            scaleX = animScale
                                            scaleY = animScale
                                        }
                                        .clip(RoundedCornerShape(12.dp))
                                        .then(
                                            if (canSeek) Modifier.clickable { onSeekToMs(line.timeMs!!) } else Modifier
                                        )
                                ) {
                                    Text(
                                        text = displayText,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontSize = if (isActive) 18.sp else 15.sp,
                                            lineHeight = if (isActive) 24.sp else 21.sp,
                                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = animColor,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        Column(
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 24.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lyrics,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = errorMessage ?: "No embedded or local .lrc lyrics found.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(2.dp))
                            OutlinedButton(
                                onClick = { showSearchDialog = true },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Search Lyrics (LRCLIB)", maxLines = 1)
                            }
                            if (onGenerateAiLyrics != null) {
                                TextButton(onClick = onGenerateAiLyrics) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lyrics,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Generate Offline Lyrics (Beta)", maxLines = 1)
                                }
                                Text(
                                    text = "Uses TinyASR (speech-trained; best for clear vocals or acoustic tracks).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    textAlign = TextAlign.Center
                                )
                            }
                            TextButton(onClick = onPickFile) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Load .lrc / .txt", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSearchDialog) {
        var titleInput by remember(currentTitle) { mutableStateOf(LrclibClient.cleanQuery(currentTitle)) }
        var artistInput by remember(currentArtistHint) { mutableStateOf(currentArtistHint.orEmpty()) }

        AlertDialog(
            onDismissRequest = {
                showSearchDialog = false
                onClearSearch()
            },
            title = { Text("Search LRCLIB Lyrics") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Song Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = artistInput,
                        onValueChange = { artistInput = it },
                        label = { Text("Artist (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    when {
                        isSearching -> {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Searching lrclib.net…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        searchError != null -> {
                            Text(
                                text = searchError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        searchResults.isNotEmpty() -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(searchResults) { candidate ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                onSelectCandidate(candidate)
                                                showSearchDialog = false
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                Text(
                                                    text = candidate.trackName,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val meta = listOfNotNull(
                                                    candidate.artistName.takeIf { it.isNotBlank() },
                                                    candidate.albumName.takeIf { it.isNotBlank() },
                                                    candidate.durationSec?.let { Formatters.formatDuration(it * 1000L) }
                                                ).joinToString(" • ")
                                                Text(
                                                    text = meta,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = if (candidate.track.isSynced) "SYNC" else "TXT",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (candidate.track.isSynced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { onSearchOnline(titleInput, artistInput) }) {
                    Text("Search")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showSearchDialog = false
                    onClearSearch()
                }) {
                    Text("Close")
                }
            }
        )
    }
}
