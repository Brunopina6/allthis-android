package com.allthis.ios.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Bloqueo de toda la app con Face ID (0.14, fallo de seguridad del informe 0.13).
 *
 * Antes la app decidía «bloqueada» una sola vez, al dibujarse. Si iOS la arrancaba en segundo plano (modo B: acción de Atajos,
 * automatización de Wallet, tarea en segundo plano, botón de un aviso) con el iPhone bloqueado, el archivo de datos no se podía
 * leer, el bloqueo parecía apagado y, al pasar después a primer plano y recuperarse los datos, se enseñaban sin pedir Face ID.
 *
 * Regla: con el bloqueo activado, solo se enseña contenido si en ESTA sesión de primer plano hubo Face ID (o el código).
 * - Empieza cerrada ([open] = false) y nada la abre mientras la app está en segundo plano.
 * - Si los datos no se pueden leer, no se sabe si el bloqueo está activado: se trata como activado.
 * - Sin Face ID solo se da por abierta cuando, con la app delante y los datos leídos, el bloqueo está apagado. Así activarlo en
 *   Ajustes (que ya pide Face ID) no cierra la app de golpe.
 * - Al salir se cierra, salvo con «Volver a bloquear tras…», que se decide al volver según el tiempo fuera ([Prefs.relockOnReturn]).
 * - Al volver sin haber visto la salida (la app nació en segundo plano), se cierra siempre.
 *
 * Lógica pura: la app le pasa los avisos de iOS ([background], [foreground]) y el resultado de Face ID ([authenticated]).
 */
class AppLockGate(inForeground: Boolean) {
    private val _open = MutableStateFlow(false)
    /** true si en esta sesión de primer plano hubo Face ID o no hacía falta. */
    val open: StateFlow<Boolean> = _open

    private val _entries = MutableStateFlow(0)
    /** Cuántas veces ha vuelto la app a primer plano: la pantalla de bloqueo vuelve a pedir Face ID con cada una. */
    val foregroundEntries: StateFlow<Int> = _entries

    /** Si la app está delante (activa o a punto de estarlo). Face ID solo se puede pedir así. */
    var inForeground: Boolean = inForeground
        private set

    /** Cuándo pasó a segundo plano (0 = no se ha visto la salida en este proceso). */
    private var leftAt = 0L

    /** Si hay que tapar la app con la pantalla de bloqueo. [canAuth]: el iPhone tiene código (sin él no se puede pedir nada). */
    fun locked(d: AppData, readable: Boolean, canAuth: Boolean, open: Boolean = _open.value): Boolean =
        canAuth && !open && (d.lockOn || !readable)

    /** Con la app delante, los datos leídos y el bloqueo apagado, no hace falta Face ID: la sesión queda abierta. */
    fun settle(d: AppData, readable: Boolean) {
        if (inForeground && readable && !d.lockOn) _open.value = true
    }

    /** Face ID (o el código) correcto. iOS solo lo da con la app delante. */
    fun authenticated() {
        inForeground = true
        _open.value = true
    }

    /** La app pasa a segundo plano. Solo sigue abierta si hay «Volver a bloquear tras…» (se decide al volver). */
    fun background(d: AppData, readable: Boolean, now: Long) {
        inForeground = false
        leftAt = now
        if (!(readable && d.lockOn && d.lockAfterSeconds > 0)) _open.value = false
    }

    /** La app vuelve a primer plano (después de que el almacén haya vuelto a intentar leer los datos). */
    fun foreground(d: AppData, readable: Boolean, now: Long) {
        val away = if (leftAt > 0) now - leftAt else -1L
        val wasForeground = inForeground
        inForeground = true
        leftAt = 0L
        // Aviso repetido con la app ya delante y cerrada (iOS también avisa al abrir con escenas): la pantalla de bloqueo ya está
        // pidiendo Face ID; volver a pedirlo cancelaría la petición en curso. Sigue cerrada.
        if (wasForeground && away < 0 && !_open.value) { settle(d, readable); return }
        if (away < 0 || !readable || !d.lockOn || Prefs.relockOnReturn(d, away)) _open.value = false
        settle(d, readable)
        _entries.value = _entries.value + 1
    }
}
