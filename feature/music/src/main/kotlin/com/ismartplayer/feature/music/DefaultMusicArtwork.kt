package com.ismartplayer.feature.music

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.ismartplayer.core.designsystem.theme.AppThemeMode
import com.ismartplayer.core.designsystem.theme.LocalThemeAtmosphere

/**
 * Theme-matched studio vinyl & acoustic wave cover displayed whenever a song has no embedded
 * album art (or its art URI fails to load). Gently rotates and pulses while playing.
 */
@Composable
fun DefaultMusicArtwork(
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val atmosphere = LocalThemeAtmosphere.current
    val isGlass = atmosphere.mode == AppThemeMode.LIQUID_GLASS
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = atmosphere.accent.tertiary

    val transition = rememberInfiniteTransition(label = "defaultVinylSpin")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinylAngle"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "eqPulse"
    )
    val rotationDeg = if (isPlaying) spin else 0f
    val glowScale = if (isPlaying) pulse else 0.88f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = if (isGlass) {
                        listOf(
                            Color.White.copy(alpha = 0.14f),
                            primary.copy(alpha = 0.18f),
                            secondary.copy(alpha = 0.20f)
                        )
                    } else {
                        listOf(
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f),
                            primary.copy(alpha = 0.26f),
                            secondary.copy(alpha = 0.30f)
                        )
                    }
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension * 0.44f

            // Ambient radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.40f * glowScale),
                        secondary.copy(alpha = 0.22f * glowScale),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR * 1.28f
                ),
                radius = maxR * 1.28f,
                center = center
            )

            // Studio vinyl disc + subtle grooves + sheen wedge rotating smoothly when playing
            rotate(degrees = rotationDeg, pivot = center) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF1F2430), Color(0xFF0A0D14)),
                        center = center,
                        radius = maxR
                    ),
                    radius = maxR,
                    center = center
                )
                // Glossy vinyl specular highlights (opposite wedges)
                drawArc(
                    color = Color.White.copy(alpha = 0.10f),
                    startAngle = -35f,
                    sweepAngle = 42f,
                    useCenter = true,
                    topLeft = Offset(center.x - maxR, center.y - maxR),
                    size = androidx.compose.ui.geometry.Size(maxR * 2f, maxR * 2f)
                )
                drawArc(
                    color = Color.White.copy(alpha = 0.08f),
                    startAngle = 145f,
                    sweepAngle = 42f,
                    useCenter = true,
                    topLeft = Offset(center.x - maxR, center.y - maxR),
                    size = androidx.compose.ui.geometry.Size(maxR * 2f, maxR * 2f)
                )
                // Concentric micro-grooves
                listOf(0.88f, 0.78f, 0.68f, 0.58f).forEachIndexed { idx, frac ->
                    drawCircle(
                        color = (if (idx % 2 == 0) Color.White else primary).copy(alpha = if (idx % 2 == 0) 0.09f else 0.14f),
                        radius = maxR * frac,
                        center = center,
                        style = Stroke(width = 1.4f)
                    )
                }
            }

            // Crisp luminous outer rim
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.55f), primary.copy(alpha = 0.72f), secondary.copy(alpha = 0.72f))
                ),
                radius = maxR,
                center = center,
                style = Stroke(width = 2.6f)
            )
            // Accent inner ring around label
            drawCircle(
                brush = Brush.linearGradient(listOf(primary, tertiary, secondary)),
                radius = maxR * 0.42f,
                center = center,
                style = Stroke(width = 4f)
            )
        }

        // Center record label emblem
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(listOf(primary, secondary))
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(Modifier.height(4.dp))
                // Mini acoustic equalizer bars
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    val heights = listOf(
                        (8f + 6f * glowScale).dp,
                        (12f + 4f * (1.85f - glowScale)).dp,
                        (6f + 8f * glowScale).dp
                    )
                    heights.forEach { barH ->
                        Box(
                            modifier = Modifier
                                .size(width = 4.dp, height = barH)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.90f))
                        )
                    }
                }
            }
        }
    }
}
