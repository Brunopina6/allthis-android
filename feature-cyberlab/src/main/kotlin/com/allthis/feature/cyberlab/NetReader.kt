package com.allthis.feature.cyberlab

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.allthis.core.cyberlab.AddressClass
import com.allthis.core.cyberlab.Bounded
import com.allthis.core.cyberlab.DiagChecks
import com.allthis.core.cyberlab.Dns
import com.allthis.core.cyberlab.IpPolicy
import com.allthis.core.cyberlab.Inventory
import com.allthis.core.cyberlab.MdnsService
import com.allthis.core.cyberlab.Ping
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.resume

/** Estado de la conexión en este momento (sin MAC ni identificadores del teléfono). */
data class NetSnapshot(
    val connected: Boolean,
    val transport: String,
    val validated: Boolean,
    val metered: Boolean,
    val vpn: Boolean,
    val ipv4: String?,
    val prefix: Int?,
    val ipv6: List<String>,
    val gateway: String?,
    val dns: List<String>,
    val privateDns: String?,
    val mtu: Int?,
    /** Nombre de la Wi-Fi o null si Android lo oculta (sin permiso de ubicación o con la ubicación apagada). */
    val ssid: String?,
    val ssidHidden: Boolean,
    val rssi: Int?,
    val signalLevel: Int?,
    val linkMbps: Int?,
    val frequencyMhz: Int?,
    val mobileLevel: Int?,
    /** IPv4 y prefijo de la Wi-Fi (aunque haya una VPN activa encima): es la red que se puede inventariar. */
    val wifiIpv4: String?,
    val wifiPrefix: Int?,
) {
    override fun toString() = "NetSnapshot($transport, connected=$connected, vpn=$vpn)"
}

object NetReader {
    fun hasLocationPermission(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun ipv4Of(lp: LinkProperties?) = lp?.linkAddresses?.firstOrNull { it.address is Inet4Address }

    @SuppressLint("MissingPermission")
    @Suppress("DEPRECATION")
    fun read(ctx: Context): NetSnapshot {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        val active: Network? = cm.activeNetwork
        val caps = active?.let { cm.getNetworkCapabilities(it) }
        val lp = active?.let { cm.getLinkProperties(it) }
        val vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        val transport = when {
            caps == null -> "Sin conexión"
            vpn -> "VPN"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Datos móviles"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "Bluetooth"
            else -> "Otra"
        }
        // La Wi-Fi aunque la red activa sea una VPN.
        val wifiNet = cm.allNetworks.firstOrNull { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
        val wifiLp = wifiNet?.let { cm.getLinkProperties(it) }
        val wifiV4 = ipv4Of(wifiLp)
        val v4 = ipv4Of(lp) ?: wifiV4
        val routesLp = if (vpn) wifiLp ?: lp else lp
        val gateway = routesLp?.routes?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address && !it.gateway!!.isAnyLocalAddress }?.gateway?.hostAddress
        val dnsLp = lp ?: wifiLp
        val wifi = ctx.applicationContext.getSystemService(WifiManager::class.java)
        val info = if (wifiNet != null) runCatching { wifi?.connectionInfo }.getOrNull() else null
        val rawSsid = if (hasLocationPermission(ctx)) info?.ssid else null
        val ssid = rawSsid?.removeSurrounding("\"")?.takeIf { it.isNotBlank() && it != "<unknown ssid>" && it != WifiManager.UNKNOWN_SSID }
        val rssi = info?.rssi?.takeIf { it in -126..0 }
        val level = rssi?.let { if (Build.VERSION.SDK_INT >= 30) wifi?.calculateSignalLevel(it)?.let { l -> (l * 4) / maxOf(1, wifi.maxSignalLevel) } else WifiManager.calculateSignalLevel(it, 5) }
        val mobileLevel = if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true && Build.VERSION.SDK_INT >= 28)
            runCatching { ctx.getSystemService(TelephonyManager::class.java)?.signalStrength?.level }.getOrNull() else null
        return NetSnapshot(
            connected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            transport = transport,
            validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            metered = cm.isActiveNetworkMetered,
            vpn = vpn,
            ipv4 = v4?.address?.hostAddress, prefix = v4?.prefixLength,
            ipv6 = (lp ?: wifiLp)?.linkAddresses?.mapNotNull { (it.address as? Inet6Address)?.hostAddress?.substringBefore('%') }.orEmpty(),
            gateway = gateway,
            dns = dnsLp?.dnsServers?.map { it.hostAddress.orEmpty().substringBefore('%') }.orEmpty(),
            privateDns = if (Build.VERSION.SDK_INT >= 28 && dnsLp?.isPrivateDnsActive == true) dnsLp.privateDnsServerName ?: "Automático" else null,
            mtu = if (Build.VERSION.SDK_INT >= 29) dnsLp?.mtu?.takeIf { it > 0 } else null,
            ssid = ssid, ssidHidden = wifiNet != null && ssid == null,
            rssi = rssi, signalLevel = level,
            linkMbps = info?.linkSpeed?.takeIf { it > 0 }, frequencyMhz = info?.frequency?.takeIf { it > 0 },
            mobileLevel = mobileLevel,
            wifiIpv4 = wifiV4?.address?.hostAddress, wifiPrefix = wifiV4?.prefixLength,
        )
    }

    /** Resolución inversa solo si el DNS del sistema es de la red privada (así las consultas no salen a Internet). */
    fun reverseDnsAllowed(snap: NetSnapshot) = !snap.vpn && snap.privateDns == null && snap.dns.isNotEmpty() &&
        snap.dns.all { d -> IpPolicy.parseLiteral(d)?.let { IpPolicy.classify(it) in setOf(AddressClass.PRIVATE, AddressClass.ULA_V6, AddressClass.LINK_LOCAL) } == true }

    suspend fun reverseDns(ips: List<String>): Map<String, String> {
        val out = ConcurrentHashMap<String, String>()
        Bounded.map(ips.take(256), 8) { ip ->
            withTimeoutOrNull(2_500) {
                runInterruptible(Dispatchers.IO) {
                    val addr = IpPolicy.parseLiteral(ip) ?: return@runInterruptible
                    val name = runCatching { InetAddress.getByAddress(addr.address).canonicalHostName }.getOrNull()
                    if (name != null && name != ip) out[ip] = name
                }
            }
        }
        return out
    }
}

/**
 * mDNS/DNS-SD con NsdManager: busca los tipos de [Inventory.MDNS_TYPES] durante [seconds] y resuelve la IP de cada
 * servicio (de uno en uno, como pide Android). Solo escucha anuncios: no se envía nada a los equipos.
 */
class MdnsDiscovery(private val ctx: Context) {
    @Suppress("DEPRECATION")
    suspend fun discover(seconds: Int = 6, maxResolve: Int = 48): List<MdnsService> {
        val nsd = ctx.getSystemService(NsdManager::class.java) ?: return emptyList()
        val found = ConcurrentHashMap<String, NsdServiceInfo>()
        val listeners = Inventory.MDNS_TYPES.map { type ->
            object : NsdManager.DiscoveryListener {
                override fun onServiceFound(s: NsdServiceInfo) { if (found.size < 200) found.putIfAbsent(s.serviceName + "|" + s.serviceType, s) }
                override fun onServiceLost(s: NsdServiceInfo) {}
                override fun onDiscoveryStarted(t: String) {}
                override fun onDiscoveryStopped(t: String) {}
                override fun onStartDiscoveryFailed(t: String, e: Int) {}
                override fun onStopDiscoveryFailed(t: String, e: Int) {}
            }.also { l -> runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l) } }
        }
        try {
            delay(seconds * 1000L)
        } finally {
            listeners.forEach { runCatching { nsd.stopServiceDiscovery(it) } }
        }
        val out = ArrayList<MdnsService>()
        for (s in found.values.take(maxResolve)) {
            val ip = withTimeoutOrNull(2_000) { resolve(nsd, s) }
            out += MdnsService(s.serviceName, s.serviceType, ip)
        }
        return out
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(nsd: NsdManager, s: NsdServiceInfo): String? = suspendCancellableCoroutine { cont ->
        runCatching {
            nsd.resolveService(s, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, e: Int) { if (cont.isActive) cont.resume(null) }
                override fun onServiceResolved(info: NsdServiceInfo) {
                    val addr = if (Build.VERSION.SDK_INT >= 34) info.hostAddresses.firstOrNull { it is Inet4Address } ?: info.hostAddresses.firstOrNull() else info.host
                    if (cont.isActive) cont.resume(addr?.hostAddress?.substringBefore('%'))
                }
            })
        }.onFailure { if (cont.isActive) cont.resume(null) }
    }
}

/** Comprobaciones reales del diagnóstico por pasos. */
class AndroidDiagChecks(private val ctx: Context) : DiagChecks {
    private val snap by lazy { NetReader.read(ctx) }

    override suspend fun network(): Pair<Boolean, String> {
        val s = snap
        return if (s.connected) true to "${s.transport}${if (s.validated) ", Android confirma salida a Internet" else ", Android aún no ha confirmado la salida a Internet"}"
        else false to "No hay ninguna red con Internet activa."
    }

    override suspend fun gateway(): Pair<Boolean, String> {
        val gw = snap.gateway ?: return true to "Sin router local (${snap.transport}): no aplica."
        // Los routers suelen contestar en DNS (53) o en su panel (80) aunque no respondan al ping.
        val p = Ping.run(gw, 2, tcpPort = 53).takeIf { it.received > 0 } ?: Ping.tcpPing(gw, 2, 80)
        return if (p.received > 0) true to "Responde en ${"%.0f".format(p.avg ?: 0.0)} ms (${p.method})" else false to "El router no responde."
    }

    override suspend fun dns(host: String): Pair<Boolean, String> {
        val r = Dns.lookup(host)
        return if (r.error == null && (r.v4.isNotEmpty() || r.v6.isNotEmpty())) true to "${r.v4.size + r.v6.size} direcciones en ${r.millis} ms" else false to (r.error ?: "Sin direcciones.")
    }

    override suspend fun https(host: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val start = System.nanoTime()
        val c = URL("https://$host/").openConnection() as HttpsURLConnection
        try {
            c.requestMethod = "HEAD"; c.instanceFollowRedirects = false; c.connectTimeout = 8_000; c.readTimeout = 8_000; c.useCaches = false
            val code = c.responseCode
            true to "Responde (HTTP $code) en ${(System.nanoTime() - start) / 1_000_000} ms"
        } catch (e: javax.net.ssl.SSLException) {
            false to "Error de certificado o TLS (¿portal cautivo?)."
        } catch (e: java.net.SocketTimeoutException) {
            false to "Tiempo agotado."
        } catch (e: java.io.IOException) {
            false to "Error de red."
        } finally {
            c.disconnect()
        }
    }
}
