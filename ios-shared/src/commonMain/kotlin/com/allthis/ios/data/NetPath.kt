package com.allthis.ios.data

/**
 * Tipo de conexión que usa ahora el teléfono, para «Descargar solo con Wi-Fi» (Android: `setAllowedOverMetered(false)` del
 * `DownloadManager`). En el iPhone lo da el framework Network (`NWPathMonitor`); en el ordenador es un doble que fijan las pruebas.
 */
enum class NetLink {
    /** Wi-Fi o cable, sin coste por datos. */
    UNMETERED,
    /** Datos móviles o compartir internet del móvil (iOS lo marca como «caro»). */
    METERED,
    /** Sin conexión. */
    OFFLINE,
    /** Aún no se sabe (el monitor no ha contestado). */
    UNKNOWN,
}

expect object NetPath {
    /** Última conexión conocida. La primera llamada pone en marcha el monitor. */
    fun current(): NetLink
}

/** Decisión de «solo con Wi-Fi» (lógica pura, la misma en el iPhone y en las pruebas). */
object WifiRule {
    /** Motivo para no empezar una descarga ahora, o null si se puede. */
    fun refusal(wifiOnly: Boolean, link: NetLink): String? = when {
        link == NetLink.OFFLINE -> "No hay conexión a internet. Conéctate y vuelve a intentarlo."
        wifiOnly && link == NetLink.METERED ->
            "Estás con datos móviles y has elegido descargar solo con Wi-Fi. Conéctate a una Wi-Fi o desactiva «Descargar solo con Wi-Fi»."
        else -> null
    }
}
