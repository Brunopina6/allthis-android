package com.allthis.ios.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Network.nw_interface_type_cellular
import platform.Network.nw_path_get_status
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_monitor_t
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_uses_interface_type
import platform.darwin.dispatch_get_main_queue

/**
 * Conexión actual con `NWPathMonitor` (framework Network, sin permisos ni derechos especiales; vale también dentro de
 * LiveContainer). El monitor se queda en marcha mientras viva la app y avisa en el hilo principal de cada cambio.
 */
@OptIn(ExperimentalForeignApi::class)
actual object NetPath {
    private var last: NetLink = NetLink.UNKNOWN
    private var monitor: nw_path_monitor_t = null

    actual fun current(): NetLink {
        if (monitor == null) start()
        return last
    }

    private fun start() {
        val m = nw_path_monitor_create() ?: return
        monitor = m
        nw_path_monitor_set_update_handler(m) { path ->
            last = when {
                path == null || nw_path_get_status(path) != nw_path_status_satisfied -> NetLink.OFFLINE
                // iOS marca como «caros» los datos móviles y compartir internet desde otro móvil.
                nw_path_is_expensive(path) || nw_path_uses_interface_type(path, nw_interface_type_cellular) -> NetLink.METERED
                else -> NetLink.UNMETERED
            }
        }
        nw_path_monitor_set_queue(m, dispatch_get_main_queue())
        nw_path_monitor_start(m)
    }
}
