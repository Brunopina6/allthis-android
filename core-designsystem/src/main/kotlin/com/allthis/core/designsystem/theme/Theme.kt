package com.allthis.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

enum class ThemeMode { LIGHT, DARK, SYSTEM }

/** Preferencias visuales que afectan a todos los componentes. */
data class VisualPrefs(
    val animationsEnabled: Boolean = true,
    val bubblesEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val showSeconds: Boolean = false,
)

val LocalVisualPrefs = staticCompositionLocalOf { VisualPrefs() }

private val LightScheme = lightColorScheme(
    primary = AllThisColors.Sage,
    onPrimary = AllThisColors.Surface,
    primaryContainer = AllThisColors.SageContainer,
    onPrimaryContainer = AllThisColors.SageDeep,
    secondary = AllThisColors.Lavender,
    secondaryContainer = AllThisColors.LavenderContainer,
    tertiary = AllThisColors.Blue,
    tertiaryContainer = AllThisColors.BlueContainer,
    background = AllThisColors.Background,
    onBackground = AllThisColors.Ink,
    surface = AllThisColors.Surface,
    onSurface = AllThisColors.Ink,
    surfaceVariant = AllThisColors.SurfaceSubtle,
    onSurfaceVariant = AllThisColors.InkSoft,
    surfaceContainerLowest = AllThisColors.Surface,
    surfaceContainerLow = AllThisColors.Surface,
    surfaceContainer = AllThisColors.Surface,
    surfaceContainerHigh = AllThisColors.Surface,
    surfaceContainerHighest = AllThisColors.SurfaceSubtle,
    outline = AllThisColors.OutlineStrong,
    outlineVariant = AllThisColors.Outline,
    error = AllThisColors.Danger,
)

private val DarkScheme = darkColorScheme(
    primary = AllThisColors.SageLight,
    onPrimary = AllThisColors.SageDeep,
    primaryContainer = AllThisColors.SageDark,
    background = AllThisColors.DarkBackground,
    surface = AllThisColors.DarkSurface,
    onSurface = AllThisColors.DarkInk,
    onBackground = AllThisColors.DarkInk,
)

@Composable
fun AllThisTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    visualPrefs: VisualPrefs = VisualPrefs(),
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    CompositionLocalProvider(LocalVisualPrefs provides visualPrefs) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = AllThisTypography,
            shapes = AllThisShapes,
            content = content,
        )
    }
}
