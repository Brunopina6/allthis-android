package com.allthis.core.iptv

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.UnknownHostException
import java.net.UnknownServiceException
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Estado de una comprobación. Ninguno significa «se reproduce»: un 200 solo dice que el servidor respondió.
 */
enum class CheckStatus(val label: String, val ok: Boolean = false) {
    VALID_FORMAT("Responde con cabecera M3U/HLS", true),
    ACCESSIBLE("Accesible (responde)", true),
    HTTP_ERROR("Error HTTP"),
    TIMEOUT("Tiempo agotado"),
    DNS("No se encuentra el servidor (DNS)"),
    TLS("Error de certificado o TLS"),
    CLEARTEXT_BLOCKED("HTTP sin cifrar bloqueado por Android"),
    BLOCKED("Bloqueada por seguridad"),
    UNSUPPORTED("No se puede comprobar (esquema)"),
    TOO_MANY_REDIRECTS("Demasiadas redirecciones"),
    NETWORK("Error de red"),
}

/** Resultado de comprobar una URL. [detail] no lleva nunca la URL ni credenciales. */
data class CheckResult(
    val status: CheckStatus,
    val httpCode: Int? = null,
    val latencyMs: Long? = null,
    val contentType: String? = null,
    val detail: String = "",
    val redirects: Int = 0,
    val checkedAt: Long = 0,
) {
    val summary: String get() = buildString {
        append(status.label)
        if (httpCode != null && status == CheckStatus.HTTP_ERROR) append(" ").append(httpCode)
        if (latencyMs != null && status.ok) append(" · ").append(latencyMs).append(" ms")
    }
}

data class CheckConfig(
    val connectTimeoutMs: Int = 8_000,
    val readTimeoutMs: Int = 8_000,
    /** Máximo 4 a la vez (se limita aunque se pida más). */
    val maxConcurrent: Int = 4,
    val maxRedirects: Int = 3,
    /** Bytes que se leen como mucho (GET con Range 0-1023). */
    val maxReadBytes: Int = 1024,
    /** Reintentos ante tiempo agotado, error de red, 429 o 503, con espera creciente. */
    val retries: Int = 1,
    val backoffMs: Long = 600,
    val maxRetryAfterMs: Long = 5_000,
    /** El usuario marcó «es un equipo de mi red»: se permiten direcciones privadas y loopback. */
    val allowLocalNetwork: Boolean = false,
    val userAgent: String = "AllThis-IPTV-Analyzer/1.0",
) {
    val concurrency: Int get() = maxConcurrent.coerceIn(1, 4)
}

data class HttpRequest(val url: String, val method: String, val range: IntRange?, val config: CheckConfig)

data class HttpResponse(
    val code: Int,
    val location: String? = null,
    val contentType: String? = null,
    val retryAfter: String? = null,
    val head: ByteArray = ByteArray(0),
)

/** Transporte HTTP. En la app, [UrlConnectionTransport]; en pruebas, uno falso o un servidor local. */
fun interface HttpTransport {
    suspend fun execute(request: HttpRequest): HttpResponse
}

/**
 * HttpURLConnection (lo que ya usa AllThis): sin seguir redirecciones solo (las sigue [StreamChecker] tras validarlas),
 * sin caché, con tiempo límite, leyendo como mucho [CheckConfig.maxReadBytes] y cortando la conexión al cancelar.
 */
object UrlConnectionTransport : HttpTransport {
    override suspend fun execute(request: HttpRequest): HttpResponse = suspendCancellableCoroutine { cont ->
        val conn = try { URL(request.url).openConnection() as HttpURLConnection } catch (e: Exception) { cont.resumeWithException(e); return@suspendCancellableCoroutine }
        // Cancelar corta el socket: una lectura bloqueada termina al momento.
        cont.invokeOnCancellation { runCatching { conn.disconnect() } }
        Dispatchers.IO.asExecutor().execute {
            try {
                val c = request.config
                conn.instanceFollowRedirects = false
                conn.useCaches = false
                conn.connectTimeout = c.connectTimeoutMs
                conn.readTimeout = c.readTimeoutMs
                conn.requestMethod = request.method
                conn.setRequestProperty("User-Agent", c.userAgent)
                conn.setRequestProperty("Accept", "*/*")
                conn.setRequestProperty("Accept-Encoding", "identity")
                request.range?.let { conn.setRequestProperty("Range", "bytes=${it.first}-${it.last}") }
                val code = conn.responseCode
                val head = if (request.method == "GET" && code in 200..299) {
                    conn.inputStream.use { input ->
                        val buf = ByteArray(c.maxReadBytes)
                        var n = 0
                        while (n < buf.size) { val r = input.read(buf, n, buf.size - n); if (r < 0) break; n += r }
                        buf.copyOf(n)
                    }
                } else ByteArray(0)
                val resp = HttpResponse(code, conn.getHeaderField("Location"), conn.contentType, conn.getHeaderField("Retry-After"), head)
                cont.resume(resp)
            } catch (t: Throwable) {
                cont.resumeWithException(t)
            } finally {
                runCatching { conn.disconnect() }
            }
        }
    }
}

/**
 * Diagnóstico de listas que el usuario está autorizado a comprobar. HEAD primero; si el servidor no lo admite
 * (400, 405, 501) o la respuesta no dice el formato, GET con `Range: bytes=0-1023` y se miran solo esos bytes.
 * Ningún contenido se guarda ni se reproduce: solo el estado, el código y la latencia.
 */
class StreamChecker(
    private val config: CheckConfig = CheckConfig(),
    private val resolver: HostResolver = HostResolver.SYSTEM,
    private val transport: HttpTransport = UrlConnectionTransport,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val policy = UrlPolicy(resolver, config.allowLocalNetwork)

    suspend fun check(url: String): CheckResult {
        var attempt = 0
        while (true) {
            val r = checkOnce(url, System.nanoTime())
            val retryable = r.status == CheckStatus.TIMEOUT || r.status == CheckStatus.NETWORK ||
                (r.status == CheckStatus.HTTP_ERROR && (r.httpCode == 429 || r.httpCode == 503))
            if (!retryable || attempt >= config.retries) return r.copy(checkedAt = now())
            val wait = (config.backoffMs shl attempt).coerceAtMost(config.maxRetryAfterMs)
            delay(wait)
            attempt++
        }
    }

    private suspend fun checkOnce(url: String, start: Long): CheckResult {
        val head = follow(url, "HEAD", null)
        head.result?.let { return it }
        val h = head.response!!
        val latency = (System.nanoTime() - start) / 1_000_000
        when {
            h.code in 200..299 -> {
                if (isPlaylistType(h.contentType)) return CheckResult(CheckStatus.VALID_FORMAT, h.code, latency, h.contentType, "Content-Type de lista M3U/HLS", head.redirects)
            }
            h.code == 400 || h.code == 405 || h.code == 501 -> Unit // HEAD no admitido: se prueba GET.
            else -> return httpError(h, latency, head.redirects)
        }
        // GET con Range (como mucho 1 KB) desde la URL final de HEAD.
        val get = follow(head.finalUrl, "GET", 0 until config.maxReadBytes, head.redirects)
        get.result?.let { return it }
        val g = get.response!!
        val latencyGet = (System.nanoTime() - start) / 1_000_000
        if (g.code !in 200..299) return httpError(g, latencyGet, get.redirects)
        return sniff(g, latencyGet, get.redirects)
    }

    private fun httpError(r: HttpResponse, latency: Long, redirects: Int) =
        CheckResult(CheckStatus.HTTP_ERROR, r.code, latency, r.contentType, httpText(r.code), redirects)

    private fun sniff(r: HttpResponse, latency: Long, redirects: Int): CheckResult {
        val text = String(r.head, Charsets.UTF_8).trimStart('﻿', ' ', '\r', '\n', '\t')
        return when {
            text.startsWith("#EXTM3U", ignoreCase = true) ->
                CheckResult(CheckStatus.VALID_FORMAT, r.code, latency, r.contentType, if (text.contains("#EXT-X-")) "Cabecera HLS (#EXTM3U con #EXT-X-)" else "Cabecera M3U (#EXTM3U)", redirects)
            isPlaylistType(r.contentType) -> CheckResult(CheckStatus.VALID_FORMAT, r.code, latency, r.contentType, "Content-Type de lista M3U/HLS", redirects)
            r.head.isNotEmpty() && r.head[0] == 0x47.toByte() && (r.head.size < 189 || r.head[188] == 0x47.toByte()) ->
                CheckResult(CheckStatus.ACCESSIBLE, r.code, latency, r.contentType, "Los primeros bytes parecen MPEG-TS", redirects)
            else -> CheckResult(CheckStatus.ACCESSIBLE, r.code, latency, r.contentType, "Responde, pero no se reconoce el formato", redirects)
        }
    }

    private class Followed(val response: HttpResponse?, val result: CheckResult?, val finalUrl: String, val redirects: Int)

    /** Sigue como mucho [CheckConfig.maxRedirects] redirecciones validando cada destino con [UrlPolicy]. */
    private suspend fun follow(url: String, method: String, range: IntRange?, already: Int = 0): Followed {
        var current = url
        var redirects = already
        while (true) {
            val v = policy.check(current)
            if (!v.allowed) {
                val via = if (redirects > 0) " (tras una redirección)" else ""
                val status = when (v.reason) {
                    BlockReason.SCHEME -> if (redirects > 0) CheckStatus.BLOCKED else CheckStatus.UNSUPPORTED
                    BlockReason.DNS -> CheckStatus.DNS
                    else -> CheckStatus.BLOCKED
                }
                return Followed(null, CheckResult(status, detail = (v.reason?.label ?: "Bloqueada") + via, redirects = redirects), current, redirects)
            }
            val resp = try {
                transport.execute(HttpRequest(current, method, range, config))
            } catch (e: CancellationException) { throw e } catch (t: Throwable) {
                return Followed(null, CheckResult(classify(t), detail = errorText(t), redirects = redirects), current, redirects)
            }
            if (resp.code in setOf(301, 302, 303, 307, 308)) {
                val loc = resp.location?.trim()
                if (loc.isNullOrEmpty()) return Followed(resp, null, current, redirects)
                if (redirects >= config.maxRedirects) {
                    return Followed(null, CheckResult(CheckStatus.TOO_MANY_REDIRECTS, resp.code, detail = "Más de ${config.maxRedirects} redirecciones", redirects = redirects), current, redirects)
                }
                current = runCatching { URI(current).resolve(loc).toString() }.getOrElse {
                    return Followed(null, CheckResult(CheckStatus.BLOCKED, resp.code, detail = "Redirección a una dirección mal formada", redirects = redirects + 1), current, redirects + 1)
                }
                redirects++
                continue
            }
            return Followed(resp, null, current, redirects)
        }
    }

    /**
     * Comprueba varias URL con como mucho 4 a la vez. Emite (id, resultado) según terminan.
     * Cancelar el colector cancela todas las peticiones en curso (y corta sus sockets).
     */
    fun checkAll(items: List<Pair<String, String>>): Flow<Pair<String, CheckResult>> = channelFlow {
        val queue = Channel<Pair<String, String>>(Channel.UNLIMITED)
        items.forEach { queue.trySend(it) }
        queue.close()
        coroutineScope {
            repeat(config.concurrency.coerceAtMost(items.size.coerceAtLeast(1))) {
                launch { for ((id, url) in queue) send(id to check(url)) }
            }
        }
    }

    companion object {
        fun isPlaylistType(ct: String?): Boolean {
            val t = ct?.lowercase() ?: return false
            return "mpegurl" in t // application/vnd.apple.mpegurl, application/x-mpegurl, audio/x-mpegurl, audio/mpegurl
        }

        fun classify(t: Throwable): CheckStatus = when (t) {
            is SocketTimeoutException -> CheckStatus.TIMEOUT
            is UnknownHostException -> CheckStatus.DNS
            is SSLException -> CheckStatus.TLS
            is java.security.cert.CertificateException -> CheckStatus.TLS
            is UnknownServiceException -> if (t.message?.contains("CLEARTEXT", ignoreCase = true) == true) CheckStatus.CLEARTEXT_BLOCKED else CheckStatus.NETWORK
            is ConnectException, is NoRouteToHostException -> CheckStatus.NETWORK
            is IOException -> if (t.cause is SSLException) CheckStatus.TLS else CheckStatus.NETWORK
            else -> CheckStatus.NETWORK
        }

        /** Texto del error SIN el mensaje de la excepción (puede llevar la URL con credenciales). */
        fun errorText(t: Throwable): String = when (classify(t)) {
            CheckStatus.TIMEOUT -> "El servidor no respondió a tiempo"
            CheckStatus.DNS -> "No se encuentra el servidor"
            CheckStatus.TLS -> "No se pudo establecer una conexión segura (certificado o TLS)"
            CheckStatus.CLEARTEXT_BLOCKED -> "Android no permite a AllThis conexiones http sin cifrar"
            else -> "No se pudo conectar (${t.javaClass.simpleName})"
        }

        fun httpText(code: Int): String = when (code) {
            401 -> "401: requiere identificarse"
            403 -> "403: acceso denegado"
            404 -> "404: no existe"
            410 -> "410: ya no existe"
            429 -> "429: demasiadas peticiones"
            in 500..599 -> "$code: error del servidor"
            else -> "Código $code"
        }
    }
}
