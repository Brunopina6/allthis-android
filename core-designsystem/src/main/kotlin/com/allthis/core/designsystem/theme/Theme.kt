package com.allthis.core.designsystem.theme

import android.app.Activity
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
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

/** Esquema de Material construido con los colores del tema (botones, campos, menús y hojas lo usan). */
private fun schemeOf(t: AppTheme): ColorScheme {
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

/**
 * Tema de AllThis. Los colores salen del tema activo ([ThemeState.current], que fija la actividad); [themeMode] se
 * conserva por compatibilidad: los temas oscuros (Amatista, Neón) lo son por sí mismos.
 */
@Composable
fun AllThisTheme(
    @Suppress("UNUSED_PARAMETER") themeMode: ThemeMode = ThemeMode.LIGHT,
    visualPrefs: VisualPrefs = VisualPrefs(),
    content: @Composable () -> Unit,
) {
    val theme = ThemeState.current
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !theme.isDark
            isAppearanceLightNavigationBars = !theme.isDark
        }
    }
    CompositionLocalProvider(LocalVisualPrefs provides visualPrefs) {
        MaterialTheme(
            colorScheme = schemeOf(theme),
            typography = AllThisTypography,
            shapes = AllThisShapes,
        ) {
            // Texto e iconos sin color explícito siguen la tinta del tema (en los oscuros, nunca negro sobre oscuro).
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides theme.ink, content = content)
        }
    }
}
