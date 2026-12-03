package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class ThemePreference {
    AMOLED_DARK,
    LIGHT,
    SYSTEM
}

data class SoftphoneSemanticColors(
    val emerald: Color,
    val amber: Color,
    val crimson: Color,
    val simAccent: Color,
    val sipAccent: Color,
    val borderSubtle: Color,
    val glassSurface: Color
)

val LocalSoftphoneColors = staticCompositionLocalOf {
    SoftphoneSemanticColors(
        emerald = SignalEmerald,
        amber = SignalAmber,
        crimson = SignalCrimson,
        simAccent = SimBadgeBlue,
        sipAccent = SipBadgeViolet,
        borderSubtle = SlateBorder,
        glassSurface = ObsidianGraphite
    )
}

private val AmoledDarkColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF172C57),
    onPrimaryContainer = ElectricBlueBright,
    secondary = VividViolet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF281D4D),
    onSecondaryContainer = VividVioletSoft,
    tertiary = ElectricCyan,
    onTertiary = MidnightBlack,
    tertiaryContainer = Color(0xFF0E2C42),
    onTertiaryContainer = Color(0xFFBAE6FD),
    background = MidnightBlack,
    onBackground = DarkTextPrimary,
    surface = DeepNavy,
    onSurface = DarkTextPrimary,
    surfaceVariant = ObsidianGraphite,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = MidnightBlack,
    surfaceContainerLow = DeepNavy,
    surfaceContainer = ObsidianGraphite,
    surfaceContainerHigh = ElevatedSlate,
    surfaceContainerHighest = Color(0xFF1D2C4D),
    outline = SlateBorder,
    outlineVariant = Color(0xFF18243E),
    error = SignalCrimson,
    onError = Color.White,
    errorContainer = Color(0xFF45121B),
    onErrorContainer = Color(0xFFFCA5A5)
)

private val DaylightLightColorScheme = lightColorScheme(
    primary = LightPrimaryBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = LightSecondaryViolet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE9FE),
    onSecondaryContainer = Color(0xFF4C1D95),
    tertiary = LightTertiaryCyan,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE0F2FE),
    onTertiaryContainer = Color(0xFF075985),
    background = LightIceBg,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = LightSurfaceHigh,
    surfaceContainerHighest = Color(0xFFD0DCF0),
    outline = LightBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

val SoftphoneShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun UniversalSoftphoneTheme(
    themePreference: ThemePreference = ThemePreference.AMOLED_DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themePreference) {
        ThemePreference.AMOLED_DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (isDark) AmoledDarkColorScheme else DaylightLightColorScheme
    val semanticColors = if (isDark) {
        SoftphoneSemanticColors(
            emerald = SignalEmerald,
            amber = SignalAmber,
            crimson = SignalCrimson,
            simAccent = SimBadgeBlue,
            sipAccent = SipBadgeViolet,
            borderSubtle = SlateBorder,
            glassSurface = ObsidianGraphite.copy(alpha = 0.85f)
        )
    } else {
        SoftphoneSemanticColors(
            emerald = Color(0xFF059669),
            amber = Color(0xFFD97706),
            crimson = Color(0xFFDC2626),
            simAccent = LightTertiaryCyan,
            sipAccent = LightSecondaryViolet,
            borderSubtle = LightBorder,
            glassSurface = LightSurface.copy(alpha = 0.92f)
        )
    }

    CompositionLocalProvider(LocalSoftphoneColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SoftphoneTypography,
            shapes = SoftphoneShapes,
            content = content
        )
    }
}
