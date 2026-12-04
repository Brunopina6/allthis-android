package com.allthis.app

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import com.allthis.core.data.prefs.SecurityPrefs
import com.allthis.core.security.UnlockSession

/**
 * Vuelve a bloquear la app, los módulos protegidos y la bóveda cuando AllThis pasa en segundo plano más
 * tiempo del elegido. Al arrancar el proceso todo empieza bloqueado (el estado solo vive en memoria).
 * Los diálogos de huella/PIN del sistema no cuentan como salir de la app.
 */
object AppLockController {
    @Volatile var prefs: SecurityPrefs = SecurityPrefs()
    private var backgroundAt = 0L

    fun install() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, e ->
            val now = System.currentTimeMillis()
            when (e) {
                Lifecycle.Event.ON_STOP -> if (!UnlockSession.isAuthTransition(now)) backgroundAt = now
                Lifecycle.Event.ON_START -> {
                    if (backgroundAt > 0 && now - backgroundAt >= prefs.lockAfterSeconds * 1000L) UnlockSession.lockAll()
                    backgroundAt = 0
                }
                else -> Unit
            }
        })
    }
}
