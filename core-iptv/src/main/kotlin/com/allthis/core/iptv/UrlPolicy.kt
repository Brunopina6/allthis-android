package com.allthis.core.iptv

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException

/** Resuelve un nombre a direcciones IP. En la app es el DNS del sistema; en pruebas, una tabla fija (sin red). */
fun interface HostResolver {
    @Throws(UnknownHostException::class)
    fun resolve(host: String): List<InetAddress>

    companion object {
        val SYSTEM = HostResolver { InetAddress.getAllByName(it).toList() }
    }
}

enum class BlockReason(val label: String) {
    SCHEME("Solo se comprueban direcciones http y https"),
    MALFORMED("Dirección mal formada"),
    LOCAL("Apunta a un equipo de una red local o a este mismo móvil"),
    RESERVED("Apunta a una dirección reservada (0.0.0.0, multidifusión…)"),
    DNS("No se encuentra el servidor (DNS)"),
}

/** Resultado de [UrlPolicy.check]. [host] nunca incluye credenciales. */
data class PolicyVerdict(val allowed: Boolean, val reason: BlockReason? = null, val host: String? = null)

/**
 * Anti-SSRF: decide si AllThis puede conectarse a una URL.
 * - Solo http y https (nunca file:, ftp:, content:, javascript:…).
 * - Bloquea loopback, redes privadas (10/8, 172.16/12, 192.168/16, fc00::/7), enlace local (169.254/16, fe80::/10),
 *   CGNAT (100.64/10) y direcciones IPv4 incrustadas en IPv6, salvo que el usuario marque «es un equipo de mi red»
 *   ([allowLocalNetwork]).
 * - Bloquea SIEMPRE 0.0.0.0/8, multidifusión, difusión y rangos reservados.
 * Se comprueba cada salto de una redirección. Limitación: entre esta comprobación y la conexión el DNS podría
 * cambiar (DNS rebinding); se documenta en docs/herramientas/iptv.md.
 */
class UrlPolicy(private val resolver: HostResolver = HostResolver.SYSTEM, private val allowLocalNetwork: Boolean = false) {

    fun check(url: String): PolicyVerdict {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return PolicyVerdict(false, BlockReason.MALFORMED)
        val scheme = uri.scheme?.lowercase() ?: return PolicyVerdict(false, BlockReason.MALFORMED)
        if (scheme != "http" && scheme != "https") return PolicyVerdict(false, BlockReason.SCHEME)
        val host = uri.host?.removePrefix("[")?.removeSuffix("]")?.takeIf { it.isNotEmpty() } ?: return PolicyVerdict(false, BlockReason.MALFORMED)
        if (uri.port > 65535) return PolicyVerdict(false, BlockReason.MALFORMED, host)
        val addresses = try { resolver.resolve(host) } catch (e: UnknownHostException) { return PolicyVerdict(false, BlockReason.DNS, host) }
            catch (e: SecurityException) { return PolicyVerdict(false, BlockReason.DNS, host) }
        if (addresses.isEmpty()) return PolicyVerdict(false, BlockReason.DNS, host)
        // Basta UNA dirección peligrosa para bloquear (un nombre puede devolver una pública y una privada).
        addresses.forEach { a ->
            if (isReserved(a)) return PolicyVerdict(false, BlockReason.RESERVED, host)
            if (isLocal(a) && !allowLocalNetwork) return PolicyVerdict(false, BlockReason.LOCAL, host)
        }
        return PolicyVerdict(true, host = host)
    }

    companion object {
        /** Este móvil o una red local/privada. */
        fun isLocal(a: InetAddress): Boolean {
            embeddedV4(a)?.let { return isLocal(it) }
            if (a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress) return true
            val b = a.address
            if (a is Inet4Address) {
                val b0 = b[0].toInt() and 0xFF
                val b1 = b[1].toInt() and 0xFF
                if (b0 == 100 && b1 in 64..127) return true // CGNAT
                if (b0 == 198 && (b1 == 18 || b1 == 19)) return true // pruebas de red
                if (b0 == 192 && b1 == 0 && (b[2].toInt() and 0xFF) == 0) return true // IETF
            }
            if (a is Inet6Address) {
                val b0 = b[0].toInt() and 0xFF
                if (b0 and 0xFE == 0xFC) return true // fc00::/7 (ULA)
            }
            return false
        }

        /** Nunca se permite, ni con «es un equipo de mi red». */
        fun isReserved(a: InetAddress): Boolean {
            embeddedV4(a)?.let { return isReserved(it) }
            if (a.isAnyLocalAddress || a.isMulticastAddress) return true
            if (a is Inet4Address) {
                val b0 = a.address[0].toInt() and 0xFF
                if (b0 == 0 || b0 >= 240) return true // 0.0.0.0/8, 240/4 y 255.255.255.255
            }
            return false
        }

        /** IPv4 dentro de IPv6 (::ffff:a.b.c.d o ::a.b.c.d): se juzga la IPv4. */
        private fun embeddedV4(a: InetAddress): InetAddress? {
            if (a !is Inet6Address) return null
            val b = a.address
            val prefixZero = (0 until 10).all { b[it].toInt() == 0 }
            val mapped = prefixZero && b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte()
            val compat = prefixZero && b[10].toInt() == 0 && b[11].toInt() == 0 && (12 until 16).any { b[it].toInt() != 0 } &&
                !(b[12].toInt() == 0 && b[13].toInt() == 0 && b[14].toInt() == 0) // excluye ::1 y ::
            return if (mapped || compat) InetAddress.getByAddress(b.copyOfRange(12, 16)) else null
        }
    }
}
