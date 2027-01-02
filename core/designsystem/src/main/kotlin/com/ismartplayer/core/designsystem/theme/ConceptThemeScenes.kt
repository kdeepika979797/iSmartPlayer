package com.ismartplayer.core.designsystem.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Shared continuous time clock driving smooth 60fps procedural theme worlds.
 */
@Composable
fun rememberThemePhase(): Pair<Float, Float> {
    val infinite = rememberInfiniteTransition(label = "livingThemeClock")
    val loop by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "themeLoop01"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "themePulse"
    )
    return loop to pulse
}

/**
 * Touch-transparent floating foreground animations (swinging spider + web shots,
 * rotating Latveria Doom arcane sigil + sparks, holographic reticle, shooting comets,
 * sweeping Gotham searchlight, Y2K spinning stars, etc.).
 */
@Composable
fun LivingThemeForegroundOverlay(
    modifier: Modifier = Modifier
) {
    val atmosphere = LocalThemeAtmosphere.current
    if (!atmosphere.isConceptTheme || atmosphere.themeEffectsLevel == "OFF") return

    val intensity = if (atmosphere.themeEffectsLevel == "SUBTLE") 0.52f else 1.0f
    val (loop, pulse) = rememberThemePhase()

    Canvas(modifier = modifier.fillMaxSize()) {
        drawLivingForegroundMotif(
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

/**
 * Live mini animated preview rendered directly inside Theme Gallery cards so users
 * can watch each theme's living motion before selecting it.
 */
@Composable
fun ThemeCardLiveScene(
    mode: AppThemeMode,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    modifier: Modifier = Modifier,
    sharedPhase: Pair<Float, Float>? = null
) {
    val (loop, pulse) = sharedPhase ?: rememberThemePhase()
    Canvas(modifier = modifier.fillMaxSize()) {
        drawLivingBackdropScene(
            mode = mode,
            primary = primary,
            secondary = secondary,
            tertiary = tertiary,
            loop = loop,
            pulse = pulse,
            intensity = 1.0f,
            isMini = true
        )
        drawLivingForegroundMotif(
            mode = mode,
            primary = primary,
            secondary = secondary,
            tertiary = tertiary,
            loop = loop,
            pulse = pulse,
            intensity = 1.0f,
            isMini = true
        )
    }
}

/**
 * Dramatic energy sweep / shockwave burst when switching themes so changing worlds
 * feels unmistakable and alive.
 */
@Composable
fun ThemeSwitchWaveOverlay(
    themeKey: String,
    primary: Color,
    secondary: Color,
    modifier: Modifier = Modifier
) {
    val progress = remember { Animatable(1f) }
    val lastKey = remember { mutableListOf(themeKey) }

    LaunchedEffect(themeKey) {
        if (lastKey[0] != themeKey) {
            lastKey[0] = themeKey
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing)
            )
        }
    }

    val t = progress.value
    if (t >= 0.999f) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val maxR = kotlin.math.hypot(w, h)
        val center = Offset(w * 0.78f, h * 0.14f)
        val fade = (1f - t).coerceIn(0f, 1f)

        // Expanding glowing portal ring
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.Transparent,
                    primary.copy(alpha = 0.28f * fade),
                    secondary.copy(alpha = 0.36f * fade),
                    Color.Transparent
                ),
                center = center,
                radius = (maxR * t * 1.15f).coerceAtLeast(1f)
            ),
            center = center,
            radius = maxR * t * 1.15f
        )

        // Sharp energy shockwave ring
        drawCircle(
            color = primary.copy(alpha = 0.72f * fade),
            radius = maxR * t,
            center = center,
            style = Stroke(width = (18f * fade).coerceAtLeast(2f))
        )

        // Diagonal light slash
        val slashX = -w * 0.3f + (w * 1.6f) * t
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color.Transparent, secondary.copy(alpha = 0.55f * fade), Color.Transparent),
                start = Offset(slashX - 180f, 0f),
                end = Offset(slashX + 180f, h)
            ),
            start = Offset(slashX - 240f, 0f),
            end = Offset(slashX + 240f, h),
            strokeWidth = 90f * fade
        )
    }
}

internal fun DrawScope.drawLivingBackdropScene(
    mode: AppThemeMode,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val angle = loop * 2f * PI.toFloat()

    // Base rich ambient radial glow orbs (vivid enough to see clearly behind glass cards)
    val baseAlpha = (if (mode.isConceptTheme) 0.30f else 0.14f) * intensity
    val orb1 = Offset(w * (0.20f + 0.18f * cos(angle)), h * (0.14f + 0.08f * sin(angle)))
    drawCircle(
        brush = Brush.radialGradient(
            listOf(primary.copy(alpha = baseAlpha * pulse), Color.Transparent),
            center = orb1,
            radius = w * 0.90f
        ),
        center = orb1,
        radius = w * 0.90f
    )
    val orb2 = Offset(w * (0.86f - 0.16f * sin(angle)), h * (0.76f + 0.10f * cos(angle)))
    drawCircle(
        brush = Brush.radialGradient(
            listOf(secondary.copy(alpha = baseAlpha * 0.85f * pulse), Color.Transparent),
            center = orb2,
            radius = w * 0.85f
        ),
        center = orb2,
        radius = w * 0.85f
    )

    when (mode) {
        AppThemeMode.IOS_LIGHT_GLASS -> drawIosFrostBackdrop(primary, secondary, tertiary, loop, pulse, intensity, isMini, isLight = true)
        AppThemeMode.IOS_DARK_GLASS -> drawIosFrostBackdrop(primary, secondary, tertiary, loop, pulse, intensity, isMini, isLight = false)
        AppThemeMode.CLEAR_GLASS -> drawClearCrystalBackdrop(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.VISION_SPATIAL -> drawVisionSpatialBackdrop(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.SAKURA_GLASS -> drawSakuraGlassBackdrop(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.LIQUID_GLASS -> drawLiquidGlassBackdrop(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.SPIDER_VERSE -> drawSpiderVerseBackdrop(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.LATVERIA_DOOM -> drawDoomBackdrop(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.SYNTHWAVE_84 -> drawSynthwaveBackdrop(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.DUNE_ARRAKIS -> drawArrakisBackdrop(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.BLADE_RUNNER -> drawBladeRunnerBackdrop(primary, secondary, loop, pulse, intensity, isMini)
        AppThemeMode.GOTHAM_NOIR -> drawGothamBackdrop(primary, secondary, loop, pulse, intensity, isMini)
        AppThemeMode.BRAT_ACID -> drawBratAcidBackdrop(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.COSMIC_VOID -> drawCosmicBackdrop(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        else -> Unit
    }
}

private fun DrawScope.drawLivingForegroundMotif(
    mode: AppThemeMode,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    when (mode) {
        AppThemeMode.IOS_LIGHT_GLASS -> drawIosFrostHighlights(primary, secondary, loop, pulse, intensity, isMini, isLight = true)
        AppThemeMode.IOS_DARK_GLASS -> drawIosFrostHighlights(primary, secondary, loop, pulse, intensity, isMini, isLight = false)
        AppThemeMode.CLEAR_GLASS -> drawClearCrystalCaustics(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.VISION_SPATIAL -> drawVisionSpatialRings(primary, secondary, loop, pulse, intensity, isMini)
        AppThemeMode.SAKURA_GLASS -> drawSakuraPetals(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.LIQUID_GLASS -> drawLiquidGlassBubbles(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.SPIDER_VERSE -> drawSwingingSpiderAndWeb(primary, secondary, loop, pulse, intensity, isMini)
        AppThemeMode.LATVERIA_DOOM -> drawDoomArcaneSigilAndSparks(primary, secondary, loop, pulse, intensity, isMini)
        AppThemeMode.SYNTHWAVE_84 -> drawSynthwaveSunFlare(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.DUNE_ARRAKIS -> drawArrakisSpiceOverlay(primary, secondary, loop, pulse, intensity, isMini)
        AppThemeMode.BLADE_RUNNER -> drawBladeRunnerReticle(primary, secondary, loop, pulse, intensity, isMini)
        AppThemeMode.GOTHAM_NOIR -> drawGothamSignalOverlay(primary, loop, pulse, intensity, isMini)
        AppThemeMode.BRAT_ACID -> drawBratY2kStars(primary, secondary, tertiary, loop, pulse, intensity, isMini)
        AppThemeMode.COSMIC_VOID -> drawCosmicBlackHoleAndComet(primary, secondary, loop, pulse, intensity, isMini)
        else -> Unit
    }
}

// ========================= SPIDER-VERSE: SWINGING SPIDER, WEB SHOOTING & GLITCH =========================

private fun DrawScope.drawSpiderVerseBackdrop(
    magenta: Color,
    cyan: Color,
    yellow: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height

    // Comic halftone dots in top-left and bottom-right corners
    val step = if (isMini) 12f else 34f
    val dotR = if (isMini) 1.4f else 2.6f
    for (row in 0..8) {
        for (col in 0..8) {
            val fade = ((1f - (row + col) / 14f)).coerceIn(0f, 1f)
            if (fade > 0.05f) {
                drawCircle(
                    color = magenta.copy(alpha = 0.24f * fade * intensity),
                    radius = dotR * (0.5f + fade * 0.8f),
                    center = Offset(col * step + 8f, row * step + 8f)
                )
                drawCircle(
                    color = cyan.copy(alpha = 0.20f * fade * intensity),
                    radius = dotR * (0.4f + fade * 0.8f),
                    center = Offset(w - col * step - 8f, h - row * step - 8f)
                )
            }
        }
    }

    // Periodic chromatic glitch scan bars
    val glitchPhase = (loop * 6f) % 1f
    if (glitchPhase < 0.22f) {
        val gAlpha = (1f - glitchPhase / 0.22f) * 0.28f * intensity
        val gy = h * (0.28f + 0.42f * sin(loop * 23f) * 0.5f)
        drawRect(magenta.copy(alpha = gAlpha), Offset(0f, gy), Size(w * 0.65f, if (isMini) 2f else 5f))
        drawRect(cyan.copy(alpha = gAlpha), Offset(w * 0.35f, gy + (if (isMini) 3f else 9f)), Size(w * 0.65f, if (isMini) 2f else 4f))
        if (!isMini) {
            drawRect(yellow.copy(alpha = gAlpha * 0.5f), Offset(w * 0.1f, gy - 12f), Size(w * 0.28f, 3f))
        }
    }

    // Subtle corner comic spiderweb skeleton (bottom-left)
    val webOrigin = Offset(0f, h)
    val webMaxR = if (isMini) h * 0.62f else w * 0.45f
    val spokes = 6
    val webAlpha = 0.20f * pulse * intensity
    for (i in 0..spokes) {
        val a = -PI / 2.0 + (PI / 2.0) * (i.toDouble() / spokes)
        drawLine(
            color = Color.White.copy(alpha = webAlpha),
            start = webOrigin,
            end = Offset(webOrigin.x + (webMaxR * cos(a)).toFloat(), webOrigin.y + (webMaxR * sin(a)).toFloat()),
            strokeWidth = if (isMini) 0.9f else 1.5f
        )
    }
    for (ring in 1..4) {
        val r = webMaxR * (ring / 4f)
        drawArc(
            color = cyan.copy(alpha = webAlpha * 0.85f),
            startAngle = -90f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(webOrigin.x - r, webOrigin.y - r),
            size = Size(r * 2f, r * 2f),
            style = Stroke(width = if (isMini) 0.8f else 1.3f)
        )
    }
}

private fun DrawScope.drawSwingingSpiderAndWeb(
    magenta: Color,
    cyan: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height

    // Anchor at top-right area so it stays stylish and unobtrusive
    val anchor = Offset(w * if (isMini) 0.78f else 0.86f, 0f)
    val swingAngle = sin(loop * 2f * PI.toFloat() * 2f) * 0.24f
    val threadLen = if (isMini) h * (0.44f + 0.10f * sin(loop * 4f * PI.toFloat()))
    else h * (0.145f + 0.032f * sin(loop * 4f * PI.toFloat()))
    val spiderPos = Offset(
        anchor.x + sin(swingAngle) * threadLen,
        anchor.y + cos(swingAngle) * threadLen
    )

    // 1. Periodic web shoot animation (fires twice per 12s cycle)
    val shotCycle = (loop * 2f) % 1f
    val targetCorner = Offset(w * if (isMini) 0.18f else 0.42f, h * if (isMini) 0.82f else 0.075f)
    if (shotCycle in 0.18f..0.72f) {
        val tShoot = ((shotCycle - 0.18f) / 0.14f).coerceIn(0f, 1f)
        val tFade = if (shotCycle > 0.50f) (1f - (shotCycle - 0.50f) / 0.22f).coerceIn(0f, 1f) else 1f
        val tip = Offset(
            spiderPos.x + (targetCorner.x - spiderPos.x) * tShoot,
            spiderPos.y + (targetCorner.y - spiderPos.y) * tShoot
        )
        // Silk glow + crisp white core strand
        drawLine(
            color = cyan.copy(alpha = 0.42f * tFade * intensity),
            start = spiderPos,
            end = tip,
            strokeWidth = if (isMini) 2.5f else 5f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White.copy(alpha = 0.88f * tFade * intensity),
            start = spiderPos,
            end = tip,
            strokeWidth = if (isMini) 1.0f else 2.2f,
            cap = StrokeCap.Round
        )

        // Concentric popping comic web burst when web lands!
        if (tShoot >= 0.95f) {
            val burstR = (if (isMini) 11f else 36f) * (0.6f + 0.4f * tFade)
            val spokes = 7
            for (i in 0 until spokes) {
                val a = (2.0 * PI * i) / spokes
                drawLine(
                    color = Color.White.copy(alpha = 0.72f * tFade * intensity),
                    start = targetCorner,
                    end = Offset(targetCorner.x + (burstR * cos(a)).toFloat(), targetCorner.y + (burstR * sin(a)).toFloat()),
                    strokeWidth = if (isMini) 0.9f else 1.8f
                )
            }
            for (ring in 1..2) {
                drawCircle(
                    color = magenta.copy(alpha = 0.55f * tFade * intensity),
                    radius = burstR * (ring / 2f),
                    center = targetCorner,
                    style = Stroke(width = if (isMini) 0.8f else 1.5f)
                )
            }
        }
    }

    // 2. Vertical dangling silk thread
    drawLine(
        color = Color.White.copy(alpha = 0.70f * intensity),
        start = anchor,
        end = spiderPos,
        strokeWidth = if (isMini) 0.9f else 1.8f
    )

    // 3. Cute/sleek stylized spider with chromatic magenta/cyan aura & 8 jointed legs
    val s = if (isMini) 0.42f else 1.0f
    rotate(degrees = -swingAngle * (180f / PI.toFloat()), pivot = spiderPos) {
        val wiggle = sin(loop * 24f * PI.toFloat()) * 2.5f * s

        // Chromatic shadow offsets (Multiverse comic glitch feel!)
        drawCircle(magenta.copy(alpha = 0.45f * pulse * intensity), 14f * s, spiderPos + Offset(-3.5f * s, 1.5f * s))
        drawCircle(cyan.copy(alpha = 0.45f * pulse * intensity), 14f * s, spiderPos + Offset(3.5f * s, -1.5f * s))

        // 8 jointed animated legs
        val legPairs = listOf(-1f to -0.8f, -1f to -0.25f, -1f to 0.35f, -1f to 0.9f, 1f to -0.8f, 1f to -0.25f, 1f to 0.35f, 1f to 0.9f)
        legPairs.forEachIndexed { idx, (side, yOff) ->
            val phaseShift = if (idx % 2 == 0) wiggle else -wiggle
            val hip = spiderPos + Offset(side * 6f * s, yOff * 7f * s)
            val knee = spiderPos + Offset(side * 16f * s, (yOff * 16f * s) - 5f * s + phaseShift)
            val foot = spiderPos + Offset(side * 22f * s, (yOff * 22f * s) + 3f * s + phaseShift * 0.6f)
            val legPath = Path().apply {
                moveTo(hip.x, hip.y)
                lineTo(knee.x, knee.y)
                lineTo(foot.x, foot.y)
            }
            drawPath(
                legPath,
                color = if (side < 0) magenta.copy(alpha = 0.92f * intensity) else cyan.copy(alpha = 0.92f * intensity),
                style = Stroke(width = 2.6f * s, cap = StrokeCap.Round)
            )
            drawPath(
                legPath,
                color = Color(0xFF0A0614).copy(alpha = 0.85f * intensity),
                style = Stroke(width = 1.4f * s, cap = StrokeCap.Round)
            )
        }

        // Spider abdomen + head
        drawCircle(Color(0xFF10081F).copy(alpha = 0.96f * intensity), 10.5f * s, spiderPos + Offset(0f, -4f * s))
        drawCircle(magenta.copy(alpha = 0.95f * intensity), 10.5f * s, spiderPos + Offset(0f, -4f * s), style = Stroke(width = 1.8f * s))
        drawCircle(Color(0xFF10081F).copy(alpha = 0.96f * intensity), 7.5f * s, spiderPos + Offset(0f, 7f * s))
        drawCircle(cyan.copy(alpha = 0.95f * intensity), 7.5f * s, spiderPos + Offset(0f, 7f * s), style = Stroke(width = 1.5f * s))

        // Glowing emblem on abdomen + sharp white comic eyes
        drawCircle(magenta.copy(alpha = 0.95f * pulse * intensity), 3.2f * s, spiderPos + Offset(0f, -4f * s))
        drawOval(
            color = Color.White.copy(alpha = 0.95f * intensity),
            topLeft = spiderPos + Offset(-5.2f * s, 5.5f * s),
            size = Size(3.6f * s, 2.2f * s)
        )
        drawOval(
            color = Color.White.copy(alpha = 0.95f * intensity),
            topLeft = spiderPos + Offset(1.6f * s, 5.5f * s),
            size = Size(3.6f * s, 2.2f * s)
        )
    }
}

// ========================= LATVERIA DOOM: ARMORED HEX SHIELD, SHEEN & ARCANE SIGIL =========================

private fun DrawScope.drawDoomBackdrop(
    emerald: Color,
    acid: Color,
    silver: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height

    // Bold forged-metal hexagonal armor lattice
    val hexR = if (isMini) 12f else 52f
    val stepX = hexR * 1.75f
    val stepY = hexR * 1.52f
    val sheenPos = -w * 0.4f + (w * 1.9f) * ((loop * 1.5f) % 1f)
    val maxRows = (h / stepY).toInt() + 1
    val maxCols = (w / stepX).toInt() + 2
    val path = Path()

    for (row in 0..maxRows) {
        val colOffset = if (row % 2 == 1) stepX * 0.5f else 0f
        for (col in -1..maxCols) {
            val cx = col * stepX + colOffset
            val cy = row * stepY
            val distToSheen = abs((cx - cy * 0.35f) - sheenPos)
            val sheenBoost = (1f - distToSheen / (if (isMini) 34f else 220f)).coerceIn(0f, 1f)
            val alpha = (0.09f + 0.34f * sheenBoost) * pulse * intensity

            path.reset()
            for (i in 0 until 6) {
                val a = (PI / 3.0 * i - PI / 6.0)
                val x = cx + (hexR * 0.88f) * cos(a).toFloat()
                val y = cy + (hexR * 0.88f) * sin(a).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            if (sheenBoost > 0.35f) {
                drawPath(path, emerald.copy(alpha = 0.08f * sheenBoost * intensity))
            }
            drawPath(
                path = path,
                color = if (sheenBoost > 0.45f) acid.copy(alpha = alpha) else emerald.copy(alpha = alpha),
                style = Stroke(width = if (isMini) 0.8f else 1.5f)
            )
        }
    }

    // Metallic brushed diagonal titanium sheen band
    drawLine(
        brush = Brush.linearGradient(
            listOf(Color.Transparent, silver.copy(alpha = 0.14f * intensity), emerald.copy(alpha = 0.16f * intensity), Color.Transparent),
            start = Offset(sheenPos - 80f, 0f),
            end = Offset(sheenPos + 80f, 0f)
        ),
        start = Offset(sheenPos, -20f),
        end = Offset(sheenPos - h * 0.35f, h + 20f),
        strokeWidth = if (isMini) 18f else 140f
    )
}

private fun DrawScope.drawDoomArcaneSigilAndSparks(
    emerald: Color,
    acid: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val center = Offset(w * if (isMini) 0.72f else 0.86f, h * if (isMini) 0.36f else 0.11f)
    val baseR = if (isMini) 16f else 48f

    // Glowing emerald hex-reactor aura
    drawCircle(
        brush = Brush.radialGradient(
            listOf(emerald.copy(alpha = 0.42f * pulse * intensity), Color.Transparent),
            center = center,
            radius = baseR * 1.9f
        ),
        center = center,
        radius = baseR * 1.9f
    )

    // Counter-rotating dual hexagonal arcane sigils
    rotate(degrees = loop * 360f, pivot = center) {
        drawHexagon(center, baseR, emerald.copy(alpha = 0.82f * intensity), if (isMini) 1.4f else 2.5f)
    }
    rotate(degrees = -loop * 360f, pivot = center) {
        drawHexagon(center, baseR * 0.70f, acid.copy(alpha = 0.78f * intensity), if (isMini) 1.1f else 2.0f)
    }

    // Orbiting energy diamond shards
    for (i in 0..2) {
        val a = loop * 2f * PI.toFloat() * 2f + (i * 2f * PI.toFloat() / 3f)
        val dot = Offset(center.x + cos(a) * baseR * 1.18f, center.y + sin(a) * baseR * 1.18f)
        drawCircle(acid.copy(alpha = 0.92f * intensity), radius = if (isMini) 2.0f else 4.5f, center = dot)
    }

    // Inner bright hex core
    drawCircle(emerald.copy(alpha = 0.90f * pulse * intensity), radius = baseR * 0.18f, center = center)

    // Rising emerald forge plasma embers floating upward!
    val emberCount = if (isMini) 5 else 14
    for (i in 0 until emberCount) {
        val seed = (i * 0.37f) % 1f
        val yProg = (loop * (1.2f + (i % 3) * 0.35f) + seed) % 1f
        val ex = w * (((i * 0.19f + 0.08f) % 0.94f) + 0.025f * sin(yProg * 10f + i))
        val ey = h * (1f - yProg)
        val fade = sin(yProg * PI).toFloat().coerceIn(0f, 1f)
        drawCircle(
            color = (if (i % 2 == 0) emerald else acid).copy(alpha = 0.72f * fade * intensity),
            radius = (if (isMini) 1.4f else 3.2f) * (0.6f + fade * 0.6f),
            center = Offset(ex, ey)
        )
    }
}

private fun DrawScope.drawHexagon(center: Offset, radius: Float, color: Color, strokeWidth: Float) {
    val path = Path()
    for (i in 0 until 6) {
        val a = (PI / 3.0 * i)
        val x = center.x + radius * cos(a).toFloat()
        val y = center.y + radius * sin(a).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color = color, style = Stroke(width = strokeWidth))
}

// ========================= SYNTHWAVE 84: OUTRUN SUN & SCROLLING GRID =========================

private fun DrawScope.drawSynthwaveBackdrop(
    pink: Color,
    cyan: Color,
    purple: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val horizonY = h * if (isMini) 0.56f else 0.72f

    // Twinkling retro stars above horizon
    val starCount = if (isMini) 7 else 24
    for (i in 0 until starCount) {
        val sx = w * ((i * 0.29f + 0.05f) % 0.96f)
        val sy = horizonY * ((i * 0.43f + 0.07f) % 0.90f)
        val twinkle = (0.4f + 0.6f * abs(sin(loop * 2f * PI.toFloat() * 3f + i))).coerceIn(0f, 1f)
        drawCircle(
            color = (if (i % 3 == 0) cyan else Color.White).copy(alpha = 0.65f * twinkle * intensity),
            radius = if (isMini) 1.0f else 2.2f,
            center = Offset(sx, sy)
        )
    }

    // Horizon neon laser bar
    drawLine(
        brush = Brush.horizontalGradient(listOf(purple, pink, cyan, pink)),
        start = Offset(0f, horizonY),
        end = Offset(w, horizonY),
        strokeWidth = if (isMini) 1.8f else 3.5f
    )

    // Perspective scrolling floor grid
    val floorH = h - horizonY
    val scroll = (loop * 4f) % 1f
    val rowCount = if (isMini) 5 else 8
    for (i in 0 until rowCount) {
        val p = ((i + scroll) / rowCount).coerceIn(0f, 1f)
        val y = horizonY + floorH * (p * p)
        drawLine(
            color = pink.copy(alpha = (0.18f + 0.45f * p) * pulse * intensity),
            start = Offset(0f, y),
            end = Offset(w, y),
            strokeWidth = if (isMini) 0.9f else 1.8f
        )
    }
    val vp = Offset(w * 0.5f, horizonY)
    for (i in -5..5) {
        drawLine(
            color = cyan.copy(alpha = 0.32f * intensity),
            start = vp,
            end = Offset(w * 0.5f + i * w * 0.24f, h),
            strokeWidth = if (isMini) 0.7f else 1.4f
        )
    }
}

private fun DrawScope.drawSynthwaveSunFlare(
    pink: Color,
    cyan: Color,
    gold: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val sunCenter = Offset(w * if (isMini) 0.72f else 0.84f, h * if (isMini) 0.36f else 0.115f)
    val sunR = if (isMini) 15f else 44f

    drawCircle(
        brush = Brush.radialGradient(listOf(pink.copy(alpha = 0.45f * pulse * intensity), Color.Transparent), sunCenter, sunR * 2f),
        radius = sunR * 2f,
        center = sunCenter
    )
    // Outrun striped sun clipped to circle
    val clip = Path().apply { addOval(Rect(sunCenter - Offset(sunR, sunR), Size(sunR * 2f, sunR * 2f))) }
    clipPath(clip) {
        drawCircle(
            brush = Brush.verticalGradient(
                listOf(Color(0xFFFFEA00), gold, pink),
                startY = sunCenter.y - sunR,
                endY = sunCenter.y + sunR
            ),
            radius = sunR,
            center = sunCenter
        )
        // Retro horizontal sun stripes moving subtly
        val drift = (loop * 3f) % 1f
        for (i in 0..4) {
            val y = sunCenter.y + sunR * (0.05f + i * 0.21f + drift * 0.05f)
            drawRect(
                color = Color(0xFF0B0418).copy(alpha = 0.85f),
                topLeft = Offset(sunCenter.x - sunR, y),
                size = Size(sunR * 2f, sunR * (0.06f + i * 0.025f))
            )
        }
    }
    // Floating neon VHS diamond glint
    val dx = w * (0.15f + 0.7f * ((loop * 1.4f) % 1f))
    draw4PointStar(Offset(dx, h * (if (isMini) 0.18f else 0.06f)), if (isMini) 4f else 10f, cyan.copy(alpha = 0.78f * pulse * intensity))
}

// ========================= DUNE ARRAKIS: TWIN SUN, DUNES & SPICE DUST =========================

private fun DrawScope.drawArrakisBackdrop(
    amber: Color,
    terracotta: Color,
    gold: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val phase = loop * 2f * PI.toFloat()

    // Undulating layered desert dunes along the bottom
    val duneConfigs = listOf(
        Triple(if (isMini) 0.70f else 0.82f, terracotta.copy(alpha = 0.24f * intensity), 0f),
        Triple(if (isMini) 0.80f else 0.89f, amber.copy(alpha = 0.20f * intensity), 1.8f)
    )
    duneConfigs.forEach { (yFrac, color, offsetPhase) ->
        val path = Path().apply {
            moveTo(0f, h)
            val baseY = h * yFrac
            lineTo(0f, baseY)
            val steps = 8
            for (i in 1..steps) {
                val x = (w / steps) * i
                val wave = sin(phase + offsetPhase + i * 0.9f) * (if (isMini) 5f else 22f)
                lineTo(x, baseY + wave)
            }
            lineTo(w, h)
            close()
        }
        drawPath(path, color = color)
    }

    // Golden eclipse glow behind top-right
    val sunC = Offset(w * if (isMini) 0.74f else 0.84f, h * if (isMini) 0.30f else 0.11f)
    val r = if (isMini) 14f else 42f
    drawCircle(
        brush = Brush.radialGradient(listOf(gold.copy(alpha = 0.42f * pulse * intensity), Color.Transparent), sunC, r * 2.2f),
        radius = r * 2.2f,
        center = sunC
    )
    drawCircle(gold.copy(alpha = 0.72f * intensity), radius = r, center = sunC, style = Stroke(width = if (isMini) 1.5f else 3f))
}

private fun DrawScope.drawArrakisSpiceOverlay(
    amber: Color,
    terracotta: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val count = if (isMini) 8 else 22
    for (i in 0 until count) {
        val progress = (loop * (0.9f + (i % 4) * 0.25f) + i * 0.17f) % 1f
        val x = w * progress
        val y = h * (((i * 0.23f + 0.06f) % 0.94f) - 0.05f * sin(progress * 8f + i))
        val fade = sin(progress * PI).toFloat().coerceIn(0f, 1f)
        drawCircle(
            color = (if (i % 2 == 0) amber else terracotta).copy(alpha = 0.68f * fade * pulse * intensity),
            radius = if (isMini) 1.3f else (2.0f + (i % 3) * 1.1f),
            center = Offset(x, y)
        )
    }
}

// ========================= BLADE RUNNER 2049: CYBER RAIN & HOLO RETICLE =========================

private fun DrawScope.drawBladeRunnerBackdrop(
    teal: Color,
    orange: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height

    // Slanted neon billboard fog beams
    drawLine(
        brush = Brush.verticalGradient(listOf(teal.copy(alpha = 0.16f * pulse * intensity), Color.Transparent)),
        start = Offset(w * 0.15f, 0f),
        end = Offset(w * 0.45f, h * 0.65f),
        strokeWidth = if (isMini) 14f else 110f
    )
    drawLine(
        brush = Brush.verticalGradient(listOf(orange.copy(alpha = 0.14f * pulse * intensity), Color.Transparent)),
        start = Offset(w * 0.85f, 0f),
        end = Offset(w * 0.55f, h * 0.7f),
        strokeWidth = if (isMini) 12f else 90f
    )

    // Continuous falling diagonal cyber-rain streaks!
    val dropCount = if (isMini) 10 else 32
    val len = if (isMini) 10f else 34f
    for (i in 0 until dropCount) {
        val speed = 2.2f + (i % 4) * 0.65f
        val p = (loop * speed + i * 0.31f) % 1f
        val x = w * (((i * 0.13f + p * 0.12f) % 1.05f))
        val y = -len + (h + len * 2f) * p
        drawLine(
            color = (if (i % 4 == 0) orange else teal).copy(alpha = 0.34f * intensity),
            start = Offset(x, y),
            end = Offset(x - len * 0.25f, y + len),
            strokeWidth = if (isMini) 0.9f else 1.7f,
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawBladeRunnerReticle(
    teal: Color,
    orange: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val c = Offset(w * if (isMini) 0.74f else 0.86f, h * if (isMini) 0.34f else 0.11f)
    val r = if (isMini) 13f else 38f

    rotate(degrees = loop * 360f, pivot = c) {
        drawArc(teal.copy(alpha = 0.78f * intensity), 0f, 110f, false, c - Offset(r, r), Size(r * 2f, r * 2f), style = Stroke(if (isMini) 1.5f else 2.5f))
        drawArc(orange.copy(alpha = 0.78f * intensity), 140f, 90f, false, c - Offset(r, r), Size(r * 2f, r * 2f), style = Stroke(if (isMini) 1.5f else 2.5f))
        drawArc(teal.copy(alpha = 0.65f * intensity), 260f, 70f, false, c - Offset(r, r), Size(r * 2f, r * 2f), style = Stroke(if (isMini) 1.5f else 2.5f))
    }
    rotate(degrees = -loop * 360f * 1.5f, pivot = c) {
        val r2 = r * 0.62f
        drawArc(orange.copy(alpha = 0.62f * pulse * intensity), 20f, 120f, false, c - Offset(r2, r2), Size(r2 * 2f, r2 * 2f), style = Stroke(if (isMini) 1.0f else 1.8f))
        drawArc(teal.copy(alpha = 0.62f * pulse * intensity), 200f, 120f, false, c - Offset(r2, r2), Size(r2 * 2f, r2 * 2f), style = Stroke(if (isMini) 1.0f else 1.8f))
    }
    drawCircle(orange.copy(alpha = 0.90f * pulse * intensity), if (isMini) 2f else 4f, c)
}

// ========================= GOTHAM NOIR: SWEEPING SIGNAL SEARCHLIGHT & SKYLINE =========================

private fun DrawScope.drawGothamBackdrop(
    gold: Color,
    steel: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height

    // Art-deco city skyline silhouette hugging bottom
    val heights = floatArrayOf(0.18f, 0.28f, 0.14f, 0.34f, 0.22f, 0.30f, 0.16f, 0.26f)
    val colW = w / heights.size
    heights.forEachIndexed { idx, hf ->
        val bh = h * hf * (if (isMini) 1.25f else 0.72f)
        val bx = idx * colW
        val by = h - bh
        drawRect(Color(0xFF020305).copy(alpha = 0.72f * intensity), Offset(bx, by), Size(colW + 1f, bh))
        // Tiny blinking amber rooftop beacon on tallest buildings
        if (idx == 1 || idx == 3 || idx == 5) {
            drawCircle(
                color = gold.copy(alpha = (0.35f + 0.55f * pulse) * intensity),
                radius = if (isMini) 1.2f else 2.6f,
                center = Offset(bx + colW * 0.5f, by - 2f)
            )
        }
    }

    // Subtle noir diagonal rain
    val rainCount = if (isMini) 6 else 18
    for (i in 0 until rainCount) {
        val p = (loop * 2.5f + i * 0.27f) % 1f
        val x = w * ((i * 0.17f) % 1f)
        val y = h * p
        drawLine(steel.copy(alpha = 0.22f * intensity), Offset(x, y), Offset(x - 4f, y + (if (isMini) 8f else 26f)), strokeWidth = 1.1f)
    }
}

private fun DrawScope.drawGothamSignalOverlay(
    gold: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val origin = Offset(w * 0.80f, h * if (isMini) 0.82f else 0.90f)
    val sweep = sin(loop * 2f * PI.toFloat()) * 0.34f
    val topCenterX = w * 0.5f + w * 0.48f * sweep
    val beamWidth = w * if (isMini) 0.26f else 0.22f

    // Sweeping golden signal searchlight cone
    val cone = Path().apply {
        moveTo(origin.x - (if (isMini) 4f else 12f), origin.y)
        lineTo(origin.x + (if (isMini) 4f else 12f), origin.y)
        lineTo(topCenterX + beamWidth, 0f)
        lineTo(topCenterX - beamWidth, 0f)
        close()
    }
    drawPath(
        path = cone,
        brush = Brush.verticalGradient(
            listOf(gold.copy(alpha = 0.20f * pulse * intensity), gold.copy(alpha = 0.04f * intensity)),
            startY = 0f,
            endY = origin.y
        )
    )
    // Glowing signal disc high in sky
    val discC = Offset(topCenterX, h * if (isMini) 0.22f else 0.085f)
    val discR = if (isMini) 9f else 26f
    drawCircle(gold.copy(alpha = 0.32f * pulse * intensity), discR * 1.45f, discC)
    drawCircle(gold.copy(alpha = 0.72f * intensity), discR, discC, style = Stroke(width = if (isMini) 1.2f else 2.2f))
}

// ========================= CYBER LIME (Y2K / BRAT): SPINNING STARS & ENERGY BLOBS =========================

private fun DrawScope.drawBratAcidBackdrop(
    lime: Color,
    violet: Color,
    mint: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val a = loop * 2f * PI.toFloat()

    // Bouncy kinetic aura rings
    val r1 = (if (isMini) 24f else 130f) * (0.85f + 0.18f * pulse)
    drawCircle(lime.copy(alpha = 0.20f * intensity), r1, Offset(w * (0.20f + 0.06f * cos(a)), h * (0.22f + 0.05f * sin(a))), style = Stroke(if (isMini) 2f else 6f))
    val r2 = (if (isMini) 18f else 95f) * (0.90f + 0.14f * pulse)
    drawCircle(violet.copy(alpha = 0.24f * intensity), r2, Offset(w * (0.82f - 0.07f * sin(a)), h * (0.76f - 0.05f * cos(a))), style = Stroke(if (isMini) 1.8f else 5f))
    drawCircle(mint.copy(alpha = 0.16f * intensity), r2 * 0.6f, Offset(w * 0.5f, h * 0.5f + 20f * sin(a)), style = Stroke(if (isMini) 1.2f else 3f))
}

private fun DrawScope.drawBratY2kStars(
    lime: Color,
    violet: Color,
    mint: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val stars = listOf(
        Triple(Offset(w * 0.86f, h * if (isMini) 0.30f else 0.10f), if (isMini) 11f else 28f, lime),
        Triple(Offset(w * 0.72f, h * if (isMini) 0.62f else 0.16f), if (isMini) 6.5f else 16f, violet),
        Triple(Offset(w * 0.14f, h * if (isMini) 0.74f else 0.86f), if (isMini) 8f else 22f, mint)
    )
    stars.forEachIndexed { idx, (pos, radius, color) ->
        val bob = sin(loop * 2f * PI.toFloat() * 2f + idx * 1.4f) * (if (isMini) 3f else 9f)
        rotate(degrees = (if (idx % 2 == 0) 1f else -1f) * loop * 360f, pivot = pos + Offset(0f, bob)) {
            draw4PointStar(pos + Offset(0f, bob), radius * (0.88f + 0.16f * pulse), color.copy(alpha = 0.88f * intensity))
        }
    }
}

private fun DrawScope.draw4PointStar(center: Offset, radius: Float, color: Color) {
    val inner = radius * 0.28f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(path, color = color)
}

// ========================= COSMIC VOID (INTERSTELLAR): BLACK HOLE & SHOOTING COMETS =========================

private fun DrawScope.drawCosmicBackdrop(
    blue: Color,
    gold: Color,
    violet: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height

    // Multi-layer parallax drifting starfield
    val count = if (isMini) 12 else 38
    for (i in 0 until count) {
        val layer = (i % 3) + 1
        val sx = (w * ((i * 0.19f + 0.03f) % 1f) + w * loop * 0.08f * layer) % w
        val sy = h * ((i * 0.37f + 0.05f) % 0.96f)
        val twinkle = 0.45f + 0.55f * abs(sin(loop * 2f * PI.toFloat() * 2f + i))
        val col = when (i % 5) {
            0 -> blue
            1 -> gold
            2 -> violet
            else -> Color.White
        }
        drawCircle(
            color = col.copy(alpha = 0.72f * twinkle * pulse * intensity),
            radius = (if (isMini) 0.9f else 1.4f) * (0.7f + layer * 0.35f),
            center = Offset(sx, sy)
        )
    }
}

private fun DrawScope.drawCosmicBlackHoleAndComet(
    blue: Color,
    gold: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val bh = Offset(w * if (isMini) 0.72f else 0.85f, h * if (isMini) 0.36f else 0.115f)
    val r = if (isMini) 11f else 30f

    // Glowing accretion disk tilted ellipse
    rotate(degrees = -18f, pivot = bh) {
        drawOval(
            brush = Brush.horizontalGradient(listOf(Color.Transparent, gold.copy(alpha = 0.85f * pulse * intensity), blue.copy(alpha = 0.85f * pulse * intensity), Color.Transparent)),
            topLeft = bh - Offset(r * 2.1f, r * 0.42f),
            size = Size(r * 4.2f, r * 0.84f),
            style = Stroke(width = if (isMini) 3.2f else 8f)
        )
    }
    // Event horizon core + photon ring
    drawCircle(Color.Black.copy(alpha = 0.96f), r, bh)
    drawCircle(gold.copy(alpha = 0.85f * pulse * intensity), r, bh, style = Stroke(width = if (isMini) 1.2f else 2.2f))

    // Periodic shooting comet with luminous tail!
    val cometCycle = (loop * 2.2f) % 1f
    if (cometCycle < 0.38f) {
        val t = cometCycle / 0.38f
        val head = Offset(w * (1.05f - 1.2f * t), h * (if (isMini) 0.10f else 0.04f) + h * (if (isMini) 0.55f else 0.24f) * t)
        val tailLen = if (isMini) 24f else 110f
        val tail = head + Offset(tailLen, -tailLen * 0.42f)
        val fade = sin(t * PI).toFloat().coerceIn(0f, 1f)
        drawLine(
            brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.95f * fade * intensity), blue.copy(alpha = 0.55f * fade * intensity), Color.Transparent), head, tail),
            start = head,
            end = tail,
            strokeWidth = if (isMini) 1.8f else 3.8f,
            cap = StrokeCap.Round
        )
        drawCircle(Color.White.copy(alpha = fade * intensity), if (isMini) 1.8f else 4f, head)
    }
}

// ========================= LIQUID GLASS: IRIDESCENT AURORA RIBBONS & PRISM BUBBLES =========================

private fun DrawScope.drawLiquidGlassBackdrop(
    sky: Color,
    lavender: Color,
    rose: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val phase = loop * 2f * PI.toFloat()

    // Soft deep-crystal ambient wash so frosted white glass cards pop with clear refraction
    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(
                Color(0xFF0A1D36).copy(alpha = 0.72f * intensity),
                Color(0xFF15193B).copy(alpha = 0.56f * intensity),
                Color(0xFF071629).copy(alpha = 0.78f * intensity)
            ),
            start = Offset.Zero,
            end = Offset(w, h)
        )
    )

    // Drifting iridescent aurora ribbon 1 (cyan -> lavender)
    val r1Y = h * (0.26f + 0.06f * sin(phase))
    val ribbon1 = Path().apply {
        moveTo(-w * 0.1f, r1Y)
        cubicTo(
            w * 0.25f, r1Y - h * 0.14f * cos(phase),
            w * 0.65f, r1Y + h * 0.16f * sin(phase + 1.1f),
            w * 1.1f, r1Y - h * 0.08f * sin(phase)
        )
    }
    drawPath(
        path = ribbon1,
        brush = Brush.horizontalGradient(
            listOf(
                Color.Transparent,
                sky.copy(alpha = 0.30f * pulse * intensity),
                lavender.copy(alpha = 0.28f * pulse * intensity),
                Color.Transparent
            )
        ),
        style = Stroke(width = if (isMini) 24f else 150f, cap = StrokeCap.Round)
    )

    // Drifting iridescent aurora ribbon 2 (rose -> sky)
    val r2Y = h * (0.68f - 0.07f * cos(phase))
    val ribbon2 = Path().apply {
        moveTo(-w * 0.1f, r2Y + h * 0.05f * cos(phase))
        cubicTo(
            w * 0.30f, r2Y + h * 0.14f * sin(phase + 0.6f),
            w * 0.72f, r2Y - h * 0.12f * cos(phase + 0.9f),
            w * 1.1f, r2Y + h * 0.04f * sin(phase)
        )
    }
    drawPath(
        path = ribbon2,
        brush = Brush.horizontalGradient(
            listOf(
                Color.Transparent,
                rose.copy(alpha = 0.22f * pulse * intensity),
                sky.copy(alpha = 0.24f * pulse * intensity),
                Color.Transparent
            )
        ),
        style = Stroke(width = if (isMini) 20f else 130f, cap = StrokeCap.Round)
    )

    // Soft prism specular light beam sweeping diagonally across the glass backdrop
    val sheenX = -w * 0.35f + (w * 1.85f) * ((loop * 1.15f) % 1f)
    drawLine(
        brush = Brush.linearGradient(
            listOf(
                Color.Transparent,
                Color.White.copy(alpha = 0.11f * intensity),
                sky.copy(alpha = 0.10f * intensity),
                Color.Transparent
            ),
            start = Offset(sheenX - (if (isMini) 18f else 90f), 0f),
            end = Offset(sheenX + (if (isMini) 18f else 90f), 0f)
        ),
        start = Offset(sheenX, -20f),
        end = Offset(sheenX - h * 0.32f, h + 20f),
        strokeWidth = if (isMini) 18f else 135f
    )
}

private fun DrawScope.drawLiquidGlassBubbles(
    sky: Color,
    lavender: Color,
    rose: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val count = if (isMini) 5 else 11

    for (i in 0 until count) {
        val speed = 0.55f + (i % 3) * 0.22f
        val yProg = (loop * speed + i * 0.29f) % 1f
        val baseX = ((i * 0.23f + 0.09f) % 0.88f) + 0.06f
        val sway = 0.032f * sin(yProg * 2f * PI.toFloat() + i * 1.3f)
        val cx = w * (baseX + sway)
        val cy = h * (1.08f - yProg * 1.16f)
        val radius = if (isMini) {
            6f + (i % 3) * 3.5f
        } else {
            16f + (i % 4) * 14f
        }
        val fade = (sin(yProg * PI).toFloat().coerceIn(0f, 1f) * 0.90f + 0.10f) * intensity
        val tint = when (i % 3) {
            0 -> sky
            1 -> lavender
            else -> rose
        }

        // Translucent glass sphere fill
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.15f * fade),
                    tint.copy(alpha = 0.10f * fade),
                    Color.Transparent
                ),
                center = Offset(cx - radius * 0.28f, cy - radius * 0.28f),
                radius = radius * 1.15f
            ),
            radius = radius,
            center = Offset(cx, cy)
        )

        // Iridescent specular glass rim
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.62f * fade),
                    tint.copy(alpha = 0.36f * fade),
                    Color.White.copy(alpha = 0.20f * fade)
                ),
                start = Offset(cx - radius, cy - radius),
                end = Offset(cx + radius, cy + radius)
            ),
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = if (isMini) 0.9f else 1.6f)
        )

        // Crisp top-left crescent specular highlight
        val arcR = radius * 0.62f
        drawArc(
            color = Color.White.copy(alpha = 0.68f * pulse * fade),
            startAngle = 200f,
            sweepAngle = 55f,
            useCenter = false,
            topLeft = Offset(cx - arcR, cy - arcR),
            size = Size(arcR * 2f, arcR * 2f),
            style = Stroke(width = if (isMini) 1.0f else 2.2f, cap = StrokeCap.Round)
        )
    }

    // Subtle floating crystal glints
    val starCount = if (isMini) 3 else 7
    for (i in 0 until starCount) {
        val sx = w * ((i * 0.31f + 0.12f) % 0.88f)
        val sy = h * ((i * 0.27f + 0.18f) % 0.78f)
        val twinkle = (0.35f + 0.65f * abs(sin(loop * 2f * PI.toFloat() * 2f + i * 1.7f))) * intensity
        draw4PointStar(
            center = Offset(sx, sy),
            radius = (if (isMini) 3.5f else 9f) * (0.7f + 0.3f * pulse),
            color = Color.White.copy(alpha = 0.55f * twinkle)
        )
    }
}

// ========================= iOS FROST & iOS OBSIDIAN: CUPERTINO MESH GLASS =========================

private fun DrawScope.drawIosFrostBackdrop(
    primary: Color,
    secondary: Color,
    tertiary: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean,
    isLight: Boolean
) {
    val w = size.width
    val h = size.height
    val phase = loop * 2f * PI.toFloat()

    // Soft Cupertino mesh base wash
    drawRect(
        brush = Brush.linearGradient(
            colors = if (isLight) {
                listOf(
                    Color(0xFFEEF4FF),
                    Color(0xFFF6EEFA),
                    Color(0xFFE7F5FF)
                )
            } else {
                listOf(
                    Color(0xFF0A0F1B),
                    Color(0xFF10131F),
                    Color(0xFF090D16)
                )
            },
            start = Offset.Zero,
            end = Offset(w, h)
        )
    )

    val orbAlpha = (if (isLight) 0.28f else 0.32f) * pulse * intensity
    val blobs = listOf(
        Triple(Offset(w * (0.18f + 0.12f * cos(phase)), h * (0.20f + 0.10f * sin(phase))), primary, 0.72f),
        Triple(Offset(w * (0.82f - 0.10f * sin(phase)), h * (0.30f + 0.12f * cos(phase))), secondary, 0.65f),
        Triple(Offset(w * (0.48f + 0.16f * sin(phase + 1.4f)), h * (0.82f - 0.08f * cos(phase))), tertiary, 0.68f)
    )
    for ((center, tint, frac) in blobs) {
        val r = maxOf(w, h) * frac
        drawCircle(
            brush = Brush.radialGradient(
                listOf(tint.copy(alpha = orbAlpha), Color.Transparent),
                center = center,
                radius = r
            ),
            radius = r,
            center = center
        )
    }

    // Subtle frosted specular edge sheen drifting diagonally
    val sx = -w * 0.25f + w * 1.5f * loop
    drawLine(
        brush = Brush.horizontalGradient(
            listOf(Color.Transparent, Color.White.copy(alpha = if (isLight) 0.30f * intensity else 0.08f * intensity), Color.Transparent),
            startX = sx - (if (isMini) 16f else 80f),
            endX = sx + (if (isMini) 16f else 80f)
        ),
        start = Offset(sx, 0f),
        end = Offset(sx - h * 0.22f, h),
        strokeWidth = if (isMini) 18f else 110f
    )
}

private fun DrawScope.drawIosFrostHighlights(
    primary: Color,
    secondary: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean,
    isLight: Boolean
) {
    val w = size.width
    val h = size.height
    val phase = loop * 2f * PI.toFloat()

    // Soft floating translucent pill capsules evoking iOS control-center glass cards
    val pillCount = if (isMini) 2 else 4
    for (i in 0 until pillCount) {
        val px = w * (0.12f + i * 0.24f + 0.03f * sin(phase + i))
        val py = h * (0.18f + (i % 2) * 0.56f + 0.035f * cos(phase + i * 1.2f))
        val pw = if (isMini) 22f else 72f + (i % 2) * 26f
        val ph = if (isMini) 10f else 28f
        val tint = if (i % 2 == 0) primary else secondary
        drawRoundRect(
            color = (if (isLight) Color.White else tint).copy(alpha = (if (isLight) 0.22f else 0.08f) * intensity),
            topLeft = Offset(px - pw / 2f, py - ph / 2f),
            size = Size(pw, ph),
            cornerRadius = CornerRadius(ph / 2f, ph / 2f)
        )
        drawRoundRect(
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = (if (isLight) 0.72f else 0.28f) * pulse * intensity),
                    tint.copy(alpha = 0.20f * intensity)
                ),
                start = Offset(px - pw / 2f, py - ph / 2f),
                end = Offset(px + pw / 2f, py + ph / 2f)
            ),
            topLeft = Offset(px - pw / 2f, py - ph / 2f),
            size = Size(pw, ph),
            cornerRadius = CornerRadius(ph / 2f, ph / 2f),
            style = Stroke(width = if (isMini) 0.8f else 1.2f)
        )
    }
}

// ========================= PURE CRYSTAL: ULTRA-TRANSPARENT CAUSTIC GLASS =========================

private fun DrawScope.drawClearCrystalBackdrop(
    ice: Color,
    sky: Color,
    prism: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val phase = loop * 2f * PI.toFloat()

    drawRect(
        brush = Brush.linearGradient(
            listOf(Color(0xFF030A14), Color(0xFF091B2E), Color(0xFF04101F)),
            start = Offset.Zero,
            end = Offset(w, h)
        )
    )

    // Sweeping diamond light shafts for high clarity refraction behind see-through cards
    val shafts = if (isMini) 2 else 3
    for (i in 0 until shafts) {
        val xBase = w * (((i * 0.37f) + loop * 0.45f) % 1.3f - 0.15f)
        drawLine(
            brush = Brush.linearGradient(
                listOf(Color.Transparent, ice.copy(alpha = 0.14f * pulse * intensity), sky.copy(alpha = 0.11f * intensity), Color.Transparent),
                start = Offset(xBase - 60f, 0f),
                end = Offset(xBase + 60f, 0f)
            ),
            start = Offset(xBase, -20f),
            end = Offset(xBase - h * 0.42f, h + 20f),
            strokeWidth = if (isMini) 20f else 120f
        )
    }
    drawCircle(
        brush = Brush.radialGradient(
            listOf(prism.copy(alpha = 0.16f * pulse * intensity), Color.Transparent),
            center = Offset(w * (0.78f + 0.08f * sin(phase)), h * (0.24f + 0.08f * cos(phase))),
            radius = maxOf(w, h) * 0.65f
        ),
        radius = maxOf(w, h) * 0.65f,
        center = Offset(w * (0.78f + 0.08f * sin(phase)), h * (0.24f + 0.08f * cos(phase)))
    )
}

private fun DrawScope.drawClearCrystalCaustics(
    ice: Color,
    sky: Color,
    prism: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val rings = if (isMini) 2 else 4
    for (i in 0 until rings) {
        val t = (loop + i * (1f / rings)) % 1f
        val r = maxOf(w, h) * (0.08f + t * 0.42f)
        val alpha = (1f - t) * 0.24f * intensity
        val center = Offset(w * (0.28f + 0.44f * ((i * 0.37f) % 1f)), h * (0.26f + 0.48f * ((i * 0.53f) % 1f)))
        drawCircle(
            color = (if (i % 2 == 0) ice else sky).copy(alpha = alpha),
            radius = r,
            center = center,
            style = Stroke(width = if (isMini) 0.9f else 1.5f)
        )
    }
    val glints = if (isMini) 3 else 6
    for (i in 0 until glints) {
        val gx = w * ((i * 0.29f + 0.14f) % 0.88f)
        val gy = h * ((i * 0.33f + 0.10f) % 0.84f)
        val tw = (0.35f + 0.65f * abs(sin(loop * 2f * PI.toFloat() * 2f + i))) * intensity
        draw4PointStar(
            center = Offset(gx, gy),
            radius = (if (isMini) 4f else 10f) * pulse,
            color = (if (i % 3 == 0) prism else Color.White).copy(alpha = 0.52f * tw)
        )
    }
}

// ========================= SPATIAL GLASS: VISION HORIZON WINDOWS =========================

private fun DrawScope.drawVisionSpatialBackdrop(
    platinum: Color,
    violet: Color,
    mint: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val phase = loop * 2f * PI.toFloat()

    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF0A1220), Color(0xFF141D2E), Color(0xFF0B111A))
        )
    )
    // Soft ambient horizon glow behind spatial windows
    val hy = h * (0.50f + 0.05f * sin(phase))
    drawOval(
        brush = Brush.radialGradient(
            listOf(platinum.copy(alpha = 0.20f * pulse * intensity), violet.copy(alpha = 0.14f * intensity), Color.Transparent),
            center = Offset(w * 0.5f, hy),
            radius = maxOf(w, h) * 0.65f
        ),
        topLeft = Offset(-w * 0.2f, hy - h * 0.28f),
        size = Size(w * 1.4f, h * 0.56f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            listOf(mint.copy(alpha = 0.14f * intensity), Color.Transparent),
            center = Offset(w * (0.16f + 0.1f * cos(phase)), h * 0.78f),
            radius = maxOf(w, h) * 0.5f
        ),
        radius = maxOf(w, h) * 0.5f,
        center = Offset(w * (0.16f + 0.1f * cos(phase)), h * 0.78f)
    )
}

private fun DrawScope.drawVisionSpatialRings(
    platinum: Color,
    violet: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val center = Offset(w * 0.5f, h * 0.44f)
    val baseR = minOf(w, h) * (if (isMini) 0.34f else 0.36f)
    rotate(degrees = loop * 360f * 0.35f, pivot = center) {
        drawArc(
            brush = Brush.sweepGradient(
                listOf(Color.Transparent, platinum.copy(alpha = 0.55f * pulse * intensity), violet.copy(alpha = 0.45f * intensity), Color.Transparent),
                center = center
            ),
            startAngle = 0f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(center.x - baseR, center.y - baseR),
            size = Size(baseR * 2f, baseR * 2f),
            style = Stroke(width = if (isMini) 1.2f else 2.0f, cap = StrokeCap.Round)
        )
    }
    val innerR = baseR * 0.78f
    drawCircle(
        color = Color.White.copy(alpha = 0.18f * pulse * intensity),
        radius = innerR,
        center = center,
        style = Stroke(width = if (isMini) 0.7f else 1.0f)
    )
}

// ========================= SAKURA FROST: DRIFTING BLOSSOM PETALS =========================

private fun DrawScope.drawSakuraGlassBackdrop(
    pink: Color,
    coral: Color,
    warm: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val phase = loop * 2f * PI.toFloat()

    drawRect(
        brush = Brush.linearGradient(
            listOf(Color(0xFF1A0D19), Color(0xFF281427), Color(0xFF120814)),
            start = Offset.Zero,
            end = Offset(w, h)
        )
    )
    drawCircle(
        brush = Brush.radialGradient(
            listOf(pink.copy(alpha = 0.24f * pulse * intensity), Color.Transparent),
            center = Offset(w * (0.22f + 0.12f * sin(phase)), h * 0.18f),
            radius = maxOf(w, h) * 0.75f
        ),
        radius = maxOf(w, h) * 0.75f,
        center = Offset(w * (0.22f + 0.12f * sin(phase)), h * 0.18f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            listOf(coral.copy(alpha = 0.20f * pulse * intensity), warm.copy(alpha = 0.08f * intensity), Color.Transparent),
            center = Offset(w * (0.84f - 0.1f * cos(phase)), h * 0.80f),
            radius = maxOf(w, h) * 0.70f
        ),
        radius = maxOf(w, h) * 0.70f,
        center = Offset(w * (0.84f - 0.1f * cos(phase)), h * 0.80f)
    )
}

private fun DrawScope.drawSakuraPetals(
    pink: Color,
    coral: Color,
    warm: Color,
    loop: Float,
    pulse: Float,
    intensity: Float,
    isMini: Boolean
) {
    val w = size.width
    val h = size.height
    val count = if (isMini) 6 else 16
    for (i in 0 until count) {
        val speed = 0.65f + (i % 4) * 0.18f
        val yProg = (loop * speed + i * 0.19f) % 1f
        val xProg = ((i * 0.27f + 0.08f) + yProg * 0.22f + 0.04f * sin(yProg * 2f * PI.toFloat() * 2f + i)) % 1.08f - 0.04f
        val px = w * xProg
        val py = h * (yProg * 1.14f - 0.07f)
        val pSize = if (isMini) 4f + (i % 3) * 1.8f else 9f + (i % 4) * 4.5f
        val tint = when (i % 3) {
            0 -> pink
            1 -> coral
            else -> warm
        }
        val alpha = (sin(yProg * PI).toFloat().coerceIn(0f, 1f) * 0.75f + 0.15f) * intensity
        rotate(degrees = (loop * 360f * (if (i % 2 == 0) 1f else -1f)) + i * 43f, pivot = Offset(px, py)) {
            drawOval(
                color = tint.copy(alpha = alpha * pulse),
                topLeft = Offset(px - pSize * 0.75f, py - pSize * 0.36f),
                size = Size(pSize * 1.5f, pSize * 0.72f)
            )
            drawOval(
                color = Color.White.copy(alpha = 0.36f * alpha),
                topLeft = Offset(px - pSize * 0.75f, py - pSize * 0.36f),
                size = Size(pSize * 1.5f, pSize * 0.72f),
                style = Stroke(width = 0.7f)
            )
        }
    }
}

