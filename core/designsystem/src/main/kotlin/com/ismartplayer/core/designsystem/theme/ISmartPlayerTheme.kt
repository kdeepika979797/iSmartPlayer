package com.ismartplayer.core.designsystem.theme

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AppThemeMode(
    val displayName: String,
    val description: String,
    val previewBg: Color,
    val previewSurface: Color,
    val previewText: Color,
    val vibeTag: String = "",
    val auraPrimary: Color = Color(0xFF4F8CFF),
    val auraSecondary: Color = Color(0xFF8B5CF6),
    val defaultAccent: AccentPalette? = null,
    val isConceptTheme: Boolean = false,
    val isGlassStyle: Boolean = false,
    val isLightTheme: Boolean = false
) {
    // Movie-Concept, Glass & iOS Signature Themes
    IOS_LIGHT_GLASS(
        displayName = "iOS Frost",
        description = "Bright Cupertino liquid glass",
        previewBg = Color(0xFFEAF1FB),
        previewSurface = Color(0xFFFFFFFF),
        previewText = Color(0xFF0F172A),
        vibeTag = "iOS",
        auraPrimary = Color(0xFF007AFF),
        auraSecondary = Color(0xFF5856D6),
        defaultAccent = AccentPalette.IOS_BLUE,
        isConceptTheme = true,
        isGlassStyle = true,
        isLightTheme = true
    ),
    IOS_DARK_GLASS(
        displayName = "iOS Obsidian",
        description = "Dark Cupertino frosted glass",
        previewBg = Color(0xFF0D0F14),
        previewSurface = Color(0xFF1C2029),
        previewText = Color(0xFFF5F7FA),
        vibeTag = "iOS",
        auraPrimary = Color(0xFF0A84FF),
        auraSecondary = Color(0xFF64D2FF),
        defaultAccent = AccentPalette.IOS_DARK_AZURE,
        isConceptTheme = true,
        isGlassStyle = true
    ),
    CLEAR_GLASS(
        displayName = "Pure Crystal",
        description = "Ultra-transparent hairline glass",
        previewBg = Color(0xFF050D1A),
        previewSurface = Color(0xFF0F223A),
        previewText = Color(0xFFF6FBFF),
        vibeTag = "CLEAR",
        auraPrimary = Color(0xFFE0F2FE),
        auraSecondary = Color(0xFF7DD3FC),
        defaultAccent = AccentPalette.PURE_CRYSTAL,
        isConceptTheme = true,
        isGlassStyle = true
    ),
    VISION_SPATIAL(
        displayName = "Spatial Glass",
        description = "Translucent vision window UI",
        previewBg = Color(0xFF0A1019),
        previewSurface = Color(0xFF1A2433),
        previewText = Color(0xFFF8FAFC),
        vibeTag = "SPATIAL",
        auraPrimary = Color(0xFFBFE6FF),
        auraSecondary = Color(0xFFA78BFA),
        defaultAccent = AccentPalette.SPATIAL_PLATINUM,
        isConceptTheme = true,
        isGlassStyle = true
    ),
    SAKURA_GLASS(
        displayName = "Sakura Frost",
        description = "Blossom petals & rose glass",
        previewBg = Color(0xFF160B15),
        previewSurface = Color(0xFF281525),
        previewText = Color(0xFFFFF1F7),
        vibeTag = "SAKURA",
        auraPrimary = Color(0xFFF9A8D4),
        auraSecondary = Color(0xFFFDA4AF),
        defaultAccent = AccentPalette.SAKURA_BLOSSOM,
        isConceptTheme = true,
        isGlassStyle = true
    ),
    LIQUID_GLASS(
        displayName = "Liquid Glass",
        description = "Crystal frosted transparent UI",
        previewBg = Color(0xFF07111E),
        previewSurface = Color(0xFF142A42),
        previewText = Color(0xFFF4F9FF),
        vibeTag = "GLASS",
        auraPrimary = Color(0xFF7DD3FC),
        auraSecondary = Color(0xFFC4B5FD),
        defaultAccent = AccentPalette.CRYSTAL_GLASS,
        isConceptTheme = true,
        isGlassStyle = true
    ),
    LATVERIA_DOOM(
        displayName = "Latveria Doom",
        description = "Forged armor & emerald hex",
        previewBg = Color(0xFF060A08),
        previewSurface = Color(0xFF101915),
        previewText = Color(0xFFE6F4EC),
        vibeTag = "DOOM",
        auraPrimary = Color(0xFF00E676),
        auraSecondary = Color(0xFF76FF03),
        defaultAccent = AccentPalette.DOOM_EMERALD,
        isConceptTheme = true
    ),
    SPIDER_VERSE(
        displayName = "Multiverse Glitch",
        description = "Comic ink, magenta & cyan",
        previewBg = Color(0xFF0A0614),
        previewSurface = Color(0xFF170E2A),
        previewText = Color(0xFFFBF5FF),
        vibeTag = "GLITCH",
        auraPrimary = Color(0xFFFF1F6E),
        auraSecondary = Color(0xFF00E5FF),
        defaultAccent = AccentPalette.MULTIVERSE_GLITCH,
        isConceptTheme = true
    ),
    SYNTHWAVE_84(
        displayName = "Synthwave 84",
        description = "Arcade indigo & laser pink",
        previewBg = Color(0xFF0B0418),
        previewSurface = Color(0xFF180B33),
        previewText = Color(0xFFFDF2FF),
        vibeTag = "RETRO",
        auraPrimary = Color(0xFFFF2E97),
        auraSecondary = Color(0xFF00F0FF),
        defaultAccent = AccentPalette.LASER_SYNTH,
        isConceptTheme = true
    ),
    DUNE_ARRAKIS(
        displayName = "Arrakis Spice",
        description = "Scorched dune & amber glow",
        previewBg = Color(0xFF0F0A07),
        previewSurface = Color(0xFF1F140D),
        previewText = Color(0xFFFAF0E4),
        vibeTag = "SPICE",
        auraPrimary = Color(0xFFFF9100),
        auraSecondary = Color(0xFFFF3D00),
        defaultAccent = AccentPalette.ARRAKIS_SPICE,
        isConceptTheme = true
    ),
    BLADE_RUNNER(
        displayName = "Neon 2049",
        description = "Rain slate, teal & orange",
        previewBg = Color(0xFF060E12),
        previewSurface = Color(0xFF0E1D26),
        previewText = Color(0xFFE6F7FA),
        vibeTag = "CYBER",
        auraPrimary = Color(0xFF00F0FF),
        auraSecondary = Color(0xFFFF6D00),
        defaultAccent = AccentPalette.REPLICANT_TEAL,
        isConceptTheme = true
    ),
    GOTHAM_NOIR(
        displayName = "Gotham Noir",
        description = "Tactical steel & signal gold",
        previewBg = Color(0xFF08090B),
        previewSurface = Color(0xFF13161B),
        previewText = Color(0xFFF2F4F7),
        vibeTag = "NOIR",
        auraPrimary = Color(0xFFFFD54F),
        auraSecondary = Color(0xFF78909C),
        defaultAccent = AccentPalette.SIGNAL_GOLD,
        isConceptTheme = true
    ),
    BRAT_ACID(
        displayName = "Cyber Lime",
        description = "Y2K void & electric acid",
        previewBg = Color(0xFF070805),
        previewSurface = Color(0xFF12150C),
        previewText = Color(0xFFF4F9E6),
        vibeTag = "Y2K",
        auraPrimary = Color(0xFFC6FF00),
        auraSecondary = Color(0xFF9D4EDD),
        defaultAccent = AccentPalette.ACID_LIME,
        isConceptTheme = true
    ),
    COSMIC_VOID(
        displayName = "Interstellar",
        description = "Event horizon & pulsar blue",
        previewBg = Color(0xFF04060D),
        previewSurface = Color(0xFF0C1224),
        previewText = Color(0xFFECF4FF),
        vibeTag = "COSMOS",
        auraPrimary = Color(0xFF4CC9F0),
        auraSecondary = Color(0xFFF4A261),
        defaultAccent = AccentPalette.PULSAR_BLUE,
        isConceptTheme = true
    ),

    // Classic Themes (kept for backwards compatibility)
    DARK(
        displayName = "Midnight",
        description = "Deep navy dark",
        previewBg = Color(0xFF090C12),
        previewSurface = Color(0xFF121826),
        previewText = Color(0xFFF1F5F9),
        vibeTag = "CLASSIC",
        auraPrimary = Color(0xFF4F8CFF),
        auraSecondary = Color(0xFF8B5CF6)
    ),
    AMOLED(
        displayName = "OLED Black",
        description = "Pure battery-saving black",
        previewBg = Color(0xFF000000),
        previewSurface = Color(0xFF0B0D12),
        previewText = Color(0xFFF8FAFC),
        vibeTag = "OLED",
        auraPrimary = Color(0xFF6366F1),
        auraSecondary = Color(0xFF22D3EE)
    ),
    NORD(
        displayName = "Nordic Slate",
        description = "Cool calm blue-grey",
        previewBg = Color(0xFF1A202C),
        previewSurface = Color(0xFF242C3A),
        previewText = Color(0xFFECEFF4),
        vibeTag = "CALM",
        auraPrimary = Color(0xFF88C0D0),
        auraSecondary = Color(0xFF81A1C1)
    ),
    SEPIA_DARK(
        displayName = "Cinema Warm",
        description = "Low-blue late-night mode",
        previewBg = Color(0xFF13100D),
        previewSurface = Color(0xFF1F1A16),
        previewText = Color(0xFFF6EFE7),
        vibeTag = "WARM",
        auraPrimary = Color(0xFFF59E0B),
        auraSecondary = Color(0xFFD97706)
    ),
    LIGHT(
        displayName = "Daylight",
        description = "Clean bright surface",
        previewBg = Color(0xFFF4F6FB),
        previewSurface = Color(0xFFFFFFFF),
        previewText = Color(0xFF0F172A),
        vibeTag = "LIGHT",
        auraPrimary = Color(0xFF3B82F6),
        auraSecondary = Color(0xFF8B5CF6)
    ),
    SYSTEM(
        displayName = "System",
        description = "Follow Android setting",
        previewBg = Color(0xFF1E293B),
        previewSurface = Color(0xFF334155),
        previewText = Color(0xFFF8FAFC),
        vibeTag = "AUTO",
        auraPrimary = Color(0xFF4F8CFF),
        auraSecondary = Color(0xFF8B5CF6)
    )
}

enum class AccentPalette(
    val displayName: String,
    val shortName: String,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val onPrimary: Color = Color.White,
    val onSecondary: Color = Color.White
) {
    // Concept-inspired signature accents
    IOS_BLUE(
        displayName = "Cupertino Blue & Iris",
        shortName = "iOS",
        primary = Color(0xFF007AFF),
        secondary = Color(0xFF5856D6),
        tertiary = Color(0xFFFF375F),
        onPrimary = Color.White,
        onSecondary = Color.White
    ),
    IOS_DARK_AZURE(
        displayName = "iOS Dark Azure",
        shortName = "Azure",
        primary = Color(0xFF0A84FF),
        secondary = Color(0xFF64D2FF),
        tertiary = Color(0xFFBF5AF2),
        onPrimary = Color.White,
        onSecondary = Color(0xFF031926)
    ),
    PURE_CRYSTAL(
        displayName = "Pure Crystal Glass",
        shortName = "Crystal",
        primary = Color(0xFFE0F2FE),
        secondary = Color(0xFF7DD3FC),
        tertiary = Color(0xFFF0ABFC),
        onPrimary = Color(0xFF051829),
        onSecondary = Color(0xFF041D2E)
    ),
    SPATIAL_PLATINUM(
        displayName = "Spatial Platinum",
        shortName = "Spatial",
        primary = Color(0xFFBFE6FF),
        secondary = Color(0xFFA78BFA),
        tertiary = Color(0xFF6EE7B7),
        onPrimary = Color(0xFF0A1424),
        onSecondary = Color(0xFF170D2E)
    ),
    SAKURA_BLOSSOM(
        displayName = "Sakura Blossom",
        shortName = "Sakura",
        primary = Color(0xFFF9A8D4),
        secondary = Color(0xFFFDA4AF),
        tertiary = Color(0xFFFDE68A),
        onPrimary = Color(0xFF2B0B1E),
        onSecondary = Color(0xFF2E0D14)
    ),
    CRYSTAL_GLASS(
        displayName = "Crystal Frosted Glass",
        shortName = "Glass",
        primary = Color(0xFF7DD3FC),
        secondary = Color(0xFFC4B5FD),
        tertiary = Color(0xFFF9A8D4),
        onPrimary = Color(0xFF041826),
        onSecondary = Color(0xFF180D2F)
    ),
    DOOM_EMERALD(
        displayName = "Doom Emerald & Steel",
        shortName = "Doom",
        primary = Color(0xFF00E676),
        secondary = Color(0xFF76FF03),
        tertiary = Color(0xFFA7C4B5),
        onPrimary = Color(0xFF03170B),
        onSecondary = Color(0xFF0B1A02)
    ),
    MULTIVERSE_GLITCH(
        displayName = "Multiverse Glitch",
        shortName = "Glitch",
        primary = Color(0xFFFF1F6E),
        secondary = Color(0xFF00E5FF),
        tertiary = Color(0xFFFFE600),
        onPrimary = Color.White,
        onSecondary = Color(0xFF001B21)
    ),
    LASER_SYNTH(
        displayName = "Laser Synthwave",
        shortName = "Synth",
        primary = Color(0xFFFF2E97),
        secondary = Color(0xFF00F0FF),
        tertiary = Color(0xFFA855F7),
        onPrimary = Color.White,
        onSecondary = Color(0xFF001C22)
    ),
    ARRAKIS_SPICE(
        displayName = "Arrakis Spice",
        shortName = "Spice",
        primary = Color(0xFFFF9100),
        secondary = Color(0xFFFF3D00),
        tertiary = Color(0xFFFFD180),
        onPrimary = Color(0xFF1F0C00),
        onSecondary = Color.White
    ),
    REPLICANT_TEAL(
        displayName = "Replicant Teal",
        shortName = "2049",
        primary = Color(0xFF00F0FF),
        secondary = Color(0xFFFF6D00),
        tertiary = Color(0xFF80D8FF),
        onPrimary = Color(0xFF001B20),
        onSecondary = Color(0xFF1F0A00)
    ),
    SIGNAL_GOLD(
        displayName = "Signal Gold",
        shortName = "Noir",
        primary = Color(0xFFFFD54F),
        secondary = Color(0xFF90A4AE),
        tertiary = Color(0xFFFFE082),
        onPrimary = Color(0xFF1A1400),
        onSecondary = Color(0xFF0B1014)
    ),
    ACID_LIME(
        displayName = "Cyber Acid Lime",
        shortName = "Acid",
        primary = Color(0xFFC6FF00),
        secondary = Color(0xFF9D4EDD),
        tertiary = Color(0xFF00F5D4),
        onPrimary = Color(0xFF111900),
        onSecondary = Color.White
    ),
    PULSAR_BLUE(
        displayName = "Pulsar Horizon",
        shortName = "Cosmos",
        primary = Color(0xFF4CC9F0),
        secondary = Color(0xFFF4A261),
        tertiary = Color(0xFF7209B7),
        onPrimary = Color(0xFF021622),
        onSecondary = Color(0xFF200E00)
    ),

    // Classic accents
    ELECTRIC_VIOLET(
        displayName = "Electric Blue & Violet",
        shortName = "Electric",
        primary = Color(0xFF4F8CFF),
        secondary = Color(0xFF8B5CF6),
        tertiary = Color(0xFF22D3EE)
    ),
    CYBER_CYAN(
        displayName = "Cyber Cyan & Indigo",
        shortName = "Cyan",
        primary = Color(0xFF06B6D4),
        secondary = Color(0xFF6366F1),
        tertiary = Color(0xFF34D399)
    ),
    PLASMA_PURPLE(
        displayName = "Plasma Purple",
        shortName = "Plasma",
        primary = Color(0xFFA855F7),
        secondary = Color(0xFF3B82F6),
        tertiary = Color(0xFFF472B6)
    ),
    EMERALD_PULSE(
        displayName = "Emerald Pulse",
        shortName = "Emerald",
        primary = Color(0xFF10B981),
        secondary = Color(0xFF0EA5E9),
        tertiary = Color(0xFF8B5CF6)
    ),
    CRIMSON_EMBER(
        displayName = "Crimson Ember",
        shortName = "Crimson",
        primary = Color(0xFFF43F5E),
        secondary = Color(0xFFF59E0B),
        tertiary = Color(0xFFFB7185)
    ),
    SUNSET_GOLD(
        displayName = "Sunset Gold",
        shortName = "Gold",
        primary = Color(0xFFF59E0B),
        secondary = Color(0xFFF97316),
        tertiary = Color(0xFFFACC15),
        onPrimary = Color(0xFF1A0F00)
    ),
    ROSE_QUARTZ(
        displayName = "Rose Quartz",
        shortName = "Rose",
        primary = Color(0xFFEC4899),
        secondary = Color(0xFF8B5CF6),
        tertiary = Color(0xFF38BDF8)
    ),
    OCEAN_MINT(
        displayName = "Ocean Mint",
        shortName = "Mint",
        primary = Color(0xFF14B8A6),
        secondary = Color(0xFF3B82F6),
        tertiary = Color(0xFF2DD4BF)
    )
}

@Immutable
data class ThemeAtmosphere(
    val mode: AppThemeMode = AppThemeMode.DARK,
    val accent: AccentPalette = AccentPalette.ELECTRIC_VIOLET,
    val auraPrimary: Color = Color(0xFF4F8CFF),
    val auraSecondary: Color = Color(0xFF8B5CF6),
    val isDark: Boolean = true,
    val isConceptTheme: Boolean = false,
    val themeEffectsLevel: String = "CINEMATIC",
    val cardAlpha: Float = 0.94f,
    val borderGlowColor: Color = Color(0xFF4F8CFF),
    val sceneTagline: String = ""
)

val LocalThemeAtmosphere = compositionLocalOf { ThemeAtmosphere() }

object SmartPlayerColors {
    val Error = Color(0xFFEF4444)
    val Success = Color(0xFF22C55E)
    val Warning = Color(0xFFF59E0B)
    val OverlayScrim = Color(0xB3000000)
}

private fun buildDarkColors(
    palette: AccentPalette,
    bg: Color,
    surface: Color,
    surfaceVariant: Color,
    surfaceHigh: Color,
    outline: Color,
    outlineVariant: Color,
    onSurface: Color = Color(0xFFF1F5F9),
    onMuted: Color = Color(0xFF94A3B8)
): ColorScheme = darkColorScheme(
    primary = palette.primary,
    onPrimary = palette.onPrimary,
    primaryContainer = palette.primary.copy(alpha = 0.20f),
    onPrimaryContainer = palette.primary,
    secondary = palette.secondary,
    onSecondary = palette.onSecondary,
    secondaryContainer = palette.secondary.copy(alpha = 0.20f),
    onSecondaryContainer = palette.secondary,
    tertiary = palette.tertiary,
    onTertiary = Color(0xFF042F2E),
    background = bg,
    onBackground = onSurface,
    surface = surface,
    onSurface = onSurface,
    surfaceVariant = surfaceVariant,
    onSurfaceVariant = onMuted,
    surfaceContainerLowest = bg,
    surfaceContainerLow = bg,
    surfaceContainer = surface,
    surfaceContainerHigh = surfaceVariant,
    surfaceContainerHighest = surfaceHigh,
    outline = outline,
    outlineVariant = outlineVariant,
    error = SmartPlayerColors.Error,
    onError = Color.White
)

private fun buildLightColors(
    palette: AccentPalette,
    bg: Color = Color(0xFFF4F6FB),
    surface: Color = Color(0xFFFFFFFF),
    surfaceVariant: Color = Color(0xFFEBF0F7),
    surfaceHigh: Color = Color(0xFFE5ECF5),
    outline: Color = Color(0xFFCBD5E1),
    outlineVariant: Color = Color(0xFFE2E8F0)
): ColorScheme = lightColorScheme(
    primary = palette.primary,
    onPrimary = palette.onPrimary,
    primaryContainer = palette.primary.copy(alpha = 0.14f),
    onPrimaryContainer = palette.primary,
    secondary = palette.secondary,
    onSecondary = palette.onSecondary,
    secondaryContainer = palette.secondary.copy(alpha = 0.14f),
    onSecondaryContainer = palette.secondary,
    tertiary = palette.tertiary,
    background = bg,
    onBackground = Color(0xFF0F172A),
    surface = surface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = surfaceVariant,
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = surface,
    surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainer = surface,
    surfaceContainerHigh = surfaceVariant,
    surfaceContainerHighest = surfaceHigh,
    outline = outline,
    outlineVariant = outlineVariant,
    error = SmartPlayerColors.Error,
    onError = Color.White
)

val SmartPlayerTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.3.sp
    )
)

val SmartPlayerShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
private fun animateThemeColor(target: Color): Color {
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "themeColor"
    )
    return color
}

private fun shapesForTheme(mode: AppThemeMode): Shapes = when (mode) {
    AppThemeMode.IOS_LIGHT_GLASS,
    AppThemeMode.IOS_DARK_GLASS -> Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(26.dp),
        extraLarge = RoundedCornerShape(32.dp)
    )
    AppThemeMode.CLEAR_GLASS,
    AppThemeMode.VISION_SPATIAL,
    AppThemeMode.SAKURA_GLASS,
    AppThemeMode.LIQUID_GLASS -> Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(16.dp),
        medium = RoundedCornerShape(22.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(34.dp)
    )
    AppThemeMode.LATVERIA_DOOM -> Shapes(
        extraSmall = CutCornerShape(4.dp),
        small = CutCornerShape(8.dp),
        medium = CutCornerShape(12.dp),
        large = CutCornerShape(16.dp),
        extraLarge = CutCornerShape(22.dp)
    )
    AppThemeMode.SPIDER_VERSE -> Shapes(
        extraSmall = CutCornerShape(topEnd = 6.dp, bottomStart = 6.dp),
        small = CutCornerShape(topEnd = 10.dp, bottomStart = 10.dp),
        medium = CutCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomEnd = 4.dp, bottomStart = 16.dp),
        large = CutCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp),
        extraLarge = CutCornerShape(topStart = 8.dp, topEnd = 26.dp, bottomEnd = 8.dp, bottomStart = 26.dp)
    )
    AppThemeMode.BLADE_RUNNER -> Shapes(
        extraSmall = CutCornerShape(topStart = 5.dp, bottomEnd = 5.dp),
        small = CutCornerShape(topStart = 8.dp, bottomEnd = 8.dp, topEnd = 2.dp, bottomStart = 2.dp),
        medium = CutCornerShape(topStart = 14.dp, bottomEnd = 14.dp, topEnd = 3.dp, bottomStart = 3.dp),
        large = CutCornerShape(topStart = 18.dp, bottomEnd = 18.dp, topEnd = 4.dp, bottomStart = 4.dp),
        extraLarge = CutCornerShape(topStart = 24.dp, bottomEnd = 24.dp, topEnd = 6.dp, bottomStart = 6.dp)
    )
    AppThemeMode.SYNTHWAVE_84 -> Shapes(
        extraSmall = RoundedCornerShape(3.dp),
        small = RoundedCornerShape(6.dp),
        medium = RoundedCornerShape(10.dp),
        large = RoundedCornerShape(14.dp),
        extraLarge = RoundedCornerShape(18.dp)
    )
    AppThemeMode.DUNE_ARRAKIS -> Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(22.dp),
        large = RoundedCornerShape(26.dp),
        extraLarge = RoundedCornerShape(32.dp)
    )
    AppThemeMode.GOTHAM_NOIR -> Shapes(
        extraSmall = RoundedCornerShape(2.dp),
        small = RoundedCornerShape(4.dp),
        medium = RoundedCornerShape(6.dp),
        large = RoundedCornerShape(8.dp),
        extraLarge = RoundedCornerShape(12.dp)
    )
    AppThemeMode.BRAT_ACID -> Shapes(
        extraSmall = RoundedCornerShape(10.dp),
        small = RoundedCornerShape(16.dp),
        medium = RoundedCornerShape(24.dp),
        large = RoundedCornerShape(28.dp),
        extraLarge = RoundedCornerShape(34.dp)
    )
    AppThemeMode.COSMIC_VOID -> Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(20.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(30.dp)
    )
    else -> SmartPlayerShapes
}

private fun taglineForTheme(mode: AppThemeMode): String = when (mode) {
    AppThemeMode.IOS_LIGHT_GLASS -> "Cupertino frosted pearl • Mesh light orbs • Specular rim"
    AppThemeMode.IOS_DARK_GLASS -> "Dark Cupertino glass • Drifting ambient mesh • Soft sheen"
    AppThemeMode.CLEAR_GLASS -> "Ultra-clear hairline panes • Caustic light • Crystal bokeh"
    AppThemeMode.VISION_SPATIAL -> "Spatial window glass • Horizon rings • Platinum glow"
    AppThemeMode.SAKURA_GLASS -> "Translucent rose glass • Drifting sakura petals • Dusk mist"
    AppThemeMode.LIQUID_GLASS -> "Crystal frosted transparent UI • Aurora ribbons • Prism bubbles"
    AppThemeMode.LATVERIA_DOOM -> "Arcane hex reactor • Forged armor sheen • Plasma embers"
    AppThemeMode.SPIDER_VERSE -> "Swinging spider • Live web shots • Glitch halftones"
    AppThemeMode.SYNTHWAVE_84 -> "Outrun striped sun • Scrolling neon grid • VHS stars"
    AppThemeMode.DUNE_ARRAKIS -> "Golden eclipse • Living dunes • Drifting spice dust"
    AppThemeMode.BLADE_RUNNER -> "Cyber rain • Spinning holo-reticle • Neon fog shafts"
    AppThemeMode.GOTHAM_NOIR -> "Sweeping signal beacon • Storm rain • Art-deco skyline"
    AppThemeMode.BRAT_ACID -> "Spinning Y2K stars • Acid aura blobs • Kinetic bounce"
    AppThemeMode.COSMIC_VOID -> "Accretion black hole • Parallax stars • Shooting comets"
    else -> mode.description
}

@Composable
fun ISmartPlayerTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    accentPalette: AccentPalette = AccentPalette.ELECTRIC_VIOLET,
    dynamicColor: Boolean = false,
    effectsLevel: String = "CINEMATIC",
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val useDark = when {
        themeMode.isLightTheme -> false
        themeMode == AppThemeMode.SYSTEM -> systemDark
        else -> true
    }

    val targetScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val base = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            when (themeMode) {
                AppThemeMode.AMOLED -> base.copy(background = Color.Black, surface = Color(0xFF0A0D12), surfaceVariant = Color(0xFF141821))
                AppThemeMode.SEPIA_DARK -> base.copy(background = Color(0xFF13100D), surface = Color(0xFF1F1A16))
                else -> base
            }
        }
        themeMode == AppThemeMode.IOS_LIGHT_GLASS -> buildLightColors(
            palette = accentPalette,
            bg = Color(0xFFEAF1FB),
            surface = Color(0xFFF6F9FE),
            surfaceVariant = Color(0xFFE4ECF8),
            surfaceHigh = Color(0xFFDCE6F5),
            outline = Color(0xB3FFFFFF),
            outlineVariant = Color(0x80CBD5E1)
        )
        themeMode == AppThemeMode.IOS_DARK_GLASS -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF0B0E14),
            surface = Color(0xFF161A23),
            surfaceVariant = Color(0xFF212633),
            surfaceHigh = Color(0xFF2B3242),
            outline = Color(0x66FFFFFF),
            outlineVariant = Color(0x33FFFFFF),
            onSurface = Color(0xFFF5F7FA),
            onMuted = Color(0xFFAEB6C5)
        )
        themeMode == AppThemeMode.CLEAR_GLASS -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF040B16),
            surface = Color(0xFF0B1C30),
            surfaceVariant = Color(0xFF122B47),
            surfaceHigh = Color(0xFF1A3C61),
            outline = Color(0x99E0F2FE),
            outlineVariant = Color(0x4DFFFFFF),
            onSurface = Color(0xFFF6FBFF),
            onMuted = Color(0xFFCAE3F7)
        )
        themeMode == AppThemeMode.VISION_SPATIAL -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF0A1019),
            surface = Color(0xFF141D2B),
            surfaceVariant = Color(0xFF1F2C40),
            surfaceHigh = Color(0xFF293A54),
            outline = Color(0x73E2E8F0),
            outlineVariant = Color(0x38FFFFFF),
            onSurface = Color(0xFFF8FAFC),
            onMuted = Color(0xFFCBD5E1)
        )
        themeMode == AppThemeMode.SAKURA_GLASS -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF160B15),
            surface = Color(0xFF241322),
            surfaceVariant = Color(0xFF331B30),
            surfaceHigh = Color(0xFF42243E),
            outline = Color(0x73FBCFE8),
            outlineVariant = Color(0x3DFDA4AF),
            onSurface = Color(0xFFFFF1F7),
            onMuted = Color(0xFFE5BFD2)
        )
        themeMode == AppThemeMode.LIQUID_GLASS -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF07111E),
            surface = Color(0xFF102033),
            surfaceVariant = Color(0xFF182F4A),
            surfaceHigh = Color(0xFF223F61),
            outline = Color(0x80BAE6FD),
            outlineVariant = Color(0x40FFFFFF),
            onSurface = Color(0xFFF4F9FF),
            onMuted = Color(0xFFC2D7E8)
        )
        themeMode == AppThemeMode.LATVERIA_DOOM -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF060A08),
            surface = Color(0xFF0F1713),
            surfaceVariant = Color(0xFF16221C),
            surfaceHigh = Color(0xFF1F3028),
            outline = Color(0xFF3E594B),
            outlineVariant = Color(0xFF1E2D26),
            onSurface = Color(0xFFE6F4EC),
            onMuted = Color(0xFF8CA89A)
        )
        themeMode == AppThemeMode.SPIDER_VERSE -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF0A0614),
            surface = Color(0xFF150D26),
            surfaceVariant = Color(0xFF21143B),
            surfaceHigh = Color(0xFF2D1B4F),
            outline = Color(0xFF532C85),
            outlineVariant = Color(0xFF2D194C),
            onSurface = Color(0xFFFBF5FF),
            onMuted = Color(0xFFBBA5DA)
        )
        themeMode == AppThemeMode.SYNTHWAVE_84 -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF0B0418),
            surface = Color(0xFF160A2E),
            surfaceVariant = Color(0xFF231047),
            surfaceHigh = Color(0xFF301760),
            outline = Color(0xFF5E2B99),
            outlineVariant = Color(0xFF301552),
            onSurface = Color(0xFFFDF2FF),
            onMuted = Color(0xFFC2A2E0)
        )
        themeMode == AppThemeMode.DUNE_ARRAKIS -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF0F0A07),
            surface = Color(0xFF1B120C),
            surfaceVariant = Color(0xFF291C13),
            surfaceHigh = Color(0xFF38261A),
            outline = Color(0xFF66452E),
            outlineVariant = Color(0xFF352317),
            onSurface = Color(0xFFFAF0E4),
            onMuted = Color(0xFFC9AE91)
        )
        themeMode == AppThemeMode.BLADE_RUNNER -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF060E12),
            surface = Color(0xFF0E1A22),
            surfaceVariant = Color(0xFF152733),
            surfaceHigh = Color(0xFF1D3646),
            outline = Color(0xFF2E5A6E),
            outlineVariant = Color(0xFF1B3442),
            onSurface = Color(0xFFE6F7FA),
            onMuted = Color(0xFF8BB2BD)
        )
        themeMode == AppThemeMode.GOTHAM_NOIR -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF08090B),
            surface = Color(0xFF111317),
            surfaceVariant = Color(0xFF1A1D23),
            surfaceHigh = Color(0xFF242830),
            outline = Color(0xFF454C59),
            outlineVariant = Color(0xFF23272F),
            onSurface = Color(0xFFF2F4F7),
            onMuted = Color(0xFF9EA6B5)
        )
        themeMode == AppThemeMode.BRAT_ACID -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF070805),
            surface = Color(0xFF11130C),
            surfaceVariant = Color(0xFF1B1F13),
            surfaceHigh = Color(0xFF272C1A),
            outline = Color(0xFF4F5931),
            outlineVariant = Color(0xFF272D19),
            onSurface = Color(0xFFF4F9E6),
            onMuted = Color(0xFFA9B487)
        )
        themeMode == AppThemeMode.COSMIC_VOID -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF04060D),
            surface = Color(0xFF0B1020),
            surfaceVariant = Color(0xFF121B33),
            surfaceHigh = Color(0xFF1A2647),
            outline = Color(0xFF2F4478),
            outlineVariant = Color(0xFF182442),
            onSurface = Color(0xFFECF4FF),
            onMuted = Color(0xFF91A7CC)
        )
        themeMode == AppThemeMode.AMOLED -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF000000),
            surface = Color(0xFF0B0D12),
            surfaceVariant = Color(0xFF151923),
            surfaceHigh = Color(0xFF1F2534),
            outline = Color(0xFF283044),
            outlineVariant = Color(0xFF161B26)
        )
        themeMode == AppThemeMode.NORD -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF1A202C),
            surface = Color(0xFF242C3A),
            surfaceVariant = Color(0xFF2E3849),
            surfaceHigh = Color(0xFF394459),
            outline = Color(0xFF475569),
            outlineVariant = Color(0xFF2F3A4C),
            onSurface = Color(0xFFECEFF4),
            onMuted = Color(0xFFA0AEC0)
        )
        themeMode == AppThemeMode.SEPIA_DARK -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF13100D),
            surface = Color(0xFF1F1A16),
            surfaceVariant = Color(0xFF2B241E),
            surfaceHigh = Color(0xFF372E26),
            outline = Color(0xFF4B3E33),
            outlineVariant = Color(0xFF2F261F),
            onSurface = Color(0xFFF6EFE7),
            onMuted = Color(0xFFB5A495)
        )
        useDark -> buildDarkColors(
            palette = accentPalette,
            bg = Color(0xFF090C12),
            surface = Color(0xFF121826),
            surfaceVariant = Color(0xFF1B2335),
            surfaceHigh = Color(0xFF232D42),
            outline = Color(0xFF2D3850),
            outlineVariant = Color(0xFF1C2436)
        )
        else -> buildLightColors(accentPalette)
    }

    // Smooth cross-fade when switching themes or accents live
    val animatedScheme = targetScheme.copy(
        primary = animateThemeColor(targetScheme.primary),
        onPrimary = animateThemeColor(targetScheme.onPrimary),
        primaryContainer = animateThemeColor(targetScheme.primaryContainer),
        onPrimaryContainer = animateThemeColor(targetScheme.onPrimaryContainer),
        secondary = animateThemeColor(targetScheme.secondary),
        onSecondary = animateThemeColor(targetScheme.onSecondary),
        secondaryContainer = animateThemeColor(targetScheme.secondaryContainer),
        tertiary = animateThemeColor(targetScheme.tertiary),
        background = animateThemeColor(targetScheme.background),
        onBackground = animateThemeColor(targetScheme.onBackground),
        surface = animateThemeColor(targetScheme.surface),
        onSurface = animateThemeColor(targetScheme.onSurface),
        surfaceVariant = animateThemeColor(targetScheme.surfaceVariant),
        onSurfaceVariant = animateThemeColor(targetScheme.onSurfaceVariant),
        surfaceContainer = animateThemeColor(targetScheme.surfaceContainer),
        surfaceContainerHigh = animateThemeColor(targetScheme.surfaceContainerHigh),
        surfaceContainerHighest = animateThemeColor(targetScheme.surfaceContainerHighest),
        outline = animateThemeColor(targetScheme.outline),
        outlineVariant = animateThemeColor(targetScheme.outlineVariant)
    )

    val auraPrimary = animateThemeColor(
        if (themeMode.isConceptTheme) accentPalette.primary else themeMode.auraPrimary
    )
    val auraSecondary = animateThemeColor(
        if (themeMode.isConceptTheme) accentPalette.secondary else themeMode.auraSecondary
    )

    val atmosphere = ThemeAtmosphere(
        mode = themeMode,
        accent = accentPalette,
        auraPrimary = auraPrimary,
        auraSecondary = auraSecondary,
        isDark = useDark,
        isConceptTheme = themeMode.isConceptTheme,
        themeEffectsLevel = effectsLevel,
        cardAlpha = when {
            themeMode == AppThemeMode.CLEAR_GLASS && effectsLevel != "OFF" -> 0.14f
            themeMode == AppThemeMode.IOS_LIGHT_GLASS && effectsLevel != "OFF" -> 0.62f
            themeMode.isGlassStyle && effectsLevel != "OFF" -> 0.24f
            themeMode.isConceptTheme && effectsLevel != "OFF" -> 0.78f
            themeMode == AppThemeMode.LIGHT -> 0.96f
            else -> 0.94f
        },
        borderGlowColor = auraPrimary,
        sceneTagline = taglineForTheme(themeMode)
    )

    CompositionLocalProvider(LocalThemeAtmosphere provides atmosphere) {
        MaterialTheme(
            colorScheme = animatedScheme,
            typography = SmartPlayerTypography,
            shapes = shapesForTheme(themeMode),
            content = content
        )
    }
}
