package com.ismartplayer.core.designsystem.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Full-screen living animated backdrop driven by the active movie-concept / Gen-Z theme.
 * Delegates rich procedural worlds (Spider-Verse, Latveria Doom, Synthwave 84, Arrakis Spice,
 * Neon 2049, Gotham Noir, Cyber Lime, Interstellar) to [drawLivingBackdropScene].
 */
@Composable
fun AnimatedCinemaBackdrop(
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val atmosphere = LocalThemeAtmosphere.current
    val bgColor = MaterialTheme.colorScheme.background
    val fxEnabled = enabled && atmosphere.themeEffectsLevel != "OFF" && atmosphere.mode != AppThemeMode.AMOLED
    val intensity = if (atmosphere.themeEffectsLevel == "SUBTLE") 0.50f else 1.0f

    Box(modifier = modifier.fillMaxSize().background(bgColor)) {
        if (fxEnabled) {
            val (loop, pulse) = rememberThemePhase()
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawLivingBackdropScene(
                    mode = atmosphere.mode,
                    primary = atmosphere.auraPrimary,
                    secondary = atmosphere.auraSecondary,
                    tertiary = atmosphere.accent.tertiary,
                    loop = loop,
                    pulse = pulse,
                    intensity = intensity,
                    isMini = false
                )
            }
        }
        content()
    }
}

/**
 * Returns a theme-aware glowing hairline/gradient border for cards & bars so every
 * concept theme feels custom-engineered instead of flat Material rectangles.
 */
@Composable
fun themeCardBorder(selected: Boolean = false): BorderStroke {
    val atmosphere = LocalThemeAtmosphere.current
    val mode = atmosphere.mode
    val isGlass = mode.isGlassStyle
    val isClear = mode == AppThemeMode.CLEAR_GLASS
    val isLightGlass = mode.isLightTheme && isGlass
    return when {
        isGlass && selected -> BorderStroke(
            width = 2.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.95f),
                    atmosphere.auraPrimary,
                    atmosphere.auraSecondary
                )
            )
        )
        isGlass -> BorderStroke(
            width = if (isClear) 1.25.dp else 1.1.dp,
            brush = Brush.linearGradient(
                if (isLightGlass) {
                    listOf(
                        Color.White.copy(alpha = 0.95f),
                        atmosphere.auraPrimary.copy(alpha = 0.28f),
                        Color.White.copy(alpha = 0.80f),
                        atmosphere.auraSecondary.copy(alpha = 0.24f)
                    )
                } else {
                    listOf(
                        Color.White.copy(alpha = if (isClear) 0.70f else 0.56f),
                        atmosphere.auraPrimary.copy(alpha = if (isClear) 0.44f else 0.34f),
                        Color.White.copy(alpha = if (isClear) 0.22f else 0.16f),
                        atmosphere.auraSecondary.copy(alpha = if (isClear) 0.52f else 0.44f)
                    )
                }
            )
        )
        selected -> BorderStroke(
            width = 2.dp,
            brush = Brush.linearGradient(
                listOf(atmosphere.auraPrimary, atmosphere.auraSecondary)
            )
        )
        atmosphere.isConceptTheme -> BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    atmosphere.auraPrimary.copy(alpha = 0.45f),
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    atmosphere.auraSecondary.copy(alpha = 0.35f)
                )
            )
        )
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    }
}

/**
 * Translucent glass surface fill allowing living theme backdrops to glow through cards.
 */
@Composable
fun themeGlassSurface(selected: Boolean = false): Color {
    val atmosphere = LocalThemeAtmosphere.current
    val mode = atmosphere.mode
    return when {
        mode == AppThemeMode.IOS_LIGHT_GLASS && selected -> Color.White.copy(alpha = 0.86f)
        mode == AppThemeMode.IOS_LIGHT_GLASS -> Color.White.copy(alpha = 0.62f)
        mode == AppThemeMode.CLEAR_GLASS && selected -> Color.White.copy(alpha = 0.18f)
        mode == AppThemeMode.CLEAR_GLASS -> Color.White.copy(alpha = 0.07f)
        mode.isGlassStyle && selected -> Color.White.copy(alpha = 0.24f)
        mode.isGlassStyle -> Color.White.copy(alpha = 0.11f)
        selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surface.copy(alpha = atmosphere.cardAlpha)
    }
}

/**
 * Compact live animated theme showcase banner for HomeScreen letting users experience
 * the active world's aura and open Theme Studio in one tap.
 */
@Composable
fun LiveThemeHeroBanner(
    onOpenThemes: () -> Unit,
    modifier: Modifier = Modifier
) {
    val atmosphere = LocalThemeAtmosphere.current
    val mode = atmosphere.mode
    val accent = atmosphere.accent
    val isGlass = mode.isGlassStyle
    val isLightGlass = isGlass && mode.isLightTheme
    val shape = MaterialTheme.shapes.large

    Surface(
        shape = shape,
        color = when {
            isLightGlass -> Color.White.copy(alpha = 0.68f)
            isGlass -> Color.White.copy(alpha = 0.11f)
            atmosphere.isConceptTheme -> mode.previewBg.copy(alpha = 0.84f)
            else -> mode.previewBg.copy(alpha = 0.72f)
        },
        contentColor = mode.previewText,
        border = BorderStroke(
            width = 1.2.dp,
            brush = Brush.horizontalGradient(
                if (isGlass) {
                    listOf(
                        Color.White.copy(alpha = if (isLightGlass) 0.92f else 0.70f),
                        atmosphere.auraPrimary.copy(alpha = 0.52f),
                        atmosphere.auraSecondary.copy(alpha = 0.58f)
                    )
                } else {
                    listOf(
                        atmosphere.auraPrimary.copy(alpha = 0.72f),
                        atmosphere.auraSecondary.copy(alpha = 0.58f)
                    )
                }
            )
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .height(68.dp)
            .clip(shape)
            .clickable(onClick = onOpenThemes)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (atmosphere.isConceptTheme && atmosphere.themeEffectsLevel != "OFF") {
                ThemeCardLiveScene(
                    mode = mode,
                    primary = atmosphere.auraPrimary,
                    secondary = atmosphere.auraSecondary,
                    tertiary = accent.tertiary,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            when {
                                isLightGlass -> listOf(
                                    Color.White.copy(alpha = 0.76f),
                                    Color.White.copy(alpha = 0.42f),
                                    Color.Transparent
                                )
                                isGlass -> listOf(
                                    Color.White.copy(alpha = 0.18f),
                                    mode.previewBg.copy(alpha = 0.28f),
                                    Color.Transparent
                                )
                                else -> listOf(
                                    mode.previewBg.copy(alpha = 0.88f),
                                    mode.previewBg.copy(alpha = 0.45f),
                                    Color.Transparent
                                )
                            }
                        )
                    )
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isGlass) {
                        if (isLightGlass) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.16f)
                    } else atmosphere.auraPrimary.copy(alpha = 0.22f),
                    contentColor = atmosphere.auraPrimary,
                    border = BorderStroke(
                        1.dp,
                        if (isGlass) Color.White.copy(alpha = if (isLightGlass) 0.9f else 0.55f) else atmosphere.auraPrimary.copy(alpha = 0.65f)
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = atmosphere.auraPrimary,
                        modifier = Modifier.padding(8.dp).size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = mode.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = mode.previewText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (mode.vibeTag.isNotBlank()) {
                            Text(
                                text = mode.vibeTag,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = atmosphere.auraPrimary,
                                maxLines = 1
                            )
                        }
                    }
                    Text(
                        text = if (atmosphere.isConceptTheme) atmosphere.sceneTagline else "Tap to activate living animated movie themes",
                        style = MaterialTheme.typography.labelSmall,
                        color = mode.previewText.copy(alpha = 0.80f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isGlass) {
                        if (isLightGlass) Color.White.copy(alpha = 0.82f) else Color.White.copy(alpha = 0.18f)
                    } else atmosphere.auraPrimary.copy(alpha = 0.22f),
                    contentColor = mode.previewText,
                    border = BorderStroke(
                        0.8.dp,
                        if (isGlass) Color.White.copy(alpha = if (isLightGlass) 0.92f else 0.62f) else atmosphere.auraPrimary.copy(alpha = 0.7f)
                    )
                ) {
                    Text(
                        text = "Vibes",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = mode.previewText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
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
