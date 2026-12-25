package com.ismartplayer.core.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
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
    val previewText: Color
) {
    DARK("Midnight", "Deep navy dark", Color(0xFF090C12), Color(0xFF121826), Color(0xFFF1F5F9)),
    AMOLED("OLED Black", "Pure battery-saving black", Color(0xFF000000), Color(0xFF0B0D12), Color(0xFFF8FAFC)),
    NORD("Nordic Slate", "Cool calm blue-grey", Color(0xFF1A202C), Color(0xFF242C3A), Color(0xFFECEFF4)),
    SEPIA_DARK("Cinema Warm", "Low-blue late-night mode", Color(0xFF13100D), Color(0xFF1F1A16), Color(0xFFF6EFE7)),
    LIGHT("Daylight", "Clean bright surface", Color(0xFFF4F6FB), Color(0xFFFFFFFF), Color(0xFF0F172A)),
    SYSTEM("System", "Follow Android setting", Color(0xFF1E293B), Color(0xFF334155), Color(0xFFF8FAFC))
}

enum class AccentPalette(
    val displayName: String,
    val shortName: String,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color
) {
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
        tertiary = Color(0xFFFACC15)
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
    onPrimary = Color.White,
    primaryContainer = palette.primary.copy(alpha = 0.20f),
    onPrimaryContainer = palette.primary,
    secondary = palette.secondary,
    onSecondary = Color.White,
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

private fun buildLightColors(palette: AccentPalette): ColorScheme = lightColorScheme(
    primary = palette.primary,
    onPrimary = Color.White,
    primaryContainer = palette.primary.copy(alpha = 0.12f),
    onPrimaryContainer = palette.primary,
    secondary = palette.secondary,
    onSecondary = Color.White,
    secondaryContainer = palette.secondary.copy(alpha = 0.12f),
    onSecondaryContainer = palette.secondary,
    tertiary = palette.tertiary,
    background = Color(0xFFF4F6FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFEBF0F7),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8FAFD),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFEFF3F9),
    surfaceContainerHighest = Color(0xFFE5ECF5),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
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
fun ISmartPlayerTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    accentPalette: AccentPalette = AccentPalette.ELECTRIC_VIOLET,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AppThemeMode.DARK, AppThemeMode.AMOLED, AppThemeMode.NORD, AppThemeMode.SEPIA_DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> systemDark
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val base = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            when (themeMode) {
                AppThemeMode.AMOLED -> base.copy(background = Color.Black, surface = Color(0xFF0A0D12), surfaceVariant = Color(0xFF141821))
                AppThemeMode.SEPIA_DARK -> base.copy(background = Color(0xFF13100D), surface = Color(0xFF1F1A16))
                else -> base
            }
        }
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

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SmartPlayerTypography,
        shapes = SmartPlayerShapes,
        content = content
    )
}
