package com.allthis.core.data.security

import com.allthis.core.data.prefs.SecurityPrefsRepository
import com.allthis.core.security.UnlockSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Qué contenido se puede mostrar ahora mismo. Un módulo protegido con huella solo enseña su información
 * (en Inicio, el buscador, los avisos o cualquier resumen) cuando se ha desbloqueado en esta sesión.
 */
class ModuleAccess(private val security: SecurityPrefsRepository) {
    /** Módulos protegidos que todavía no se han desbloqueado en esta sesión. */
    val locked: Flow<Set<String>> = combine(security.prefs, UnlockSession.unlocked) { p, u -> lockedOf(p.protectedModules, u) }

    /** Módulos protegidos (independientemente de la sesión): sus notificaciones nunca muestran detalles. */
    suspend fun protectedModules(): Set<String> = security.current().protectedModules

    suspend fun isProtected(moduleId: String): Boolean = moduleId in protectedModules()

    companion object {
        fun lockedOf(protectedModules: Set<String>, unlocked: Set<String>): Set<String> = protectedModules.filterNot { it in unlocked }.toSet()

        /** true si alguno de los módulos de los que depende un contenido está bloqueado. */
        fun anyLocked(locked: Set<String>, modules: Collection<String>) = modules.any { it in locked }
    }
}
