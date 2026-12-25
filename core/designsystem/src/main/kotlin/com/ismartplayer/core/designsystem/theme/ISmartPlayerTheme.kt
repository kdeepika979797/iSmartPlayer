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

enum class AppThemeMode {
    DARK,
    LIGHT,
    AMOLED,
    SYSTEM
}

enum class AccentPalette(
    val displayName: String,
    val primary: Color,
    val secondary: Color,
    val tertiary: Color
) {
    ELECTRIC_VIOLET(
        displayName = "Electric Blue & Violet",
        primary = Color(0xFF4F8CFF),
        secondary = Color(0xFF8B5CF6),
        tertiary = Color(0xFF22D3EE)
    ),
    CYBER_CYAN(
        displayName = "Cyber Cyan",
        primary = Color(0xFF06B6D4),
        secondary = Color(0xFF6366F1),
        tertiary = Color(0xFF34D399)
    ),
    PLASMA_PURPLE(
        displayName = "Plasma Purple",
        primary = Color(0xFFA855F7),
        secondary = Color(0xFF3B82F6),
        tertiary = Color(0xFFF472B6)
    ),
    EMERALD_PULSE(
        displayName = "Emerald Pulse",
        primary = Color(0xFF10B981),
        secondary = Color(0xFF3B82F6),
        tertiary = Color(0xFF8B5CF6)
    )
}

object SmartPlayerColors {
    val DarkBackground = Color(0xFF0B0E14)
    val DarkSurface = Color(0xFF121620)
    val DarkSurfaceVariant = Color(0xFF1B2130)
    val DarkSurfaceContainerHigh = Color(0xFF232A3C)
    val AmoledBackground = Color(0xFF000000)
    val AmoledSurface = Color(0xFF0A0C10)
    val AmoledSurfaceVariant = Color(0xFF141821)
    val OnDark = Color(0xFFF1F5F9)
    val OnDarkMuted = Color(0xFF94A3B8)
    val LightBackground = Color(0xFFF5F7FB)
    val LightSurface = Color(0xFFFFFFFF)
    val LightSurfaceVariant = Color(0xFFE9EEF6)
    val OnLight = Color(0xFF0F172A)
    val OnLightMuted = Color(0xFF475569)
    val Error = Color(0xFFEF4444)
    val Success = Color(0xFF22C55E)
    val Warning = Color(0xFFF59E0B)
    val OverlayScrim = Color(0xB3000000)
}

private fun buildDarkColors(palette: AccentPalette, amoled: Boolean): ColorScheme = darkColorScheme(
    primary = palette.primary,
    onPrimary = Color.White,
    primaryContainer = palette.primary.copy(alpha = 0.22f),
    onPrimaryContainer = palette.primary.copy(alpha = 1f),
    secondary = palette.secondary,
    onSecondary = Color.White,
    secondaryContainer = palette.secondary.copy(alpha = 0.22f),
    onSecondaryContainer = Color(0xFFE9D5FF),
    tertiary = palette.tertiary,
    onTertiary = Color(0xFF042F2E),
    background = if (amoled) SmartPlayerColors.AmoledBackground else SmartPlayerColors.DarkBackground,
    onBackground = SmartPlayerColors.OnDark,
    surface = if (amoled) SmartPlayerColors.AmoledSurface else SmartPlayerColors.DarkSurface,
    onSurface = SmartPlayerColors.OnDark,
    surfaceVariant = if (amoled) SmartPlayerColors.AmoledSurfaceVariant else SmartPlayerColors.DarkSurfaceVariant,
    onSurfaceVariant = SmartPlayerColors.OnDarkMuted,
    surfaceContainerLowest = if (amoled) Color.Black else Color(0xFF080B10),
    surfaceContainerLow = if (amoled) Color(0xFF07090D) else Color(0xFF0F131C),
    surfaceContainer = if (amoled) SmartPlayerColors.AmoledSurface else SmartPlayerColors.DarkSurface,
    surfaceContainerHigh = if (amoled) Color(0xFF141821) else SmartPlayerColors.DarkSurfaceVariant,
    surfaceContainerHighest = if (amoled) Color(0xFF1D2230) else SmartPlayerColors.DarkSurfaceContainerHigh,
    outline = Color(0xFF2E374B),
    outlineVariant = Color(0xFF1E2534),
    error = SmartPlayerColors.Error,
    onError = Color.White
)

private fun buildLightColors(palette: AccentPalette): ColorScheme = lightColorScheme(
    primary = palette.primary,
    onPrimary = Color.White,
    primaryContainer = palette.primary.copy(alpha = 0.14f),
    onPrimaryContainer = palette.primary,
    secondary = palette.secondary,
    onSecondary = Color.White,
    secondaryContainer = palette.secondary.copy(alpha = 0.14f),
    onSecondaryContainer = palette.secondary,
    tertiary = palette.tertiary,
    background = SmartPlayerColors.LightBackground,
    onBackground = SmartPlayerColors.OnLight,
    surface = SmartPlayerColors.LightSurface,
    onSurface = SmartPlayerColors.OnLight,
    surfaceVariant = SmartPlayerColors.LightSurfaceVariant,
    onSurfaceVariant = SmartPlayerColors.OnLightMuted,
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
        lineHeight = 26.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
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
        fontSize = 15.sp,
        lineHeight = 22.sp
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
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.4.sp
    )
)

val SmartPlayerShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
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
        AppThemeMode.DARK, AppThemeMode.AMOLED -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> systemDark
    }
    val useAmoled = themeMode == AppThemeMode.AMOLED

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val base = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            if (useAmoled) {
                base.copy(
                    background = Color.Black,
                    surface = SmartPlayerColors.AmoledSurface,
                    surfaceVariant = SmartPlayerColors.AmoledSurfaceVariant
                )
            } else {
                base
            }
        }
        useDark -> buildDarkColors(accentPalette, useAmoled)
        else -> buildLightColors(accentPalette)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SmartPlayerTypography,
        shapes = SmartPlayerShapes,
        content = content
    )
}
