package com.allthis.ios.data

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

// IPTV: comprobación por DNS y anti-SSRF en cada redirección (plan 3.7, hueco 26; 10-dic). Antes de conectar se resuelve el nombre
// (getaddrinfo, 5 s como mucho) y se rechaza si ALGUNA de sus IP es de este teléfono, de la red local o reservada (salvo que la
// lista sea «de un equipo de mi red»). La petición HEAD va por una sesión propia que NO sigue las redirecciones sola (su delegado
// devuelve nil en `willPerformHTTPRedirection`): cada salto se vuelve a comprobar aquí (esquema, nombre, DNS) antes de pedirlo, con
// 5 saltos como mucho. Fuente: Apple, `urlSession(_:task:willPerformHTTPRedirection:newRequest:completionHandler:)`
// (https://developer.apple.com/documentation/foundation/urlsessiontaskdelegate/urlsession(_:task:willperformhttpredirection:newrequest:completionhandler:)).
// Límite que queda: entre la resolución de aquí y la de URLSession pasan milisegundos y un DNS malicioso podría cambiar la respuesta
// (DNS rebinding); iOS no deja fijar la IP de una petición de URLSession.

/** Respuesta de una petición HEAD sin seguir redirecciones: código (null = no respondió) y cabecera Location. */
data class HeadReply(val code: Int?, val location: String? = null, val error: String? = null)

/** HEAD sin redirecciones automáticas (iPhone: sesión propia con delegado; ordenador: doble). En el hilo principal. */
expect object IptvNet {
    fun head(url: String, timeoutMs: Int, onResult: (HeadReply) -> Unit)
}

/** Reglas puras de la comprobación (se prueban en el ordenador). */
object IptvGuard {
    /**
     * Como [NetPolicy.classify], y además (revisión del plan): 198.18.0.0/15 (pruebas de red), 192.0.0.0/24 (IETF), 192.0.2.0/24,
     * 198.51.100.0/24 y 203.0.113.0/24 (documentación) como reservadas; y una IPv4 escondida en IPv6 («::a.b.c.d», «::ffff:a.b.c.d»
     * y NAT64 «64:ff9b::a.b.c.d») se juzga como esa IPv4.
     */
    fun classify(ip: String): AddrClass {
        val t = ip.trim().removePrefix("[").removeSuffix("]").substringBefore('%')
        IpLiteral.parseV4(t)?.let { return v4(it) }
        val b = IpLiteral.parseV6(t) ?: return AddrClass.INVALID
        val embedded = (b[12].toInt() and 255 shl 24) or (b[13].toInt() and 255 shl 16) or (b[14].toInt() and 255 shl 8) or (b[15].toInt() and 255)
        val zero10 = (0 until 10).all { b[it].toInt() == 0 }
        val compat = zero10 && b[10].toInt() == 0 && b[11].toInt() == 0 && embedded ushr 8 != 0
        val mapped = zero10 && b[10].toInt() and 255 == 255 && b[11].toInt() and 255 == 255
        val nat64 = (b[0].toInt() and 255) == 0x00 && (b[1].toInt() and 255) == 0x64 && (b[2].toInt() and 255) == 0xFF && (b[3].toInt() and 255) == 0x9B &&
            (4 until 12).all { b[it].toInt() == 0 }
        if (compat || mapped || nat64) return v4(embedded)
        return NetPolicy.classifyV6(b)
    }

    private fun v4(v: Int): AddrClass {
        val a = (v ushr 24) and 255; val b = (v ushr 16) and 255; val c = (v ushr 8) and 255
        return when {
            a == 198 && (b == 18 || b == 19) -> AddrClass.RESERVED
            a == 192 && b == 0 && (c == 0 || c == 2) -> AddrClass.RESERVED
            a == 198 && b == 51 && c == 100 -> AddrClass.RESERVED
            a == 203 && b == 0 && c == 113 -> AddrClass.RESERVED
            else -> NetPolicy.classifyV4(v)
        }
    }

    /** ¿Se puede conectar con estas IP? Null = sí; si no, el estado ([IptvState.BLOCKED]). Basta una mala para rechazar. */
    fun afterResolve(ips: List<String>, localNetwork: Boolean): String? {
        if (ips.isEmpty()) return IptvState.DNS
        for (ip in ips) when (classify(ip)) {
            AddrClass.PUBLIC -> Unit
            AddrClass.PRIVATE, AddrClass.ULA_V6, AddrClass.LOOPBACK, AddrClass.LINK_LOCAL, AddrClass.CGNAT -> if (!localNetwork) return IptvState.BLOCKED
            else -> return IptvState.BLOCKED
        }
        return null
    }

    /** Nombre o IP de la URL (sin corchetes en IPv6), o null. */
    fun host(url: String): String? {
        val authority = url.trim().substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')
        val h = if (authority.startsWith("[")) authority.substringAfter('[').substringBefore(']') else authority.substringBefore(':')
        return h.lowercase().takeIf { it.isNotBlank() }
    }

    fun isLiteral(host: String) = IpLiteral.parseV4(host) != null || IpLiteral.parseV6(host) != null

    /** Destino de una redirección: absoluta, de esquema relativo («//h/x») o de ruta («/x», «x»). Null si no se entiende. */
    fun redirect(base: String, location: String): String? {
        val l = location.trim()
        if (l.isEmpty() || l.any { it.code < 32 }) return null
        val scheme = base.substringBefore("://")
        val origin = scheme + "://" + base.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        return when {
            Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(l) -> l
            l.startsWith("//") -> "$scheme:$l"
            l.startsWith("/") -> origin + l
            else -> {
                val path = base.substringAfter("://").substringAfter('/', "").substringBefore('?').substringBefore('#')
                val dir = if (path.contains('/')) path.substringBeforeLast('/') + "/" else ""
                "$origin/$dir$l"
            }
        }
    }
}

/** La comprobación completa de un canal, con DNS y redirecciones comprobadas una a una. */
object IptvCheck {
    const val MAX_REDIRECTS = 5
    const val DNS_TIMEOUT_MS = 5_000L
    const val HEAD_TIMEOUT_MS = 8_000

    /** Resultado: estado ([IptvState]) y el código HTTP final si lo hubo. */
    data class Outcome(val state: String, val code: Int? = null, val hops: Int = 0)

    /**
     * [resolve] devuelve las IP o null si el nombre no existe o no contestó a tiempo; [head] hace la petición sin seguir redirecciones.
     * Por defecto, las del sistema ([NetProbe.resolve] con [DNS_TIMEOUT_MS] y [IptvNet.head]).
     */
    suspend fun run(
        url: String, localNetwork: Boolean,
        resolve: suspend (String) -> List<String>? = ::systemResolve,
        head: suspend (String) -> HeadReply = ::systemHead,
    ): Outcome {
        var current = url.trim()
        var hops = 0
        while (true) {
            IptvState.precheck(current, localNetwork)?.let { return Outcome(it, hops = hops) }
            val host = IptvGuard.host(current) ?: return Outcome(IptvState.UNSUPPORTED, hops = hops)
            // Una IP escrita tal cual no se resuelve, pero pasa las mismas reglas que las del DNS (revisión 10-dic).
            val ips = if (IptvGuard.isLiteral(host)) listOf(host) else resolve(host) ?: return Outcome(IptvState.DNS, hops = hops)
            IptvGuard.afterResolve(ips, localNetwork)?.let { return Outcome(it, hops = hops) }
            val r = head(current)
            val loc = r.location
            if (r.code != null && r.code in 300..399 && !loc.isNullOrBlank()) {
                if (hops >= MAX_REDIRECTS) return Outcome(IptvState.TOO_MANY_REDIRECTS, r.code, hops)
                current = IptvGuard.redirect(current, loc) ?: return Outcome(IptvState.UNSUPPORTED, r.code, hops)
                hops++
                continue
            }
            return Outcome(IptvState.of(r.code), r.code, hops)
        }
    }

    suspend fun systemResolve(host: String): List<String>? = withTimeoutOrNull(DNS_TIMEOUT_MS) {
        suspendCancellableCoroutine<List<String>?> { k -> NetProbe.resolve(host) { ips, _ -> if (k.isActive) k.resumeWith(Result.success(ips)) } }
    }

    suspend fun systemHead(url: String): HeadReply =
        suspendCancellableCoroutine { k -> IptvNet.head(url, HEAD_TIMEOUT_MS) { if (k.isActive) k.resumeWith(Result.success(it)) } }
}
