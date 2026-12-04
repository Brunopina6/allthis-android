package com.allthis.core.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.securityStore: DataStore<Preferences> by preferencesDataStore("allthis_security")

data class SecurityPrefs(
    /** Pedir huella / bloqueo del teléfono al abrir AllThis. */
    val appLock: Boolean = false,
    /** Segundos en segundo plano antes de volver a bloquear (0 = al salir). */
    val lockAfterSeconds: Int = 60,
    /** Módulos que piden huella al abrirlos aunque la app esté desbloqueada. */
    val protectedModules: Set<String> = emptySet(),
    /** Oculta el contenido en «Recientes» y bloquea capturas de pantalla. */
    val secureWindow: Boolean = false,
)

/**
 * Ajustes ligados a ESTE teléfono (biometría, ventana segura). No se exportan en las copias:
 * tras restaurar en otro teléfono el usuario los vuelve a activar.
 */
class SecurityPrefsRepository(private val context: Context) {
    private object K {
        val lock = booleanPreferencesKey("app_lock")
        val after = intPreferencesKey("lock_after_seconds")
        val modules = stringSetPreferencesKey("protected_modules")
        val secure = booleanPreferencesKey("secure_window")
    }

    val prefs: Flow<SecurityPrefs> = context.securityStore.data.map { p ->
        SecurityPrefs(p[K.lock] ?: false, p[K.after] ?: 60, p[K.modules] ?: emptySet(), p[K.secure] ?: false)
    }

    suspend fun current() = prefs.first()
    suspend fun setAppLock(v: Boolean) = context.securityStore.edit { it[K.lock] = v }
    suspend fun setLockAfter(seconds: Int) = context.securityStore.edit { it[K.after] = seconds.coerceIn(0, 3600) }
    suspend fun setSecureWindow(v: Boolean) = context.securityStore.edit { it[K.secure] = v }
    suspend fun setModuleProtected(id: String, v: Boolean) = context.securityStore.edit {
        val cur = it[K.modules] ?: emptySet()
        it[K.modules] = if (v) cur + id else cur - id
    }
}
