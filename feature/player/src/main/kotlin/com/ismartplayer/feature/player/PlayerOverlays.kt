package com.ismartplayer.feature.player

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ismartplayer.core.common.format.Formatters
import com.ismartplayer.domain.model.PlayableItem
import com.ismartplayer.playback.subtitle.StyledAssCue
import kotlin.math.roundToInt

/**
 * Un-zoomed Compose overlay for both styled ASS/SSA cues and parsed SRT/VTT cues.
 * When `useUserStyle` is true (SRT/VTT), user Subtitle Settings (size, color, background,
 * font family, outline/shadow, bottom position) are applied while preserving inline HTML tags.
 */
@Composable
fun AssSubtitleOverlay(
    cues: List<StyledAssCue>,
    fontSizeScale: Float = 1f,
    useUserStyle: Boolean = false,
    userTextColor: Color = Color.White,
    userBgColor: Color = Color(0x66000000),
    userFontFamily: FontFamily = FontFamily.SansSerif,
    userFontSizeSp: Float = 18f,
    userOutlineEnabled: Boolean = true,
    userShadowEnabled: Boolean = true,
    userBottomPositionFraction: Float = 0.08f,
    modifier: Modifier = Modifier
) {
    if (cues.isEmpty()) return
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val containerHeightDp = maxHeight

        cues.forEach { cue ->
            val annotated = buildAnnotatedString {
                cue.spans.forEach { span ->
                    val deco = when {
                        span.underline && span.strikeOut -> TextDecoration.combine(
                            listOf(TextDecoration.Underline, TextDecoration.LineThrough)
                        )
                        span.underline -> TextDecoration.Underline
                        span.strikeOut -> TextDecoration.LineThrough
                        else -> TextDecoration.None
                    }
                    val resolvedColor = if (useUserStyle && !span.isCustomColor) {
                        userTextColor
                    } else {
                        Color(span.colorArgb.toInt())
                    }
                    val resolvedSizeSp = if (useUserStyle) {
                        userFontSizeSp.coerceIn(10f, 42f).sp
                    } else {
                        (span.fontSize * cue.fontScaleRatio * fontSizeScale * 0.56f).coerceIn(11f, 44f).sp
                    }
                    val resolvedShadow = if (useUserStyle) {
                        when {
                            userOutlineEnabled -> Shadow(
                                color = Color.Black.copy(alpha = 0.95f),
                                offset = Offset(1.5f, 1.5f),
                                blurRadius = 4f
                            )
                            userShadowEnabled -> Shadow(
                                color = Color.Black.copy(alpha = 0.85f),
                                offset = Offset(2f, 2f),
                                blurRadius = 3f
                            )
                            else -> null
                        }
                    } else {
                        Shadow(
                            color = Color(span.outlineColorArgb.toInt()).copy(alpha = 0.92f),
                            offset = Offset(1.5f, 1.5f),
                            blurRadius = (cue.outlineWidth * 1.8f).coerceIn(1f, 8f)
                        )
                    }
                    pushStyle(
                        SpanStyle(
                            color = resolvedColor,
                            fontFamily = if (useUserStyle) userFontFamily else FontFamily.Default,
                            fontWeight = if (span.bold) FontWeight.Bold else if (useUserStyle) FontWeight.Normal else FontWeight.Medium,
                            fontStyle = if (span.italic) FontStyle.Italic else FontStyle.Normal,
                            fontSize = resolvedSizeSp,
                            textDecoration = deco,
                            shadow = resolvedShadow
                        )
                    )
                    append(span.text)
                    pop()
                }
            }

            val textAlign = when (cue.alignment) {
                1, 4, 7 -> TextAlign.Start
                3, 6, 9 -> TextAlign.End
                else -> TextAlign.Center
            }

            val boxAlign = when (cue.alignment) {
                1 -> Alignment.BottomStart
                2 -> Alignment.BottomCenter
                3 -> Alignment.BottomEnd
                4 -> Alignment.CenterStart
                5 -> Alignment.Center
                6 -> Alignment.CenterEnd
                7 -> Alignment.TopStart
                8 -> Alignment.TopCenter
                9 -> Alignment.TopEnd
                else -> Alignment.BottomCenter
            }

            val posModifier = if (cue.posXFraction != null && cue.posYFraction != null) {
                val px = (cue.posXFraction!! * wPx).roundToInt()
                val py = (cue.posYFraction!! * hPx).roundToInt()
                Modifier
                    .align(Alignment.TopStart)
                    .offset { IntOffset((px - (wPx * 0.35f).roundToInt()).coerceAtLeast(8), (py - 28).coerceAtLeast(8)) }
            } else if (useUserStyle) {
                val bottomPad = if (cue.alignment in 1..3) {
                    containerHeightDp * userBottomPositionFraction.coerceIn(0.02f, 0.45f)
                } else 0.dp
                val topPad = if (cue.alignment in 7..9) {
                    containerHeightDp * 0.06f
                } else 0.dp
                Modifier
                    .align(boxAlign)
                    .padding(horizontal = 24.dp)
                    .padding(top = topPad, bottom = bottomPad)
            } else {
                val topPad = if (cue.alignment in 7..9) (hPx * cue.marginVFraction / 3f).dp else 0.dp
                val bottomPad = if (cue.alignment in 1..3) (cue.marginVFraction * 220f).coerceIn(18f, 96f).dp else 0.dp
                Modifier
                    .align(boxAlign)
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .padding(top = topPad, bottom = bottomPad)
            }

            val lineHeightSp = if (useUserStyle) (userFontSizeSp.coerceIn(10f, 42f) * 1.28f).sp else 22.sp
            val bgColor = if (useUserStyle) userBgColor else Color.Black.copy(alpha = 0.28f)

            val maxCueWidthDp = (maxWidth * 0.86f).coerceAtLeast(220.dp)
            Box(modifier = posModifier.widthIn(max = maxCueWidthDp)) {
                Text(
                    text = annotated,
                    textAlign = textAlign,
                    softWrap = true,
                    style = TextStyle(lineHeight = lineHeightSp),
                    modifier = Modifier
                        .background(bgColor, RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

/**
 * Floating seek-bar scrubbing thumbnail preview card.
 */
@Composable
fun SeekPreviewCard(
    visible: Boolean,
    positionMs: Long,
    thumbnail: Bitmap?,
    fraction: Float,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.88f, animationSpec = tween(120)),
        exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.88f, animationSpec = tween(120)),
        modifier = modifier
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val cardWidth = if (thumbnail != null) 144.dp else 74.dp
            val availablePx = (maxWidth - cardWidth).coerceAtLeast(0.dp)
            val offsetX = availablePx * fraction.coerceIn(0f, 1f)

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xE60B0F17),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .padding(start = offsetX)
                    .width(cardWidth)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (thumbnail != null && !thumbnail.isRecycled) {
                        Image(
                            bitmap = thumbnail.asImageBitmap(),
                            contentDescription = "Seek preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(80.dp)
                                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                        )
                    }
                    Text(
                        text = Formatters.formatDuration(positionMs),
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

/**
 * Animated Up Next countdown overlay when a video finishes and another item follows in queue.
 */
@Composable
fun AutoPlayCountdownCard(
    secondsRemaining: Int,
    nextTitle: String,
    onPlayNow: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val progress by animateFloatAsState(
        targetValue = (secondsRemaining / 5f).coerceIn(0f, 1f),
        animationSpec = tween(850),
        label = "countdownRing"
    )
    val accent = MaterialTheme.colorScheme.primary

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Color(0xEB0A0E16),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        shadowElevation = 12.dp,
        modifier = modifier.padding(20.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawArc(
                        color = Color.White.copy(alpha = 0.18f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = accent,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                Text("$secondsRemaining", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Up Next", color = accent, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text(nextTitle, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(onClick = onCancel, border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f))) {
                Text("Cancel", color = Color.White, maxLines = 1)
            }
            Button(onClick = onPlayNow) {
                Icon(Icons.Rounded.SkipNext, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Play", maxLines = 1)
            }
        }
    }
}

/**
 * In-player Up Next / Queue drawer allowing one-tap jump, item removal, and clearing upcoming items.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpNextQueueSheet(
    queue: List<PlayableItem>,
    currentIndex: Int,
    onJumpTo: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClearUpcoming: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val maxListHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.54f)
        .coerceIn(160f, 340f).dp
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Up Next Queue (${queue.size})", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (currentIndex < queue.lastIndex) {
                        TextButton(onClick = onClearUpcoming) { Text("Clear Upcoming") }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Close queue")
                    }
                }
            }
            HorizontalDivider()
            if (queue.isEmpty()) {
                Text("No items in queue.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 16.dp))
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = maxListHeight),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(queue, key = { idx, item -> "${idx}_${item.uri}" }) { idx, item ->
                        val active = idx == currentIndex
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = if (active) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpTo(idx) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (active) {
                                        Icon(Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                                    } else {
                                        Text("${idx + 1}", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (item.durationMs > 0L) {
                                        Text(
                                            text = Formatters.formatDuration(item.durationMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (!active) {
                                    IconButton(onClick = { onRemove(idx) }, modifier = Modifier.size(34.dp)) {
                                        Icon(Icons.Rounded.Delete, "Remove from queue", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}
