package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class ControllerAccentColors(
    val padGlowOuter: Color,
    val padGlowActive: Color,
    val padInnerCore: Color,
    val padDivider: Color,
    val panelBorder: Color,
    val danger: Color,
    val warning: Color,
    val isDark: Boolean,
)

private val DarkAccentColors = ControllerAccentColors(
    padGlowOuter = EmeraldGlowOuter,
    padGlowActive = EmeraldPrimary,
    padInnerCore = ObsidianVoid,
    padDivider = Color(0xFF8AA8A0),
    panelBorder = DeepTealBorder,
    danger = DangerRed,
    warning = AmberWarn,
    isDark = true,
)

private val LightAccentColors = ControllerAccentColors(
    padGlowOuter = Color(0xFF6BC9A9),
    padGlowActive = EmeraldDarkPrimary,
    padInnerCore = Color(0xFFF3FAF7),
    padDivider = Color(0xFF4F7B70),
    panelBorder = LightBorder,
    danger = Color(0xFFD63B40),
    warning = Color(0xFFC77D00),
    isDark = false,
)

val LocalControllerColors = staticCompositionLocalOf { DarkAccentColors }

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = PureWhite,
    primaryContainer = DeepTealElevated,
    onPrimaryContainer = EmeraldBright,
    secondary = EmeraldDim,
    onSecondary = PureWhite,
    background = ObsidianVoid,
    onBackground = PureWhite,
    surface = DeepTealSurface,
    onSurface = PureWhite,
    surfaceVariant = DeepTealPanel,
    onSurfaceVariant = MistText,
    outline = DeepTealBorder,
    outlineVariant = EmeraldMutedTrack,
    error = DangerRed,
    onError = PureWhite,
)

private val LightColorScheme = lightColorScheme(
    primary = EmeraldDarkPrimary,
    onPrimary = Color.White,
    primaryContainer = LightElevated,
    onPrimaryContainer = InkDark,
    secondary = Color(0xFF2AA87D),
    onSecondary = Color.White,
    background = MistBackground,
    onBackground = InkDark,
    surface = LightSurface,
    onSurface = InkDark,
    surfaceVariant = LightPanel,
    onSurfaceVariant = InkMuted,
    outline = LightBorder,
    outlineVariant = Color(0xFFC8E0D8),
    error = Color(0xFFD63B40),
    onError = Color.White,
)

@Composable
fun ApexRCTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val accentColors = if (darkTheme) DarkAccentColors else LightAccentColors

    CompositionLocalProvider(LocalControllerColors provides accentColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content,
        )
    }
}
