package com.allthis.feature.devicetools

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.allthis.core.devicetools.LanAddress
import com.allthis.core.devicetools.LanEndpoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.Inet4Address

/** Un servicio ADB anunciado en la red local. */
data class Discovered(
    val name: String,
    val type: Kind,
    /** Solo si se pudo resolver a una IPv4 privada (el mismo filtro que la entrada manual). */
    val endpoint: LanEndpoint? = null,
    val note: String? = null,
) {
    enum class Kind(val label: String) {
        CLASSIC("ADB por red (TCP)"),
        TLS("Depuración inalámbrica (Android 11+)"),
    }
}

/**
 * Descubrimiento mDNS con NsdManager: `_adb._tcp` (ADB clásico, el que anuncia el Ugoos SK1 en el 5555) y
 * `_adb-tls-connect._tcp` (depuración inalámbrica de Android 11+, que exige emparejar con código: solo se MUESTRA).
 * Solo escucha anuncios; no sondea puertos ni se conecta a nada. Empieza únicamente cuando el usuario lo pide.
 */
internal class LanDiscovery(context: Context) {
    private val nsd = context.applicationContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val _found = MutableStateFlow<List<Discovered>>(emptyList())
    val found: StateFlow<List<Discovered>> = _found.asStateFlow()
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()
    private val pending = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    val available: Boolean get() = nsd != null

    @Synchronized fun start() {
        val m = nsd ?: return
        stop()
        _found.value = emptyList()
        for ((type, kind) in listOf(TYPE_CLASSIC to Discovered.Kind.CLASSIC, TYPE_TLS to Discovered.Kind.TLS)) {
            val l = listener(kind)
            runCatching { m.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l) }.onSuccess { listeners += l }
        }
    }

    @Synchronized fun stop() {
        val m = nsd ?: return
        listeners.forEach { runCatching { m.stopServiceDiscovery(it) } }
        listeners.clear()
        pending.clear()
        resolving = false
    }

    private fun listener(kind: Discovered.Kind) = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {}
        override fun onDiscoveryStopped(serviceType: String) {}
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        override fun onServiceLost(info: NsdServiceInfo) { _found.update { l -> l.filterNot { it.name == info.serviceName && it.type == kind } } }
        override fun onServiceFound(info: NsdServiceInfo) {
            val name = info.serviceName.take(60)
            if (kind == Discovered.Kind.TLS) {
                add(Discovered(name, kind, note = "Requiere emparejar con un código (Android 11+). AllThis aún no lo admite: usa «ADB por red» en el puerto 5555."))
            } else {
                add(Discovered(name, kind, note = "Resolviendo…"))
                enqueue(info)
            }
        }
    }

    private fun add(d: Discovered) = _found.update { l -> (l.filterNot { it.name == d.name && it.type == d.type } + d).sortedBy { it.name } }

    @Synchronized private fun enqueue(info: NsdServiceInfo) { pending.addLast(info); next() }

    /** NsdManager solo resuelve uno a la vez (si no, FAILURE_ALREADY_ACTIVE). */
    @Synchronized private fun next() {
        if (resolving) return
        val info = pending.removeFirstOrNull() ?: return
        val m = nsd ?: return
        resolving = true
        @Suppress("DEPRECATION")
        runCatching {
            m.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo, errorCode: Int) {
                    add(Discovered(i.serviceName.take(60), Discovered.Kind.CLASSIC, note = "No se pudo resolver la dirección"))
                    done()
                }
                override fun onServiceResolved(i: NsdServiceInfo) {
                    val host = i.host
                    val ep = if (host is Inet4Address) LanAddress.fromDiscovered(host.hostAddress.orEmpty(), i.port) else null
                    add(Discovered(i.serviceName.take(60), Discovered.Kind.CLASSIC, ep,
                        if (ep == null) "La dirección no es una IPv4 privada de tu red: no se ofrece" else null))
                    done()
                }
            })
        }.onFailure { done() }
    }

    @Synchronized private fun done() { resolving = false; next() }

    companion object {
        const val TYPE_CLASSIC = "_adb._tcp."
        const val TYPE_TLS = "_adb-tls-connect._tcp."
    }
}
