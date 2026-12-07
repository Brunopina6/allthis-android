package com.allthis.core.cyberlab

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/** IPv4 como entero de 32 bits (sin DNS: solo literales estrictos «a.b.c.d»). */
object Ipv4 {
    /** Literal estricto: 4 números de 0 a 255, sin ceros a la izquierda ni formas octales/hexadecimales/abreviadas. */
    fun parse(text: String): Int? {
        val parts = text.trim().split('.')
        if (parts.size != 4) return null
        var v = 0
        for (p in parts) {
            if (p.isEmpty() || p.length > 3 || !p.all { it in '0'..'9' }) return null
            if (p.length > 1 && p[0] == '0') return null
            val n = p.toInt()
            if (n > 255) return null
            v = (v shl 8) or n
        }
        return v
    }

    fun format(v: Int): String = "${(v ushr 24) and 255}.${(v ushr 16) and 255}.${(v ushr 8) and 255}.${v and 255}"

    fun of(addr: Inet4Address): Int = addr.address.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 255) }

    fun toInet(v: Int): Inet4Address =
        InetAddress.getByAddress(byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())) as Inet4Address

    /** Para registros y textos compartidos: nunca la IP completa («192.168.1.x»). */
    fun mask(ip: String): String {
        val v = parse(ip) ?: return if (':' in ip) ip.substringBefore(':') + ":…" else "…"
        return format(v).substringBeforeLast('.') + ".x"
    }
}

enum class AddressClass(val label: String) {
    PRIVATE("Red privada"),
    ULA_V6("IPv6 local única (fc00::/7)"),
    LOOPBACK("Este mismo teléfono (loopback)"),
    LINK_LOCAL("Enlace local (169.254/16 o fe80::/10)"),
    CGNAT("CGNAT del operador (100.64/10)"),
    UNSPECIFIED("Sin especificar (0.0.0.0/8 o ::)"),
    MULTICAST("Multidifusión"),
    RESERVED("Reservada"),
    PUBLIC("Pública (Internet)"),
    INVALID("No es una IP válida"),
}

/** Resultado de validar un destino: se permite o se rechaza con un motivo claro. */
sealed interface TargetCheck {
    data class Allowed(val address: InetAddress, val cls: AddressClass) : TargetCheck
    data class Rejected(val cls: AddressClass, val reason: String) : TargetCheck
}

/**
 * Política de destinos de CyberLab: solo equipos de la red LOCAL del usuario. Nunca se resuelve un nombre (no hay
 * DNS de por medio: solo literales), así que no hay forma de que un nombre acabe apuntando a Internet.
 */
object IpPolicy {
    fun classify(addr: InetAddress): AddressClass = when (addr) {
        is Inet4Address -> classifyV4(Ipv4.of(addr))
        is Inet6Address -> classifyV6(addr)
        else -> AddressClass.INVALID
    }

    fun classifyV4(v: Int): AddressClass {
        val a = (v ushr 24) and 255
        val b = (v ushr 16) and 255
        return when {
            a == 0 -> AddressClass.UNSPECIFIED
            a == 10 -> AddressClass.PRIVATE
            a == 127 -> AddressClass.LOOPBACK
            a == 169 && b == 254 -> AddressClass.LINK_LOCAL
            a == 172 && b in 16..31 -> AddressClass.PRIVATE
            a == 192 && b == 168 -> AddressClass.PRIVATE
            a == 100 && b in 64..127 -> AddressClass.CGNAT
            a in 224..239 -> AddressClass.MULTICAST
            a >= 240 -> AddressClass.RESERVED
            else -> AddressClass.PUBLIC
        }
    }

    private fun classifyV6(addr: Inet6Address): AddressClass {
        val b = addr.address
        val first = b[0].toInt() and 255
        return when {
            addr.isAnyLocalAddress -> AddressClass.UNSPECIFIED
            addr.isLoopbackAddress -> AddressClass.LOOPBACK
            addr.isLinkLocalAddress -> AddressClass.LINK_LOCAL
            addr.isMulticastAddress -> AddressClass.MULTICAST
            (first and 0xFE) == 0xFC -> AddressClass.ULA_V6
            // IPv4 dentro de IPv6 (::ffff:a.b.c.d): se juzga por la IPv4.
            b.take(10).all { it.toInt() == 0 } && (b[10].toInt() and 255) == 255 && (b[11].toInt() and 255) == 255 ->
                classifyV4(((b[12].toInt() and 255) shl 24) or ((b[13].toInt() and 255) shl 16) or ((b[14].toInt() and 255) shl 8) or (b[15].toInt() and 255))
            else -> AddressClass.PUBLIC
        }
    }

    /** Convierte un literal (IPv4 estricta o IPv6 entre corchetes o no) sin consultar DNS. */
    fun parseLiteral(text: String): InetAddress? {
        val t = text.trim().removePrefix("[").removeSuffix("]")
        if (t.isEmpty() || t.length > 64) return null
        Ipv4.parse(t)?.let { return Ipv4.toInet(it) }
        if (':' !in t || t.any { !(it.isLetterOrDigit() || it == ':' || it == '.' || it == '%') }) return null
        // Con ':' InetAddress solo interpreta el literal: nunca resuelve nombres.
        return runCatching { InetAddress.getByName(t) }.getOrNull()?.takeIf { it is Inet6Address }
    }

    /**
     * Destino de la comprobación de puertos: solo IP privadas (10/8, 172.16/12, 192.168/16) e IPv6 ULA (fc00::/7).
     * Se rechazan las públicas, CGNAT, enlace local (169.254 y fe80::, necesitan interfaz y no son equipos de la
     * red normal), multidifusión, reservadas y 0.0.0.0. Loopback solo con [allowLoopback], que la app nunca activa
     * (lo usan las pruebas con ServerSocket en 127.0.0.1).
     */
    fun checkTarget(text: String, allowLoopback: Boolean = false): TargetCheck {
        val addr = parseLiteral(text) ?: return TargetCheck.Rejected(AddressClass.INVALID, "Escribe una IP numérica de tu red (p. ej. 192.168.1.20). No se admiten nombres.")
        val cls = classify(addr)
        return when (cls) {
            AddressClass.PRIVATE, AddressClass.ULA_V6 -> TargetCheck.Allowed(addr, cls)
            AddressClass.LOOPBACK -> if (allowLoopback) TargetCheck.Allowed(addr, cls)
            else TargetCheck.Rejected(cls, "Es el propio teléfono: CyberLab solo comprueba otros equipos de tu red.")
            AddressClass.PUBLIC -> TargetCheck.Rejected(cls, "Es una IP pública de Internet. CyberLab nunca analiza equipos de Internet.")
            AddressClass.CGNAT -> TargetCheck.Rejected(cls, "Es una dirección del operador (CGNAT), no un equipo de tu casa.")
            else -> TargetCheck.Rejected(cls, "${cls.label}: no es un equipo de tu red local.")
        }
    }
}

/** Subred IPv4 (red + prefijo). */
data class Ipv4Subnet(val network: Int, val prefix: Int) {
    init { require(prefix in 0..32) }
    val mask: Int get() = if (prefix == 0) 0 else (-1 shl (32 - prefix))
    val size: Long get() = 1L shl (32 - prefix)
    operator fun contains(ip: Int): Boolean = (ip and mask) == network
    fun contains(ip: String): Boolean = Ipv4.parse(ip)?.let { contains(it) } ?: false
    override fun toString() = "${Ipv4.format(network)}/$prefix"

    companion object {
        fun of(ip: Int, prefix: Int): Ipv4Subnet {
            val m = if (prefix == 0) 0 else (-1 shl (32 - prefix))
            return Ipv4Subnet(ip and m, prefix)
        }
    }
}

/** Qué se va a barrer en «Mi red»: nunca más de una /24 y siempre la de la Wi-Fi actual. */
sealed interface SweepPlan {
    data class Ready(val subnet: Ipv4Subnet, val own: String, val hosts: List<String>, val narrowed: Boolean) : SweepPlan
    data class Rejected(val reason: String) : SweepPlan

    companion object {
        const val MIN_PREFIX = 24

        /**
         * Lista de IPs a sondear: la subred de [ownIp] con [prefix] si es /24 o más pequeña; si la red es más
         * grande (/16, /20…) se limita a la /24 que contiene la IP del teléfono ([Ready.narrowed]). Sin la
         * dirección de red, la de difusión ni la propia. La IP del teléfono debe ser privada.
         */
        fun build(ownIp: String, prefix: Int, allowLoopback: Boolean = false): SweepPlan {
            val own = Ipv4.parse(ownIp) ?: return Rejected("No hay una IPv4 en la Wi-Fi actual.")
            if (prefix !in 0..32) return Rejected("Prefijo de red no válido.")
            val cls = IpPolicy.classifyV4(own)
            if (cls != AddressClass.PRIVATE && !(allowLoopback && cls == AddressClass.LOOPBACK))
                return Rejected("La IP del teléfono no es de una red privada (${cls.label}). Solo se analiza la red de casa o de la oficina.")
            val effective = maxOf(prefix, MIN_PREFIX)
            val subnet = Ipv4Subnet.of(own, effective)
            val hosts = ArrayList<String>()
            val first = subnet.network.toLong() and 0xFFFFFFFFL
            val count = subnet.size
            for (i in 0 until count) {
                val v = (first + i).toInt()
                // /31 y /32 no tienen dirección de red ni de difusión (RFC 3021).
                if (effective <= 30 && (i == 0L || i == count - 1)) continue
                if (v == own) continue
                hosts += Ipv4.format(v)
            }
            return Ready(subnet, Ipv4.format(own), hosts, narrowed = effective != prefix)
        }
    }
}
