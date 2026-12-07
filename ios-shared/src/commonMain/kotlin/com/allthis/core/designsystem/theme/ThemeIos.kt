package com.allthis.core.designsystem.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/**
 * Tema de AllThis en iPhone: los mismos colores, letras y formas que en Android ([schemeOf], en ThemeCore.kt).
 * Pendiente: la barra de estado de iOS aún no sigue a los temas oscuros (docs/IOS.md).
 */
@Composable
fun AllThisTheme(
    @Suppress("UNUSED_PARAMETER") themeMode: ThemeMode = ThemeMode.LIGHT,
    visualPrefs: VisualPrefs = VisualPrefs(),
    content: @Composable () -> Unit,
) {
    val theme = ThemeState.current
    CompositionLocalProvider(LocalVisualPrefs provides visualPrefs) {
        MaterialTheme(colorScheme = schemeOf(theme), typography = AllThisTypography, shapes = AllThisShapes) {
            CompositionLocalProvider(LocalContentColor provides theme.ink, content = content)
        }
    }
}
