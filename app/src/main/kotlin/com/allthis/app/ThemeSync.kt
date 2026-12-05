package com.allthis.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.allthis.core.data.AllThisData
import com.allthis.core.data.prefs.UserPrefs
import com.allthis.core.designsystem.theme.AppTheme
import com.allthis.core.designsystem.theme.AppThemes
import com.allthis.core.designsystem.theme.ThemeState
import com.allthis.core.designsystem.theme.ThemeTints
import kotlinx.coroutines.runBlocking

/** Tema elegido con el tono guardado para él. */
internal fun UserPrefs.resolvedTheme(): AppTheme = ThemeTints.apply(AppThemes.byKey(appTheme), themeTints)

/**
 * El tema elegido se lee antes de pintar la primera pantalla (una lectura breve de DataStore) para no mostrar un
 * instante el tema clásico, y después se sigue: al cambiarlo en Perfil cambia toda la app al momento.
 */
internal fun applyStoredTheme() {
    ThemeState.current = runCatching { runBlocking { AllThisData.get.prefs.current().resolvedTheme() } }.getOrNull() ?: AppThemes.Classic
}

@Composable
internal fun FollowThemePrefs() {
    LaunchedEffect(Unit) {
        AllThisData.get.prefs.prefs.collect { ThemeState.current = it.resolvedTheme() }
    }
}
