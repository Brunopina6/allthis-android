package com.allthis.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Parte del tema que no depende de Android: la comparten la app de Android y la de iPhone (:ios-shared).

enum class ThemeMode { LIGHT, DARK, SYSTEM }

/** Preferencias visuales que afectan a todos los componentes. */
data class VisualPrefs(
    val animationsEnabled: Boolean = true,
    val bubblesEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val showSeconds: Boolean = false,
)

val LocalVisualPrefs = staticCompositionLocalOf { VisualPrefs() }

/** Esquema de Material construido con los colores del tema (botones, campos, menús y hojas lo usan). */
fun schemeOf(t: AppTheme): ColorScheme {
    val base = if (t.isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = t.accent,
        onPrimary = t.onAccent,
        primaryContainer = t.accentContainer,
        onPrimaryContainer = t.accentDeep,
        secondary = t.pastels.lavender,
        secondaryContainer = t.pastels.lavenderC,
        onSecondaryContainer = t.ink,
        tertiary = t.pastels.blue,
        tertiaryContainer = t.pastels.blueC,
        background = t.background,
        onBackground = t.ink,
        surface = t.surface,
        onSurface = t.ink,
        surfaceVariant = t.surfaceSubtle,
        onSurfaceVariant = t.inkSoft,
        surfaceContainerLowest = t.surface,
        surfaceContainerLow = t.surface,
        surfaceContainer = t.surface,
        surfaceContainerHigh = t.surface,
        surfaceContainerHighest = t.surfaceSubtle,
        inverseSurface = t.ink,
        inverseOnSurface = t.background,
        outline = t.outlineStrong,
        outlineVariant = t.outline,
        error = t.danger,
        scrim = Color.Black.copy(alpha = 0.45f),
    )
}
