package com.allthis.ios.data

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.Foundation.NSBundle
import platform.Foundation.NSDictionary
import platform.Foundation.dictionaryWithContentsOfFile
import platform.Network.nw_endpoint_copy_address_string
import platform.Network.nw_endpoint_get_type
import platform.Network.nw_endpoint_type_address
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_path_enumerate_gateways
import platform.Network.nw_path_get_status
import platform.Network.nw_path_monitor_cancel
import platform.Network.nw_path_monitor_create_with_type
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue
import platform.posix.AF_INET
import platform.posix.EACCES
import platform.posix.EHOSTUNREACH
import platform.posix.ENETUNREACH
import platform.posix.EPERM
import platform.posix.IPPROTO_ICMP
import platform.posix.IPPROTO_IP
import platform.posix.IPPROTO_UDP
import platform.posix.IP_TTL
import platform.posix.NI_NAMEREQD
import platform.posix.POLLIN
import platform.posix.SOCK_DGRAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_BROADCAST
import platform.posix.addrinfo
import platform.posix.close
import platform.posix.errno
import platform.posix.free
import platform.posix.freeaddrinfo
import platform.posix.getaddrinfo
import platform.posix.getnameinfo
import platform.posix.memcpy
import platform.posix.memset
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.recvfrom
import platform.posix.sendto
import platform.posix.setsockopt
import platform.posix.sockaddr
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar
import kotlin.time.TimeSource

/**
 * Ping y traceroute con un socket ICMP de datagramas (`socket(AF_INET, SOCK_DGRAM, IPPROTO_ICMP)`): iOS lo permite sin root ni
 * permisos especiales (es lo que usa SimplePing de Apple). Solo se envían ecos (tipo 8); el núcleo entrega las respuestas de eco y
 * los «tiempo excedido» que necesita el traceroute (`icmp(4)` de XNU). Al leer, el paquete puede traer la cabecera IPv4 delante:
 * [Icmp.parse] la salta. DNS inverso con `getnameinfo` y UDP con un socket normal (Wake-on-LAN).
 */
@OptIn(ExperimentalForeignApi::class)
actual object NetLab {
    private fun main(f: () -> Unit) = dispatch_async(dispatch_get_main_queue(), f)
    private fun bg(f: () -> Unit) = dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.toLong(), 0u), f)

    /** Rellena una `sockaddr_in` (Darwin: longitud, familia, puerto en orden de red y la IPv4) byte a byte, sin depender del orden. */
    private fun fill(sa: CPointer<sockaddr_in>, ip: Int, port: Int) {
        memset(sa, 0, sizeOf<sockaddr_in>().convert())
        val b = sa.reinterpret<UByteVar>()
        b[0] = sizeOf<sockaddr_in>().toUByte()
        b[1] = AF_INET.toUByte()
        b[2] = ((port ushr 8) and 255).toUByte(); b[3] = (port and 255).toUByte()
        b[4] = ((ip ushr 24) and 255).toUByte(); b[5] = ((ip ushr 16) and 255).toUByte(); b[6] = ((ip ushr 8) and 255).toUByte(); b[7] = (ip and 255).toUByte()
    }

    /** IPv4 de la `sockaddr_in` como entero. */
    private fun ipOf(sa: CPointer<sockaddr_in>): Int {
        val b = sa.reinterpret<UByteVar>()
        return (b[4].toInt() shl 24) or (b[5].toInt() shl 16) or (b[6].toInt() shl 8) or b[7].toInt()
    }

    /** IPv4 de [host]: literal o por DNS (getaddrinfo, solo IPv4). */
    private fun resolveV4(host: String): Int? {
        IpLiteral.parseV4(host)?.let { return it }
        return memScoped {
            val hints = alloc<addrinfo>()
            memset(hints.ptr, 0, sizeOf<addrinfo>().convert())
            hints.ai_family = AF_INET
            hints.ai_socktype = SOCK_DGRAM
            val res = alloc<CPointerVar<addrinfo>>()
            if (getaddrinfo(host, null, hints.ptr, res.ptr) != 0) return@memScoped null
            try {
                val ai = res.value?.pointed ?: return@memScoped null
                val sa = ai.ai_addr ?: return@memScoped null
                val tmp = alloc<sockaddr_in>()
                memcpy(tmp.ptr, sa, sizeOf<sockaddr_in>().convert())
                ipOf(tmp.ptr)
            } finally { freeaddrinfo(res.value) }
        }
    }

    private fun errText(e: Int): String = when (e) {
        EHOSTUNREACH -> "no hay ruta (iOS puede bloquearlo si falta el permiso de Red local)."
        ENETUNREACH -> "sin red."
        EACCES, EPERM -> "iOS no lo permite."
        else -> "error del sistema ($e)."
    }

    private fun echoOnce(host: String, ttl: Int, ident: Int, seq: Int, timeoutMs: Int): IcmpOutcome = memScoped {
        val ip = resolveV4(host) ?: return@memScoped IcmpOutcome(IcmpKind.ERROR, error = "No se encontró ese nombre (o no tiene IPv4).")
        val fd = socket(AF_INET, SOCK_DGRAM, IPPROTO_ICMP)
        if (fd < 0) return@memScoped IcmpOutcome(IcmpKind.ERROR, error = "No se pudo abrir el socket ICMP: ${errText(errno)}")
        try {
            val t = alloc<IntVar>()
            t.value = ttl
            setsockopt(fd, IPPROTO_IP, IP_TTL, t.ptr, sizeOf<IntVar>().convert())
            val dest = alloc<sockaddr_in>()
            fill(dest.ptr, ip, 0)
            val pkt = Icmp.echoRequest(ident, seq)
            val t0 = TimeSource.Monotonic.markNow()
            val sent = pkt.usePinned { sendto(fd, it.addressOf(0), pkt.size.convert(), 0, dest.ptr.reinterpret<sockaddr>(), sizeOf<sockaddr_in>().convert()) }
            if (sent < 0) {
                val e = errno
                return@memScoped IcmpOutcome(IcmpKind.ERROR, error = "No se pudo enviar: ${errText(e)}", localDenied = e == EHOSTUNREACH || e == EPERM || e == EACCES)
            }
            val buf = allocArray<ByteVar>(1500)
            val from = alloc<sockaddr_in>()
            val len = alloc<socklen_tVar>()
            val pfd = alloc<pollfd>()
            while (true) {
                val left = timeoutMs - t0.elapsedNow().inWholeMilliseconds.toInt()
                if (left <= 0) return@memScoped IcmpOutcome(IcmpKind.TIMEOUT)
                pfd.fd = fd
                pfd.events = POLLIN.toShort()
                pfd.revents = 0
                if (poll(pfd.ptr, 1u, left) <= 0) return@memScoped IcmpOutcome(IcmpKind.TIMEOUT)
                len.value = sizeOf<sockaddr_in>().convert()
                val n = recvfrom(fd, buf, 1500u, 0, from.ptr.reinterpret<sockaddr>(), len.ptr).toInt()
                if (n <= 0) continue
                // Solo cuenta la respuesta a NUESTRO eco (mismo identificador y número): el resto se ignora.
                val kind = Icmp.kindFor(Icmp.parse(buf.readBytes(n)), ident, seq) ?: continue
                return@memScoped IcmpOutcome(kind, SubnetCalc.v4(ipOf(from.ptr)), t0.elapsedNow().inWholeMilliseconds)
            }
            @Suppress("UNREACHABLE_CODE")
            IcmpOutcome(IcmpKind.TIMEOUT)
        } finally { close(fd) }
    }

    actual fun echo(host: String, ttl: Int, ident: Int, seq: Int, timeoutMs: Int, onResult: (IcmpOutcome) -> Unit) {
        bg { val r = echoOnce(host, ttl.coerceIn(1, 64), ident and 0xFFFF, seq and 0xFFFF, timeoutMs.coerceIn(100, 10_000)); main { onResult(r) } }
    }

    private fun reverseOnce(ip: String): String? = memScoped {
        val v = IpLiteral.parseV4(ip) ?: return@memScoped null
        val sa = alloc<sockaddr_in>()
        fill(sa.ptr, v, 0)
        val host = allocArray<ByteVar>(1025)
        val rc = getnameinfo(sa.ptr.reinterpret<sockaddr>(), sizeOf<sockaddr_in>().convert(), host, 1025u, null, 0u, NI_NAMEREQD)
        if (rc != 0) null else host.toKString().trimEnd('.').takeIf { it.isNotBlank() && it != ip }
    }

    actual fun reverseName(ip: String, onResult: (String?) -> Unit) {
        bg { val r = reverseOnce(ip); main { onResult(r) } }
    }

    private fun udpOnce(ip: String, port: Int, data: ByteArray, broadcast: Boolean): String? = memScoped {
        val v = IpLiteral.parseV4(ip) ?: return@memScoped "IP no válida."
        val fd = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
        if (fd < 0) return@memScoped "No se pudo abrir el socket: ${errText(errno)}"
        try {
            if (broadcast) {
                val one = alloc<IntVar>()
                one.value = 1
                setsockopt(fd, SOL_SOCKET, SO_BROADCAST, one.ptr, sizeOf<IntVar>().convert())
            }
            val dest = alloc<sockaddr_in>()
            fill(dest.ptr, v, port)
            val sent = data.usePinned { sendto(fd, it.addressOf(0), data.size.convert(), 0, dest.ptr.reinterpret<sockaddr>(), sizeOf<sockaddr_in>().convert()) }
            if (sent < 0) "no se pudo enviar: ${errText(errno)}" else null
        } finally { close(fd) }
    }

    actual fun udpSend(ip: String, port: Int, data: ByteArray, broadcast: Boolean, onResult: (String?) -> Unit) {
        bg { val r = udpOnce(ip, port, data, broadcast); main { onResult(r) } }
    }

    /** Un datagrama de unidifusión y la primera respuesta que llegue DE ESA IP (lo demás se ignora) antes de [timeoutMs]. */
    private fun queryOnce(ip: String, port: Int, data: ByteArray, timeoutMs: Int): ByteArray? = memScoped {
        val v = IpLiteral.parseV4(ip) ?: return@memScoped null
        val fd = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
        if (fd < 0) return@memScoped null
        try {
            val dest = alloc<sockaddr_in>()
            fill(dest.ptr, v, port)
            val sent = data.usePinned { sendto(fd, it.addressOf(0), data.size.convert(), 0, dest.ptr.reinterpret<sockaddr>(), sizeOf<sockaddr_in>().convert()) }
            if (sent < 0) return@memScoped null
            val buf = allocArray<ByteVar>(1500)
            val from = alloc<sockaddr_in>()
            val len = alloc<socklen_tVar>()
            val pfd = alloc<pollfd>()
            val t0 = TimeSource.Monotonic.markNow()
            while (true) {
                val left = timeoutMs - t0.elapsedNow().inWholeMilliseconds.toInt()
                if (left <= 0) return@memScoped null
                pfd.fd = fd
                pfd.events = POLLIN.toShort()
                pfd.revents = 0
                if (poll(pfd.ptr, 1u, left) <= 0) return@memScoped null
                len.value = sizeOf<sockaddr_in>().convert()
                val n = recvfrom(fd, buf, 1500u, 0, from.ptr.reinterpret<sockaddr>(), len.ptr).toInt()
                if (n <= 0) return@memScoped null
                if (ipOf(from.ptr) == v) return@memScoped buf.readBytes(n)
            }
            @Suppress("UNREACHABLE_CODE")
            null
        } finally { close(fd) }
    }

    actual fun udpQuery(ip: String, port: Int, data: ByteArray, timeoutMs: Int, onResult: (ByteArray?) -> Unit) {
        bg { val r = queryOnce(ip, port, data, timeoutMs.coerceIn(100, 5_000)); main { onResult(r) } }
    }

    /**
     * Puertas de enlace de la Wi-Fi con un `nw_path_monitor` solo de Wi-Fi: se lee la primera ruta que da y se para. Es
     * `NWPath.gateways` (iOS 13+, framework Network, sin derechos especiales).
     */
    actual fun gateways(onResult: (List<String>) -> Unit) {
        val m = nw_path_monitor_create_with_type(nw_interface_type_wifi) ?: return onResult(emptyList())
        var done = false
        nw_path_monitor_set_update_handler(m) { path ->
            if (!done) {
                done = true
                val out = ArrayList<String>()
                if (path != null && nw_path_get_status(path) == nw_path_status_satisfied) {
                    nw_path_enumerate_gateways(path) { ep ->
                        if (ep != null && nw_endpoint_get_type(ep) == nw_endpoint_type_address) {
                            val s = nw_endpoint_copy_address_string(ep)
                            if (s != null) {
                                s.toKString().substringBefore('%').takeIf { it.isNotBlank() }?.let { a -> if (a !in out) out += a }
                                free(s)
                            }
                        }
                        true
                    }
                }
                nw_path_monitor_cancel(m)
                onResult(out)
            }
        }
        nw_path_monitor_set_queue(m, dispatch_get_main_queue())
        nw_path_monitor_start(m)
    }

    /** `NSBonjourServices` de la app que se ejecuta: el de AllThis instalada directamente; dentro de LiveContainer, el de LiveContainer. */
    actual fun declaredBonjour(): List<String>? = runCatching {
        val own = NSBundle.mainBundle.bundlePath
        val raw: Any? = if (own.contains("/Bundle/Application/")) NSBundle.mainBundle.objectForInfoDictionaryKey("NSBonjourServices")
        else {
            val host = HostApp.hostBundle() ?: return@runCatching null
            NSDictionary.dictionaryWithContentsOfFile("$host/Info.plist")?.get("NSBonjourServices")
        }
        (raw as? List<*>)?.mapNotNull { it as? String }
    }.getOrNull()
}
