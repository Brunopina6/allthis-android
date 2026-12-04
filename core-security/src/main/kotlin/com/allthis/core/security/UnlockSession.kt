package com.allthis.core.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Estado de desbloqueo en memoria (nunca se guarda en disco): la app, los módulos protegidos y la bóveda.
 * Se pierde al cerrar el proceso, así que tras reiniciar siempre se vuelve a pedir.
 */
object UnlockSession {
    const val APP = "app"
    const val VAULT = "vault"

    private val _unlocked = MutableStateFlow<Set<String>>(emptySet())
    val unlocked: StateFlow<Set<String>> = _unlocked.asStateFlow()

    /** Mientras se muestra el diálogo del sistema la app pasa a segundo plano: no debe contar como «salir». */
    @Volatile var authInProgress: Boolean = false
        internal set
    @Volatile var lastAuthEndedAt: Long = 0L
        internal set

    fun isUnlocked(key: String) = key in _unlocked.value
    fun unlock(key: String) { _unlocked.value = _unlocked.value + key }
    fun lock(key: String) { _unlocked.value = _unlocked.value - key }
    fun lockAll() { _unlocked.value = emptySet() }

    /** true si el paso a segundo plano se debe al diálogo de autenticación (o acaba de cerrarse). */
    fun isAuthTransition(now: Long = System.currentTimeMillis()) = authInProgress || now - lastAuthEndedAt < 2_000
}
