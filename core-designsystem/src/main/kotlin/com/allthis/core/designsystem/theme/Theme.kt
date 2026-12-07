package com.allthis.core.designsystem.theme

import android.app.Activity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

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
