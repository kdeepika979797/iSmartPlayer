package com.ismartplayer.core.designsystem.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import androidx.compose.material3.FilterChip
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.core.designsystem.theme.AccentPalette
import com.ismartplayer.core.designsystem.theme.AppThemeMode
import com.ismartplayer.core.designsystem.theme.LocalThemeAtmosphere
import com.ismartplayer.core.designsystem.theme.ThemeCardLiveScene
import com.ismartplayer.core.designsystem.theme.themeCardBorder
import com.ismartplayer.core.designsystem.theme.themeGlassSurface

@Composable
fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (actionLabel != null && onActionClick != null) {
            TextButton(
                onClick = onActionClick,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun MediaSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "Search media…",
    isGridView: Boolean? = null,
    onToggleViewMode: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val atmosphere = LocalThemeAtmosphere.current
    val isGlass = atmosphere.mode == AppThemeMode.LIQUID_GLASS
    val searchShape = MaterialTheme.shapes.medium
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            singleLine = true,
            shape = searchShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                focusedContainerColor = themeGlassSurface(selected = false),
                unfocusedContainerColor = themeGlassSurface(selected = false),
                focusedBorderColor = if (isGlass) Color.White.copy(alpha = 0.80f) else MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = if (isGlass) Color.White.copy(alpha = 0.42f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            ),
            modifier = Modifier.weight(1f)
        )
        if (isGridView != null && onToggleViewMode != null) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = themeGlassSurface(selected = false),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = themeCardBorder(selected = false)
            ) {
                IconButton(onClick = onToggleViewMode) {
                    Icon(
                        imageVector = if (isGridView) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                        contentDescription = if (isGridView) "Switch to list view" else "Switch to grid view",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoGridCard(
    title: String,
    thumbnailModel: Any?,
    durationMs: Long,
    width: Int,
    height: Int,
    fileSizeBytes: Long,
    progressFraction: Float,
    isFavorite: Boolean = false,
    isSelected: Boolean = false,
    subtitleInfo: String? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val resolution = Formatters.formatResolutionLabel(width, height)
    val cardShape = MaterialTheme.shapes.medium

    val isGlass = LocalThemeAtmosphere.current.mode == AppThemeMode.LIQUID_GLASS
    Surface(
        modifier = modifier
            .clip(cardShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = cardShape,
        color = themeGlassSurface(selected = isSelected),
        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        border = themeCardBorder(selected = isSelected),
        tonalElevation = if (isGlass) 0.dp else 1.dp
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (thumbnailModel != null) {
                    AsyncImage(
                        model = thumbnailModel,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .size(34.dp)
                            .align(Alignment.Center)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                            )
                        )
                )

                if (resolution.isNotEmpty()) {
                    BadgeChip(
                        text = resolution,
                        backgroundColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                    )
                }

                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(Color.White, CircleShape)
                            .size(20.dp)
                    )
                } else if (isFavorite) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                            .background(Color.Black.copy(alpha = 0.52f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = "Favorite",
                            tint = Color(0xFFFF4D6D),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                if (durationMs > 0L) {
                    BadgeChip(
                        text = Formatters.formatDuration(durationMs),
                        backgroundColor = Color.Black.copy(alpha = 0.78f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                    )
                }

                if (progressFraction > 0.01f) {
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitleInfo ?: Formatters.formatFileSize(fileSizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onMenuClick,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More options",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoListRow(
    title: String,
    thumbnailModel: Any?,
    durationMs: Long,
    width: Int,
    height: Int,
    fileSizeBytes: Long,
    mimeLabel: String,
    progressFraction: Float,
    isFavorite: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val resolution = Formatters.formatResolutionLabel(width, height)
    val rowShape = MaterialTheme.shapes.medium

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(rowShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = rowShape,
        border = themeCardBorder(selected = isSelected),
        color = themeGlassSurface(selected = isSelected),
        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(116.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (thumbnailModel != null) {
                    AsyncImage(
                        model = thumbnailModel,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.VideoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .size(26.dp)
                            .align(Alignment.Center)
                    )
                }
                if (durationMs > 0L) {
                    BadgeChip(
                        text = Formatters.formatDuration(durationMs),
                        backgroundColor = Color.Black.copy(alpha = 0.78f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                    )
                }
                if (progressFraction > 0.01f) {
                    LinearProgressIndicator(
                        progress = { progressFraction.coerceIn(0f, 1f) },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter)
                    )
                }
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(4.dp)
                            .background(Color.White, CircleShape)
                            .size(18.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (resolution.isNotEmpty()) {
                        Text(
                            text = resolution,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    if (mimeLabel.isNotBlank()) {
                        Text(
                            text = mimeLabel.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = Formatters.formatFileSize(fileSizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isFavorite) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = "Favorite",
                            tint = Color(0xFFFF4D6D),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            IconButton(
                onClick = onMenuClick,
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "More options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun BadgeChip(
    text: String,
    backgroundColor: Color,
    contentColor: Color = Color.White,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = backgroundColor,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun MultiSelectActionBar(
    selectedCount: Int,
    onClear: () -> Unit,
    onSelectAll: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onShare: () -> Unit,
    onMoveToPrivate: (() -> Unit)? = null,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = selectedCount > 0, modifier = modifier) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClear, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Cancel selection", modifier = Modifier.size(20.dp))
                }
                Text(
                    text = "$selectedCount selected",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 4.dp)
                )
                Spacer(Modifier.weight(1f))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    TextButton(
                        onClick = onSelectAll,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("All", maxLines = 1)
                    }
                    IconButton(onClick = onAddToPlaylist, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.PlaylistAdd, contentDescription = "Add to playlist", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onShare, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", modifier = Modifier.size(20.dp))
                    }
                    if (onMoveToPrivate != null) {
                        IconButton(onClick = onMoveToPrivate, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Move to Private Folder", modifier = Modifier.size(20.dp))
                        }
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = "Delete",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (actionLabel != null && onActionClick != null) {
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onActionClick,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
fun PermissionBanner(
    title: String,
    description: String,
    buttonLabel: String,
    onGrantClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onGrantClick,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(buttonLabel, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
fun MiniPlayerBar(
    title: String,
    subtitle: String,
    artworkModel: Any?,
    isPlaying: Boolean,
    progressFraction: Float,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val barShape = MaterialTheme.shapes.large
    val isGlass = LocalThemeAtmosphere.current.mode.isGlassStyle
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(barShape)
            .clickable(onClick = onClick),
        shape = barShape,
        color = themeGlassSurface(selected = false),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = themeCardBorder(selected = false),
        tonalElevation = if (isGlass) 0.dp else 6.dp
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    if (artworkModel != null) {
                        AsyncImage(
                            model = artworkModel,
                            contentDescription = title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play"
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = "Next"
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close mini player",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            LinearProgressIndicator(
                progress = { progressFraction.coerceIn(0f, 1f) },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }
    }
}

@Composable
fun ThemeModePreviewCard(
    mode: AppThemeMode,
    accent: AccentPalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sharedPhase: Pair<Float, Float>? = null
) {
    val cardAccent = if (mode.isConceptTheme && mode.defaultAccent != null) mode.defaultAccent!! else accent
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.0f else 0.96f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "themeCardScale"
    )
    val isGlassCard = mode.isGlassStyle
    val isLightGlassCard = isGlassCard && mode.isLightTheme
    val cardShape = if (mode.isConceptTheme) {
        when (mode) {
            AppThemeMode.IOS_LIGHT_GLASS,
            AppThemeMode.IOS_DARK_GLASS -> RoundedCornerShape(20.dp)
            AppThemeMode.CLEAR_GLASS,
            AppThemeMode.VISION_SPATIAL,
            AppThemeMode.SAKURA_GLASS,
            AppThemeMode.LIQUID_GLASS -> RoundedCornerShape(22.dp)
            AppThemeMode.LATVERIA_DOOM -> androidx.compose.foundation.shape.CutCornerShape(12.dp)
            AppThemeMode.SPIDER_VERSE -> androidx.compose.foundation.shape.CutCornerShape(topStart = 4.dp, topEnd = 14.dp, bottomEnd = 4.dp, bottomStart = 14.dp)
            AppThemeMode.BLADE_RUNNER -> androidx.compose.foundation.shape.CutCornerShape(topStart = 12.dp, bottomEnd = 12.dp, topEnd = 3.dp, bottomStart = 3.dp)
            AppThemeMode.GOTHAM_NOIR -> RoundedCornerShape(6.dp)
            AppThemeMode.BRAT_ACID -> RoundedCornerShape(22.dp)
            else -> RoundedCornerShape(16.dp)
        }
    } else {
        RoundedCornerShape(16.dp)
    }

    Surface(
        modifier = modifier
            .width(if (mode.isConceptTheme) 156.dp else 114.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(cardShape)
            .clickable(onClick = onClick),
        shape = cardShape,
        color = when {
            isLightGlassCard -> mode.previewSurface.copy(alpha = 0.88f)
            isGlassCard -> mode.previewBg.copy(alpha = 0.85f)
            else -> mode.previewBg
        },
        contentColor = mode.previewText,
        border = BorderStroke(
            width = if (selected) 2.2.dp else if (isGlassCard) 1.2.dp else 1.dp,
            brush = when {
                isGlassCard -> Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (selected) 0.95f else 0.65f),
                        cardAccent.primary.copy(alpha = if (selected) 0.95f else 0.50f),
                        cardAccent.secondary.copy(alpha = if (selected) 0.95f else 0.50f)
                    )
                )
                selected || mode.isConceptTheme -> Brush.linearGradient(
                    listOf(
                        cardAccent.primary.copy(alpha = if (selected) 1f else 0.55f),
                        cardAccent.secondary.copy(alpha = if (selected) 0.95f else 0.40f)
                    )
                )
                else -> Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                )
            }
        )
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (mode.isConceptTheme) 84.dp else 50.dp)
                    .clip(RoundedCornerShape(if (isGlassCard) 14.dp else 10.dp))
                    .background(mode.previewSurface)
            ) {
                if (mode.isConceptTheme) {
                    // Live mini procedural world running directly inside the card!
                    ThemeCardLiveScene(
                        mode = mode,
                        primary = cardAccent.primary,
                        secondary = cardAccent.secondary,
                        tertiary = cardAccent.tertiary,
                        sharedPhase = sharedPhase,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(mode.previewSurface, mode.auraPrimary.copy(alpha = 0.14f), mode.previewBg)
                                )
                            )
                    )
                }

                // Soft readability scrim at bottom-left
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, mode.previewBg.copy(alpha = if (isGlassCard) 0.52f else 0.78f))
                            )
                        )
                )

                if (mode.vibeTag.isNotBlank() && mode.isConceptTheme) {
                    Surface(
                        color = when {
                            isLightGlassCard -> Color.White.copy(alpha = 0.78f)
                            isGlassCard -> Color.White.copy(alpha = 0.18f)
                            else -> mode.previewBg.copy(alpha = 0.74f)
                        },
                        contentColor = cardAccent.primary,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(
                            0.7.dp,
                            if (isGlassCard) Color.White.copy(alpha = if (isLightGlassCard) 0.9f else 0.65f) else cardAccent.primary.copy(alpha = 0.75f)
                        ),
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    ) {
                        Text(
                            text = mode.vibeTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isGlassCard && !isLightGlassCard) Color.White else cardAccent.primary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(cardAccent.primary, cardAccent.secondary))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = cardAccent.onPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(mode.previewText.copy(alpha = 0.85f))
                        )
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(cardAccent.primary.copy(alpha = 0.80f))
                        )
                    }
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(cardAccent.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected theme",
                            tint = cardAccent.onPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = mode.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) cardAccent.primary else mode.previewText,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = mode.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = mode.previewText.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun AccentColorSwatch(
    palette: AccentPalette,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "swatchScale"
    )
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .then(
                    if (selected) {
                        Modifier.border(2.5.dp, palette.primary, CircleShape)
                    } else {
                        Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    }
                )
                .padding(if (selected) 4.dp else 0.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(palette.primary, palette.secondary))),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected accent",
                    tint = palette.onPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Text(
            text = palette.shortName,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) palette.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
fun ThemeGalleryPicker(
    selectedModeName: String,
    selectedAccentName: String,
    dynamicColorsEnabled: Boolean,
    onSelectMode: (AppThemeMode) -> Unit,
    onSelectAccent: (AccentPalette) -> Unit,
    onToggleDynamicColors: (Boolean) -> Unit,
    onSelectModeAndAccent: ((AppThemeMode, AccentPalette) -> Unit)? = null,
    selectedEffectsLevel: String = "CINEMATIC",
    onSelectEffectsLevel: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val activeAccent = runCatching { AccentPalette.valueOf(selectedAccentName) }
        .getOrDefault(AccentPalette.ELECTRIC_VIOLET)
    val conceptModes = AppThemeMode.entries.filter { it.isConceptTheme }
    val classicModes = AppThemeMode.entries.filterNot { it.isConceptTheme }
    val sharedPhase = com.ismartplayer.core.designsystem.theme.rememberThemePhase()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "Living Glass, iOS & Concept Themes",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(conceptModes, key = { it.name }) { mode ->
                ThemeModePreviewCard(
                    mode = mode,
                    accent = activeAccent,
                    selected = selectedModeName == mode.name,
                    sharedPhase = sharedPhase,
                    onClick = {
                        val paired = mode.defaultAccent
                        if (paired != null && onSelectModeAndAccent != null) {
                            onSelectModeAndAccent(mode, paired)
                        } else {
                            onSelectMode(mode)
                            if (paired != null) onSelectAccent(paired)
                        }
                    }
                )
            }
        }
        if (onSelectEffectsLevel != null) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    Text(
                        text = "Live FX",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }
                items(listOf("CINEMATIC" to "Full Aura", "SUBTLE" to "Subtle", "OFF" to "Off")) { (key, label) ->
                    FilterChip(
                        selected = selectedEffectsLevel == key,
                        onClick = { onSelectEffectsLevel(key) },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }
        }
        Text(
            text = "Classic Modes",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(classicModes) { mode ->
                ThemeModePreviewCard(
                    mode = mode,
                    accent = activeAccent,
                    selected = selectedModeName == mode.name,
                    onClick = { onSelectMode(mode) }
                )
            }
        }
        Text(
            text = "Accent Mix & Match",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(AccentPalette.entries) { palette ->
                AccentColorSwatch(
                    palette = palette,
                    selected = selectedAccentName == palette.name,
                    onClick = { onSelectAccent(palette) }
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Dynamic Material You Colors", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Use wallpaper colors on Android 12+",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = dynamicColorsEnabled, onCheckedChange = onToggleDynamicColors)
        }
    }
}
