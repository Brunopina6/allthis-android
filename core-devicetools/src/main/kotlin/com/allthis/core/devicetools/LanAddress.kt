package com.allthis.core.devicetools

/** Un equipo de la red local: IPv4 privada y puerto TCP. Solo se crea con [LanAddress.parse]. */
data class LanEndpoint internal constructor(val host: String, val port: Int) {
    /** Para registros y diagnósticos: nunca la IP completa (p. ej. «192.168.x.x»). */
    val masked: String get() = LanAddress.mask(host)
    override fun toString(): String = "$host:$port"
}

/**
 * Validación de la dirección de un TV o TV Box. Device Tools solo habla con equipos de TU red local:
 * - Solo IPv4 escrita con números (sin nombres: así no hay resolución DNS hacia fuera ni sorpresas).
 * - Solo rangos privados RFC 1918: 10.0.0.0/8, 172.16.0.0/12 y 192.168.0.0/16.
 * - Se rechazan IP públicas, loopback, 0.0.0.0, enlace local, multidifusión y difusión.
 * - Puerto 1–65535; si no se escribe, 5555 (el de `adb tcpip 5555`).
 */
object LanAddress {
    const val DEFAULT_ADB_PORT = 5555

    sealed interface Result {
        data class Ok(val endpoint: LanEndpoint) : Result
        data class Error(val reason: String) : Result
    }

    fun parse(input: String, defaultPort: Int = DEFAULT_ADB_PORT): Result {
        val s = input.trim()
        if (s.isEmpty()) return Result.Error("Escribe la IP del equipo, por ejemplo 192.168.1.50:5555")
        if (s.length > 21 || s.any { !(it.isAsciiDigit() || it == '.' || it == ':') }) {
            return Result.Error("Solo se admite una IPv4 de tu red local con números, por ejemplo 192.168.1.50:5555")
        }
        val parts = s.split(':')
        if (parts.size > 2) return Result.Error("Dirección no válida")
        val octets = parseIpv4(parts[0]) ?: return Result.Error("La IP no es válida")
        val port = if (parts.size == 2) {
            val p = parts[1]
            if (p.isEmpty() || p.length > 5 || (p.length > 1 && p.startsWith('0'))) return Result.Error("El puerto no es válido")
            p.toInt()
        } else defaultPort
        if (port !in 1..65535) return Result.Error("El puerto debe estar entre 1 y 65535")
        if (!isPrivate(octets)) return Result.Error("Solo se admiten IP privadas de tu red local (10.x, 172.16–31.x o 192.168.x). Las IP públicas se rechazan.")
        return Result.Ok(LanEndpoint(octets.joinToString("."), port))
    }

    /** Para direcciones que llegan del descubrimiento mDNS: el mismo filtro que la entrada manual. */
    fun fromDiscovered(host: String, port: Int): LanEndpoint? = (parse("$host:$port") as? Result.Ok)?.endpoint

    /** IPv4 estricta: 4 partes de 1–3 cifras, sin ceros a la izquierda (evita la lectura octal de «010»). */
    fun parseIpv4(s: String): IntArray? {
        val p = s.split('.')
        if (p.size != 4) return null
        val out = IntArray(4)
        for (i in 0..3) {
            val o = p[i]
            if (o.isEmpty() || o.length > 3 || o.any { !it.isAsciiDigit() }) return null
            if (o.length > 1 && o[0] == '0') return null
            val v = o.toInt()
            if (v > 255) return null
            out[i] = v
        }
        return out
    }

    fun isPrivate(o: IntArray): Boolean = when {
        o.size != 4 -> false
        o[0] == 10 -> true
        o[0] == 172 && o[1] in 16..31 -> true
        o[0] == 192 && o[1] == 168 -> true
        else -> false
    } && !(o[3] == 255 || o[3] == 0 && o[2] == 0 && o[1] == 0) // difusión de /24 y la dirección de red 10.0.0.0

    /** «192.168.1.50» → «192.168.x.x». Lo que no es IPv4 → «equipo». */
    fun mask(host: String): String {
        val o = parseIpv4(host) ?: return "equipo"
        return "${o[0]}.${o[1]}.x.x"
    }

    private fun Char.isAsciiDigit() = this in '0'..'9'
}
