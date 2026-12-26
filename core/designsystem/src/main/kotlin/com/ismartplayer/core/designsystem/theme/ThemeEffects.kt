package com.ismartplayer.core.designsystem.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ambient animated background synced with the active movie-concept / Gen-Z theme.
 * Draws lightweight drifting radial auras plus subtle signature motifs (e.g. Latveria Doom
 * emerald hex lattice, Synthwave horizon grid, Multiverse diagonal glitch streaks, Arrakis spice haze).
 */
@Composable
fun AnimatedCinemaBackdrop(
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val atmosphere = LocalThemeAtmosphere.current
    val bgColor = MaterialTheme.colorScheme.background

    Box(modifier = modifier.fillMaxSize().background(bgColor)) {
        if (enabled && atmosphere.mode != AppThemeMode.AMOLED) {
            val infinite = rememberInfiniteTransition(label = "cinemaBackdrop")
            val drift by infinite.animateFloat(
                initialValue = 0f,
                targetValue = (2f * PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 16000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "auraDrift"
            )
            val pulse by infinite.animateFloat(
                initialValue = 0.72f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 4800, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "auraPulse"
            )

            val alphaScale = if (atmosphere.isConceptTheme) 0.19f else if (atmosphere.isDark) 0.10f else 0.08f

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Primary drifting radial energy orb
                val pCenter = Offset(
                    x = w * (0.20f + 0.16f * cos(drift)),
                    y = h * (0.10f + 0.07f * sin(drift))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            atmosphere.auraPrimary.copy(alpha = alphaScale * pulse),
                            Color.Transparent
                        ),
                        center = pCenter,
                        radius = w * 0.85f
                    ),
                    center = pCenter,
                    radius = w * 0.85f
                )

                // Secondary counter-drifting accent orb
                val sCenter = Offset(
                    x = w * (0.85f - 0.18f * sin(drift)),
                    y = h * (0.26f + 0.10f * cos(drift * 0.8f))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            atmosphere.auraSecondary.copy(alpha = (alphaScale * 0.78f) * pulse),
                            Color.Transparent
                        ),
                        center = sCenter,
                        radius = w * 0.72f
                    ),
                    center = sCenter,
                    radius = w * 0.72f
                )

                // Signature geometric overlays per movie-concept theme
                when (atmosphere.mode) {
                    AppThemeMode.LATVERIA_DOOM -> drawDoomHexLattice(atmosphere.auraPrimary, pulse)
                    AppThemeMode.SYNTHWAVE_84 -> drawSynthwaveGrid(atmosphere.auraPrimary, atmosphere.auraSecondary, drift)
                    AppThemeMode.SPIDER_VERSE -> drawGlitchStreaks(atmosphere.auraPrimary, atmosphere.auraSecondary, pulse)
                    AppThemeMode.COSMIC_VOID -> drawOrbitalArc(atmosphere.auraPrimary, atmosphere.auraSecondary, drift)
                    AppThemeMode.GOTHAM_NOIR -> drawSpotlightCone(atmosphere.auraPrimary, pulse)
                    else -> Unit
                }
            }
        }
        content()
    }
}

private fun DrawScope.drawDoomHexLattice(emerald: Color, pulse: Float) {
    val hexRadius = 46f
    val stepX = hexRadius * 1.75f
    val stepY = hexRadius * 1.52f
    val strokeColor = emerald.copy(alpha = 0.055f * pulse)
    val maxRows = ((size.height * 0.42f) / stepY).toInt() + 1
    val maxCols = (size.width / stepX).toInt() + 2
    val path = Path()

    for (row in 0..maxRows) {
        val fade = (1f - (row.toFloat() / maxRows.coerceAtLeast(1))).coerceIn(0f, 1f)
        val colOffset = if (row % 2 == 1) stepX * 0.5f else 0f
        for (col in -1..maxCols) {
            val cx = col * stepX + colOffset
            val cy = row * stepY
            path.reset()
            for (i in 0 until 6) {
                val angle = (PI / 3.0 * i - PI / 6.0)
                val x = cx + (hexRadius * 0.86f) * cos(angle).toFloat()
                val y = cy + (hexRadius * 0.86f) * sin(angle).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(
                path = path,
                color = strokeColor.copy(alpha = strokeColor.alpha * fade),
                style = Stroke(width = 1.1f)
            )
        }
    }
}

private fun DrawScope.drawSynthwaveGrid(pink: Color, cyan: Color, drift: Float) {
    val horizonY = size.height * 0.24f
    val shift = ((drift / (2f * PI.toFloat())) * 40f) % 40f
    // Horizontal retro scan lines
    for (i in 0..7) {
        val y = horizonY * (i / 7f) + shift * 0.2f
        val alpha = 0.06f * (i / 7f).coerceIn(0.15f, 1f)
        drawLine(
            color = pink.copy(alpha = alpha),
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1f
        )
    }
    // Perspective rays
    val vp = Offset(size.width * 0.5f, -size.height * 0.05f)
    for (i in -4..4) {
        drawLine(
            color = cyan.copy(alpha = 0.045f),
            start = vp,
            end = Offset(size.width * 0.5f + i * size.width * 0.22f, horizonY * 1.4f),
            strokeWidth = 1f
        )
    }
}

private fun DrawScope.drawGlitchStreaks(magenta: Color, cyan: Color, pulse: Float) {
    val yTop = size.height * 0.06f
    drawLine(
        color = magenta.copy(alpha = 0.08f * pulse),
        start = Offset(0f, yTop + 40f),
        end = Offset(size.width * 0.65f, yTop - 20f),
        strokeWidth = 3f
    )
    drawLine(
        color = cyan.copy(alpha = 0.08f * pulse),
        start = Offset(size.width * 0.35f, yTop + 85f),
        end = Offset(size.width, yTop + 10f),
        strokeWidth = 2.5f
    )
}

private fun DrawScope.drawOrbitalArc(blue: Color, gold: Color, drift: Float) {
    val center = Offset(size.width * 0.86f, size.height * 0.14f)
    val radius = size.width * 0.38f
    drawCircle(
        color = blue.copy(alpha = 0.06f),
        radius = radius,
        center = center,
        style = Stroke(width = 1.4f)
    )
    val dot = Offset(
        center.x + radius * cos(drift),
        center.y + radius * sin(drift)
    )
    drawCircle(color = gold.copy(alpha = 0.35f), radius = 4f, center = dot)
}

private fun DrawScope.drawSpotlightCone(gold: Color, pulse: Float) {
    val cone = Path().apply {
        moveTo(size.width * 0.42f, 0f)
        lineTo(size.width * 0.58f, 0f)
        lineTo(size.width * 0.92f, size.height * 0.36f)
        lineTo(size.width * 0.08f, size.height * 0.36f)
        close()
    }
    drawPath(
        path = cone,
        brush = Brush.verticalGradient(
            colors = listOf(gold.copy(alpha = 0.07f * pulse), Color.Transparent),
            startY = 0f,
            endY = size.height * 0.36f
        )
    )
}

/**
 * Tactile spring bounce scale when a card, chip, or button is pressed.
 */
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.96f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "pressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
