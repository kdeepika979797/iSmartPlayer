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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.ismartplayer.core.designsystem.theme.themeCardBorder
import com.ismartplayer.core.designsystem.theme.themeGlassSurface
import com.ismartplayer.playback.lyrics.LyricsTrack
import java.util.Locale

@Composable
fun LyricsPanel(
    lyrics: LyricsTrack?,
    activeLineIndex: Int,
    offsetMs: Long,
    isLoading: Boolean,
    errorMessage: String?,
    onSeekToMs: (Long) -> Unit,
    onPickFile: () -> Unit,
    onFetchOnline: () -> Unit,
    onReloadOffline: () -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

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
                    IconButton(onClick = onPickFile, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Load .lrc or .txt file",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onFetchOnline, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDownload,
                            contentDescription = "Search online on LRCLIB",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onReloadOffline, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reload local lyrics",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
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
                        onClick = { onAdjustOffset(-500L) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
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
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                    ) {
                        Text("+0.5s", style = MaterialTheme.typography.labelSmall)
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
                    isLoading -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                            Text(
                                text = "Loading lyrics…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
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
                            modifier = Modifier.padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lyrics,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.size(38.dp)
                            )
                            Text(
                                text = errorMessage ?: "No embedded or local .lrc lyrics found.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(2.dp))
                            OutlinedButton(
                                onClick = onFetchOnline,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Search Online (LRCLIB)", maxLines = 1)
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
}
