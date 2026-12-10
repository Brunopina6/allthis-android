package com.allthis.ios.data

import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Alarmas de AlarmKit (iOS 26 o posterior), que solo existen en Swift: las pone `iosApp/AllThis/AppleAlarms.swift`, que se registra
 * al arrancar (`AlarmsBridge.shared.impl = AppleAlarms()`), como la traducción ([TranslatorBridge]). Los avisos de Swift pueden llegar
 * desde cualquier hilo: aquí se pasan al principal.
 */
interface NativeAlarms {
    /** ¿Hay AlarmKit (iOS 26 o posterior y compilado con él)? */
    fun available(): Boolean
    /** 0 = sin preguntar, 1 = denegado, 2 = permitido; otro valor = no disponible. */
    fun authorization(): Int
    /** Pide el permiso; [done]: null si se concedió o el motivo. */
    fun requestPermission(done: (String?) -> Unit)
    /** Deja puestas exactamente [alarms] (solo las de AllThis, que Swift apunta en su registro); [done]: las claves que quedaron puestas. */
    fun sync(alarms: List<AlarmSpec>, done: (List<String>) -> Unit)
}

/** Registro del puente. Sin él (iPhone simulado antiguo, iOS < 26) no hay alarmas y todo va como avisos normales. */
object AlarmsBridge {
    var impl: NativeAlarms? = null
}

actual object SystemAlarms {
    private fun impl(): NativeAlarms? = AlarmsBridge.impl?.takeIf { runCatching { it.available() }.getOrDefault(false) }

    actual fun available(): Boolean = impl() != null

    actual fun authorization(): AlarmAuth = when (impl()?.authorization()) {
        2 -> AlarmAuth.AUTHORIZED
        1 -> AlarmAuth.DENIED
        0 -> AlarmAuth.NOT_DETERMINED
        else -> AlarmAuth.UNAVAILABLE
    }

    /** Antes de pedirlo, se comprueba que la app que se ejecuta declara `NSAlarmKitUsageDescription` (como en [AppleReminders]). */
    actual fun requestPermission(onResult: (String?) -> Unit) {
        val i = impl() ?: return onResult("Este iPhone no tiene AlarmKit (hace falta iOS 26 o posterior).")
        HostApp.missing(listOf(InstallModes.ALARMS_KEY), "alarmas")?.let { return onResult(it) }
        i.requestPermission { err -> dispatch_async(dispatch_get_main_queue()) { onResult(err) } }
    }

    actual fun sync(alarms: List<AlarmSpec>, onResult: (List<String>) -> Unit) {
        val i = impl() ?: return onResult(emptyList())
        i.sync(alarms) { keys -> dispatch_async(dispatch_get_main_queue()) { onResult(keys) } }
    }
}
